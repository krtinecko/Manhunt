-- Update the deployed round function without repeating the other round rules.
do $migration$
declare
    definition text := pg_get_functiondef(
        'game_rooms_private.polygon_round(text,uuid,text,jsonb)'::regprocedure
    );
    reveal_field text := '''reveal'', case when host and active and room.reveal_until > current_time_at then room.reveal_until end,';
begin
    if position('polygon_round.vertices' in definition) = 0
       or position(reveal_field in definition) = 0
       or position(E'\ndeclare\n' in definition) = 0 then
        raise exception 'Unexpected polygon_round definition';
    end if;
    definition := replace(definition, E'\ndeclare\n', E'\n<<draft>>\ndeclare\n');
    definition := replace(definition, 'polygon_round.vertices', 'draft.vertices');
    definition := replace(definition, 'polygon_round.area', 'draft.area');
    definition := replace(definition, reveal_field, reveal_field || $field$
        'reveal_ms', case when host and active and room.reveal_until > current_time_at
            then floor(extract(epoch from (room.reveal_until - current_time_at)) * 1000)::integer else 0 end,
$field$);
    execute definition;
end;
$migration$;
