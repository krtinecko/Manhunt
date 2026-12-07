alter table game_rooms_private.rooms
    add column zone_lat double precision,
    add column zone_lon double precision,
    add column zone_radius integer,
    add column started_at timestamptz,
    add column ends_at timestamptz,
    add column winner text check (winner in ('hunters', 'runners', 'cancelled'));

alter table game_rooms_private.members
    add column joined_at timestamptz not null default now(),
    add column nickname text,
    add column caught_at timestamptz,
    add column share_id uuid,
    add column latitude double precision,
    add column longitude double precision,
    add column location_at timestamptz;

create or replace function game_rooms_private.join_room(requested_code text, requested_player uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    room game_rooms_private.rooms%rowtype;
begin
    if requested_player is null or requested_code is null
       or requested_code !~ '^[0-9A-F]{16}$' then
        return null;
    end if;
    select r.* into room from game_rooms_private.rooms r
    where r.code = requested_code and r.expires_at > now() for update;
    if not found then return null; end if;
    if room.started_at is not null then
        if not exists (
            select 1 from game_rooms_private.members m
            where m.room_code = requested_code and m.player_token = requested_player
        ) then return null; end if;
    else
        insert into game_rooms_private.members (room_code, player_token)
        values (requested_code, requested_player)
        on conflict (room_code, player_token) do nothing;
    end if;
    return requested_code;
end;
$$;

create function game_rooms_private.round_action(
    requested_code text, requested_player uuid, operation text, payload jsonb
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    room game_rooms_private.rooms%rowtype;
    me game_rooms_private.members%rowtype;
    host boolean;
    active boolean;
    pulse boolean;
    point_lat double precision;
    point_lon double precision;
    radius integer;
    requested_share uuid;
    player_count integer;
begin
    if requested_code is null or requested_code !~ '^[0-9A-F]{16}$'
       or requested_player is null then return '{"error":"room"}'::jsonb; end if;

    -- Serialize membership changes, starts, and sharing changes in the same room.
    -- Polling state does not acquire the write lock.
    if operation <> 'state' then
        perform 1 from game_rooms_private.rooms r where r.code = requested_code for update;
    end if;

    select r.* into room from game_rooms_private.rooms r
    where r.code = requested_code and r.expires_at > now();
    if not found then return '{"error":"room"}'::jsonb; end if;
    select m.* into me from game_rooms_private.members m
    where m.room_code = requested_code and m.player_token = requested_player;
    if not found then return '{"error":"room"}'::jsonb; end if;

    host := room.creator_token = requested_player;
    active := room.started_at is not null and room.ends_at > now() and room.winner is null;

    case operation
        when 'state' then null;
        when 'name' then
            if char_length(trim(payload->>'name')) not between 1 and 20 or payload->>'name' is null
               or payload->>'name' ~ '[[:cntrl:]]' then return '{"error":"invalid"}'::jsonb; end if;
            update game_rooms_private.members m set nickname = trim(payload->>'name')
            where m.room_code = requested_code and m.player_token = requested_player;
        when 'zone' then
            if not host or room.started_at is not null then return '{"error":"forbidden"}'::jsonb; end if;
            point_lat := (payload->>'lat')::double precision;
            point_lon := (payload->>'lon')::double precision;
            radius := (payload->>'radius')::integer;
            if not coalesce(point_lat between -84 and 84 and point_lon between -180 and 180
               and radius between 100 and 1000, false) then return '{"error":"invalid"}'::jsonb; end if;
            update game_rooms_private.rooms r set zone_lat = point_lat, zone_lon = point_lon, zone_radius = radius
            where r.code = requested_code returning r.* into room;
        when 'start' then
            if not host or room.started_at is not null then return '{"error":"forbidden"}'::jsonb; end if;
            select count(*) into player_count from game_rooms_private.members m where m.room_code = requested_code;
            if player_count < 2 or room.zone_radius is null
               then return '{"error":"not_ready"}'::jsonb; end if;
            update game_rooms_private.rooms r
            set started_at = now(), ends_at = least(now() + interval '15 minutes', r.expires_at)
            where r.code = requested_code returning r.* into room;
            active := true;
        when 'finish' then
            if not host or not active then return '{"error":"forbidden"}'::jsonb; end if;
            update game_rooms_private.rooms r set winner = 'cancelled'
            where r.code = requested_code returning r.* into room;
            active := false;
        when 'caught', 'leave' then
            if operation = 'caught' and (not active or host) then return '{"error":"forbidden"}'::jsonb; end if;
            if operation = 'leave' and host and active then
                update game_rooms_private.rooms r set winner = 'cancelled'
                where r.code = requested_code returning r.* into room;
                active := false;
            end if;
            if operation = 'leave' and not host then
                delete from game_rooms_private.members m
                where m.room_code = requested_code and m.player_token = requested_player;
            else
                update game_rooms_private.members m
                set caught_at = case when operation = 'caught' then coalesce(m.caught_at, now()) else m.caught_at end,
                    share_id = null, latitude = null, longitude = null, location_at = null
                where m.room_code = requested_code and m.player_token = requested_player;
            end if;
            if active and not exists (
                select 1 from game_rooms_private.members m
                where m.room_code = requested_code and m.player_token <> room.creator_token and m.caught_at is null
            ) then
                update game_rooms_private.rooms r set winner = 'hunters'
                where r.code = requested_code returning r.* into room;
                active := false;
            end if;
        when 'share', 'position', 'stop_share' then
            requested_share := (payload->>'id')::uuid;
            if requested_share is null then return '{"error":"invalid"}'::jsonb; end if;
            if operation = 'stop_share' then
                update game_rooms_private.members m set share_id = null, latitude = null, longitude = null, location_at = null
                where m.room_code = requested_code and m.player_token = requested_player and m.share_id = requested_share;
            elsif not active or me.caught_at is not null then
                return '{"error":"forbidden"}'::jsonb;
            elsif operation = 'share' then
                update game_rooms_private.members m set share_id = requested_share,
                    latitude = null, longitude = null, location_at = null
                where m.room_code = requested_code and m.player_token = requested_player;
            elsif me.share_id = requested_share then
                point_lat := (payload->>'lat')::double precision;
                point_lon := (payload->>'lon')::double precision;
                if not coalesce(point_lat between -90 and 90 and point_lon between -180 and 180, false)
                   then return '{"error":"invalid"}'::jsonb; end if;
                update game_rooms_private.members m set latitude = round(point_lat::numeric, 3),
                    longitude = round(point_lon::numeric, 3), location_at = now()
                where m.room_code = requested_code and m.player_token = requested_player;
            else
                return '{"error":"forbidden"}'::jsonb;
            end if;
            return '{"ok":true}'::jsonb;
        else return '{"error":"invalid"}'::jsonb;
    end case;

    if room.started_at is not null and not active and operation <> 'state' then
        update game_rooms_private.members m set share_id = null, latitude = null, longitude = null, location_at = null
        where m.room_code = requested_code and m.share_id is not null;
    end if;
    if operation = 'leave' then return '{"ok":true}'::jsonb; end if;

    pulse := active and mod(floor(extract(epoch from (now() - room.started_at)))::integer, 120) >= 100;

    return jsonb_build_object(
        'host', host,
        'status', case when room.started_at is null then 'waiting' when active then 'playing' else 'ended' end,
        'winner', case when room.started_at is not null and not active then coalesce(room.winner, 'runners') end,
        'remaining', case when active then ceil(extract(epoch from (room.ends_at - now())))::integer else 0 end,
        'pulse', coalesce(pulse, false),
        'zone', case when room.zone_radius is not null then
            jsonb_build_object('lat', room.zone_lat, 'lon', room.zone_lon, 'radius', room.zone_radius) end,
        'players', (
            select coalesce(jsonb_agg(jsonb_build_object(
                'me', m.player_token = requested_player,
                'host', m.player_token = room.creator_token,
                'name', m.nickname,
                'caught', m.caught_at is not null,
                'lat', case when active and m.location_at > now() - interval '22 seconds'
                    and (pulse or host = (m.player_token = room.creator_token)) then m.latitude end,
                'lon', case when active and m.location_at > now() - interval '22 seconds'
                    and (pulse or host = (m.player_token = room.creator_token)) then m.longitude end
            ) order by (m.player_token = room.creator_token) desc, m.joined_at, m.player_token), '[]'::jsonb)
            from game_rooms_private.members m where m.room_code = requested_code
        )
    );
end;
$$;

create function public.game_round(invite_code text, player_token uuid, action text, details jsonb default '{}')
returns jsonb
language sql
security invoker
set search_path = ''
as $$
    select game_rooms_private.round_action(invite_code, player_token, action, details);
$$;

revoke all on function game_rooms_private.round_action(text, uuid, text, jsonb),
    public.game_round(text, uuid, text, jsonb) from public, anon, authenticated;
grant execute on function game_rooms_private.round_action(text, uuid, text, jsonb),
    public.game_round(text, uuid, text, jsonb) to anon, authenticated;
