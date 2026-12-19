-- Administrative license lifecycle functions.
-- These functions are deliberately isolated from the public license-validation endpoint.
-- Raw license keys are returned only at creation time; only SHA-256 hashes are stored.

create or replace function private.admin_create_x11_license(
  p_label text default null,
  p_notes text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_raw text;
  v_hash text;
  v_id uuid;
begin
  v_raw := 'X11A-' ||
    upper(substr(replace(gen_random_uuid()::text, '-', ''), 1, 4)) || '-' ||
    upper(substr(replace(gen_random_uuid()::text, '-', ''), 5, 4)) || '-' ||
    upper(substr(replace(gen_random_uuid()::text, '-', ''), 9, 4)) || '-' ||
    upper(substr(replace(gen_random_uuid()::text, '-', ''), 13, 4));

  v_hash := encode(sha256(convert_to(replace(upper(v_raw), '-', ''), 'UTF8')), 'hex');

  insert into private.license_keys(key_hash, label, status, notes)
  values (v_hash, nullif(left(trim(coalesce(p_label, '')), 120), ''),
          'active', nullif(left(trim(coalesce(p_notes, '')), 1000), ''))
  returning id into v_id;

  insert into private.license_events(license_id, event_type, metadata)
  values (v_id, 'admin_created', jsonb_build_object('label', p_label));

  return jsonb_build_object('ok', true, 'license_id', v_id, 'license_key', v_raw,
                            'warning', 'Guarde esta chave agora. Ela não poderá ser recuperada em texto puro.');
end;
$$;

create or replace function private.admin_revoke_x11_license(p_license_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_id uuid;
begin
  update private.license_keys
     set status = 'revoked', revoked_at = now()
   where id = p_license_id
   returning id into v_id;

  if v_id is null then
    return jsonb_build_object('ok', false, 'code', 'license_not_found');
  end if;

  insert into private.license_events(license_id, event_type)
  values (v_id, 'admin_revoked');

  return jsonb_build_object('ok', true, 'license_id', v_id, 'status', 'revoked');
end;
$$;

create or replace function private.admin_reactivate_x11_license(p_license_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_id uuid;
begin
  update private.license_keys
     set status = 'active', revoked_at = null
   where id = p_license_id
   returning id into v_id;

  if v_id is null then
    return jsonb_build_object('ok', false, 'code', 'license_not_found');
  end if;

  insert into private.license_events(license_id, event_type)
  values (v_id, 'admin_reactivated');

  return jsonb_build_object('ok', true, 'license_id', v_id, 'status', 'active');
end;
$$;

create or replace function private.admin_reset_x11_activation(p_license_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_device_hash text;
  v_found boolean := false;
begin
  select device_hash into v_device_hash
    from private.license_activations
   where license_id = p_license_id
   for update;

  if found then
    v_found := true;
    delete from private.license_activations where license_id = p_license_id;
  elsif not exists (select 1 from private.license_keys where id = p_license_id) then
    return jsonb_build_object('ok', false, 'code', 'license_not_found');
  end if;

  insert into private.license_events(license_id, event_type, device_hash, metadata)
  values (p_license_id, 'admin_activation_reset', v_device_hash,
          jsonb_build_object('had_activation', v_found));

  return jsonb_build_object('ok', true, 'license_id', p_license_id,
                            'activation_cleared', v_found);
end;
$$;

revoke all on function private.admin_create_x11_license(text, text) from public, anon, authenticated;
revoke all on function private.admin_revoke_x11_license(uuid) from public, anon, authenticated;
revoke all on function private.admin_reactivate_x11_license(uuid) from public, anon, authenticated;
revoke all on function private.admin_reset_x11_activation(uuid) from public, anon, authenticated;

grant usage on schema private to service_role;
grant execute on function private.admin_create_x11_license(text, text) to service_role;
grant execute on function private.admin_revoke_x11_license(uuid) to service_role;
grant execute on function private.admin_reactivate_x11_license(uuid) to service_role;
grant execute on function private.admin_reset_x11_activation(uuid) to service_role;
