create function game_rooms_private.polygon_gps_probe(
    requested_code text, player_token uuid, details jsonb
) returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
    waiting boolean;
    accuracy double precision;
    tracking_id uuid;
begin
    if requested_code is null or requested_code !~ '^[0-9A-F]{16}$' or player_token is null
        then return '{"error":"room"}'::jsonb; end if;
    accuracy := (details->>'accuracy')::double precision;
    tracking_id := (details->>'id')::uuid;
    if accuracy between 0 and 80 and tracking_id is not null then
        select r.started_at is null and r.finished_at is null and r.invite_until > clock_timestamp()
            into waiting from game_rooms_private.polygon_rooms r
        where r.code = requested_code for update;
        if waiting then
            update game_rooms_private.polygon_players p set fix_at = clock_timestamp()
            where p.room_code = requested_code and p.token = player_token
                and p.lease = tracking_id and p.caught is null;
        end if;
    end if;
    return game_rooms_private.polygon_round(requested_code, player_token, 'state', '{}');
end;
$$;

revoke all on function game_rooms_private.polygon_gps_probe(text, uuid, jsonb)
    from public, anon, authenticated;
grant execute on function game_rooms_private.polygon_gps_probe(text, uuid, jsonb) to anon, authenticated;

create or replace function public.manhunt_round(invite_code text, player_token uuid, action text, details jsonb default '{}')
returns jsonb
language sql
security invoker
set search_path = ''
as $$
    select case when action = 'tick' and not details ? 'lat'
        then game_rooms_private.polygon_gps_probe(invite_code, player_token, details)
        else game_rooms_private.polygon_round(invite_code, player_token, action, details) end;
$$;
