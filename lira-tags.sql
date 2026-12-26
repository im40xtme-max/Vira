create type public.lira_tag as enum ('تیک آبی', 'کلاهبردار', 'فیک', 'ماجور');
create table public.lira_tags (
  username text primary key,
  tag public.lira_tag not null
);
alter table public.lira_tags enable row level security;
create policy "everyone can read tags" on public.lira_tags for select using (true);
revoke all on public.lira_tags from anon, authenticated;
grant select on public.lira_tags to anon, authenticated;
