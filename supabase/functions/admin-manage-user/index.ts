// Supabase Edge Function: admin-manage-user
// Operações administrativas privilegiadas (aprovação, rejeição, suspensão, reativação,
// alteração de perfil, revogação de dispositivo e exclusão auditada).
// A chave service_role existe APENAS no servidor Deno — NUNCA no APK Android.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const ALLOWED_ROLES = new Set(["SUPERADMIN", "ADMINISTRADOR", "TECNICO", "USUARIO", "CONSULTA"]);
const ALLOWED_ACTIONS = new Set([
  "APPROVE",
  "REJECT",
  "SUSPEND",
  "REACTIVATE",
  "CHANGE_ROLE",
  "REVOKE_DEVICE",
  "DELETE_USER",
]);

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
    const cleanAction = typeof action === "string" ? action.trim().toUpperCase() : "";

    if (!ALLOWED_ACTIONS.has(cleanAction) || typeof target_user_id !== "string" || !target_user_id) {
      return jsonResponse({ error: "Parâmetros inválidos" }, 400);
    }

    if (target_user_id === actorProfile.id && cleanAction !== "REVOKE_DEVICE") {
      return jsonResponse({ error: "Não é permitido alterar o próprio status, perfil ou excluir a própria conta" }, 403);
    }

    const { data: targetProfile, error: targetError } = await supabaseAdmin
      .from("profiles")
      .select("id, email, role, status")
      .eq("id", target_user_id)
      .single();

    if (targetError || !targetProfile) {
      return jsonResponse({ error: "Usuário alvo não encontrado" }, 404);
    }

    // Hierarquia estrita: ADMINISTRADOR não pode gerenciar SUPERADMIN nem outro ADMINISTRADOR
    if (
      target_user_id !== actorProfile.id &&
      ["SUPERADMIN", "ADMINISTRADOR"].includes(targetProfile.role) &&
      actorProfile.role !== "SUPERADMIN"
    ) {
      return jsonResponse(
        { error: "Permissão insuficiente: apenas SUPERADMIN pode gerenciar contas ADMINISTRADOR ou SUPERADMIN" },
        403,
      );
    }

    if (cleanAction === "DELETE_USER" && targetProfile.role === "SUPERADMIN") {
      return jsonResponse({ error: "Contas SUPERADMIN não podem ser excluídas pelo aplicativo" }, 403);
    }

    let auditDetails = "";
    let notifTitle = "";
    let notifMessage = "";
    let notifEventType = cleanAction;
    let mutationError: { message?: string } | null = null;
    const nowIso = new Date().toISOString();

    if (cleanAction === "APPROVE") {
      const { error } = await supabaseAdmin
        .from("profiles")
        .update({ status: "APROVADO", updated_at: nowIso })
        .eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta aprovada (${targetProfile.email})`;
      notifTitle = "Cadastro aprovado";
      notifMessage = "Seu acesso ao HELP DESK — 4º DSup foi aprovado pela equipe STI.";
      notifEventType = "ACCOUNT_APPROVED";
    } else if (cleanAction === "REJECT") {
      const { error } = await supabaseAdmin
        .from("profiles")
        .update({ status: "REJEITADO", updated_at: nowIso })
        .eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta rejeitada (${targetProfile.email}). Motivo: ${reason ?? "Não informado"}`;
      notifTitle = "Cadastro rejeitado";
      notifMessage = "Sua solicitação de cadastro não foi aprovada. Procure a STI para orientações.";
      notifEventType = "ACCOUNT_REJECTED";
    } else if (cleanAction === "SUSPEND") {
      const { error } = await supabaseAdmin
        .from("profiles")
        .update({ status: "SUSPENSO", updated_at: nowIso })
        .eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta suspensa (${targetProfile.email}). Motivo: ${reason ?? "Não informado"}`;
      notifTitle = "Conta suspensa";
      notifMessage = "Seu acesso foi temporariamente suspenso pela administração.";
      notifEventType = "ACCOUNT_SUSPENDED";
    } else if (cleanAction === "REACTIVATE") {
      const { error } = await supabaseAdmin
        .from("profiles")
        .update({ status: "APROVADO", updated_at: nowIso })
        .eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Conta reativada (${targetProfile.email})`;
      notifTitle = "Conta reativada";
      notifMessage = "Seu acesso ao HELP DESK — 4º DSup foi reativado.";
      notifEventType = "ACCOUNT_APPROVED";
    } else if (cleanAction === "CHANGE_ROLE") {
      const cleanRole = typeof new_role === "string" ? new_role.trim().toUpperCase() : "";
      if (!ALLOWED_ROLES.has(cleanRole)) {
        return jsonResponse({ error: "Perfil inválido" }, 400);
      }
      if (["SUPERADMIN", "ADMINISTRADOR"].includes(cleanRole) && actorProfile.role !== "SUPERADMIN") {
        return jsonResponse({ error: "Apenas SUPERADMIN pode atribuir perfis administrativos" }, 403);
      }
      const { error } = await supabaseAdmin
        .from("profiles")
        .update({ role: cleanRole, updated_at: nowIso })
        .eq("id", target_user_id);
      mutationError = error;
      auditDetails = `Perfil alterado de ${targetProfile.role} para ${cleanRole} (${targetProfile.email})`;
      notifTitle = "Perfil atualizado";
      notifMessage = `Seu nível de acesso foi atualizado para ${cleanRole}.`;
      notifEventType = "ROLE_CHANGED";
    } else if (cleanAction === "REVOKE_DEVICE") {
      if (!device_id) {
        return jsonResponse({ error: "device_id obrigatório" }, 400);
      }
      const { data: revokedRows, error } = await supabaseAdmin
        .from("user_devices")
        .update({ is_revoked: true, fcm_token: null, updated_at: nowIso })
        .eq("id", device_id)
        .eq("user_id", target_user_id)
        .select("installation_uuid");
      mutationError = error;
      if (!error && (!revokedRows || revokedRows.length === 0)) {
        return jsonResponse({ error: "Dispositivo não encontrado para este usuário" }, 404);
      }
      const installUuid = revokedRows?.[0]?.installation_uuid;
      if (installUuid) {
        await supabaseAdmin
          .from("device_tokens")
          .update({ active: false, updated_at: nowIso })
          .eq("user_id", target_user_id)
          .eq("installation_id", installUuid);
      }
      auditDetails = `Dispositivo ${device_id} revogado para ${targetProfile.email}`;
      notifTitle = "Dispositivo revogado";
      notifMessage = "Um dispositivo vinculado à sua conta foi revogado pela administração.";
      notifEventType = "DEVICE_REVOKED";
    } else if (cleanAction === "DELETE_USER") {
      await supabaseAdmin.from("notifications").delete().eq("user_id", target_user_id);
      await supabaseAdmin.from("user_devices").delete().eq("user_id", target_user_id);
      await supabaseAdmin.from("device_tokens").delete().eq("user_id", target_user_id);
      const { error: delProfileErr } = await supabaseAdmin.from("profiles").delete().eq("id", target_user_id);
      mutationError = delProfileErr;
      if (!delProfileErr) {
        await supabaseAdmin.auth.admin.deleteUser(target_user_id);
      }
      auditDetails = `Usuário excluído permanentemente (${targetProfile.email} • ${targetProfile.role}). Motivo: ${reason ?? "Não informado"}`;
    }

    if (mutationError) {
      return jsonResponse({ error: `Falha ao atualizar registro: ${mutationError.message ?? "erro de banco"}` }, 500);
    }

    const { error: auditError } = await supabaseAdmin.from("audit_logs").insert({
      actor_auth_id: actorProfile.id,
      actor_email: actorProfile.email,
      action: cleanAction,
      entity_type: cleanAction === "REVOKE_DEVICE" ? "user_device" : "user_profile",
      entity_id: cleanAction === "REVOKE_DEVICE" ? device_id : target_user_id,
      details: auditDetails,
    });
    if (auditError) {
      console.error("Falha ao registrar audit_log:", auditError.message);
    }

    if (notifTitle && cleanAction !== "DELETE_USER") {
      const { error: notifError } = await supabaseAdmin.from("notifications").insert({
        user_id: target_user_id,
        title: notifTitle,
        message: notifMessage,
        event_type: notifEventType,
        reference_id: cleanAction === "REVOKE_DEVICE" ? device_id : target_user_id,
      });
      if (notifError) {
        console.error("Falha ao registrar notification:", notifError.message);
      }
    }

    // Após enfileirar notificação de ciclo de vida, limpa tokens FCM em caso de suspensão/rejeição
    if (cleanAction === "SUSPEND" || cleanAction === "REJECT") {
      await supabaseAdmin
        .from("user_devices")
        .update({ fcm_token: null, updated_at: nowIso })
        .eq("user_id", target_user_id);
      await supabaseAdmin
        .from("device_tokens")
        .update({ active: false, updated_at: nowIso })
        .eq("user_id", target_user_id);
    }

    return jsonResponse({ ok: true, action: cleanAction, target_user_id }, 200);
  } catch (err) {
    console.error("Erro na Edge Function admin-manage-user:", err);
    return jsonResponse({ error: "Erro interno ao processar operação administrativa" }, 500);
  }
});
