-- Mi Espacio: control remoto desde el celular.
-- Todo vive en el esquema mi_espacio, que la API no expone. El acceso es solo
-- mediante las funciones public.me_* (SECURITY DEFINER), que validan el secreto
-- de la tablet o el token del celular. Los secretos se guardan como SHA-256.

create schema if not exists mi_espacio;
revoke all on schema mi_espacio from public, anon, authenticated;

create table mi_espacio.devices (
  id          uuid primary key default gen_random_uuid(),
  secret_hash text not null,
  name        text not null default 'Tablet',
  status      jsonb not null default '{}'::jsonb,
  last_seen   timestamptz,
  created_at  timestamptz not null default now()
);

create table mi_espacio.pair_codes (
  code       text primary key,
  device_id  uuid not null references mi_espacio.devices(id) on delete cascade,
  expires_at timestamptz not null,
  used       boolean not null default false
);

create table mi_espacio.parents (
  id          uuid primary key default gen_random_uuid(),
  device_id   uuid not null references mi_espacio.devices(id) on delete cascade,
  token_hash  text not null unique,
  name        text not null default 'Celular',
  created_at  timestamptz not null default now(),
  last_seen   timestamptz
);
create index on mi_espacio.parents(device_id);

create table mi_espacio.commands (
  id          bigint generated always as identity primary key,
  device_id   uuid not null references mi_espacio.devices(id) on delete cascade,
  parent_id   uuid references mi_espacio.parents(id) on delete set null,
  kind        text not null,
  payload     jsonb not null default '{}'::jsonb,
  created_at  timestamptz not null default now(),
  applied_at  timestamptz
);
create index on mi_espacio.commands(device_id, applied_at);

create table mi_espacio.events (
  id        bigint generated always as identity primary key,
  device_id uuid not null references mi_espacio.devices(id) on delete cascade,
  at        timestamptz not null,
  kind      text not null,
  detail    text
);
create index on mi_espacio.events(device_id, at desc);

alter table mi_espacio.devices    enable row level security;
alter table mi_espacio.pair_codes enable row level security;
alter table mi_espacio.parents    enable row level security;
alter table mi_espacio.commands   enable row level security;
alter table mi_espacio.events     enable row level security;
revoke all on all tables in schema mi_espacio from public, anon, authenticated;

create or replace function mi_espacio.h(t text) returns text
language sql immutable set search_path = '' as
$$ select encode(sha256(convert_to(coalesce(t, ''), 'UTF8')), 'hex') $$;
revoke all on function mi_espacio.h(text) from public, anon, authenticated;

create or replace function mi_espacio.device_auth(p_device uuid, p_secret text) returns void
language plpgsql set search_path = '' as $$
begin
  if p_secret is null or length(p_secret) < 32 or not exists (
       select 1 from mi_espacio.devices where id = p_device and secret_hash = mi_espacio.h(p_secret)) then
    raise exception 'no autorizado' using errcode = '28000';
  end if;
end $$;
revoke all on function mi_espacio.device_auth(uuid, text) from public, anon, authenticated;

create or replace function mi_espacio.parent_auth(p_token text) returns mi_espacio.parents
language plpgsql set search_path = '' as $$
declare p mi_espacio.parents;
begin
  select * into p from mi_espacio.parents where token_hash = mi_espacio.h(p_token);
  if not found or p_token is null or length(p_token) < 32 then
    raise exception 'no autorizado' using errcode = '28000';
  end if;
  update mi_espacio.parents set last_seen = now() where id = p.id;
  return p;
end $$;
revoke all on function mi_espacio.parent_auth(text) from public, anon, authenticated;

-- ===================== Tablet =====================

-- Registra la tablet la primera vez que se vincula un celular. El secreto lo genera la tablet.
create or replace function public.me_tablet_register(p_secret text, p_name text default 'Tablet')
returns uuid language plpgsql security definer set search_path = '' as $$
declare v uuid;
begin
  if p_secret is null or length(p_secret) < 32 then raise exception 'secreto inválido'; end if;
  insert into mi_espacio.devices(secret_hash, name)
  values (mi_espacio.h(p_secret), left(coalesce(nullif(trim(p_name), ''), 'Tablet'), 40))
  returning id into v;
  return v;
end $$;

-- Código de vinculación de un solo uso, válido 10 minutos.
create or replace function public.me_tablet_pair_code(p_device uuid, p_secret text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  alphabet constant text := 'ACDEFGHJKMNPQRTUVWXY34679';
  b bytea; c text; i int; exp timestamptz := now() + interval '10 minutes';
begin
  perform mi_espacio.device_auth(p_device, p_secret);
  delete from mi_espacio.pair_codes where device_id = p_device or expires_at < now();
  loop
    b := extensions.gen_random_bytes(9);
    c := '';
    for i in 0..8 loop
      c := c || substr(alphabet, (get_byte(b, i) % length(alphabet)) + 1, 1);
    end loop;
    exit when not exists (select 1 from mi_espacio.pair_codes where code = c);
  end loop;
  insert into mi_espacio.pair_codes(code, device_id, expires_at) values (c, p_device, exp);
  return jsonb_build_object('code', c, 'expires_at', exp);
end $$;

-- Sincronización: la tablet envía su estado y eventos, confirma los comandos que aplicó
-- y recibe los comandos pendientes y la lista de celulares vinculados.
create or replace function public.me_tablet_sync(
  p_device uuid, p_secret text, p_status jsonb, p_events jsonb, p_applied bigint[])
returns jsonb language plpgsql security definer set search_path = '' as $$
declare e jsonb;
begin
  perform mi_espacio.device_auth(p_device, p_secret);
  if p_status is not null and length(p_status::text) > 200000 then raise exception 'estado muy grande'; end if;

  update mi_espacio.devices
     set status = status || coalesce(p_status, '{}'::jsonb), last_seen = now()
   where id = p_device;

  if p_applied is not null and array_length(p_applied, 1) > 0 then
    update mi_espacio.commands set applied_at = now()
     where device_id = p_device and id = any(p_applied) and applied_at is null;
  end if;

  if p_events is not null and jsonb_typeof(p_events) = 'array' then
    for e in select value from jsonb_array_elements(p_events) limit 100 loop
      insert into mi_espacio.events(device_id, at, kind, detail)
      values (p_device,
              coalesce(to_timestamp((e->>'at')::bigint / 1000.0), now()),
              left(coalesce(e->>'kind', '?'), 20),
              left(e->>'detail', 120));
    end loop;
  end if;

  delete from mi_espacio.events   where device_id = p_device and at < now() - interval '8 days';
  delete from mi_espacio.commands where device_id = p_device and applied_at < now() - interval '2 days';

  return jsonb_build_object(
    'commands', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'kind', kind, 'payload', payload) order by id)
                            from mi_espacio.commands where device_id = p_device and applied_at is null), '[]'::jsonb),
    'parents',  coalesce((select jsonb_agg(jsonb_build_object('id', id, 'name', name,
                                   'created_at', created_at, 'last_seen', last_seen) order by created_at)
                            from mi_espacio.parents where device_id = p_device), '[]'::jsonb));
end $$;

create or replace function public.me_tablet_remove_parent(p_device uuid, p_secret text, p_parent uuid)
returns void language plpgsql security definer set search_path = '' as $$
begin
  perform mi_espacio.device_auth(p_device, p_secret);
  delete from mi_espacio.parents where id = p_parent and device_id = p_device;
end $$;

-- ===================== Celular =====================

create or replace function public.me_parent_pair(p_code text, p_name text, p_device_name text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  c mi_espacio.pair_codes; tok text; d mi_espacio.devices;
  norm text := upper(regexp_replace(coalesce(p_code, ''), '[^A-Za-z0-9]', '', 'g'));
begin
  select * into c from mi_espacio.pair_codes where code = norm for update;
  if not found or c.used or c.expires_at < now() then
    raise exception 'código inválido o vencido' using errcode = '22023';
  end if;
  update mi_espacio.pair_codes set used = true where code = norm;
  tok := replace(gen_random_uuid()::text || gen_random_uuid()::text, '-', '');
  insert into mi_espacio.parents(device_id, token_hash, name)
  values (c.device_id, mi_espacio.h(tok), left(coalesce(nullif(trim(p_name), ''), 'Celular'), 40));
  if nullif(trim(p_device_name), '') is not null then
    update mi_espacio.devices set name = left(trim(p_device_name), 40) where id = c.device_id;
  end if;
  select * into d from mi_espacio.devices where id = c.device_id;
  return jsonb_build_object('token', tok, 'device_name', d.name);
end $$;

create or replace function public.me_parent_state(p_token text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare p mi_espacio.parents; d mi_espacio.devices;
begin
  p := mi_espacio.parent_auth(p_token);
  select * into d from mi_espacio.devices where id = p.device_id;
  return jsonb_build_object(
    'device', jsonb_build_object('name', d.name, 'last_seen', d.last_seen, 'status', d.status),
    'me', jsonb_build_object('name', p.name),
    'server_time', now(),
    'pending', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'kind', kind, 'payload', payload,
                                   'created_at', created_at) order by id)
                           from mi_espacio.commands where device_id = d.id and applied_at is null), '[]'::jsonb),
    'applied', coalesce((select jsonb_agg(jsonb_build_object('id', id, 'kind', kind, 'applied_at', applied_at) order by id)
                           from mi_espacio.commands where device_id = d.id and applied_at > now() - interval '10 minutes'), '[]'::jsonb),
    'events', coalesce((select jsonb_agg(jsonb_build_object('at', at, 'kind', kind, 'detail', detail) order by at desc)
                          from (select * from mi_espacio.events where device_id = d.id order by at desc limit 150) x), '[]'::jsonb));
end $$;

create or replace function public.me_parent_command(p_token text, p_kind text, p_payload jsonb default '{}'::jsonb)
returns bigint language plpgsql security definer set search_path = '' as $$
declare p mi_espacio.parents; v bigint;
begin
  p := mi_espacio.parent_auth(p_token);
  if p_kind not in ('config', 'extra', 'pause', 'resume') then raise exception 'comando desconocido'; end if;
  if length(coalesce(p_payload, '{}'::jsonb)::text) > 20000 then raise exception 'comando muy grande'; end if;
  if (select count(*) from mi_espacio.commands where device_id = p.device_id and applied_at is null) >= 50 then
    raise exception 'demasiados cambios pendientes';
  end if;
  insert into mi_espacio.commands(device_id, parent_id, kind, payload)
  values (p.device_id, p.id, p_kind, coalesce(p_payload, '{}'::jsonb))
  returning id into v;
  return v;
end $$;

create or replace function public.me_parent_unpair(p_token text)
returns void language plpgsql security definer set search_path = '' as $$
declare p mi_espacio.parents;
begin
  p := mi_espacio.parent_auth(p_token);
  delete from mi_espacio.parents where id = p.id;
end $$;

-- Solo estas funciones quedan disponibles para la clave pública.
revoke all on function public.me_tablet_register(text, text) from public, authenticated;
revoke all on function public.me_tablet_pair_code(uuid, text) from public, authenticated;
revoke all on function public.me_tablet_sync(uuid, text, jsonb, jsonb, bigint[]) from public, authenticated;
revoke all on function public.me_tablet_remove_parent(uuid, text, uuid) from public, authenticated;
revoke all on function public.me_parent_pair(text, text, text) from public, authenticated;
revoke all on function public.me_parent_state(text) from public, authenticated;
revoke all on function public.me_parent_command(text, text, jsonb) from public, authenticated;
revoke all on function public.me_parent_unpair(text) from public, authenticated;
grant execute on function public.me_tablet_register(text, text) to anon;
grant execute on function public.me_tablet_pair_code(uuid, text) to anon;
grant execute on function public.me_tablet_sync(uuid, text, jsonb, jsonb, bigint[]) to anon;
grant execute on function public.me_tablet_remove_parent(uuid, text, uuid) to anon;
grant execute on function public.me_parent_pair(text, text, text) to anon;
grant execute on function public.me_parent_state(text) to anon;
grant execute on function public.me_parent_command(text, text, jsonb) to anon;
grant execute on function public.me_parent_unpair(text) to anon;
