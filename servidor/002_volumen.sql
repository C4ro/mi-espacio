-- Agrega el comando "volume" (fijar el volumen de la tablet desde el celular).
create or replace function public.me_parent_command(p_token text, p_kind text, p_payload jsonb default '{}'::jsonb)
returns bigint language plpgsql security definer set search_path = '' as $$
declare p mi_espacio.parents; v bigint;
begin
  p := mi_espacio.parent_auth(p_token);
  if p_kind not in ('config', 'extra', 'pause', 'resume', 'volume') then raise exception 'comando desconocido'; end if;
  if length(coalesce(p_payload, '{}'::jsonb)::text) > 20000 then raise exception 'comando muy grande'; end if;
  if (select count(*) from mi_espacio.commands where device_id = p.device_id and applied_at is null) >= 50 then
    raise exception 'demasiados cambios pendientes';
  end if;
  insert into mi_espacio.commands(device_id, parent_id, kind, payload)
  values (p.device_id, p.id, p_kind, coalesce(p_payload, '{}'::jsonb))
  returning id into v;
  return v;
end $$;
revoke all on function public.me_parent_command(text, text, jsonb) from public, authenticated;
grant execute on function public.me_parent_command(text, text, jsonb) to anon;
