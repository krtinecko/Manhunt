create or replace function game_rooms_private.create_room(requested_player uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    active_code text;
    random_hex text;
begin
    if requested_player is null then
        return null;
    end if;

    -- Serialize retries from the same player so they get the same active room.
    perform pg_advisory_xact_lock(hashtextextended(requested_player::text, 0));
    select room.code into active_code
    from game_rooms_private.rooms as room
    where room.creator_token = requested_player and room.expires_at > now()
      and (room.started_at is null or (room.ends_at > now() and room.winner is null))
    order by room.expires_at desc
    limit 1;

    if active_code is null then
        loop
            random_hex := replace(gen_random_uuid()::text, '-', '');
            insert into game_rooms_private.rooms (code, creator_token)
            values (upper(left(random_hex, 12) || right(random_hex, 4)), requested_player)
            on conflict (code) do nothing
            returning code into active_code;
            exit when active_code is not null;
        end loop;

        insert into game_rooms_private.members (room_code, player_token)
        values (active_code, requested_player);
    end if;
    return active_code;
end;
$$;

create extension if not exists pg_cron with schema pg_catalog;

create index members_location_expiry_idx
    on game_rooms_private.members (location_at) where location_at is not null;

-- If a device loses its connection, locations disappear from the API after
-- 22 seconds. Clear the last stored point too, without retaining route history.
select cron.schedule('manhunt-clear-old-positions', '* * * * *', $job$
    update game_rooms_private.members
    set latitude = null, longitude = null, location_at = null
    where location_at < now() - interval '22 seconds'
$job$);
