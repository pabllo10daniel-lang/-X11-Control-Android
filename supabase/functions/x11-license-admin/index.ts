import { createClient } from "npm:@supabase/supabase-js@2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Vary": "Origin",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ ok: false, code: "method_not_allowed" }, 405);

  try {
    const authorization = req.headers.get("Authorization") ?? "";
    const tokenMatch = authorization.match(/^Bearer\s+(.+)$/i);
    if (!tokenMatch) return json({ ok: false, code: "unauthorized" }, 401);

    const url = Deno.env.get("SUPABASE_URL");
    const secretJson = Deno.env.get("SUPABASE_SECRET_KEYS");
    const legacySecret = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    const secret = secretJson ? JSON.parse(secretJson)?.default : legacySecret;
    if (!url || !secret) return json({ ok: false, code: "server_not_configured" }, 503);

    const admin = createClient(url, secret, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    const { data: userData, error: userError } = await admin.auth.getUser(tokenMatch[1]);
    const user = userData?.user;
    if (userError || !user || user.app_metadata?.x11_admin !== true) {
      return json({ ok: false, code: "forbidden" }, 403);
    }

    const body = await req.json();
    const action = body?.action;
    const licenseId = typeof body?.license_id === "string" ? body.license_id : null;
    let rpc: string;
    let args: Record<string, unknown>;

    switch (action) {
      case "list":
        rpc = "x11_admin_list_licenses";
        args = {};
        break;
      case "create":
        rpc = "x11_admin_create_license";
        args = {
          p_label: typeof body.label === "string" ? body.label.slice(0, 120) : null,
          p_notes: typeof body.notes === "string" ? body.notes.slice(0, 1000) : null,
        };
        break;
      case "revoke":
      case "reactivate":
      case "reset_activation":
        if (!licenseId || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(licenseId)) {
          return json({ ok: false, code: "invalid_license_id" }, 400);
        }
        rpc = action === "revoke" ? "x11_admin_revoke_license"
          : action === "reactivate" ? "x11_admin_reactivate_license"
          : "x11_admin_reset_activation";
        args = { p_license_id: licenseId };
        break;
      default:
        return json({ ok: false, code: "invalid_action" }, 400);
    }

    const { data, error } = await admin.rpc(rpc, args);
    if (error) {
      console.error("x11_admin_rpc_failed", { code: error.code, action, actor: user.id });
      return json({ ok: false, code: "admin_operation_failed" }, 503);
    }
    return json(data ?? { ok: false, code: "empty_response" });
  } catch {
    return json({ ok: false, code: "invalid_request" }, 400);
  }
});
