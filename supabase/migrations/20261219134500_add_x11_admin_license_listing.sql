create or replace function private.admin_list_x11_licenses()
returns jsonb language sql security definer set search_path = ''
as $$
  select coalesce(
    jsonb_agg(jsonb_build_object(
      'id', k.id, 'label', k.label, 'status', k.status,
      'created_at', k.created_at, 'revoked_at', k.revoked_at, 'notes', k.notes,
      'activated', (a.license_id is not null), 'activated_at', a.activated_at,
      'last_seen_at', a.last_seen_at,
      'device_reference', case when a.device_hash is null then null else left(a.device_hash, 8) end
    ) order by k.created_at desc), '[]'::jsonb
  )
  from (
    select id, label, status, created_at, revoked_at, notes
    from private.license_keys order by created_at desc limit 200
  ) k
  left join private.license_activations a on a.license_id = k.id;
$$;
revoke all on function private.admin_list_x11_licenses() from public, anon, authenticated;
grant execute on function private.admin_list_x11_licenses() to service_role;
create or replace function public.x11_admin_list_licenses()
returns jsonb language sql security invoker set search_path = ''
as $$ select private.admin_list_x11_licenses(); $$;
revoke all on function public.x11_admin_list_licenses() from public, anon, authenticated;
grant execute on function public.x11_admin_list_licenses() to service_role;
