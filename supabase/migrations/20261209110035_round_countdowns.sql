alter table game_rooms_private.polygon_rooms
    add column hunt_starts_at timestamptz,
    add column runners_see_countdown boolean not null default false;

create or replace function game_rooms_private.polygon_round(
    requested_code text, player_token uuid, operation text, details jsonb
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
<<draft>>
declare
    room game_rooms_private.polygon_rooms%rowtype;
    me game_rooms_private.polygon_players%rowtype;
    current_time_at timestamptz;
    reveal_at timestamptz;
    tracking_id uuid;
    player_name text;
    code_hex text;
    lat_value double precision;
    lon_value double precision;
    accuracy double precision;
    vertices jsonb;
    vertex jsonb;
    line_points extensions.geometry[] := array[]::extensions.geometry[];
    area extensions.geometry;
    fix extensions.geometry;
    next_outside timestamptz;
    host boolean;
    hunter boolean;
    chosen_player uuid;
    chosen_hunter boolean;
    measured_at timestamptz;
    age_ms integer;
    active boolean;
    interval_value integer;
begin
    if player_token is null or operation is null then return '{"error":"invalid"}'; end if;

    if operation in ('create', 'join') then
        player_name := coalesce(nullif(trim(details->>'name'), ''), 'Hráč');
        if char_length(player_name) > 20 or player_name ~ '[[:cntrl:]]' then return '{"error":"invalid"}'; end if;
    end if;

    if operation = 'create' then
        perform pg_advisory_xact_lock(hashtextextended(player_token::text, 1));
        select r.code into requested_code from game_rooms_private.polygon_rooms r
        where r.creator = player_token and r.finished_at is null
          and (r.started_at is not null or r.invite_until > clock_timestamp())
        limit 1;

        if requested_code is null then
            loop
                code_hex := replace(gen_random_uuid()::text, '-', '');
                insert into game_rooms_private.polygon_rooms (code, creator)
                values (upper(left(code_hex, 12) || right(code_hex, 4)), player_token)
                on conflict do nothing returning code into requested_code;
                exit when requested_code is not null;
            end loop;
            insert into game_rooms_private.polygon_players (room_code, token, nickname, is_hunter)
            values (requested_code, player_token, player_name, true);
        end if;
    end if;

    if requested_code is null or requested_code !~ '^[0-9A-F]{16}$' then return '{"error":"room"}'; end if;
    select r.* into room from game_rooms_private.polygon_rooms r where r.code = requested_code for update;
    if not found then return '{"error":"room"}'; end if;
    current_time_at := clock_timestamp();
    if room.started_at is null and room.invite_until <= current_time_at then return '{"error":"room"}'; end if;
    host := room.creator = player_token;
    active := room.started_at is not null and room.finished_at is null;

    select p.* into me from game_rooms_private.polygon_players p
    where p.room_code = requested_code and p.token = player_token;
    if not found then
        if operation <> 'join' or room.started_at is not null or room.finished_at is not null then
            return '{"error":"room"}';
        end if;
        if (select count(*) from game_rooms_private.polygon_players p where p.room_code = requested_code) >= 30
            then return '{"error":"full"}'; end if;
        insert into game_rooms_private.polygon_players (room_code, token, nickname)
        values (requested_code, player_token, player_name) returning * into me;
    end if;

    hunter := me.is_hunter;

    -- Freeze the last eligible fix before accepting any new fix for this slot.
    if active and current_time_at >= room.next_reveal_at then
        reveal_at := room.next_reveal_at +
            (floor(extract(epoch from (current_time_at - room.next_reveal_at)) /
                (room.interval_minutes * 60))::integer * make_interval(mins => room.interval_minutes));
        update game_rooms_private.polygon_players p
        set snapshot_lat = case when current_time_at < reveal_at + interval '1 minute'
                and not p.is_hunter and p.caught is null
                and p.fix_at between reveal_at - interval '23 seconds' and reveal_at then p.lat end,
            snapshot_lon = case when current_time_at < reveal_at + interval '1 minute'
                and not p.is_hunter and p.caught is null
                and p.fix_at between reveal_at - interval '23 seconds' and reveal_at then p.lon end
        where p.room_code = requested_code;
        update game_rooms_private.polygon_rooms r
        set reveal_until = reveal_at + interval '1 minute',
            next_reveal_at = reveal_at + make_interval(mins => room.interval_minutes)
        where r.code = requested_code returning r.* into room;
    end if;

    case operation
        when 'create', 'join', 'state' then null;
        when 'zone' then
            if not host or room.started_at is not null or room.finished_at is not null
                then return '{"error":"forbidden"}'; end if;
            vertices := details->'points';
            if jsonb_typeof(vertices) is distinct from 'array' then return '{"error":"zone"}'; end if;
            if jsonb_array_length(vertices) not between 3 and 40 then return '{"error":"zone"}'; end if;
            for vertex in select value from jsonb_array_elements(vertices) loop
                lat_value := (vertex->>'lat')::double precision;
                lon_value := (vertex->>'lon')::double precision;
                if not coalesce(lat_value between -80 and 80 and lon_value between -180 and 180, false)
                    then return '{"error":"zone"}'; end if;
                line_points := array_append(line_points, extensions.st_makepoint(lon_value, lat_value));
            end loop;
            area := extensions.st_setsrid(extensions.st_makepolygon(
                extensions.st_makeline(array_append(line_points, line_points[1]))), 4326);
            if not extensions.st_isvalid(area) or extensions.st_area(area) = 0
                then return '{"error":"zone"}'; end if;
            update game_rooms_private.polygon_rooms r set vertices = draft.vertices, area = draft.area
            where r.code = requested_code returning r.* into room;
        when 'role', 'hunter' then
            if not host or room.started_at is not null or room.finished_at is not null
                then return '{"error":"forbidden"}'; end if;
            select p.token into chosen_player from game_rooms_private.polygon_players p
            where p.room_code = requested_code and p.player_id = (details->>'player_id')::uuid;
            if not found then return '{"error":"invalid"}'; end if;
            if operation = 'hunter' then
                -- Older clients select a single hunter.
                update game_rooms_private.polygon_players p set is_hunter = (p.token = chosen_player)
                where p.room_code = requested_code;
                hunter := player_token = chosen_player;
            else
                if details->>'role' is null or details->>'role' not in ('hunter', 'runner')
                    then return '{"error":"invalid"}'; end if;
                chosen_hunter := details->>'role' = 'hunter';
                update game_rooms_private.polygon_players p set is_hunter = chosen_hunter
                where p.room_code = requested_code and p.token = chosen_player;
                if player_token = chosen_player then hunter := chosen_hunter; end if;
            end if;
        when 'runner_countdown' then
            if not host or room.started_at is not null or room.finished_at is not null
                then return '{"error":"forbidden"}'; end if;
            if jsonb_typeof(details->'visible') is distinct from 'boolean'
                then return '{"error":"invalid"}'; end if;
            update game_rooms_private.polygon_rooms r
            set runners_see_countdown = (details->>'visible')::boolean
            where r.code = requested_code returning r.* into room;
        when 'interval' then
            interval_value := (details->>'minutes')::integer;
            if not host or room.started_at is not null or room.finished_at is not null
                then return '{"error":"forbidden"}'; end if;
            if not coalesce(interval_value between 2 and 15, false) then return '{"error":"invalid"}'; end if;
            update game_rooms_private.polygon_rooms r set interval_minutes = interval_value
            where r.code = requested_code returning r.* into room;
        when 'prepare', 'tick', 'withdraw' then
            tracking_id := (details->>'id')::uuid;
            if tracking_id is null then return '{"error":"invalid"}'; end if;
            if operation = 'prepare' then
                if me.caught is not null or room.finished_at is not null then return '{"error":"forbidden"}'; end if;
                update game_rooms_private.polygon_players p set lease = tracking_id, fix_at = null,
                    lat = null, lon = null, outside_since = null, snapshot_lat = null, snapshot_lon = null
                where p.room_code = requested_code and p.token = player_token returning p.* into me;
            elsif operation = 'tick' and me.lease = tracking_id and me.caught is null
                and room.finished_at is null and details ? 'lat' then
                lat_value := (details->>'lat')::double precision;
                lon_value := (details->>'lon')::double precision;
                accuracy := (details->>'accuracy')::double precision;
                age_ms := coalesce((details->>'age_ms')::integer, 0);
                measured_at := current_time_at - age_ms * interval '1 millisecond';
                if coalesce(lat_value between -90 and 90 and lon_value between -180 and 180
                    and accuracy between 0 and 120 and age_ms between 0 and 16000, false)
                    and (me.fix_at is null or measured_at > me.fix_at + interval '750 milliseconds') then
                    if active then
                        fix := extensions.st_setsrid(extensions.st_makepoint(lon_value, lat_value), 4326);
                        if not extensions.st_dwithin(room.area::extensions.geography, fix::extensions.geography,
                            greatest(10, accuracy) + 10) then
                            next_outside := case when me.fix_at > measured_at - interval '23 seconds'
                                then coalesce(me.outside_since, measured_at) else measured_at end;
                        end if;
                    end if;
                    update game_rooms_private.polygon_players p set fix_at = measured_at,
                        lat = case when active and not hunter then round(lat_value::numeric, 3) end,
                        lon = case when active and not hunter then round(lon_value::numeric, 3) end,
                        outside_since = next_outside,
                        caught = case when next_outside <= measured_at - interval '2 minutes' then 'outside' end
                    where p.room_code = requested_code and p.token = player_token returning p.* into me;
                end if;
            elsif operation = 'withdraw' and me.lease = tracking_id then
                if active and host and me.caught is null then active := false; room.winner := 'cancelled'; end if;
                update game_rooms_private.polygon_players p set lease = null, fix_at = null, lat = null, lon = null,
                    outside_since = null, snapshot_lat = null, snapshot_lon = null,
                    caught = case when active then coalesce(p.caught, 'left') else p.caught end
                where p.room_code = requested_code and p.token = player_token returning p.* into me;
            end if;
        when 'start' then
            if not host or active or room.finished_at is not null then return '{"error":"forbidden"}'; end if;
            if room.area is null or (select count(*) from game_rooms_private.polygon_players p
                where p.room_code = requested_code) < 2 then return '{"error":"not_ready"}'; end if;
            if not exists (select 1 from game_rooms_private.polygon_players p where p.room_code = requested_code and p.is_hunter)
                or not exists (select 1 from game_rooms_private.polygon_players p where p.room_code = requested_code and not p.is_hunter)
                then return '{"error":"teams"}'; end if;
            if exists (select 1 from game_rooms_private.polygon_players p where p.room_code = requested_code
                and (p.lease is null or p.fix_at is null or p.fix_at < current_time_at - interval '23 seconds'))
                then return '{"error":"gps"}'; end if;
            update game_rooms_private.polygon_rooms r set started_at = current_time_at,
                hunt_starts_at = current_time_at + interval '30 seconds',
                next_reveal_at = current_time_at + interval '30 seconds' + make_interval(mins => room.interval_minutes)
            where r.code = requested_code returning r.* into room;
            active := true;
        when 'finish', 'caught', 'leave' then
            if operation = 'finish' and (not active or not host) then return '{"error":"forbidden"}'; end if;
            if operation = 'caught' and (not active or hunter or me.caught is not null
                or current_time_at < room.hunt_starts_at) then return '{"error":"forbidden"}'; end if;
            if operation = 'finish' or (operation = 'leave' and host) then
                active := false;
                room.winner := coalesce(room.winner, 'cancelled');
            elsif operation = 'leave' and room.started_at is null then
                delete from game_rooms_private.polygon_players p
                where p.room_code = requested_code and p.token = player_token;
            elsif active then
                update game_rooms_private.polygon_players p set
                    caught = coalesce(p.caught, case operation when 'caught' then 'confirmed' else 'left' end),
                    lease = null, lat = null, lon = null, snapshot_lat = null, snapshot_lon = null
                where p.room_code = requested_code and p.token = player_token returning p.* into me;
            end if;
        else return '{"error":"invalid"}';
    end case;

    if active and not exists (select 1 from game_rooms_private.polygon_players p
        where p.room_code = requested_code and p.is_hunter and p.caught is null) then
        active := false;
        room.winner := 'cancelled';
    end if;
    if active and not exists (select 1 from game_rooms_private.polygon_players p
        where p.room_code = requested_code and not p.is_hunter and p.caught is null) then
        active := false;
        room.winner := 'hunters';
    end if;
    if not active and room.winner is not null and room.finished_at is null then
        update game_rooms_private.polygon_rooms r set winner = room.winner, finished_at = current_time_at
        where r.code = requested_code returning r.* into room;
        update game_rooms_private.polygon_players p set lat = null, lon = null,
            snapshot_lat = null, snapshot_lon = null, outside_since = null, lease = null
        where p.room_code = requested_code;
    end if;

    return jsonb_build_object(
        'code', requested_code, 'host', host, 'hunter', hunter, 'zone', room.vertices, 'interval', room.interval_minutes,
        'status', case when room.finished_at is not null then 'ended' when active then 'playing' else 'waiting' end,
        'winner', room.winner,
        'runners_see_countdown', case when room.started_at is null and host then room.runners_see_countdown end,
        'hunt_start_ms', case when active and room.hunt_starts_at > current_time_at
            then floor(extract(epoch from (room.hunt_starts_at - current_time_at)) * 1000)::integer end,
        'next_reveal_ms', case when active and me.caught is null and (hunter or room.runners_see_countdown)
            and room.next_reveal_at > current_time_at
            then floor(extract(epoch from (room.next_reveal_at - current_time_at)) * 1000)::integer end,
        'reveal_countdown_ms', case when active and me.caught is null and (hunter or room.runners_see_countdown)
            and room.reveal_until > current_time_at
            then floor(extract(epoch from (room.reveal_until - current_time_at)) * 1000)::integer end,
        'reveal', case when hunter and me.caught is null and active and room.reveal_until > current_time_at then room.reveal_until end,
        'reveal_ms', case when hunter and me.caught is null and active and room.reveal_until > current_time_at
            then floor(extract(epoch from (room.reveal_until - current_time_at)) * 1000)::integer else 0 end,
        'outside', case when active and me.outside_since is not null and me.fix_at > current_time_at - interval '23 seconds'
            then greatest(0, floor(extract(epoch from (current_time_at - me.outside_since)))::integer) end,
        'players', (
            select coalesce(jsonb_agg(jsonb_build_object(
                'me', p.token = player_token, 'id', p.player_id, 'hunter', p.is_hunter,
                'host', p.token = room.creator,
                'name', p.nickname, 'caught', p.caught,
                'ready', coalesce(p.lease is not null and p.fix_at > current_time_at - interval '23 seconds', false),
                'lat', case when hunter and me.caught is null and active
                        and room.reveal_until > current_time_at and not p.is_hunter and p.caught is null
                    then p.snapshot_lat end,
                'lon', case when hunter and me.caught is null and active
                        and room.reveal_until > current_time_at and not p.is_hunter and p.caught is null
                    then p.snapshot_lon end
            ) order by (p.token = room.creator) desc, p.joined_at), '[]'::jsonb)
            from game_rooms_private.polygon_players p where p.room_code = requested_code
        )
    );
end;
$$;
