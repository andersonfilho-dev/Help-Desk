-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 011: Auditoria de Segurança, Hierarquia Administrativa,
--                Blindagem de Chamados, RLS e Alinhamento FCM em user_devices
-- ============================================================================
-- 100% idempotente e NÃO destrutiva para o banco wjinwbdffiygedehzifl.
-- Preserva integralmente todos os registros, usuários, chamados e tabelas.

-- ============================================================================
-- 1. PROTEÇÃO DE PERFIS (bloqueia mutação direta de email por não-admin)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.prevent_profile_privilege_escalation()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND COALESCE(current_setting('app.allow_admin_profile_update', true), '') <> 'true' THEN
        IF NEW.role IS DISTINCT FROM OLD.role
           OR NEW.status IS DISTINCT FROM OLD.status
           OR NEW.email IS DISTINCT FROM OLD.email
           OR NEW.id IS DISTINCT FROM OLD.id THEN
            RAISE EXCEPTION 'Alteracao de role, status, email ou id nao permitida diretamente pelo cliente.'
                USING ERRCODE = '42501';
        END IF;
    END IF;
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_prevent_profile_privilege_escalation ON public.profiles;
CREATE TRIGGER trg_prevent_profile_privilege_escalation
    BEFORE UPDATE ON public.profiles
    FOR EACH ROW
    EXECUTE FUNCTION public.prevent_profile_privilege_escalation();

-- ============================================================================
-- 2. HIERARQUIA ADMINISTRATIVA ESTRITA EM public.admin_manage_user
--    Regras:
--      - Somente SUPERADMIN ou ADMINISTRADOR aprovado pode executar.
--      - Ninguém pode alterar o próprio status, perfil ou excluir a si mesmo.
--      - ADMINISTRADOR NÃO pode aprovar, rejeitar, suspender, reativar,
--        alterar perfil, revogar dispositivo ou excluir SUPERADMIN nem outro
--        ADMINISTRADOR (proteção hierárquica e entre pares).
--      - Somente SUPERADMIN pode gerenciar contas ADMINISTRADOR/SUPERADMIN
--        ou atribuir perfis ADMINISTRADOR/SUPERADMIN.
--      - SUSPEND/REJECT/REVOKE_DEVICE limpam imediatamente fcm_token em
--        user_devices (e desativam device_tokens se existir).
-- ============================================================================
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
    v_action TEXT := UPPER(TRIM(COALESCE(p_action, '')));
    v_role TEXT := UPPER(TRIM(COALESCE(p_new_role, '')));
    v_reason TEXT := COALESCE(NULLIF(TRIM(p_reason), ''), 'Não informado');
    v_has_device_tokens BOOLEAN := to_regclass('public.device_tokens') IS NOT NULL;
    v_revoked_install_uuid TEXT;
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
        RAISE EXCEPTION 'Usuário alvo não encontrado.' USING ERRCODE = 'P0002';
    END IF;

    -- Bloqueia auto-alteração de status, perfil ou exclusão própria
    IF p_target_user_id = v_actor.id
       AND v_action IN ('APPROVE', 'REJECT', 'SUSPEND', 'REACTIVATE', 'CHANGE_ROLE', 'DELETE_USER') THEN
        RAISE EXCEPTION 'Não é permitido alterar o próprio status, alterar o próprio perfil ou excluir a própria conta.'
            USING ERRCODE = '42501';
    END IF;

    -- Hierarquia estrita: ADMINISTRADOR não pode atuar sobre SUPERADMIN nem sobre outro ADMINISTRADOR
    IF p_target_user_id <> v_actor.id
       AND v_target.role IN ('SUPERADMIN', 'ADMINISTRADOR')
       AND v_actor.role <> 'SUPERADMIN' THEN
        RAISE EXCEPTION 'Permissão insuficiente: apenas SUPERADMIN pode gerenciar contas ADMINISTRADOR ou SUPERADMIN.'
            USING ERRCODE = '42501';
    END IF;

    -- Ninguém pode excluir SUPERADMIN
    IF v_action = 'DELETE_USER' AND v_target.role = 'SUPERADMIN' THEN
        RAISE EXCEPTION 'Contas SUPERADMIN não podem ser excluídas pelo aplicativo.'
            USING ERRCODE = '42501';
    END IF;

    -- Libera o trigger prevent_profile_privilege_escalation apenas dentro desta transação
    PERFORM set_config('app.allow_admin_profile_update', 'true', true);

    IF v_action = 'APPROVE' THEN
        UPDATE public.profiles
        SET status = 'APROVADO', updated_at = NOW()
        WHERE id = p_target_user_id;

        PERFORM public.enqueue_notification(
            p_target_user_id,
            'Cadastro aprovado',
            'Seu acesso ao HELP DESK — 4º DSup foi aprovado pela equipe STI.',
            'ACCOUNT_APPROVED',
            p_target_user_id::TEXT
        );

    ELSIF v_action = 'REJECT' THEN
        UPDATE public.profiles
        SET status = 'REJEITADO', updated_at = NOW()
        WHERE id = p_target_user_id;

        PERFORM public.enqueue_notification(
            p_target_user_id,
            'Cadastro rejeitado',
            'Sua solicitação não foi aprovada. Motivo: ' || v_reason,
            'ACCOUNT_REJECTED',
            p_target_user_id::TEXT
        );

        -- Limpa tokens FCM de dispositivos após enfileirar o aviso de ciclo de vida
        UPDATE public.user_devices
        SET fcm_token = NULL, updated_at = NOW()
        WHERE user_id = p_target_user_id;

        IF v_has_device_tokens THEN
            UPDATE public.device_tokens
            SET active = FALSE, updated_at = NOW()
            WHERE user_id = p_target_user_id;
        END IF;

    ELSIF v_action = 'SUSPEND' THEN
        UPDATE public.profiles
        SET status = 'SUSPENSO', updated_at = NOW()
        WHERE id = p_target_user_id;

        PERFORM public.enqueue_notification(
            p_target_user_id,
            'Conta suspensa',
            'Seu acesso foi suspenso pela STI. Motivo: ' || v_reason,
            'ACCOUNT_SUSPENDED',
            p_target_user_id::TEXT
        );

        UPDATE public.user_devices
        SET fcm_token = NULL, updated_at = NOW()
        WHERE user_id = p_target_user_id;

        IF v_has_device_tokens THEN
            UPDATE public.device_tokens
            SET active = FALSE, updated_at = NOW()
            WHERE user_id = p_target_user_id;
        END IF;

    ELSIF v_action = 'REACTIVATE' THEN
        UPDATE public.profiles
        SET status = 'APROVADO', updated_at = NOW()
        WHERE id = p_target_user_id;

        PERFORM public.enqueue_notification(
            p_target_user_id,
            'Conta reativada',
            'Seu acesso ao HELP DESK — 4º DSup foi reativado pela STI.',
            'ACCOUNT_APPROVED',
            p_target_user_id::TEXT
        );

    ELSIF v_action = 'CHANGE_ROLE' THEN
        IF v_role NOT IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO', 'USUARIO', 'CONSULTA') THEN
            RAISE EXCEPTION 'Perfil de acesso inválido: %', v_role USING ERRCODE = '22023';
        END IF;

        IF v_role IN ('SUPERADMIN', 'ADMINISTRADOR') AND v_actor.role <> 'SUPERADMIN' THEN
            RAISE EXCEPTION 'Apenas SUPERADMIN pode atribuir perfis ADMINISTRADOR ou SUPERADMIN.'
                USING ERRCODE = '42501';
        END IF;

        UPDATE public.profiles
        SET role = v_role, updated_at = NOW()
        WHERE id = p_target_user_id;

        PERFORM public.enqueue_notification(
            p_target_user_id,
            'Perfil de acesso atualizado',
            'Seu nível de acesso foi atualizado pela STI para ' || v_role || '.',
            'ROLE_CHANGED',
            p_target_user_id::TEXT
        );

    ELSIF v_action = 'REVOKE_DEVICE' THEN
        IF p_device_id IS NULL THEN
            RAISE EXCEPTION 'device_id obrigatório para revogar dispositivo.' USING ERRCODE = '22023';
        END IF;

        UPDATE public.user_devices
        SET is_revoked = TRUE,
            fcm_token = NULL,
            updated_at = NOW()
        WHERE id = p_device_id
          AND user_id = p_target_user_id
        RETURNING installation_uuid INTO v_revoked_install_uuid;

        IF v_revoked_install_uuid IS NULL THEN
            RAISE EXCEPTION 'Dispositivo não encontrado para este usuário.' USING ERRCODE = 'P0002';
        END IF;

        IF v_has_device_tokens THEN
            UPDATE public.device_tokens
            SET active = FALSE, updated_at = NOW()
            WHERE user_id = p_target_user_id
              AND installation_id = v_revoked_install_uuid;
        END IF;

        PERFORM public.enqueue_notification(
            p_target_user_id,
            'Dispositivo revogado',
            'Um dispositivo vinculado à sua conta foi revogado pela administração.',
            'DEVICE_REVOKED',
            p_device_id::TEXT
        );

    ELSIF v_action = 'DELETE_USER' THEN
        -- Preserva auditoria, chamados e histórico de atendimento; remove dados pessoais/acesso
        DELETE FROM public.notifications WHERE user_id = p_target_user_id;
        DELETE FROM public.user_devices WHERE user_id = p_target_user_id;
        IF v_has_device_tokens THEN
            DELETE FROM public.device_tokens WHERE user_id = p_target_user_id;
        END IF;
        DELETE FROM public.profiles WHERE id = p_target_user_id;

        BEGIN
            DELETE FROM auth.users WHERE id = p_target_user_id;
        EXCEPTION
            WHEN OTHERS THEN
                RAISE WARNING 'auth.users delete falhou para %: %', p_target_user_id, SQLERRM;
        END;

    ELSE
        RAISE EXCEPTION 'Ação administrativa desconhecida: %', v_action USING ERRCODE = '22023';
    END IF;

    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (
            v_actor.id,
            v_actor.email,
            v_action,
            CASE WHEN v_action = 'REVOKE_DEVICE' THEN 'user_device' ELSE 'user_profile' END,
            COALESCE(p_device_id::TEXT, p_target_user_id::TEXT),
            'Alvo: ' || v_target.email || ' (' || v_target.role || ') | Motivo: ' || v_reason
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs admin_manage_user: %', SQLERRM;
    END;

    RETURN jsonb_build_object(
        'ok', TRUE,
        'action', v_action,
        'target_user_id', p_target_user_id
    );
END;
$$;

REVOKE ALL ON FUNCTION public.admin_manage_user(TEXT, UUID, TEXT, UUID, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_manage_user(TEXT, UUID, TEXT, UUID, TEXT) TO authenticated, service_role;

-- ============================================================================
-- 3. HIERARQUIA ADMINISTRATIVA EM public.admin_update_user_rank
-- ============================================================================
CREATE OR REPLACE FUNCTION public.admin_update_user_rank(
    p_target_user_id UUID,
    p_new_rank_code TEXT
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_actor public.profiles%ROWTYPE;
    v_target public.profiles%ROWTYPE;
    v_normalized_rank TEXT;
    v_new_level INTEGER;
    v_new_bond TEXT;
BEGIN
    SELECT * INTO v_actor FROM public.profiles WHERE id = auth.uid() LIMIT 1;

    IF NOT FOUND OR v_actor.status <> 'APROVADO' OR v_actor.role NOT IN ('ADMINISTRADOR', 'SUPERADMIN') THEN
        RAISE EXCEPTION 'Acesso negado: requer ADMINISTRADOR ou SUPERADMIN aprovado.'
            USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_target FROM public.profiles WHERE id = p_target_user_id LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Usuário alvo não encontrado.' USING ERRCODE = 'P0002';
    END IF;

    -- ADMINISTRADOR não pode alterar patente de SUPERADMIN ou de outro ADMINISTRADOR
    IF p_target_user_id <> v_actor.id
       AND v_target.role IN ('SUPERADMIN', 'ADMINISTRADOR')
       AND v_actor.role <> 'SUPERADMIN' THEN
        RAISE EXCEPTION 'Permissão insuficiente: apenas SUPERADMIN pode alterar patente de ADMINISTRADOR ou SUPERADMIN.'
            USING ERRCODE = '42501';
    END IF;

    v_normalized_rank := public.normalize_rank_code(p_new_rank_code);
    v_new_level := public.military_rank_level(v_normalized_rank);
    v_new_bond := CASE
        WHEN v_normalized_rank = 'CIVIL' THEN 'CIVIL'
        WHEN v_normalized_rank = 'ESTAGIARIO' THEN 'ESTAGIARIO'
        ELSE 'MILITAR'
    END;

    PERFORM set_config('app.allow_admin_profile_update', 'true', true);

    UPDATE public.profiles
    SET rank_code = v_normalized_rank,
        rank_level = v_new_level,
        bond_type = v_new_bond,
        updated_at = NOW()
    WHERE id = p_target_user_id;

    UPDATE public.tickets
    SET requester_rank_code = v_normalized_rank,
        requester_rank_level = v_new_level,
        queue_score = public.compute_ticket_queue_score(v_normalized_rank, priority),
        updated_at = NOW()
    WHERE requester_auth_id = p_target_user_id
      AND status NOT IN ('Resolvido', 'Encerrado', 'Cancelado');

    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (
            v_actor.id,
            v_actor.email,
            'CHANGE_RANK',
            'user_profile',
            p_target_user_id::TEXT,
            'Patente/vínculo de ' || v_target.email || ' alterado para ' || v_normalized_rank || ' (' || v_new_bond || ')'
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs CHANGE_RANK: %', SQLERRM;
    END;

    PERFORM public.enqueue_notification(
        p_target_user_id,
        'Identificação atualizada pela STI',
        'Sua patente/vínculo cadastrado foi atualizado para ' || v_normalized_rank || '.',
        'ROLE_CHANGED',
        p_target_user_id::TEXT
    );

    RETURN jsonb_build_object(
        'ok', TRUE,
        'rank_code', v_normalized_rank,
        'rank_level', v_new_level,
        'bond_type', v_new_bond
    );
END;
$$;

REVOKE ALL ON FUNCTION public.admin_update_user_rank(UUID, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_update_user_rank(UUID, TEXT) TO authenticated, service_role;

-- ============================================================================
-- 4. BLINDAGEM DE CHAMADOS (public.tickets)
--    - Garante protocolo único via ticket_protocol_seq (nunca colide entre aparelhos)
--    - Garante location não vazio
--    - Bloqueia preenchimento indevido de campos de atendimento na criação por USUARIO
--    - Bloqueia edição de campos técnicos/administrativos e transferência de titularidade
--      por USUARIO comum no UPDATE (trigger + RLS WITH CHECK)
-- ============================================================================

-- Sincroniza a sequence ticket_protocol_seq acima do maior sufixo existente
CREATE SEQUENCE IF NOT EXISTS public.ticket_protocol_seq START 1;
GRANT USAGE, SELECT ON SEQUENCE public.ticket_protocol_seq TO authenticated, service_role;

DO $$
DECLARE
    v_max_seq BIGINT;
BEGIN
    SELECT MAX(
        CASE
            WHEN protocol ~ '^STI-[0-9]{4}-[0-9]+$'
            THEN split_part(protocol, '-', 3)::BIGINT
            ELSE 0
        END
    )
    INTO v_max_seq
    FROM public.tickets;

    IF COALESCE(v_max_seq, 0) > 0 THEN
        PERFORM setval('public.ticket_protocol_seq', GREATEST(v_max_seq, 1), TRUE);
    END IF;
END;
$$;

CREATE OR REPLACE FUNCTION public.generate_unique_ticket_protocol()
RETURNS TEXT
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_year TEXT := TO_CHAR(NOW(), 'YYYY');
    v_candidate TEXT;
    v_tries INTEGER := 0;
BEGIN
    LOOP
        v_tries := v_tries + 1;
        v_candidate := 'STI-' || v_year || '-' || LPAD(nextval('public.ticket_protocol_seq')::TEXT, 4, '0');
        EXIT WHEN NOT EXISTS (SELECT 1 FROM public.tickets WHERE protocol = v_candidate)
            OR v_tries >= 20;
    END LOOP;
    RETURN v_candidate;
END;
$$;

REVOKE ALL ON FUNCTION public.generate_unique_ticket_protocol() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.generate_unique_ticket_protocol() TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.trg_fn_enforce_ticket_insert_security()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_jwt_role TEXT := COALESCE(current_setting('request.jwt.claim.role', true), '');
BEGIN
    -- Garante localização válida (compatibilidade desktop/mobile)
    IF NEW.location IS NULL OR TRIM(NEW.location) = '' THEN
        NEW.location := COALESCE(NULLIF(TRIM(NEW.sector), ''), 'Não informado');
    END IF;

    -- Garante protocolo globalmente único mesmo quando dois aparelhos abrem ao mesmo tempo
    IF NEW.protocol IS NULL
       OR TRIM(NEW.protocol) = ''
       OR EXISTS (SELECT 1 FROM public.tickets WHERE protocol = TRIM(NEW.protocol)) THEN
        NEW.protocol := public.generate_unique_ticket_protocol();
    ELSE
        NEW.protocol := TRIM(NEW.protocol);
    END IF;

    -- Usuários comuns (não equipe STI) não podem criar chamado já atribuído, resolvido ou encerrado
    IF v_jwt_role = 'authenticated' AND NOT public.is_staff() THEN
        NEW.requester_auth_id := auth.uid();
        NEW.status := 'Aberto';
        NEW.assigned_technician_auth_id := NULL;
        NEW.assigned_technician_name := NULL;
        NEW.solution_applied := NULL;
        NEW.closed_at := NULL;
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_enforce_ticket_insert_security ON public.tickets;
CREATE TRIGGER trg_enforce_ticket_insert_security
    BEFORE INSERT ON public.tickets
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_enforce_ticket_insert_security();

CREATE OR REPLACE FUNCTION public.trg_fn_enforce_ticket_update_security()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_jwt_role TEXT := COALESCE(current_setting('request.jwt.claim.role', true), '');
BEGIN
    IF v_jwt_role = 'authenticated' AND NOT public.is_staff() THEN
        -- Somente o solicitante pode editar o próprio chamado, e apenas enquanto aberto/aguardando
        IF OLD.requester_auth_id IS DISTINCT FROM auth.uid() THEN
            RAISE EXCEPTION 'Acesso negado: você só pode editar seus próprios chamados.'
                USING ERRCODE = '42501';
        END IF;

        IF OLD.status NOT IN ('Aberto', 'Aguardando atendimento', 'Aguardando usuario') THEN
            RAISE EXCEPTION 'Chamados em andamento ou concluídos não podem ser editados pelo solicitante.'
                USING ERRCODE = '42501';
        END IF;

        -- Bloqueia alteração de qualquer campo técnico, administrativo ou de titularidade
        IF NEW.requester_auth_id IS DISTINCT FROM OLD.requester_auth_id
           OR NEW.requester_name IS DISTINCT FROM OLD.requester_name
           OR NEW.requester_rank_code IS DISTINCT FROM OLD.requester_rank_code
           OR NEW.requester_rank_level IS DISTINCT FROM OLD.requester_rank_level
           OR NEW.assigned_technician_auth_id IS DISTINCT FROM OLD.assigned_technician_auth_id
           OR NEW.assigned_technician_name IS DISTINCT FROM OLD.assigned_technician_name
           OR NEW.status IS DISTINCT FROM OLD.status
           OR NEW.priority IS DISTINCT FROM OLD.priority
           OR NEW.queue_score IS DISTINCT FROM OLD.queue_score
           OR NEW.solution_applied IS DISTINCT FROM OLD.solution_applied
           OR NEW.closed_at IS DISTINCT FROM OLD.closed_at
           OR NEW.sla_deadline IS DISTINCT FROM OLD.sla_deadline
           OR NEW.protocol IS DISTINCT FROM OLD.protocol
           OR NEW.opened_at IS DISTINCT FROM OLD.opened_at THEN
            RAISE EXCEPTION 'Permissão insuficiente: usuário comum não pode alterar status, técnico atribuído, prioridade, solução, protocolo ou titularidade do chamado.'
                USING ERRCODE = '42501';
        END IF;
    END IF;

    IF NEW.location IS NULL OR TRIM(NEW.location) = '' THEN
        NEW.location := COALESCE(NULLIF(TRIM(OLD.location), ''), NULLIF(TRIM(NEW.sector), ''), 'Não informado');
    END IF;

    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_enforce_ticket_update_security ON public.tickets;
CREATE TRIGGER trg_enforce_ticket_update_security
    BEFORE UPDATE ON public.tickets
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_enforce_ticket_update_security();

-- Reforça política RLS de UPDATE em public.tickets com WITH CHECK explícito
DROP POLICY IF EXISTS tickets_update_staff_or_owner ON public.tickets;
CREATE POLICY tickets_update_staff_or_owner ON public.tickets
    FOR UPDATE
    USING (
        public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
        AND (
            public.is_staff()
            OR (
                requester_auth_id = auth.uid()
                AND status IN ('Aberto', 'Aguardando atendimento', 'Aguardando usuario')
            )
        )
    )
    WITH CHECK (
        public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
        AND (
            public.is_staff()
            OR (
                requester_auth_id = auth.uid()
                AND status IN ('Aberto', 'Aguardando atendimento', 'Aguardando usuario')
            )
        )
    );

-- ============================================================================
-- 5. HARDENING DE RLS: ticket_history, ticket_attachments, storage e notifications
-- ============================================================================

-- ticket_history: bloqueia CONSULTA e exige ser dono do chamado ou staff
DROP POLICY IF EXISTS history_insert_policy ON public.ticket_history;
CREATE POLICY history_insert_policy ON public.ticket_history
    FOR INSERT
    WITH CHECK (
        public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
        AND actor_auth_id = auth.uid()
        AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = ticket_id::TEXT
              AND (t.requester_auth_id = auth.uid() OR public.is_staff())
        )
    );

-- ticket_attachments: bloqueia CONSULTA (somente leitura)
DROP POLICY IF EXISTS attachments_insert_policy ON public.ticket_attachments;
CREATE POLICY attachments_insert_policy ON public.ticket_attachments
    FOR INSERT
    WITH CHECK (
        public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
        AND uploaded_by = auth.uid()
        AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = ticket_id::TEXT
              AND (t.requester_auth_id = auth.uid() OR public.is_staff())
        )
    );

-- storage.objects (bucket ticket-attachments): restringe leitura e escrita aos donos do chamado ou equipe autorizada
DROP POLICY IF EXISTS storage_attachments_select ON storage.objects;
CREATE POLICY storage_attachments_select ON storage.objects
    FOR SELECT
    USING (
        bucket_id = 'ticket-attachments'
        AND public.is_approved_user()
        AND (
            public.is_staff()
            OR public.current_user_role() = 'CONSULTA'
            OR EXISTS (
                SELECT 1 FROM public.tickets t
                WHERE t.id::TEXT = split_part(name, '/', 1)
                  AND t.requester_auth_id = auth.uid()
            )
        )
    );

DROP POLICY IF EXISTS storage_attachments_insert ON storage.objects;
CREATE POLICY storage_attachments_insert ON storage.objects
    FOR INSERT
    WITH CHECK (
        bucket_id = 'ticket-attachments'
        AND public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
        AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = split_part(name, '/', 1)
              AND (t.requester_auth_id = auth.uid() OR public.is_staff())
        )
    );

-- notifications: apenas administradores podem inserir diretamente (triggers/RPCs usam SECURITY DEFINER)
DROP POLICY IF EXISTS notifications_insert_staff ON public.notifications;
CREATE POLICY notifications_insert_staff ON public.notifications
    FOR INSERT
    WITH CHECK (public.is_admin());

-- ============================================================================
-- 6. SEGURANÇA E ALINHAMENTO FCM EM public.user_devices
--    - Impede que usuário desrevogue o próprio aparelho revogado (TRUE -> FALSE)
--    - Impede troca de user_id ou installation_uuid
--    - Limpa fcm_token automaticamente quando is_revoked = TRUE
--    - Protege dispositivos de SUPERADMIN/ADMINISTRADOR contra pares
--    - Índice parcial otimizado para envio FCM diretamente sobre user_devices
-- ============================================================================
ALTER TABLE public.user_devices
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

CREATE INDEX IF NOT EXISTS idx_user_devices_active_fcm
    ON public.user_devices (user_id)
    WHERE is_revoked = FALSE AND fcm_token IS NOT NULL AND fcm_token <> '';

CREATE OR REPLACE FUNCTION public.trg_fn_enforce_user_device_security()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_jwt_role TEXT := COALESCE(current_setting('request.jwt.claim.role', true), '');
    v_actor_role TEXT;
    v_target_role TEXT;
BEGIN
    IF v_jwt_role = 'authenticated' THEN
        -- Impede alteração de propriedade ou identificador da instalação
        IF NEW.user_id IS DISTINCT FROM OLD.user_id
           OR NEW.installation_uuid IS DISTINCT FROM OLD.installation_uuid THEN
            RAISE EXCEPTION 'Não é permitido alterar user_id ou installation_uuid do dispositivo.'
                USING ERRCODE = '42501';
        END IF;

        -- Usuário comum (não admin) nunca pode desrevogar dispositivo já revogado
        IF OLD.is_revoked = TRUE AND NEW.is_revoked = FALSE AND NOT public.is_admin() THEN
            RAISE EXCEPTION 'Dispositivo revogado não pode ser reativado pelo cliente.'
                USING ERRCODE = '42501';
        END IF;

        -- Se já estava revogado, impede regravar fcm_token sem reativação administrativa
        IF OLD.is_revoked = TRUE AND NEW.is_revoked = TRUE THEN
            NEW.fcm_token := NULL;
        END IF;

        -- Proteção hierárquica quando admin atua sobre dispositivo de outro usuário
        IF OLD.user_id IS DISTINCT FROM auth.uid() THEN
            v_actor_role := public.current_user_role();
            SELECT role INTO v_target_role FROM public.profiles WHERE id = OLD.user_id LIMIT 1;
            IF v_target_role IN ('SUPERADMIN', 'ADMINISTRADOR') AND v_actor_role <> 'SUPERADMIN' THEN
                RAISE EXCEPTION 'Apenas SUPERADMIN pode alterar dispositivos de ADMINISTRADOR ou SUPERADMIN.'
                    USING ERRCODE = '42501';
            END IF;
        END IF;
    END IF;

    -- Dispositivo revogado nunca mantém fcm_token ativo
    IF NEW.is_revoked = TRUE THEN
        NEW.fcm_token := NULL;
    END IF;

    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_enforce_user_device_security ON public.user_devices;
CREATE TRIGGER trg_enforce_user_device_security
    BEFORE UPDATE ON public.user_devices
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_enforce_user_device_security();

DROP POLICY IF EXISTS devices_update_own_or_admin ON public.user_devices;
CREATE POLICY devices_update_own_or_admin ON public.user_devices
    FOR UPDATE
    USING (user_id = auth.uid() OR public.is_admin())
    WITH CHECK (user_id = auth.uid() OR public.is_admin());

NOTIFY pgrst, 'reload schema';
