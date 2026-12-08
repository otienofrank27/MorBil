                                                                                    
                                                                                              

create extension if not exists pgcrypto;

                                                                      
create or replace function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

                                                                                                               
create table if not exists public.user_security_state (
  user_id uuid primary key references auth.users(id) on delete cascade,
  email_verified boolean not null default false,
  email_verified_at timestamptz,
  totp_enrolled boolean not null default false,
  totp_enrolled_at timestamptz,
  recovery_codes_generated_at timestamptz,
  recovery_codes_remaining int not null default 0 check (recovery_codes_remaining >= 0),
  failed_otp_attempts int not null default 0 check (failed_otp_attempts >= 0),
  otp_locked_until timestamptz,
  failed_2fa_attempts int not null default 0 check (failed_2fa_attempts >= 0),
  twofa_locked_until timestamptz,
  failed_recovery_attempts int not null default 0 check (failed_recovery_attempts >= 0),
  recovery_locked_until timestamptz,
  suspicious_alert_active boolean not null default false,
  suspicious_alert_message text,
  updated_at timestamptz not null default now()
);

alter table public.user_security_state
  add column if not exists failed_recovery_attempts int not null default 0,
  add column if not exists recovery_locked_until timestamptz;

drop trigger if exists trg_user_security_state_updated_at on public.user_security_state;
create trigger trg_user_security_state_updated_at
  before update on public.user_security_state
  for each row execute function public.set_updated_at();

alter table public.user_security_state enable row level security;
revoke insert, update, delete on table public.user_security_state from public, anon, authenticated;

drop policy if exists "security_state_select_own" on public.user_security_state;
create policy "security_state_select_own"
  on public.user_security_state for select
  using (auth.uid() = user_id);

                                        
create table if not exists public.user_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  device_id text not null check (char_length(device_id) between 8 and 128),
  device_name text not null check (char_length(device_name) between 1 and 120),
  platform text not null default 'Android' check (char_length(platform) between 1 and 40),
  os_version text not null default '' check (char_length(os_version) <= 40),
  app_version text not null default '' check (char_length(app_version) <= 40),
  ip_prefix text check (ip_prefix is null or char_length(ip_prefix) <= 64),
  session_token_hash text not null unique,
  twofa_verified boolean not null default false,
  twofa_verified_at timestamptz,
  suspicious boolean not null default false,
  created_at timestamptz not null default now(),
  last_active_at timestamptz not null default now(),
  revoked_at timestamptz,
  revoke_reason text
);

create index if not exists idx_user_sessions_user_active
  on public.user_sessions (user_id, revoked_at, last_active_at desc);

create index if not exists idx_user_sessions_user_device
  on public.user_sessions (user_id, device_id, created_at desc);

alter table public.user_sessions enable row level security;
revoke insert, update, delete on table public.user_sessions from public, anon, authenticated;
revoke select (session_token_hash) on public.user_sessions from public, anon, authenticated;

drop policy if exists "user_sessions_select_own" on public.user_sessions;
create policy "user_sessions_select_own"
  on public.user_sessions for select
  using (auth.uid() = user_id);

                                                 
create table if not exists public.login_activity (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  session_id uuid references public.user_sessions(id) on delete set null,
  event_type text not null check (char_length(event_type) between 2 and 60),
  device_name text not null default '' check (char_length(device_name) <= 120),
  summary text not null check (char_length(summary) between 1 and 280),
  suspicious boolean not null default false,
  created_at timestamptz not null default now()
);

create index if not exists idx_login_activity_user_created
  on public.login_activity (user_id, created_at desc);

create index if not exists idx_login_activity_session
  on public.login_activity (session_id)
  where session_id is not null;

alter table public.login_activity enable row level security;
revoke insert, update, delete on table public.login_activity from public, anon, authenticated;

drop policy if exists "login_activity_select_own" on public.login_activity;
create policy "login_activity_select_own"
  on public.login_activity for select
  using (auth.uid() = user_id);

                                                                                                               
                                                                                    
create table if not exists public.email_otp_challenges (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  email text not null,
  purpose text not null default 'EMAIL_VERIFY' check (purpose in ('EMAIL_VERIFY', 'PASSWORD_RESET')),
  otp_hash text not null,
  attempts int not null default 0,
  max_attempts int not null default 5,
  expires_at timestamptz not null,
  consumed_at timestamptz,
  created_at timestamptz not null default now()
);

alter table public.email_otp_challenges
  add column if not exists purpose text not null default 'EMAIL_VERIFY';

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conname = 'email_otp_challenges_purpose_check'
      and conrelid = 'public.email_otp_challenges'::regclass
  ) then
    alter table public.email_otp_challenges
      add constraint email_otp_challenges_purpose_check
      check (purpose in ('EMAIL_VERIFY', 'PASSWORD_RESET'));
  end if;
end;
$$;

create index if not exists idx_email_otp_user_created
  on public.email_otp_challenges (user_id, created_at desc);

create index if not exists idx_email_otp_user_purpose_active
  on public.email_otp_challenges (user_id, purpose, created_at desc)
  where consumed_at is null;

create index if not exists idx_email_otp_expires_at
  on public.email_otp_challenges (expires_at);

alter table public.email_otp_challenges enable row level security;
revoke all on table public.email_otp_challenges from public, anon, authenticated;
grant all on table public.email_otp_challenges to service_role;

create table if not exists public.user_totp_secrets (
  user_id uuid primary key references auth.users(id) on delete cascade,
  encrypted_secret text,
  pending_encrypted_secret text,
  last_used_time_step bigint not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

drop trigger if exists trg_user_totp_secrets_updated_at on public.user_totp_secrets;
create trigger trg_user_totp_secrets_updated_at
  before update on public.user_totp_secrets
  for each row execute function public.set_updated_at();

alter table public.user_totp_secrets enable row level security;
revoke all on table public.user_totp_secrets from public, anon, authenticated;
grant all on table public.user_totp_secrets to service_role;

create table if not exists public.user_recovery_codes (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  code_hash text not null,
  used_at timestamptz,
  created_at timestamptz not null default now()
);

create index if not exists idx_recovery_codes_user
  on public.user_recovery_codes (user_id, used_at);

alter table public.user_recovery_codes enable row level security;
revoke all on table public.user_recovery_codes from public, anon, authenticated;
grant all on table public.user_recovery_codes to service_role;

create table if not exists public.security_rate_limits (
  rate_key text primary key,
  window_started_at timestamptz not null default now(),
  request_count int not null default 0,
  locked_until timestamptz,
  updated_at timestamptz not null default now()
);

create index if not exists idx_security_rate_limits_locked_until
  on public.security_rate_limits (locked_until)
  where locked_until is not null;

drop trigger if exists trg_security_rate_limits_updated_at on public.security_rate_limits;
create trigger trg_security_rate_limits_updated_at
  before update on public.security_rate_limits
  for each row execute function public.set_updated_at();

alter table public.security_rate_limits enable row level security;
revoke all on table public.security_rate_limits from public, anon, authenticated;
grant all on table public.security_rate_limits to service_role;

                                                                                  
create or replace function public.sec_lookup_unverified_user(p_email text)
returns table (
  user_id uuid,
  email text,
  user_metadata jsonb,
  email_verified boolean
)
language sql
security definer
set search_path = public, auth
as $$
  select
    u.id as user_id,
    u.email,
    coalesce(u.raw_user_meta_data, '{}'::jsonb) as user_metadata,
    coalesce(us.email_verified, false) as email_verified
  from auth.users u
  left join public.user_security_state us on us.user_id = u.id
  where lower(u.email) = lower(trim(p_email))
    and u.deleted_at is null
    and coalesce(us.email_verified, false) = false
  limit 1;
$$;

revoke all on function public.sec_lookup_unverified_user(text) from public, anon, authenticated;
grant execute on function public.sec_lookup_unverified_user(text) to service_role;

                                                                        
create or replace function public.sec_lookup_user_for_recovery(p_email text)
returns table (
  user_id uuid,
  email text,
  user_metadata jsonb,
  email_verified boolean,
  recovery_locked_until timestamptz
)
language sql
security definer
set search_path = public, auth
as $$
  select
    u.id as user_id,
    u.email,
    coalesce(u.raw_user_meta_data, '{}'::jsonb) as user_metadata,
    coalesce(us.email_verified, false) as email_verified,
    us.recovery_locked_until
  from auth.users u
  left join public.user_security_state us on us.user_id = u.id
  where lower(u.email) = lower(trim(p_email))
    and u.deleted_at is null
  limit 1;
$$;

revoke all on function public.sec_lookup_user_for_recovery(text) from public, anon, authenticated;
grant execute on function public.sec_lookup_user_for_recovery(text) to service_role;

                                                                                
drop function if exists public.sec_issue_email_otp(uuid, text, text, int, int, int, int);

                                                                                                                    
create or replace function public.sec_issue_email_otp(
  p_user_id uuid,
  p_email text,
  p_otp_hash text,
  p_max_attempts int default 5,
  p_expiry_seconds int default 600,
  p_cooldown_seconds int default 60,
  p_max_sends_per_hour int default 6,
  p_purpose text default 'EMAIL_VERIFY'
)
returns table (
  status text,
  challenge_id uuid,
  recipient_name text,
  retry_after_seconds int,
  expires_at timestamptz
)
language plpgsql
security definer
set search_path = public, auth
as $$
declare
  v_now timestamptz := now();
  v_purpose text := case when upper(trim(coalesce(p_purpose, ''))) = 'PASSWORD_RESET' then 'PASSWORD_RESET' else 'EMAIL_VERIFY' end;
  v_state public.user_security_state%rowtype;
  v_last_created timestamptz;
  v_rate public.security_rate_limits%rowtype;
  v_rate_key text := (case when v_purpose = 'PASSWORD_RESET' then 'pw_reset_send:' else 'otp_send:' end) || p_user_id::text;
  v_window_expired boolean;
  v_next_count int;
  v_expires_at timestamptz := v_now + make_interval(secs => greatest(60, p_expiry_seconds));
  v_challenge_id uuid;
  v_name text;
begin
  perform pg_advisory_xact_lock(hashtext('morbil_otp:' || v_purpose || ':' || p_user_id::text));

  insert into public.user_security_state (user_id, email_verified, totp_enrolled)
  values (p_user_id, false, false)
  on conflict (user_id) do nothing;

  select * into v_state
  from public.user_security_state
  where user_id = p_user_id;

  if v_purpose = 'EMAIL_VERIFY' then
    if coalesce(v_state.email_verified, false) then
      return query select 'ALREADY_VERIFIED'::text, null::uuid, null::text, 0, null::timestamptz;
      return;
    end if;

    if v_state.otp_locked_until is not null and v_state.otp_locked_until > v_now then
      return query select
        'OTP_LOCKED'::text,
        null::uuid,
        null::text,
        greatest(1, ceil(extract(epoch from (v_state.otp_locked_until - v_now)))::int),
        null::timestamptz;
      return;
    end if;
  else
    if v_state.recovery_locked_until is not null and v_state.recovery_locked_until > v_now then
      return query select
        'OTP_LOCKED'::text,
        null::uuid,
        null::text,
        greatest(1, ceil(extract(epoch from (v_state.recovery_locked_until - v_now)))::int),
        null::timestamptz;
      return;
    end if;
  end if;

  select c.created_at into v_last_created
  from public.email_otp_challenges c
  where c.user_id = p_user_id
    and c.purpose = v_purpose
  order by c.created_at desc
  limit 1;

  if v_last_created is not null and extract(epoch from (v_now - v_last_created)) < p_cooldown_seconds then
    return query select
      'COOLDOWN'::text,
      null::uuid,
      null::text,
      greatest(1, ceil(p_cooldown_seconds - extract(epoch from (v_now - v_last_created)))::int),
      null::timestamptz;
    return;
  end if;

  select * into v_rate
  from public.security_rate_limits
  where rate_key = v_rate_key;

  if found and v_rate.locked_until is not null and v_rate.locked_until > v_now then
    return query select
      'RATE_LIMITED'::text,
      null::uuid,
      null::text,
      greatest(1, ceil(extract(epoch from (v_rate.locked_until - v_now)))::int),
      null::timestamptz;
    return;
  end if;

  v_window_expired := (not found) or (v_now - v_rate.window_started_at >= interval '1 hour');
  v_next_count := case when v_window_expired then 1 else coalesce(v_rate.request_count, 0) + 1 end;

  if (not v_window_expired) and v_next_count > p_max_sends_per_hour then
    return query select
      'RATE_LIMITED'::text,
      null::uuid,
      null::text,
      greatest(1, ceil(extract(epoch from ((v_rate.window_started_at + interval '1 hour') - v_now)))::int),
      null::timestamptz;
    return;
  end if;

  insert into public.security_rate_limits (rate_key, window_started_at, request_count, locked_until, updated_at)
  values (
    v_rate_key,
    case when v_window_expired then v_now else v_rate.window_started_at end,
    v_next_count,
    null,
    v_now
  )
  on conflict (rate_key) do update set
    window_started_at = excluded.window_started_at,
    request_count = excluded.request_count,
    locked_until = null,
    updated_at = v_now;

  update public.email_otp_challenges
  set consumed_at = v_now
  where user_id = p_user_id
    and purpose = v_purpose
    and consumed_at is null;

  insert into public.email_otp_challenges (user_id, email, purpose, otp_hash, attempts, max_attempts, expires_at)
  values (p_user_id, lower(trim(p_email)), v_purpose, p_otp_hash, 0, p_max_attempts, v_expires_at)
  returning id into v_challenge_id;

  select coalesce(
    nullif(trim(p.full_name), ''),
    nullif(trim(p.display_name), ''),
    nullif(trim(u.raw_user_meta_data ->> 'full_name'), ''),
    nullif(trim(u.raw_user_meta_data ->> 'display_name'), ''),
    nullif(trim(u.raw_user_meta_data ->> 'name'), '')
  )
  into v_name
  from auth.users u
  left join public.profiles p on p.id = u.id
  where u.id = p_user_id;

  return query select 'OK'::text, v_challenge_id, v_name, 0, v_expires_at;
end;
$$;

revoke all on function public.sec_issue_email_otp(uuid, text, text, int, int, int, int, text) from public, anon, authenticated;
grant execute on function public.sec_issue_email_otp(uuid, text, text, int, int, int, int, text) to service_role;

create or replace function public.sec_rollback_email_otp(
  p_challenge_id uuid,
  p_user_id uuid
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_purpose text := 'EMAIL_VERIFY';
  v_rate_key text;
begin
  if p_challenge_id is not null then
    select purpose into v_purpose
    from public.email_otp_challenges
    where id = p_challenge_id and user_id = p_user_id;

    delete from public.email_otp_challenges
    where id = p_challenge_id and user_id = p_user_id and consumed_at is null;
  end if;

  v_rate_key := (case when coalesce(v_purpose, 'EMAIL_VERIFY') = 'PASSWORD_RESET' then 'pw_reset_send:' else 'otp_send:' end) || p_user_id::text;

  update public.security_rate_limits
  set request_count = greatest(0, request_count - 1),
      updated_at = now()
  where rate_key = v_rate_key;
end;
$$;

revoke all on function public.sec_rollback_email_otp(uuid, uuid) from public, anon, authenticated;
grant execute on function public.sec_rollback_email_otp(uuid, uuid) to service_role;

                                                                                  
create or replace function public.handle_new_morbil_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.user_security_state (user_id, email_verified, totp_enrolled)
  values (new.id, false, false)
  on conflict (user_id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created_security on auth.users;
create trigger on_auth_user_created_security
  after insert on auth.users
  for each row execute function public.handle_new_morbil_user();

insert into public.user_security_state (user_id, email_verified, totp_enrolled)
select id, false, false
from auth.users
on conflict (user_id) do nothing;

                                                                
create or replace function public.has_verified_morbil_session()
returns boolean
language plpgsql
stable
security definer
set search_path = public, extensions
as $$
declare
  v_uid uuid := auth.uid();
  v_raw_token text;
  v_token_hash text;
begin
  if v_uid is null then
    return false;
  end if;

  v_raw_token := coalesce(
    nullif(current_setting('request.headers', true), '')::jsonb ->> 'x-morbil-session',
    ''
  );
  if char_length(v_raw_token) < 16 then
    return false;
  end if;

  v_token_hash := encode(digest(v_raw_token, 'sha256'), 'hex');

  return exists (
    select 1
    from public.user_security_state us
    join public.user_sessions s on s.user_id = us.user_id
    where us.user_id = v_uid
      and us.email_verified = true
      and us.totp_enrolled = true
      and s.session_token_hash = v_token_hash
      and s.twofa_verified = true
      and s.revoked_at is null
  );
end;
$$;

revoke all on function public.has_verified_morbil_session() from public;
grant execute on function public.has_verified_morbil_session() to authenticated;

                                         
create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  user_id uuid not null unique references auth.users(id) on delete cascade,
  full_name text not null check (char_length(full_name) between 2 and 60),
  display_name text not null check (char_length(display_name) between 1 and 60),
  username text not null unique check (username ~ '^[a-zA-Z0-9_.]{3,30}$'),
  email text not null check (char_length(email) between 3 and 120),
  home_city text not null default 'Nairobi' check (char_length(home_city) between 1 and 60),
  bio text check (bio is null or char_length(bio) <= 200),
  favorite_categories text[] not null default '{}',
  avatar_url text check (avatar_url is null or char_length(avatar_url) <= 500),
  banner_url text check (banner_url is null or char_length(banner_url) <= 500),
  banner_preset text not null default 'FESTIVAL' check (char_length(banner_preset) between 1 and 32),
  banner_location text check (banner_location is null or char_length(banner_location) <= 80),
  event_reminders_enabled boolean not null default true,
  community_updates_enabled boolean not null default true,
  security_alerts_enabled boolean not null default true,
  nearby_gps_enabled boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

alter table public.profiles
  add column if not exists avatar_url text,
  add column if not exists banner_url text,
  add column if not exists banner_preset text not null default 'FESTIVAL',
  add column if not exists banner_location text,
  add column if not exists event_reminders_enabled boolean not null default true,
  add column if not exists community_updates_enabled boolean not null default true,
  add column if not exists security_alerts_enabled boolean not null default true,
  add column if not exists nearby_gps_enabled boolean not null default true;

create unique index if not exists idx_profiles_username_lower
  on public.profiles (lower(username));

create index if not exists idx_profiles_home_city
  on public.profiles (home_city);

drop trigger if exists trg_profiles_updated_at on public.profiles;
create trigger trg_profiles_updated_at
  before update on public.profiles
  for each row execute function public.set_updated_at();

alter table public.profiles enable row level security;

drop policy if exists "profiles_select_own" on public.profiles;
create policy "profiles_select_own"
  on public.profiles for select
  using (auth.uid() = id and public.has_verified_morbil_session());

drop policy if exists "profiles_insert_own" on public.profiles;
create policy "profiles_insert_own"
  on public.profiles for insert
  with check (auth.uid() = id and auth.uid() = user_id and public.has_verified_morbil_session());

drop policy if exists "profiles_update_own" on public.profiles;
create policy "profiles_update_own"
  on public.profiles for update
  using (auth.uid() = id and public.has_verified_morbil_session())
  with check (auth.uid() = id and auth.uid() = user_id and public.has_verified_morbil_session());

drop policy if exists "profiles_delete_own" on public.profiles;
create policy "profiles_delete_own"
  on public.profiles for delete
  using (auth.uid() = id and public.has_verified_morbil_session());

                 
create table if not exists public.event_rsvps (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  event_id text not null check (event_id ~ '^[a-zA-Z0-9_\-]{1,128}$'),
  event_title text not null check (char_length(event_title) between 1 and 120),
  category text not null check (category in ('CONCERT', 'FESTIVAL', 'SOCIAL', 'TALK', 'MARKET')),
  venue text not null check (char_length(venue) between 1 and 100),
  neighborhood text not null check (char_length(neighborhood) between 1 and 80),
  date_label text not null check (char_length(date_label) between 1 and 50),
  time_label text not null check (char_length(time_label) between 1 and 40),
  status text not null check (status in ('GOING', 'SAVED')),
  bringing_note text check (bringing_note is null or char_length(bringing_note) <= 240),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (user_id, event_id)
);

create index if not exists idx_event_rsvps_user_created
  on public.event_rsvps (user_id, created_at desc);

drop trigger if exists trg_event_rsvps_updated_at on public.event_rsvps;
create trigger trg_event_rsvps_updated_at
  before update on public.event_rsvps
  for each row execute function public.set_updated_at();

alter table public.event_rsvps enable row level security;

drop policy if exists "rsvps_select_own" on public.event_rsvps;
create policy "rsvps_select_own"
  on public.event_rsvps for select
  using (auth.uid() = user_id and public.has_verified_morbil_session());

drop policy if exists "rsvps_insert_own" on public.event_rsvps;
create policy "rsvps_insert_own"
  on public.event_rsvps for insert
  with check (auth.uid() = user_id and public.has_verified_morbil_session());

drop policy if exists "rsvps_update_own" on public.event_rsvps;
create policy "rsvps_update_own"
  on public.event_rsvps for update
  using (auth.uid() = user_id and public.has_verified_morbil_session())
  with check (auth.uid() = user_id and public.has_verified_morbil_session());

drop policy if exists "rsvps_delete_own" on public.event_rsvps;
create policy "rsvps_delete_own"
  on public.event_rsvps for delete
  using (auth.uid() = user_id and public.has_verified_morbil_session());

                          
create table if not exists public.gatherings (
  id uuid primary key default gen_random_uuid(),
  host_id uuid not null references auth.users(id) on delete cascade,
  host_name text not null check (char_length(host_name) between 1 and 60),
  member_uids uuid[] not null check (cardinality(member_uids) between 1 and 50),
  title text not null check (char_length(title) between 2 and 120),
  category text not null check (category in ('CONCERT', 'FESTIVAL', 'SOCIAL', 'TALK', 'MARKET')),
  description text not null check (char_length(description) between 1 and 600),
  venue text not null check (char_length(venue) between 1 and 100),
  neighborhood text not null check (char_length(neighborhood) between 1 and 80),
  city text not null check (char_length(city) between 1 and 60),
  date_label text not null check (char_length(date_label) between 1 and 50),
  time_label text not null check (char_length(time_label) between 1 and 40),
  price_label text not null check (char_length(price_label) between 1 and 30),
  latitude double precision not null check (latitude between -90.0 and 90.0),
  longitude double precision not null check (longitude between -180.0 and 180.0),
  capacity bigint not null check (capacity between 2 and 5000),
  tags text[] not null default '{}',
  status text not null default 'OPEN' check (status in ('OPEN', 'CANCELLED')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_gatherings_member_uids_gin
  on public.gatherings using gin (member_uids);

create index if not exists idx_gatherings_host_created
  on public.gatherings (host_id, created_at desc);

drop trigger if exists trg_gatherings_updated_at on public.gatherings;
create trigger trg_gatherings_updated_at
  before update on public.gatherings
  for each row execute function public.set_updated_at();

alter table public.gatherings enable row level security;

drop policy if exists "gatherings_select_members" on public.gatherings;
create policy "gatherings_select_members"
  on public.gatherings for select
  using (auth.uid() = any(member_uids) and public.has_verified_morbil_session());

drop policy if exists "gatherings_insert_host" on public.gatherings;
create policy "gatherings_insert_host"
  on public.gatherings for insert
  with check (auth.uid() = host_id and auth.uid() = any(member_uids) and public.has_verified_morbil_session());

drop policy if exists "gatherings_update_host" on public.gatherings;
create policy "gatherings_update_host"
  on public.gatherings for update
  using (auth.uid() = host_id and status <> 'CANCELLED' and public.has_verified_morbil_session())
  with check (auth.uid() = host_id and public.has_verified_morbil_session());

drop policy if exists "gatherings_delete_host" on public.gatherings;
create policy "gatherings_delete_host"
  on public.gatherings for delete
  using (auth.uid() = host_id and public.has_verified_morbil_session());

                                 
create table if not exists public.gathering_notes (
  id uuid primary key default gen_random_uuid(),
  author_id uuid not null references auth.users(id) on delete cascade,
  author_name text not null check (char_length(author_name) between 1 and 60),
  gathering_id uuid not null references public.gatherings(id) on delete cascade,
  member_uids uuid[] not null check (cardinality(member_uids) between 1 and 50),
  body text not null check (char_length(body) between 1 and 280),
  created_at timestamptz not null default now()
);

create index if not exists idx_gathering_notes_gathering_created
  on public.gathering_notes (gathering_id, created_at asc);

create index if not exists idx_gathering_notes_member_uids_gin
  on public.gathering_notes using gin (member_uids);

alter table public.gathering_notes enable row level security;

drop policy if exists "notes_select_members" on public.gathering_notes;
create policy "notes_select_members"
  on public.gathering_notes for select
  using (auth.uid() = any(member_uids) and public.has_verified_morbil_session());

drop policy if exists "notes_insert_members" on public.gathering_notes;
create policy "notes_insert_members"
  on public.gathering_notes for insert
  with check (
    auth.uid() = author_id
    and auth.uid() = any(member_uids)
    and public.has_verified_morbil_session()
    and exists (
      select 1 from public.gatherings g
      where g.id = gathering_id and auth.uid() = any(g.member_uids)
    )
  );

drop policy if exists "notes_delete_author" on public.gathering_notes;
create policy "notes_delete_author"
  on public.gathering_notes for delete
  using (auth.uid() = author_id and public.has_verified_morbil_session());

                                                               
do $$
begin
  if to_regclass('storage.buckets') is not null then
    insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
    values (
      'morbil-profile-media',
      'morbil-profile-media',
      false,
      5242880,
      array['image/jpeg', 'image/png', 'image/webp']
    )
    on conflict (id) do nothing;
  end if;
end;
$$;

do $$
begin
  if to_regclass('storage.objects') is not null then
    drop policy if exists "morbil_media_select_own" on storage.objects;
    create policy "morbil_media_select_own"
      on storage.objects for select
      using (
        bucket_id = 'morbil-profile-media'
        and (storage.foldername(name))[1] = auth.uid()::text
        and public.has_verified_morbil_session()
      );

    drop policy if exists "morbil_media_insert_own" on storage.objects;
    create policy "morbil_media_insert_own"
      on storage.objects for insert
      with check (
        bucket_id = 'morbil-profile-media'
        and (storage.foldername(name))[1] = auth.uid()::text
        and public.has_verified_morbil_session()
      );

    drop policy if exists "morbil_media_update_own" on storage.objects;
    create policy "morbil_media_update_own"
      on storage.objects for update
      using (
        bucket_id = 'morbil-profile-media'
        and (storage.foldername(name))[1] = auth.uid()::text
        and public.has_verified_morbil_session()
      )
      with check (
        bucket_id = 'morbil-profile-media'
        and (storage.foldername(name))[1] = auth.uid()::text
        and public.has_verified_morbil_session()
      );

    drop policy if exists "morbil_media_delete_own" on storage.objects;
    create policy "morbil_media_delete_own"
      on storage.objects for delete
      using (
        bucket_id = 'morbil-profile-media'
        and (storage.foldername(name))[1] = auth.uid()::text
        and public.has_verified_morbil_session()
      );
  end if;
end;
$$;
