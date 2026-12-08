create table public.player_feedback (
    id uuid primary key,
    message text not null check (
        char_length(message) <= 1000 and message ~ '[^[:space:]]'
    ),
    app_version text not null check (app_version ~ '^[0-9]+(\.[0-9]+){1,2}$' and char_length(app_version) <= 20),
    created_at timestamptz not null default now()
);

alter table public.player_feedback enable row level security;
revoke all on table public.player_feedback from public, anon, authenticated;
grant insert (id, message, app_version) on public.player_feedback to anon, authenticated;

create policy "Players can submit feedback"
on public.player_feedback for insert to anon, authenticated
with check (true);
