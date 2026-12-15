-- =====================================================================
--  WC et Eau : base de donnees communautaire (a coller dans Supabase,
--  menu "SQL Editor" > "New query" > coller > "Run")
-- =====================================================================

-- Points ajoutes par la communaute
create table if not exists public.points (
  id          uuid primary key default gen_random_uuid(),
  kind        text not null check (kind in ('toilets', 'water')),
  name        text check (char_length(name) <= 120),
  description text check (char_length(description) <= 400),
  lat         double precision not null check (lat between -90 and 90),
  lon         double precision not null check (lon between -180 and 180),
  fee         boolean not null default false,
  wheelchair  boolean not null default false,
  potable     boolean,
  created_by  uuid default auth.uid() references auth.users (id) on delete set null,
  created_at  timestamptz not null default now()
);

create index if not exists points_lat_lon_idx on public.points (lat, lon);

alter table public.points enable row level security;

drop policy if exists "Lecture publique" on public.points;
create policy "Lecture publique" on public.points
  for select to anon, authenticated using (true);

drop policy if exists "Ajout par les membres" on public.points;
create policy "Ajout par les membres" on public.points
  for insert to authenticated with check (created_by = auth.uid());

drop policy if exists "Modification par l'auteur" on public.points;
create policy "Modification par l'auteur" on public.points
  for update to authenticated using (created_by = auth.uid()) with check (created_by = auth.uid());

drop policy if exists "Suppression par l'auteur" on public.points;
create policy "Suppression par l'auteur" on public.points
  for delete to authenticated using (created_by = auth.uid());

-- Signalements (point disparu, ferme, mal place...) : lisibles uniquement par toi dans le tableau Supabase
create table if not exists public.reports (
  id         uuid primary key default gen_random_uuid(),
  point_id   uuid not null references public.points (id) on delete cascade,
  reason     text not null check (char_length(reason) <= 200),
  created_by uuid default auth.uid() references auth.users (id) on delete set null,
  created_at timestamptz not null default now()
);

alter table public.reports enable row level security;

drop policy if exists "Signalement par les membres" on public.reports;
create policy "Signalement par les membres" on public.reports
  for insert to authenticated with check (created_by = auth.uid());

-- Droits d'acces de l'API
grant usage on schema public to anon, authenticated;
grant select on public.points to anon, authenticated;
grant insert, update, delete on public.points to authenticated;
grant insert on public.reports to authenticated;
