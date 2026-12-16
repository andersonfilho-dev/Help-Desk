-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 010: Sistema de Notificações Push via FCM HTTP v1
--   - public.device_tokens (tokens FCM por usuário/instalação com RLS)
--   - public.notification_outbox (fila idempotente com controle de retentativas)
--   - public.notification_delivery_logs (auditoria de entregas FCM)
--   - Trigger automático em public.notifications -> public.notification_outbox
--   - Sincronização de revogação entre user_devices e device_tokens
--   - RPC claim_pending_push_outbox (FOR UPDATE SKIP LOCKED)
--   - RPC mark_notification_opened (distinção enviada / entregue / aberta)
-- ============================================================================
-- 100% idempotente e não destrutiva. Não altera registros existentes.

-- 1. Tabela public.device_tokens (Seção 6)
CREATE TABLE IF NOT EXISTS public.device_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    installation_id TEXT NOT NULL,
    fcm_token TEXT NOT NULL,
    device_model TEXT NOT NULL DEFAULT '',
    manufacturer TEXT NOT NULL DEFAULT '',
    android_version TEXT NOT NULL DEFAULT '',
    app_version TEXT NOT NULL DEFAULT '',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_device_tokens_user_installation UNIQUE (user_id, installation_id)
);

CREATE INDEX IF NOT EXISTS idx_device_tokens_user_active
    ON public.device_tokens (user_id, active)
    WHERE active = TRUE;

CREATE INDEX IF NOT EXISTS idx_device_tokens_token
    ON public.device_tokens (fcm_token);

ALTER TABLE public.device_tokens ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS device_tokens_select_own ON public.device_tokens;
CREATE POLICY device_tokens_select_own ON public.device_tokens
    FOR SELECT USING (
        user_id = auth.uid()
        OR EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = auth.uid()
              AND p.status = 'APROVADO'
              AND p.role IN ('SUPERADMIN', 'ADMINISTRADOR')
        )
    );

DROP POLICY IF EXISTS device_tokens_insert_own ON public.device_tokens;
CREATE POLICY device_tokens_insert_own ON public.device_tokens
    FOR INSERT WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS device_tokens_update_own ON public.device_tokens;
CREATE POLICY device_tokens_update_own ON public.device_tokens
    FOR UPDATE USING (
        user_id = auth.uid()
        OR EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = auth.uid()
              AND p.status = 'APROVADO'
              AND p.role IN ('SUPERADMIN', 'ADMINISTRADOR')
        )
    )
    WITH CHECK (
        user_id = auth.uid()
        OR EXISTS (
            SELECT 1 FROM public.profiles p
            WHERE p.id = auth.uid()
              AND p.status = 'APROVADO'
              AND p.role IN ('SUPERADMIN', 'ADMINISTRADOR')
        )
    );

DROP POLICY IF EXISTS device_tokens_delete_own ON public.device_tokens;
CREATE POLICY device_tokens_delete_own ON public.device_tokens
    FOR DELETE USING (user_id = auth.uid());

-- Sincroniza automaticamente a revogação de user_devices -> device_tokens
CREATE OR REPLACE FUNCTION public.trg_fn_sync_device_revocation_to_tokens()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF NEW.is_revoked = TRUE AND COALESCE(OLD.is_revoked, FALSE) = FALSE THEN
        UPDATE public.device_tokens
        SET active = FALSE,
            updated_at = NOW()
        WHERE user_id = NEW.user_id
          AND installation_id = NEW.installation_uuid;
    END IF;
    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_sync_device_revocation_to_tokens: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_sync_device_revocation_to_tokens ON public.user_devices;
CREATE TRIGGER trg_sync_device_revocation_to_tokens
    AFTER UPDATE OF is_revoked ON public.user_devices
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_sync_device_revocation_to_tokens();

-- 2. Tabela public.notification_outbox (Seção 8 — Fila Confiável e Idempotente)
CREATE TABLE IF NOT EXISTS public.notification_outbox (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    notification_id TEXT NOT NULL,
    dedupe_key TEXT NOT NULL UNIQUE,
    user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    event_type TEXT NOT NULL,
    channel_id TEXT NOT NULL DEFAULT 'helpdesk_tickets',
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    reference_id TEXT NULL,
    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED', 'SKIPPED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_error TEXT NULL,
    sent_at TIMESTAMPTZ NULL,
    delivered_at TIMESTAMPTZ NULL,
    opened_at TIMESTAMPTZ NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_notification_outbox_pending
    ON public.notification_outbox (status, next_attempt_at)
    WHERE status IN ('PENDING', 'FAILED');

CREATE INDEX IF NOT EXISTS idx_notification_outbox_notification_id
    ON public.notification_outbox (notification_id);

ALTER TABLE public.notification_outbox ENABLE ROW LEVEL SECURITY;

-- Somente service_role pode acessar a fila de envio (clientes não podem forjar/ler outbox)
DROP POLICY IF EXISTS notification_outbox_deny_clients ON public.notification_outbox;
CREATE POLICY notification_outbox_deny_clients ON public.notification_outbox
    FOR ALL
    TO authenticated, anon
    USING (FALSE)
    WITH CHECK (FALSE);

-- 3. Tabela public.notification_delivery_logs (Auditoria por dispositivo, sem segredos)
CREATE TABLE IF NOT EXISTS public.notification_delivery_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    outbox_id UUID NOT NULL REFERENCES public.notification_outbox(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    device_token_id UUID NULL REFERENCES public.device_tokens(id) ON DELETE SET NULL,
    fcm_message_id TEXT NULL,
    http_status INTEGER NULL,
    delivery_status TEXT NOT NULL CHECK (delivery_status IN ('SENT', 'RETRYABLE_ERROR', 'PERMANENT_ERROR', 'SKIPPED')),
    error_code TEXT NULL,
    error_detail TEXT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_notification_delivery_logs_outbox
    ON public.notification_delivery_logs (outbox_id, created_at DESC);

ALTER TABLE public.notification_delivery_logs ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS notification_delivery_logs_deny_clients ON public.notification_delivery_logs;
CREATE POLICY notification_delivery_logs_deny_clients ON public.notification_delivery_logs
    FOR ALL
    TO authenticated, anon
    USING (FALSE)
    WITH CHECK (FALSE);

-- 4. Mapeamento determinístico de canal Android conforme Seção 12
CREATE OR REPLACE FUNCTION public.resolve_push_channel(p_event_type TEXT)
RETURNS TEXT
LANGUAGE sql
IMMUTABLE
AS $$
    SELECT CASE UPPER(TRIM(COALESCE(p_event_type, '')))
        WHEN 'TICKET_CREATED' THEN 'helpdesk_tickets'
        WHEN 'TICKET_ASSIGNED' THEN 'helpdesk_tickets'
        WHEN 'TICKET_RESOLVED' THEN 'helpdesk_tickets'
        WHEN 'TICKET_CLOSED' THEN 'helpdesk_tickets'
        WHEN 'TICKET_STATUS_CHANGED' THEN 'helpdesk_support'
        WHEN 'TICKET_IN_PROGRESS' THEN 'helpdesk_support'
        WHEN 'TICKET_WAITING_USER' THEN 'helpdesk_support'
        WHEN 'TICKET_COMMENT' THEN 'helpdesk_support'
        WHEN 'TICKET_USER_REPLY' THEN 'helpdesk_support'
        WHEN 'TICKET_INTERNAL_NOTE' THEN 'helpdesk_support'
        WHEN 'ADMIN_ANNOUNCEMENT' THEN 'helpdesk_announcements'
        WHEN 'APP_UPDATE' THEN 'helpdesk_announcements'
        WHEN 'NEW_REGISTRATION' THEN 'helpdesk_security'
        WHEN 'ACCOUNT_APPROVED' THEN 'helpdesk_security'
        WHEN 'ACCOUNT_REJECTED' THEN 'helpdesk_security'
        WHEN 'ACCOUNT_SUSPENDED' THEN 'helpdesk_security'
        WHEN 'ROLE_CHANGED' THEN 'helpdesk_security'
        WHEN 'DEVICE_REVOKED' THEN 'helpdesk_security'
        ELSE 'helpdesk_support'
    END;
$$;

-- 5. Trigger automático em public.notifications -> enfileira push na notification_outbox
CREATE OR REPLACE FUNCTION public.trg_fn_enqueue_push_outbox()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_channel TEXT;
    v_dedupe TEXT;
    v_safe_title TEXT;
    v_safe_body TEXT;
BEGIN
    IF NEW.user_id IS NULL THEN
        RETURN NEW;
    END IF;

    v_channel := public.resolve_push_channel(NEW.event_type);
    v_dedupe := 'notif:' || NEW.id::TEXT;
    v_safe_title := LEFT(COALESCE(NULLIF(TRIM(NEW.title), ''), 'HELP DESK — 4º DSup'), 120);
    v_safe_body := LEFT(COALESCE(NULLIF(TRIM(NEW.message), ''), 'Nova atualização disponível no HELP DESK — 4º DSup.'), 240);

    INSERT INTO public.notification_outbox (
        notification_id,
        dedupe_key,
        user_id,
        event_type,
        channel_id,
        title,
        body,
        reference_id,
        payload,
        status,
        next_attempt_at
    )
    VALUES (
        NEW.id::TEXT,
        v_dedupe,
        NEW.user_id,
        UPPER(TRIM(COALESCE(NEW.event_type, 'GENERAL'))),
        v_channel,
        v_safe_title,
        v_safe_body,
        NEW.reference_id,
        jsonb_build_object(
            'notification_id', NEW.id::TEXT,
            'event_type', UPPER(TRIM(COALESCE(NEW.event_type, 'GENERAL'))),
            'reference_id', COALESCE(NEW.reference_id, ''),
            'channel_id', v_channel
        ),
        'PENDING',
        NOW()
    )
    ON CONFLICT (dedupe_key) DO NOTHING;

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_enqueue_push_outbox: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_enqueue_push_outbox ON public.notifications;
CREATE TRIGGER trg_enqueue_push_outbox
    AFTER INSERT ON public.notifications
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_enqueue_push_outbox();

-- 6. RPC atômica para reivindicar eventos pendentes sem duplicidade (FOR UPDATE SKIP LOCKED)
CREATE OR REPLACE FUNCTION public.claim_pending_push_outbox(p_limit INTEGER DEFAULT 25)
RETURNS SETOF public.notification_outbox
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    RETURN QUERY
    WITH candidates AS (
        SELECT id
        FROM public.notification_outbox
        WHERE status IN ('PENDING', 'FAILED')
          AND attempts < max_attempts
          AND next_attempt_at <= NOW()
        ORDER BY created_at ASC
        LIMIT GREATEST(1, LEAST(COALESCE(p_limit, 25), 100))
        FOR UPDATE SKIP LOCKED
    )
    UPDATE public.notification_outbox o
    SET status = 'PROCESSING',
        attempts = o.attempts + 1,
        updated_at = NOW()
    FROM candidates c
    WHERE o.id = c.id
    RETURNING o.*;
END;
$$;

REVOKE ALL ON FUNCTION public.claim_pending_push_outbox(INTEGER) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.claim_pending_push_outbox(INTEGER) TO service_role;

-- 7. RPC para o usuário autenticado registrar abertura de notificação (Seção 14)
CREATE OR REPLACE FUNCTION public.mark_notification_opened(p_notification_id TEXT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF auth.uid() IS NULL OR p_notification_id IS NULL OR TRIM(p_notification_id) = '' THEN
        RETURN;
    END IF;

    UPDATE public.notifications
    SET is_read = TRUE
    WHERE id::TEXT = TRIM(p_notification_id)
      AND user_id = auth.uid();

    UPDATE public.notification_outbox
    SET opened_at = COALESCE(opened_at, NOW()),
        updated_at = NOW()
    WHERE notification_id = TRIM(p_notification_id)
      AND user_id = auth.uid();
END;
$$;

REVOKE ALL ON FUNCTION public.mark_notification_opened(TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.mark_notification_opened(TEXT) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
