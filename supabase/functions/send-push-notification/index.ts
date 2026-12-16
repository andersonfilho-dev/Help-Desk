// Supabase Edge Function: send-push-notification
// Envio real de notificações push Android via Firebase Cloud Messaging HTTP v1.
//
// Segurança e Arquitetura:
// - Aceita APENAS chamadas autenticadas por x-push-secret (PUSH_PROCESSOR_SECRET)
//   ou Authorization: Bearer <SUPABASE_SERVICE_ROLE_KEY>.
// - Credenciais da Service Account Firebase ficam EXCLUSIVAMENTE nos Secrets do Supabase.
// - Consulta dispositivos ativos e NÃO revogados diretamente em public.user_devices
//   (fonte primária), com compatibilidade retroativa para public.device_tokens.
// - Dispositivos revogados (is_revoked = true) NUNCA recebem push.
// - Limpa automaticamente tokens permanentemente inválidos (UNREGISTERED / INVALID_ARGUMENT / 404).
// - Processa fila idempotente public.notification_outbox com retentativa exponencial.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

interface FirebaseServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

interface OutboxRow {
  id: string;
  notification_id: string;
  user_id: string;
  event_type: string;
  channel_id: string;
  title: string;
  body: string;
  reference_id: string | null;
  attempts: number;
  max_attempts: number;
}

interface UserDeviceRow {
  id: string;
  user_id: string;
  installation_uuid: string;
  fcm_token: string | null;
  is_revoked: boolean;
}

interface DeviceTokenRow {
  id: string;
  user_id: string;
  installation_id: string;
  fcm_token: string;
  active: boolean;
}

interface ResolvedTargetToken {
  fcmToken: string;
  userDeviceId: string | null;
  deviceTokenId: string | null;
  installationId: string;
}

const ACCOUNT_LIFECYCLE_EVENTS = new Set([
  "ACCOUNT_APPROVED",
  "ACCOUNT_REJECTED",
  "ACCOUNT_SUSPENDED",
  "DEVICE_REVOKED",
]);

const HIGH_PRIORITY_EVENTS = new Set([
  "NEW_REGISTRATION",
  "TICKET_CREATED",
  "TICKET_ASSIGNED",
  "TICKET_WAITING_USER",
  "TICKET_RESOLVED",
  "TICKET_USER_REPLY",
  "ADMIN_ANNOUNCEMENT",
  "APP_UPDATE",
  "ACCOUNT_APPROVED",
  "ACCOUNT_REJECTED",
  "ACCOUNT_SUSPENDED",
  "DEVICE_REVOKED",
]);

const JSON_HEADERS = {
  "Content-Type": "application/json",
};

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: JSON_HEADERS });
}

function base64UrlEncode(input: Uint8Array | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const cleaned = pem
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(cleaned);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

function loadFirebaseServiceAccount(): FirebaseServiceAccount {
  const rawJson = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON")?.trim();
  if (rawJson) {
    const parsed = JSON.parse(rawJson);
    if (parsed?.project_id && parsed?.client_email && parsed?.private_key) {
      return {
        project_id: String(parsed.project_id),
        client_email: String(parsed.client_email),
        private_key: String(parsed.private_key),
      };
    }
  }

  const projectId = Deno.env.get("FIREBASE_PROJECT_ID")?.trim();
  const clientEmail = Deno.env.get("FIREBASE_CLIENT_EMAIL")?.trim();
  const privateKey = Deno.env.get("FIREBASE_PRIVATE_KEY")?.trim();
  if (projectId && clientEmail && privateKey) {
    return {
      project_id: projectId,
      client_email: clientEmail,
      private_key: privateKey,
    };
  }

  throw new Error(
    "Credenciais Firebase ausentes nos Secrets do Supabase (configure FIREBASE_SERVICE_ACCOUNT_JSON).",
  );
}

async function getGoogleAccessToken(sa: FirebaseServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claimSet = base64UrlEncode(
    JSON.stringify({
      iss: sa.client_email,
      sub: sa.client_email,
      aud: "https://oauth2.googleapis.com/token",
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      iat: now,
      exp: now + 3600,
    }),
  );

  const signingInput = `${header}.${claimSet}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(signingInput),
  );
  const jwt = `${signingInput}.${base64UrlEncode(new Uint8Array(signature))}`;

  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt,
    }),
  });

  if (!tokenResp.ok) {
    throw new Error(`Falha OAuth2 Google (HTTP ${tokenResp.status})`);
  }

  const tokenData = await tokenResp.json();
  if (!tokenData?.access_token) {
    throw new Error("Resposta OAuth2 sem access_token");
  }
  return String(tokenData.access_token);
}

function isPermanentFcmError(httpStatus: number, fcmErrorCode: string): boolean {
  const code = fcmErrorCode.toUpperCase();
  return (
    httpStatus === 404 ||
    code === "UNREGISTERED" ||
    code === "INVALID_ARGUMENT" ||
    code === "SENDER_ID_MISMATCH" ||
    code.includes("NOT_REGISTERED")
  );
}

function computeNextRetryIso(attempts: number): string {
  const minutes = Math.min(60, Math.pow(3, Math.max(0, attempts - 1)));
  return new Date(Date.now() + minutes * 60_000).toISOString();
}

function sanitizeText(text: string, maxLen: number): string {
  return text
    .trim()
    .replace(/(password|senha|token|secret|bearer)\s*[:=]\s*\S+/gi, "$1: [oculto]")
    .slice(0, maxLen);
}

async function resolveActiveTargetTokens(
  supabaseAdmin: ReturnType<typeof createClient>,
  userId: string,
): Promise<ResolvedTargetToken[]> {
  const byToken = new Map<string, ResolvedTargetToken>();
  const revokedInstallations = new Set<string>();

  // 1. Fonte primária: public.user_devices (estrutura existente oficial)
  const { data: devices } = await supabaseAdmin
    .from("user_devices")
    .select("id, user_id, installation_uuid, fcm_token, is_revoked")
    .eq("user_id", userId);

  const deviceRows = (devices ?? []) as UserDeviceRow[];
  for (const dev of deviceRows) {
    if (dev.is_revoked) {
      revokedInstallations.add(dev.installation_uuid);
      continue;
    }
    const token = (dev.fcm_token ?? "").trim();
    if (token.length > 0) {
      byToken.set(token, {
        fcmToken: token,
        userDeviceId: dev.id,
        deviceTokenId: null,
        installationId: dev.installation_uuid,
      });
    }
  }

  // 2. Compatibilidade retroativa: public.device_tokens (se existir e instalação não estiver revogada)
  const { data: legacyTokens, error: legacyErr } = await supabaseAdmin
    .from("device_tokens")
    .select("id, user_id, installation_id, fcm_token, active")
    .eq("user_id", userId)
    .eq("active", true);

  if (!legacyErr && Array.isArray(legacyTokens)) {
    for (const row of legacyTokens as DeviceTokenRow[]) {
      if (revokedInstallations.has(row.installation_id)) continue;
      const token = (row.fcm_token ?? "").trim();
      if (!token) continue;
      const existing = byToken.get(token);
      if (existing) {
        existing.deviceTokenId = row.id;
      } else {
        byToken.set(token, {
          fcmToken: token,
          userDeviceId: null,
          deviceTokenId: row.id,
          installationId: row.installation_id,
        });
      }
    }
  }

  return Array.from(byToken.values());
}

async function sendFcmV1Message(
  projectId: string,
  accessToken: string,
  token: string,
  item: OutboxRow,
): Promise<{
  ok: boolean;
  status: number;
  messageId?: string;
  errorCode?: string;
  errorDetail?: string;
}> {
  const safeTitle = sanitizeText(item.title || "HELP DESK — 4º DSup", 120);
  const safeBody = sanitizeText(
    item.body || "Nova atualização disponível no aplicativo.",
    240,
  );
  const priority = HIGH_PRIORITY_EVENTS.has(item.event_type) ? "HIGH" : "NORMAL";

  const payload = {
    message: {
      token,
      notification: {
        title: safeTitle,
        body: safeBody,
      },
      data: {
        notification_id: item.notification_id,
        event_type: item.event_type,
        reference_id: item.reference_id ?? "",
        channel_id: item.channel_id || "helpdesk_tickets",
        title: safeTitle,
        body: safeBody,
      },
      android: {
        priority,
        ttl: "86400s",
        collapse_key: item.reference_id
          ? `${item.event_type}_${item.reference_id}`
          : item.event_type,
        notification: {
          channel_id: item.channel_id || "helpdesk_tickets",
          visibility: "PRIVATE",
          default_sound: true,
        },
      },
    },
  };

  const resp = await fetch(
    `https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`,
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(payload),
    },
  );

  const rawText = await resp.text();
  let parsed: Record<string, unknown> = {};
  try {
    parsed = rawText ? JSON.parse(rawText) : {};
  } catch {
    parsed = {};
  }

  if (resp.ok) {
    return {
      ok: true,
      status: resp.status,
      messageId: typeof parsed.name === "string" ? parsed.name : undefined,
    };
  }

  const errObj = (parsed.error ?? {}) as Record<string, unknown>;
  const details = Array.isArray(errObj.details) ? errObj.details : [];
  const fcmDetail = details.find(
    (d) => typeof (d as Record<string, unknown>)?.errorCode === "string",
  ) as Record<string, unknown> | undefined;

  const errorCode = String(
    fcmDetail?.errorCode ?? errObj.status ?? `HTTP_${resp.status}`,
  );
  const errorDetail = String(errObj.message ?? rawText).slice(0, 240);

  return {
    ok: false,
    status: resp.status,
    errorCode,
    errorDetail,
  };
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const processorSecret = Deno.env.get("PUSH_PROCESSOR_SECRET")?.trim();

  if (!supabaseUrl || !serviceRoleKey) {
    return jsonResponse({ error: "Configuração Supabase incompleta" }, 500);
  }

  // Autenticação estrita: somente webhook/cron com x-push-secret OU service_role
  const providedSecret = req.headers.get("x-push-secret")?.trim();
  const authHeader = req.headers.get("Authorization")?.trim();
  const isAuthorizedBySecret = Boolean(processorSecret && providedSecret === processorSecret);
  const isAuthorizedByServiceRole = authHeader === `Bearer ${serviceRoleKey}`;

  if (!isAuthorizedBySecret && !isAuthorizedByServiceRole) {
    return jsonResponse({ error: "Não autorizado para disparar notificações push" }, 401);
  }

  try {
    const body = await req.json().catch(() => ({}));
    const supabaseAdmin = createClient(supabaseUrl, serviceRoleKey);

    let items: OutboxRow[] = [];
    const singleOutboxId = body?.record?.id ?? body?.outbox_id;

    if (typeof singleOutboxId === "string" && singleOutboxId.trim().length > 0) {
      const { data: claimed, error: claimErr } = await supabaseAdmin
        .from("notification_outbox")
        .update({
          status: "PROCESSING",
          updated_at: new Date().toISOString(),
        })
        .eq("id", singleOutboxId.trim())
        .in("status", ["PENDING", "FAILED"])
        .select("*")
        .limit(1);

      if (claimErr) {
        return jsonResponse({ error: `Erro ao reivindicar outbox: ${claimErr.message}` }, 500);
      }
      items = (claimed ?? []) as OutboxRow[];
      if (items.length > 0) {
        await supabaseAdmin
          .from("notification_outbox")
          .update({ attempts: (items[0].attempts ?? 0) + 1 })
          .eq("id", items[0].id);
        items[0].attempts = (items[0].attempts ?? 0) + 1;
      }
    } else {
      const limit = Math.min(50, Math.max(1, Number(body?.limit ?? 25)));
      const { data: claimed, error: rpcErr } = await supabaseAdmin.rpc(
        "claim_pending_push_outbox",
        { p_limit: limit },
      );
      if (rpcErr) {
        return jsonResponse({ error: `Erro na fila outbox: ${rpcErr.message}` }, 500);
      }
      items = (claimed ?? []) as OutboxRow[];
    }

    if (items.length === 0) {
      return jsonResponse({ ok: true, processed: 0, sent: 0, failed: 0 });
    }

    const sa = loadFirebaseServiceAccount();
    const googleAccessToken = await getGoogleAccessToken(sa);

    let sentItems = 0;
    let failedItems = 0;
    let skippedItems = 0;

    for (const item of items) {
      // 1. Valida destinatário e autorização no backend
      const { data: recipient } = await supabaseAdmin
        .from("profiles")
        .select("id, status, role")
        .eq("id", item.user_id)
        .maybeSingle();

      const isAllowedRecipient =
        recipient &&
        (recipient.status === "APROVADO" || ACCOUNT_LIFECYCLE_EVENTS.has(item.event_type));

      if (!isAllowedRecipient) {
        await supabaseAdmin
          .from("notification_outbox")
          .update({
            status: "SKIPPED",
            last_error: "Destinatário não autorizado ou conta inativa",
            updated_at: new Date().toISOString(),
          })
          .eq("id", item.id);
        skippedItems++;
        continue;
      }

      // 2. Consulta dispositivos ativos e não revogados em public.user_devices (+ device_tokens compatível)
      const activeTokens = await resolveActiveTargetTokens(supabaseAdmin, item.user_id);
      if (activeTokens.length === 0) {
        await supabaseAdmin
          .from("notification_outbox")
          .update({
            status: "SKIPPED",
            last_error: "Nenhum dispositivo FCM ativo e não revogado vinculado ao destinatário",
            updated_at: new Date().toISOString(),
          })
          .eq("id", item.id);
        skippedItems++;
        continue;
      }

      // 3. Envia para cada dispositivo ativo do usuário
      let deliveredCount = 0;
      let retryableFailures = 0;
      let lastErrorMsg: string | null = null;

      for (const dev of activeTokens) {
        const res = await sendFcmV1Message(
          sa.project_id,
          googleAccessToken,
          dev.fcmToken,
          item,
        );

        if (res.ok) {
          deliveredCount++;
          await supabaseAdmin.from("notification_delivery_logs").insert({
            outbox_id: item.id,
            user_id: item.user_id,
            device_token_id: dev.deviceTokenId,
            fcm_message_id: res.messageId ?? null,
            http_status: res.status,
            delivery_status: "SENT",
          });
        } else {
          const permanent = isPermanentFcmError(res.status, res.errorCode ?? "");
          lastErrorMsg = `${res.errorCode ?? res.status}: ${res.errorDetail ?? "erro FCM"}`;

          if (permanent) {
            const cleanTime = new Date().toISOString();
            // Limpa imediatamente tokens definitivamente inválidos/desinstalados em user_devices e device_tokens
            if (dev.userDeviceId) {
              await supabaseAdmin
                .from("user_devices")
                .update({ fcm_token: null, updated_at: cleanTime })
                .eq("id", dev.userDeviceId);
            } else {
              await supabaseAdmin
                .from("user_devices")
                .update({ fcm_token: null, updated_at: cleanTime })
                .eq("user_id", item.user_id)
                .eq("installation_uuid", dev.installationId);
            }
            if (dev.deviceTokenId) {
              await supabaseAdmin
                .from("device_tokens")
                .update({ active: false, updated_at: cleanTime })
                .eq("id", dev.deviceTokenId);
            }
          } else {
            retryableFailures++;
          }

          await supabaseAdmin.from("notification_delivery_logs").insert({
            outbox_id: item.id,
            user_id: item.user_id,
            device_token_id: dev.deviceTokenId,
            http_status: res.status,
            delivery_status: permanent ? "PERMANENT_ERROR" : "RETRYABLE_ERROR",
            error_code: res.errorCode ?? null,
            error_detail: res.errorDetail ?? null,
          });
        }
      }

      const nowIso = new Date().toISOString();
      if (deliveredCount > 0) {
        await supabaseAdmin
          .from("notification_outbox")
          .update({
            status: "SENT",
            sent_at: nowIso,
            delivered_at: nowIso,
            last_error: null,
            updated_at: nowIso,
          })
          .eq("id", item.id);
        sentItems++;
      } else if (retryableFailures > 0 && item.attempts < item.max_attempts) {
        await supabaseAdmin
          .from("notification_outbox")
          .update({
            status: "FAILED",
            last_error: lastErrorMsg,
            next_attempt_at: computeNextRetryIso(item.attempts),
            updated_at: nowIso,
          })
          .eq("id", item.id);
        failedItems++;
      } else {
        await supabaseAdmin
          .from("notification_outbox")
          .update({
            status: "FAILED",
            last_error: lastErrorMsg ?? "Falha permanente de entrega em todos os dispositivos",
            updated_at: nowIso,
          })
          .eq("id", item.id);
        failedItems++;
      }
    }

    return jsonResponse({
      ok: true,
      processed: items.length,
      sent: sentItems,
      failed: failedItems,
      skipped: skippedItems,
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : "Erro interno no processador push";
    return jsonResponse({ error: message }, 500);
  }
});
