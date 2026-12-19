-- Narrow PostgREST bridge for the authenticated admin Edge Function.
-- These wrappers are callable only with service_role and delegate to private routines.
create or replace function public.x11_admin_create_license(p_label text default null, p_notes text default null)
returns jsonb language sql security invoker set search_path = ''
as $$ select private.admin_create_x11_license(p_label, p_notes); $$;
create or replace function public.x11_admin_revoke_license(p_license_id uuid)
returns jsonb language sql security invoker set search_path = ''
as $$ select private.admin_revoke_x11_license(p_license_id); $$;
create or replace function public.x11_admin_reactivate_license(p_license_id uuid)
returns jsonb language sql security invoker set search_path = ''
as $$ select private.admin_reactivate_x11_license(p_license_id); $$;
create or replace function public.x11_admin_reset_activation(p_license_id uuid)
returns jsonb language sql security invoker set search_path = ''
as $$ select private.admin_reset_x11_activation(p_license_id); $$;
revoke all on function public.x11_admin_create_license(text, text) from public, anon, authenticated;
revoke all on function public.x11_admin_revoke_license(uuid) from public, anon, authenticated;
revoke all on function public.x11_admin_reactivate_license(uuid) from public, anon, authenticated;
revoke all on function public.x11_admin_reset_activation(uuid) from public, anon, authenticated;
grant execute on function public.x11_admin_create_license(text, text) to service_role;
grant execute on function public.x11_admin_revoke_license(uuid) to service_role;
grant execute on function public.x11_admin_reactivate_license(uuid) to service_role;
grant execute on function public.x11_admin_reset_activation(uuid) to service_role;
