create schema game_rooms_private;
revoke all on schema game_rooms_private from public, anon, authenticated;
grant usage on schema game_rooms_private to anon, authenticated;

create table game_rooms_private.rooms (
    code text primary key check (code ~ '^[0-9A-F]{16}$'),
    creator_token uuid not null,
    expires_at timestamptz not null default (now() + interval '2 hours')
);

create index rooms_creator_expiry_idx
    on game_rooms_private.rooms (creator_token, expires_at desc);

create table game_rooms_private.members (
    room_code text not null references game_rooms_private.rooms (code) on delete cascade,
    player_token uuid not null,
    primary key (room_code, player_token)
);

alter table game_rooms_private.rooms enable row level security;
alter table game_rooms_private.members enable row level security;
revoke all on all tables in schema game_rooms_private from public, anon, authenticated;

create function game_rooms_private.create_room(requested_player uuid)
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

create function game_rooms_private.join_room(requested_code text, requested_player uuid)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
    active_code text;
begin
    if requested_code is null or requested_code !~ '^[0-9A-F]{16}$'
       or requested_player is null then
        return null;
    end if;

    select room.code into active_code
    from game_rooms_private.rooms as room
    where room.code = requested_code and room.expires_at > now();

    if active_code is not null then
        insert into game_rooms_private.members (room_code, player_token)
        values (active_code, requested_player)
        on conflict (room_code, player_token) do nothing;
    end if;
    return active_code;
end;
$$;

-- An invitation code grants access to that room only. Player tokens and tables
-- stay behind the two operations in a schema outside the Data API.
create function public.create_game_room(player_token uuid)
returns jsonb
language sql
security invoker
set search_path = ''
as $$
    select jsonb_build_object('code', game_rooms_private.create_room(player_token));
$$;

create function public.join_game_room(invite_code text, player_token uuid)
returns jsonb
language sql
security invoker
set search_path = ''
as $$
    select jsonb_build_object('code', game_rooms_private.join_room(invite_code, player_token));
$$;

revoke all on function game_rooms_private.create_room(uuid),
    game_rooms_private.join_room(text, uuid),
    public.create_game_room(uuid), public.join_game_room(text, uuid)
    from public, anon, authenticated;
grant execute on function game_rooms_private.create_room(uuid),
    game_rooms_private.join_room(text, uuid),
    public.create_game_room(uuid), public.join_game_room(text, uuid)
    to anon, authenticated;
