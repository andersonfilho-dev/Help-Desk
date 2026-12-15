// Supabase Edge Function: admin-manage-user
// Operações administrativas privilegiadas (aprovação, rejeição, suspensão, reativação, alteração de perfil e revogação de dispositivo).
// A chave service_role existe APENAS no servidor Deno — NUNCA no APK Android.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const ALLOWED_ROLES = new Set(["SUPERADMIN", "ADMINISTRADOR", "TECNICO", "USUARIO", "CONSULTA"]);
const ALLOWED_ACTIONS = new Set(["APPROVE", "REJECT", "SUSPEND", "REACTIVATE", "CHANGE_ROLE", "REVOKE_DEVICE"]);

const JSON_HEADERS = {
  "Content-Type": "application/json",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function jsonResponse(body: Record<string, unknown>, status: number): Response {
  return new Response(JSON.stringify(body), { status, headers: JSON_HEADERS });
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: JSON_HEADERS });
  }

  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405);
  }

  try {
    const authHeader = req.headers.get("Authorization");
    if (!authHeader?.startsWith("Bearer ")) {
      return jsonResponse({ error: "Token de autenticação ausente" }, 401);
    }

    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!supabaseUrl || !serviceRoleKey) {
      return jsonResponse({ error: "Variáveis de ambiente do servidor Supabase ausentes" }, 500);
    }

    const supabaseAdmin = createClient(supabaseUrl, serviceRoleKey);

    const token = authHeader.replace("Bearer ", "").trim();
    const { data: userData, error: authError } = await supabaseAdmin.auth.getUser(token);
    if (authError || !userData?.user) {
      return jsonResponse({ error: "Sessão inválida ou expirada" }, 401);
    }

    const actorId = userData.user.id;
    const { data: actorProfile, error: actorError } = await supabaseAdmin
      .from("profiles")
      .select("id, email, role, status")
      .eq("id", actorId)
      .single();

    if (
      actorError ||
      !actorProfile ||
      actorProfile.status !== "APROVADO" ||
      !["SUPERADMIN", "ADMINISTRADOR"].includes(actorProfile.role)
    ) {
      return jsonResponse({ error: "Permissão administrativa insuficiente" }, 403);
    }

    const body = await req.json();
    const { action, target_user_id, new_role, device_id, reason } = body ?? {};

    if (!ALLOWED_ACTIONS.has(action) || typeof target_user_id !== "string" || !target_user_id) {
      return jsonResponse({ error: "Parâmetros inválidos" }, 400);
    }

    if (target_user_id === actorProfile.id && action !== "REVOKE_DEVICE") {
      return jsonResponse({ error: "Não é permitido alterar o próprio status ou perfil" }, 403);
    }

    const { data: targetProfile, error: targetError } = await supabaseAdmin
      .from("profiles")
      .select("id, email, role, status")
      .eq("id", target_user_id)
      .single();

    if (targetError || !targetProfile) {
      return jsonResponse({ error: "Usuário alvo não encontrado" }, 404);
    }

    if (targetProfile.role === "SUPERADMIN" && actorProfile.role !== "SUPERADMIN") {
      return jsonResponse({ error: "Apenas SUPERADMIN pode alterar contas SUPERADMIN" }, 403);
    }

    let auditDetails = "";
    let notifTitle = "";
    let notifMessage = "";
    let mutationError: { message?: string } | null = null;

    if (action === "APPROVE") {
      const { error } = await supabaseAdmin.from("profiles").update({ status: "APROVADO" }).eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta aprovada (${targetProfile.email})`;
      notifTitle = "Cadastro aprovado";
      notifMessage = "Seu acesso ao HELP DESK — 4º DSup foi aprovado pela equipe STI.";
    } else if (action === "REJECT") {
      const { error } = await supabaseAdmin.from("profiles").update({ status: "REJEITADO" }).eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta rejeitada (${targetProfile.email}). Motivo: ${reason ?? "Não informado"}`;
      notifTitle = "Cadastro rejeitado";
      notifMessage = "Sua solicitação de cadastro não foi aprovada. Procure a STI para orientações.";
    } else if (action === "SUSPEND") {
      const { error } = await supabaseAdmin.from("profiles").update({ status: "SUSPENSO" }).eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta suspensa (${targetProfile.email}). Motivo: ${reason ?? "Não informado"}`;
      notifTitle = "Conta suspensa";
      notifMessage = "Seu acesso foi temporariamente suspenso pela administração.";
    } else if (action === "REACTIVATE") {
      const { error } = await supabaseAdmin.from("profiles").update({ status: "APROVADO" }).eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta reativada (${targetProfile.email})`;
      notifTitle = "Conta reativada";
      notifMessage = "Seu acesso ao HELP DESK — 4º DSup foi reativado.";
    } else if (action === "CHANGE_ROLE") {
      if (!ALLOWED_ROLES.has(new_role)) {
        return jsonResponse({ error: "Perfil inválido" }, 400);
      }
      if (["SUPERADMIN", "ADMINISTRADOR"].includes(new_role) && actorProfile.role !== "SUPERADMIN") {
        return jsonResponse({ error: "Apenas SUPERADMIN pode atribuir perfis administrativos" }, 403);
      }
      const { error } = await supabaseAdmin.from("profiles").update({ role: new_role }).eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Perfil alterado de ${targetProfile.role} para ${new_role} (${targetProfile.email})`;
      notifTitle = "Perfil atualizado";
      notifMessage = `Seu nível de acesso foi atualizado para ${new_role}.`;
    } else if (action === "REVOKE_DEVICE") {
      if (!device_id) {
        return jsonResponse({ error: "device_id obrigatório" }, 400);
      }
      const { error } = await supabaseAdmin
        .from("user_devices")
        .update({ is_revoked: true })
        .eq("id", device_id)
        .eq("user_id", target_user_id);
      mutationError = error;
      auditDetails = `Dispositivo ${device_id} revogado para ${targetProfile.email}`;
      notifTitle = "Dispositivo revogado";
      notifMessage = "Um dispositivo vinculado à sua conta foi revogado pela administração.";
    }

    if (mutationError) {
      return jsonResponse({ error: `Falha ao atualizar registro: ${mutationError.message ?? "erro de banco"}` }, 500);
    }

    const { error: auditError } = await supabaseAdmin.from("audit_logs").insert({
      actor_id: actorProfile.id,
      actor_email: actorProfile.email,
      action,
      entity_type: action === "REVOKE_DEVICE" ? "user_devices" : "profiles",
      entity_id: action === "REVOKE_DEVICE" ? device_id : target_user_id,
      details: auditDetails,
    });
    if (auditError) {
      console.error("Falha ao registrar audit_log:", auditError.message);
    }

    if (notifTitle) {
      const { error: notifError } = await supabaseAdmin.from("notifications").insert({
        user_id: target_user_id,
        title: notifTitle,
        message: notifMessage,
        event_type: action,
        reference_id: target_user_id,
      });
      if (notifError) {
        console.error("Falha ao registrar notification:", notifError.message);
      }
    }

    return jsonResponse({ ok: true, action, target_user_id }, 200);
  } catch (err) {
    console.error("Erro na Edge Function admin-manage-user:", err);
    return jsonResponse({ error: "Erro interno ao processar operação administrativa" }, 500);
  }
});
