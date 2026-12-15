-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 003: Sistema Completo de Notificações (ADMs e Usuários)
--                + Exclusão Segura de Usuários (DELETE_USER)
-- ============================================================================
-- 100% idempotente e não destrutiva para o banco wjinwbdffiygedehzifl.
-- Compatível com colunas INTEGER legadas do desktop (usa *_auth_id UUID e ::TEXT).

-- 1. Política RLS para o usuário limpar suas próprias notificações lidas
DROP POLICY IF EXISTS notifications_delete_own ON public.notifications;
CREATE POLICY notifications_delete_own ON public.notifications
    FOR DELETE USING (user_id = auth.uid());

-- Garante que public.notifications esteja na publicação Realtime
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'notifications'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.notifications;
    END IF;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'supabase_realtime notifications check: %', SQLERRM;
END $$;

-- Índice composto para consultas rápidas de notificações não lidas por usuário
CREATE INDEX IF NOT EXISTS idx_notifications_user_read_created
    ON public.notifications (user_id, is_read, created_at DESC);

-- 2. Função auxiliar interna para evitar duplicidade imediata de notificações
CREATE OR REPLACE FUNCTION public.enqueue_notification(
    p_user_id UUID,
    p_title TEXT,
    p_message TEXT,
    p_event_type TEXT,
    p_reference_id TEXT DEFAULT NULL
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF p_user_id IS NULL THEN
        RETURN;
    END IF;

    -- Evita duplicação caso o mesmo evento dispare RPC + trigger na mesma janela
    IF EXISTS (
        SELECT 1
        FROM public.notifications
        WHERE user_id = p_user_id
          AND event_type = p_event_type
          AND COALESCE(reference_id, '') = COALESCE(p_reference_id, '')
          AND created_at > NOW() - INTERVAL '5 seconds'
    ) THEN
        RETURN;
    END IF;

    INSERT INTO public.notifications (user_id, title, message, event_type, reference_id)
    VALUES (
        p_user_id,
        LEFT(TRIM(p_title), 140),
        LEFT(TRIM(p_message), 600),
        p_event_type,
        p_reference_id
    );
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'Falha nao bloqueante ao inserir notificacao (%): %', p_event_type, SQLERRM;
END;
$$;

REVOKE ALL ON FUNCTION public.enqueue_notification(UUID, TEXT, TEXT, TEXT, TEXT) FROM PUBLIC;

-- 3. TRIGGER: Novo cadastro PENDENTE -> notifica todos os ADMs e SUPERADMINs aprovados
CREATE OR REPLACE FUNCTION public.trg_fn_notify_new_registration()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_admin_id UUID;
BEGIN
    IF UPPER(TRIM(COALESCE(NEW.status, ''))) = 'PENDENTE' THEN
        FOR v_admin_id IN
            SELECT id FROM public.profiles
            WHERE status = 'APROVADO'
              AND role IN ('SUPERADMIN', 'ADMINISTRADOR')
              AND id <> NEW.id
        LOOP
            PERFORM public.enqueue_notification(
                v_admin_id,
                'Novo cadastro aguardando aprovação',
                COALESCE(NULLIF(TRIM(NEW.full_name), ''), NEW.email) || ' (' || COALESCE(NULLIF(TRIM(NEW.sector), ''), 'Setor não informado') || ') solicitou acesso ao Help Desk.',
                'NEW_REGISTRATION',
                NEW.id::TEXT
            );
        END LOOP;
    END IF;
    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_notify_new_registration: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_notify_new_registration ON public.profiles;
CREATE TRIGGER trg_notify_new_registration
    AFTER INSERT ON public.profiles
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_notify_new_registration();

-- 4. TRIGGER: Alteração de status ou perfil em public.profiles -> notifica o próprio usuário
CREATE OR REPLACE FUNCTION public.trg_fn_notify_profile_changes()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF NEW.status IS DISTINCT FROM OLD.status THEN
        CASE NEW.status
            WHEN 'APROVADO' THEN
                PERFORM public.enqueue_notification(
                    NEW.id,
                    'Conta aprovada pela STI',
                    'Seu acesso ao HELP DESK — 4º DSup está liberado. Você já pode abrir e acompanhar chamados.',
                    'ACCOUNT_APPROVED',
                    NEW.id::TEXT
                );
            WHEN 'REJEITADO' THEN
                PERFORM public.enqueue_notification(
                    NEW.id,
                    'Solicitação de cadastro rejeitada',
                    'Sua solicitação de conta não foi aprovada. Procure a equipe STI do 4º DSup para orientações.',
                    'ACCOUNT_REJECTED',
                    NEW.id::TEXT
                );
            WHEN 'SUSPENSO' THEN
                PERFORM public.enqueue_notification(
                    NEW.id,
                    'Conta suspensa pela administração',
                    'Seu acesso foi temporariamente suspenso pela equipe STI do 4º DSup.',
                    'ACCOUNT_SUSPENDED',
                    NEW.id::TEXT
                );
            ELSE
                NULL;
        END CASE;
    END IF;

    IF NEW.role IS DISTINCT FROM OLD.role THEN
        PERFORM public.enqueue_notification(
            NEW.id,
            'Perfil de acesso atualizado',
            'Seu nível de permissão no Help Desk foi atualizado para ' || NEW.role || '.',
            'ROLE_CHANGED',
            NEW.id::TEXT
        );
    END IF;

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_notify_profile_changes: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_notify_profile_changes ON public.profiles;
CREATE TRIGGER trg_notify_profile_changes
    AFTER UPDATE ON public.profiles
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_notify_profile_changes();

-- 5. TRIGGER: Novo chamado aberto -> notifica ADMs, SUPERADMINs e Técnicos aprovados
CREATE OR REPLACE FUNCTION public.trg_fn_notify_ticket_created()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_staff_id UUID;
    v_proto TEXT;
    v_title TEXT;
    v_priority TEXT;
BEGIN
    v_proto := COALESCE(NULLIF(TRIM(NEW.protocol), ''), 'STI-' || UPPER(LEFT(NEW.id::TEXT, 6)));
    v_priority := COALESCE(NULLIF(TRIM(NEW.priority), ''), 'Media');
    v_title := CASE
        WHEN LOWER(v_priority) IN ('critica', 'crítica') THEN 'Chamado CRÍTICO: ' || v_proto
        WHEN LOWER(v_priority) = 'alta' THEN 'Chamado de prioridade Alta: ' || v_proto
        ELSE 'Novo chamado aberto: ' || v_proto
    END;

    FOR v_staff_id IN
        SELECT id FROM public.profiles
        WHERE status = 'APROVADO'
          AND role IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO')
          AND id IS DISTINCT FROM NEW.requester_auth_id
    LOOP
        PERFORM public.enqueue_notification(
            v_staff_id,
            v_title,
            COALESCE(NEW.title, 'Sem título') || ' • Solicitante: ' || COALESCE(NEW.requester_name, 'Usuário') || ' (' || COALESCE(NEW.sector, 'Setor') || ').',
            'TICKET_CREATED',
            NEW.id::TEXT
        );
    END LOOP;

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_notify_ticket_created: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_notify_ticket_created ON public.tickets;
CREATE TRIGGER trg_notify_ticket_created
    AFTER INSERT ON public.tickets
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_notify_ticket_created();

-- 6. TRIGGER: Chamado atualizado (atribuição de técnico ou mudança de status)
CREATE OR REPLACE FUNCTION public.trg_fn_notify_ticket_updated()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_proto TEXT;
    v_solution_snippet TEXT;
BEGIN
    v_proto := COALESCE(NULLIF(TRIM(NEW.protocol), ''), 'STI-' || UPPER(LEFT(NEW.id::TEXT, 6)));

    -- Atribuição de técnico: notifica o técnico atribuído e o solicitante
    IF NEW.assigned_technician_auth_id IS DISTINCT FROM OLD.assigned_technician_auth_id
       AND NEW.assigned_technician_auth_id IS NOT NULL THEN

        PERFORM public.enqueue_notification(
            NEW.assigned_technician_auth_id,
            'Chamado atribuído a você: ' || v_proto,
            COALESCE(NEW.title, 'Chamado') || ' • Solicitante: ' || COALESCE(NEW.requester_name, 'Usuário') || ' (' || COALESCE(NEW.sector, 'Setor') || ').',
            'TICKET_ASSIGNED',
            NEW.id::TEXT
        );

        IF NEW.requester_auth_id IS NOT NULL AND NEW.requester_auth_id <> NEW.assigned_technician_auth_id THEN
            PERFORM public.enqueue_notification(
                NEW.requester_auth_id,
                'Técnico atribuído ao chamado ' || v_proto,
                COALESCE(NEW.assigned_technician_name, 'Um técnico da STI') || ' assumiu o atendimento do seu chamado.',
                'TICKET_ASSIGNED',
                NEW.id::TEXT
            );
        END IF;
    END IF;

    -- Mudança de status: notifica o solicitante (e o técnico se foi cancelado pelo solicitante)
    IF NEW.status IS DISTINCT FROM OLD.status THEN
        v_solution_snippet := NULLIF(TRIM(COALESCE(NEW.solution_applied, '')), '');

        IF NEW.requester_auth_id IS NOT NULL THEN
            PERFORM public.enqueue_notification(
                NEW.requester_auth_id,
                'Chamado ' || v_proto || ': ' || COALESCE(NEW.status, 'Atualizado'),
                CASE
                    WHEN v_solution_snippet IS NOT NULL THEN
                        'Status alterado para ' || NEW.status || '. Solução registrada: ' || LEFT(v_solution_snippet, 220)
                    ELSE
                        'O status do chamado "' || COALESCE(NEW.title, v_proto) || '" foi atualizado para ' || NEW.status || '.'
                END,
                'TICKET_STATUS_CHANGED',
                NEW.id::TEXT
            );
        END IF;

        IF NEW.status = 'Cancelado'
           AND NEW.assigned_technician_auth_id IS NOT NULL
           AND NEW.assigned_technician_auth_id IS DISTINCT FROM NEW.requester_auth_id THEN
            PERFORM public.enqueue_notification(
                NEW.assigned_technician_auth_id,
                'Chamado cancelado: ' || v_proto,
                'O chamado "' || COALESCE(NEW.title, v_proto) || '" foi marcado como Cancelado.',
                'TICKET_STATUS_CHANGED',
                NEW.id::TEXT
            );
        END IF;
    END IF;

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_notify_ticket_updated: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_notify_ticket_updated ON public.tickets;
CREATE TRIGGER trg_notify_ticket_updated
    AFTER UPDATE ON public.tickets
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_notify_ticket_updated();

-- 7. TRIGGER: Novo comentário em chamado (público ou nota interna da STI)
CREATE OR REPLACE FUNCTION public.trg_fn_notify_ticket_comment()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_ticket RECORD;
    v_proto TEXT;
    v_staff_id UUID;
    v_author TEXT;
    v_preview TEXT;
BEGIN
    SELECT id, protocol, title, requester_auth_id, assigned_technician_auth_id
    INTO v_ticket
    FROM public.tickets
    WHERE id::TEXT = NEW.ticket_id::TEXT
    LIMIT 1;

    IF NOT FOUND THEN
        RETURN NEW;
    END IF;

    v_proto := COALESCE(NULLIF(TRIM(v_ticket.protocol), ''), 'STI-' || UPPER(LEFT(v_ticket.id::TEXT, 6)));
    v_author := COALESCE(NULLIF(TRIM(NEW.author_name), ''), 'Equipe STI');
    v_preview := LEFT(TRIM(COALESCE(NEW.content, '')), 180);

    IF COALESCE(NEW.is_internal, FALSE) = TRUE THEN
        -- Nota interna: NUNCA notifica o solicitante comum; apenas técnico atribuído ou ADMs/Staff
        IF v_ticket.assigned_technician_auth_id IS NOT NULL
           AND v_ticket.assigned_technician_auth_id IS DISTINCT FROM NEW.author_auth_id THEN
            PERFORM public.enqueue_notification(
                v_ticket.assigned_technician_auth_id,
                'Nota interna em ' || v_proto,
                v_author || ': ' || v_preview,
                'TICKET_INTERNAL_NOTE',
                v_ticket.id::TEXT
            );
        ELSE
            FOR v_staff_id IN
                SELECT id FROM public.profiles
                WHERE status = 'APROVADO'
                  AND role IN ('SUPERADMIN', 'ADMINISTRADOR')
                  AND id IS DISTINCT FROM NEW.author_auth_id
            LOOP
                PERFORM public.enqueue_notification(
                    v_staff_id,
                    'Nota interna em ' || v_proto,
                    v_author || ': ' || v_preview,
                    'TICKET_INTERNAL_NOTE',
                    v_ticket.id::TEXT
                );
            END LOOP;
        END IF;
    ELSE
        -- Comentário público: se não foi o solicitante, notifica o solicitante
        IF v_ticket.requester_auth_id IS NOT NULL
           AND NEW.author_auth_id IS DISTINCT FROM v_ticket.requester_auth_id THEN
            PERFORM public.enqueue_notification(
                v_ticket.requester_auth_id,
                'Nova resposta no chamado ' || v_proto,
                v_author || ': ' || v_preview,
                'TICKET_COMMENT',
                v_ticket.id::TEXT
            );
        END IF;

        -- Se foi o solicitante quem comentou, notifica o técnico atribuído (ou ADMs/Técnicos se sem técnico)
        IF v_ticket.requester_auth_id IS NOT NULL
           AND NEW.author_auth_id = v_ticket.requester_auth_id THEN
            IF v_ticket.assigned_technician_auth_id IS NOT NULL
               AND v_ticket.assigned_technician_auth_id IS DISTINCT FROM NEW.author_auth_id THEN
                PERFORM public.enqueue_notification(
                    v_ticket.assigned_technician_auth_id,
                    'Resposta do solicitante em ' || v_proto,
                    v_author || ': ' || v_preview,
                    'TICKET_USER_REPLY',
                    v_ticket.id::TEXT
                );
            ELSE
                FOR v_staff_id IN
                    SELECT id FROM public.profiles
                    WHERE status = 'APROVADO'
                      AND role IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO')
                      AND id IS DISTINCT FROM NEW.author_auth_id
                LOOP
                    PERFORM public.enqueue_notification(
                        v_staff_id,
                        'Resposta do solicitante em ' || v_proto,
                        v_author || ': ' || v_preview,
                        'TICKET_USER_REPLY',
                        v_ticket.id::TEXT
                    );
                END LOOP;
            END IF;
        END IF;
    END IF;

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_notify_ticket_comment: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_notify_ticket_comment ON public.ticket_comments;
CREATE TRIGGER trg_notify_ticket_comment
    AFTER INSERT ON public.ticket_comments
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_notify_ticket_comment();

-- 8. RPC SERVER-SIDE: Envio de avisos/comunicados oficiais por ADMs/SUPERADMINs
CREATE OR REPLACE FUNCTION public.send_admin_notification(
    p_title TEXT,
    p_message TEXT,
    p_target_scope TEXT DEFAULT 'ALL',
    p_target_user_id UUID DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_actor public.profiles%ROWTYPE;
    v_scope TEXT := UPPER(TRIM(COALESCE(p_target_scope, 'ALL')));
    v_clean_title TEXT := LEFT(TRIM(COALESCE(p_title, '')), 140);
    v_clean_message TEXT := LEFT(TRIM(COALESCE(p_message, '')), 600);
    v_recipient_id UUID;
    v_count INTEGER := 0;
BEGIN
    SELECT * INTO v_actor
    FROM public.profiles
    WHERE id = auth.uid()
    LIMIT 1;

    IF NOT FOUND OR v_actor.status <> 'APROVADO' OR v_actor.role NOT IN ('ADMINISTRADOR', 'SUPERADMIN') THEN
        RAISE EXCEPTION 'Acesso negado: apenas ADMINISTRADOR ou SUPERADMIN aprovado pode enviar avisos.'
            USING ERRCODE = '42501';
    END IF;

    IF LENGTH(v_clean_title) < 3 OR LENGTH(v_clean_message) < 3 THEN
        RAISE EXCEPTION 'Informe título e mensagem com pelo menos 3 caracteres.'
            USING ERRCODE = '22023';
    END IF;

    IF v_scope NOT IN ('ALL', 'STAFF', 'ADMINS', 'USERS', 'USER') THEN
        RAISE EXCEPTION 'Escopo de destinatários inválido: %', v_scope
            USING ERRCODE = '22023';
    END IF;

    IF v_scope = 'USER' THEN
        IF p_target_user_id IS NULL THEN
            RAISE EXCEPTION 'Selecione o usuário destinatário.'
                USING ERRCODE = '22023';
        END IF;
        IF NOT EXISTS (SELECT 1 FROM public.profiles WHERE id = p_target_user_id) THEN
            RAISE EXCEPTION 'Usuário destinatário não encontrado.'
                USING ERRCODE = 'P0002';
        END IF;

        INSERT INTO public.notifications (user_id, title, message, event_type, reference_id)
        VALUES (p_target_user_id, v_clean_title, v_clean_message, 'ADMIN_ANNOUNCEMENT', v_actor.id::TEXT);
        v_count := 1;
    ELSE
        FOR v_recipient_id IN
            SELECT id FROM public.profiles
            WHERE status = 'APROVADO'
              AND (
                  (v_scope = 'ALL')
                  OR (v_scope = 'STAFF' AND role IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO'))
                  OR (v_scope = 'ADMINS' AND role IN ('SUPERADMIN', 'ADMINISTRADOR'))
                  OR (v_scope = 'USERS' AND role IN ('USUARIO', 'CONSULTA'))
              )
        LOOP
            INSERT INTO public.notifications (user_id, title, message, event_type, reference_id)
            VALUES (v_recipient_id, v_clean_title, v_clean_message, 'ADMIN_ANNOUNCEMENT', v_actor.id::TEXT);
            v_count := v_count + 1;
        END LOOP;
    END IF;

    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (
            v_actor.id,
            v_actor.email,
            'SEND_NOTIFICATION',
            'notification',
            COALESCE(p_target_user_id::TEXT, v_scope),
            'Aviso enviado (' || v_scope || ', ' || v_count || ' destinatário(s)): ' || v_clean_title
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs SEND_NOTIFICATION: %', SQLERRM;
    END;

    RETURN jsonb_build_object('ok', TRUE, 'sent_count', v_count, 'scope', v_scope);
END;
$$;

REVOKE ALL ON FUNCTION public.send_admin_notification(TEXT, TEXT, TEXT, UUID) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.send_admin_notification(TEXT, TEXT, TEXT, UUID) TO authenticated, service_role;

-- 9. ATUALIZAÇÃO DA RPC admin_manage_user: adiciona DELETE_USER + notificações completas
CREATE OR REPLACE FUNCTION public.admin_manage_user(
    p_action TEXT,
    p_target_user_id UUID,
    p_new_role TEXT DEFAULT NULL,
    p_device_id UUID DEFAULT NULL,
    p_reason TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_actor public.profiles%ROWTYPE;
    v_target public.profiles%ROWTYPE;
    v_audit_details TEXT := '';
    v_notif_title TEXT := NULL;
    v_notif_msg TEXT := NULL;
    v_notif_event TEXT := NULL;
    v_superadmin_count INTEGER := 0;
BEGIN
    SELECT * INTO v_actor
    FROM public.profiles
    WHERE id = auth.uid()
    LIMIT 1;

    IF NOT FOUND OR v_actor.status <> 'APROVADO' OR v_actor.role NOT IN ('ADMINISTRADOR', 'SUPERADMIN') THEN
        RAISE EXCEPTION 'Acesso negado: requer perfil ADMINISTRADOR ou SUPERADMIN aprovado.'
            USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_target
    FROM public.profiles
    WHERE id = p_target_user_id
    LIMIT 1;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Usuario alvo nao encontrado.'
            USING ERRCODE = 'P0002';
    END IF;

    IF v_target.role = 'SUPERADMIN' AND v_actor.role <> 'SUPERADMIN' THEN
        RAISE EXCEPTION 'Apenas SUPERADMIN pode gerenciar contas SUPERADMIN.'
            USING ERRCODE = '42501';
    END IF;

    IF p_target_user_id = v_actor.id AND p_action IN ('APPROVE', 'REJECT', 'SUSPEND', 'REACTIVATE', 'DELETE_USER') THEN
        RAISE EXCEPTION 'Nao e permitido alterar o proprio status ou excluir a propria conta.'
            USING ERRCODE = '42501';
    END IF;

    PERFORM set_config('app.allow_admin_profile_update', 'true', true);

    CASE p_action
        WHEN 'APPROVE' THEN
            UPDATE public.profiles SET status = 'APROVADO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Cadastro aprovado para ' || v_target.email;
            v_notif_title := 'Conta aprovada pela STI';
            v_notif_msg := 'Sua conta no HELP DESK — 4º DSup foi aprovada. Você já pode abrir e acompanhar chamados.';
            v_notif_event := 'ACCOUNT_APPROVED';

        WHEN 'REJECT' THEN
            UPDATE public.profiles SET status = 'REJEITADO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Cadastro rejeitado para ' || v_target.email || COALESCE(': ' || NULLIF(TRIM(p_reason), ''), '');
            v_notif_title := 'Solicitação de cadastro rejeitada';
            v_notif_msg := COALESCE(NULLIF(TRIM(p_reason), ''), 'Entre em contato com a equipe STI do 4º DSup.');
            v_notif_event := 'ACCOUNT_REJECTED';

        WHEN 'SUSPEND' THEN
            UPDATE public.profiles SET status = 'SUSPENSO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Conta suspensa para ' || v_target.email || COALESCE(': ' || NULLIF(TRIM(p_reason), ''), '');
            v_notif_title := 'Conta suspensa pela administração';
            v_notif_msg := COALESCE(NULLIF(TRIM(p_reason), ''), 'Seu acesso foi temporariamente suspenso pela equipe STI.');
            v_notif_event := 'ACCOUNT_SUSPENDED';

        WHEN 'REACTIVATE' THEN
            UPDATE public.profiles SET status = 'APROVADO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Conta reativada para ' || v_target.email;
            v_notif_title := 'Conta reativada';
            v_notif_msg := 'Seu acesso ao HELP DESK — 4º DSup foi restabelecido pela equipe STI.';
            v_notif_event := 'ACCOUNT_APPROVED';

        WHEN 'CHANGE_ROLE' THEN
            IF p_new_role IS NULL OR p_new_role NOT IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO', 'USUARIO', 'CONSULTA') THEN
                RAISE EXCEPTION 'Perfil solicitado invalido.';
            END IF;
            IF p_new_role IN ('SUPERADMIN', 'ADMINISTRADOR') AND v_actor.role <> 'SUPERADMIN' THEN
                RAISE EXCEPTION 'Apenas SUPERADMIN pode atribuir perfis administrativos.'
                    USING ERRCODE = '42501';
            END IF;
            UPDATE public.profiles SET role = p_new_role, updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Perfil de ' || v_target.email || ' alterado para ' || p_new_role;
            v_notif_title := 'Perfil de acesso atualizado';
            v_notif_msg := 'Seu nível de permissão foi alterado para ' || p_new_role || '.';
            v_notif_event := 'ROLE_CHANGED';

        WHEN 'REVOKE_DEVICE' THEN
            IF p_device_id IS NULL THEN
                RAISE EXCEPTION 'device_id obrigatorio para revogacao.';
            END IF;
            UPDATE public.user_devices
            SET is_revoked = TRUE
            WHERE id = p_device_id AND user_id = p_target_user_id;
            v_audit_details := 'Dispositivo ' || p_device_id::TEXT || ' revogado para ' || v_target.email;
            v_notif_title := 'Dispositivo revogado pela STI';
            v_notif_msg := 'Um dispositivo vinculado à sua conta foi revogado pela administração.';
            v_notif_event := 'DEVICE_REVOKED';

        WHEN 'DELETE_USER' THEN
            IF v_target.role = 'SUPERADMIN' THEN
                SELECT COUNT(*) INTO v_superadmin_count
                FROM public.profiles
                WHERE role = 'SUPERADMIN' AND status = 'APROVADO';

                IF v_superadmin_count <= 1 THEN
                    RAISE EXCEPTION 'Não é possível excluir o único SUPERADMIN ativo do sistema.'
                        USING ERRCODE = '42501';
                END IF;
            END IF;

            IF v_target.role = 'ADMINISTRADOR' AND v_actor.role <> 'SUPERADMIN' THEN
                RAISE EXCEPTION 'Apenas SUPERADMIN pode excluir contas de ADMINISTRADOR.'
                    USING ERRCODE = '42501';
            END IF;

            -- Desvincula chamados atribuídos ao usuário antes da exclusão (preserva histórico dos chamados)
            BEGIN
                UPDATE public.tickets
                SET assigned_technician_auth_id = NULL,
                    assigned_technician_name = NULL,
                    updated_at = NOW()
                WHERE assigned_technician_auth_id = p_target_user_id;
            EXCEPTION
                WHEN OTHERS THEN
                    RAISE WARNING 'tickets unassign on DELETE_USER: %', SQLERRM;
            END;

            DELETE FROM public.notifications WHERE user_id = p_target_user_id;
            DELETE FROM public.user_devices WHERE user_id = p_target_user_id;
            DELETE FROM public.profiles WHERE id = p_target_user_id;

            -- Remove também a credencial em auth.users para revogar sessões e liberar o e-mail
            BEGIN
                DELETE FROM auth.users WHERE id = p_target_user_id;
            EXCEPTION
                WHEN OTHERS THEN
                    RAISE WARNING 'auth.users delete warning: %', SQLERRM;
            END;

            v_audit_details := 'Usuário excluído permanentemente: ' || v_target.full_name || ' (' || v_target.email || ', perfil ' || v_target.role || ')'
                || COALESCE(' — Motivo: ' || NULLIF(TRIM(p_reason), ''), '');

        ELSE
            RAISE EXCEPTION 'Acao administrativa nao suportada: %', p_action;
    END CASE;

    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (v_actor.id, v_actor.email, p_action, 'user_profile', p_target_user_id::TEXT, v_audit_details);
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs insert adaptado para schema legado: %', SQLERRM;
    END;

    IF v_notif_title IS NOT NULL AND p_action <> 'DELETE_USER' THEN
        PERFORM public.enqueue_notification(
            p_target_user_id,
            v_notif_title,
            v_notif_msg,
            COALESCE(v_notif_event, p_action),
            p_target_user_id::TEXT
        );
    END IF;

    RETURN jsonb_build_object('ok', TRUE, 'action', p_action);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_manage_user(TEXT, UUID, TEXT, UUID, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_manage_user(TEXT, UUID, TEXT, UUID, TEXT) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
