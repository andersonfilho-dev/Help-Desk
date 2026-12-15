-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 002: Row Level Security (RLS), Storage e RPC Administrativa Segura
-- ============================================================================
-- Totalmente compatível com colunas INTEGER legadas do desktop (usa *_auth_id
-- UUID nas tabelas compartilhadas e cast ::TEXT em chaves heterogêneas).

-- Funções auxiliares de autorização (avaliadas no servidor com auth.uid())
CREATE OR REPLACE FUNCTION public.current_user_role()
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT role FROM public.profiles WHERE id = auth.uid() AND status = 'APROVADO' LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.is_approved_user()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (SELECT 1 FROM public.profiles WHERE id = auth.uid() AND status = 'APROVADO');
$$;

CREATE OR REPLACE FUNCTION public.is_staff()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT COALESCE(public.current_user_role() IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO'), FALSE);
$$;

CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT COALESCE(public.current_user_role() IN ('SUPERADMIN', 'ADMINISTRADOR'), FALSE);
$$;

-- Habilitar RLS em todas as tabelas operacionais do app mobile
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.assets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.tickets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ticket_comments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ticket_attachments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ticket_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.maintenance_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_logs ENABLE ROW LEVEL SECURITY;

-- PROFILES
DROP POLICY IF EXISTS profiles_select_own_or_staff ON public.profiles;
CREATE POLICY profiles_select_own_or_staff ON public.profiles
    FOR SELECT USING (
        id = auth.uid() OR public.is_staff() OR public.current_user_role() = 'CONSULTA'
    );

DROP POLICY IF EXISTS profiles_insert_own_pending ON public.profiles;
CREATE POLICY profiles_insert_own_pending ON public.profiles
    FOR INSERT WITH CHECK (
        id = auth.uid() AND role = 'USUARIO' AND status = 'PENDENTE'
    );

DROP POLICY IF EXISTS profiles_update_own_safe_fields ON public.profiles;
CREATE POLICY profiles_update_own_safe_fields ON public.profiles
    FOR UPDATE USING (id = auth.uid())
    WITH CHECK (id = auth.uid());

-- USER DEVICES
DROP POLICY IF EXISTS devices_select_own_or_admin ON public.user_devices;
CREATE POLICY devices_select_own_or_admin ON public.user_devices
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

DROP POLICY IF EXISTS devices_insert_own ON public.user_devices;
CREATE POLICY devices_insert_own ON public.user_devices
    FOR INSERT WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS devices_update_own_or_admin ON public.user_devices;
CREATE POLICY devices_update_own_or_admin ON public.user_devices
    FOR UPDATE USING (user_id = auth.uid() OR public.is_admin())
    WITH CHECK (user_id = auth.uid() OR public.is_admin());

-- ASSETS (Inventário Patrimonial)
DROP POLICY IF EXISTS assets_select_approved ON public.assets;
CREATE POLICY assets_select_approved ON public.assets
    FOR SELECT USING (public.is_approved_user());

DROP POLICY IF EXISTS assets_insert_staff ON public.assets;
CREATE POLICY assets_insert_staff ON public.assets
    FOR INSERT WITH CHECK (public.is_staff());

DROP POLICY IF EXISTS assets_update_staff ON public.assets;
CREATE POLICY assets_update_staff ON public.assets
    FOR UPDATE USING (public.is_staff())
    WITH CHECK (public.is_staff());

DROP POLICY IF EXISTS assets_delete_admin ON public.assets;
CREATE POLICY assets_delete_admin ON public.assets
    FOR DELETE USING (public.is_admin());

-- TICKETS (usa requester_auth_id UUID — sem conflito com requester_id INTEGER do desktop)
DROP POLICY IF EXISTS tickets_select_policy ON public.tickets;
CREATE POLICY tickets_select_policy ON public.tickets
    FOR SELECT USING (
        public.is_approved_user() AND (
            requester_auth_id = auth.uid()
            OR public.is_staff()
            OR public.current_user_role() = 'CONSULTA'
        )
    );

DROP POLICY IF EXISTS tickets_insert_approved ON public.tickets;
CREATE POLICY tickets_insert_approved ON public.tickets
    FOR INSERT WITH CHECK (
        public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
        AND requester_auth_id = auth.uid()
    );

DROP POLICY IF EXISTS tickets_update_staff_or_owner ON public.tickets;
CREATE POLICY tickets_update_staff_or_owner ON public.tickets
    FOR UPDATE USING (
        public.is_approved_user() AND (
            public.is_staff()
            OR (requester_auth_id = auth.uid() AND status IN ('Aberto', 'Aguardando atendimento', 'Aguardando usuario'))
        )
    );

DROP POLICY IF EXISTS tickets_delete_admin ON public.tickets;
CREATE POLICY tickets_delete_admin ON public.tickets
    FOR DELETE USING (public.is_admin());

-- TICKET COMMENTS (comparação ::TEXT compatível com ticket.id UUID ou INTEGER legado)
DROP POLICY IF EXISTS comments_select_policy ON public.ticket_comments;
CREATE POLICY comments_select_policy ON public.ticket_comments
    FOR SELECT USING (
        public.is_approved_user() AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = ticket_id::TEXT
              AND (t.requester_auth_id = auth.uid() OR public.is_staff() OR public.current_user_role() = 'CONSULTA')
        ) AND (NOT COALESCE(is_internal, FALSE) OR public.is_staff())
    );

DROP POLICY IF EXISTS comments_insert_policy ON public.ticket_comments;
CREATE POLICY comments_insert_policy ON public.ticket_comments
    FOR INSERT WITH CHECK (
        public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
        AND author_auth_id = auth.uid()
        AND (NOT COALESCE(is_internal, FALSE) OR public.is_staff())
        AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = ticket_id::TEXT AND (t.requester_auth_id = auth.uid() OR public.is_staff())
        )
    );

-- TICKET ATTACHMENTS
DROP POLICY IF EXISTS attachments_select_policy ON public.ticket_attachments;
CREATE POLICY attachments_select_policy ON public.ticket_attachments
    FOR SELECT USING (
        public.is_approved_user() AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = ticket_id::TEXT
              AND (t.requester_auth_id = auth.uid() OR public.is_staff() OR public.current_user_role() = 'CONSULTA')
        )
    );

DROP POLICY IF EXISTS attachments_insert_policy ON public.ticket_attachments;
CREATE POLICY attachments_insert_policy ON public.ticket_attachments
    FOR INSERT WITH CHECK (
        public.is_approved_user()
        AND uploaded_by = auth.uid()
        AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = ticket_id::TEXT AND (t.requester_auth_id = auth.uid() OR public.is_staff())
        )
    );

DROP POLICY IF EXISTS attachments_delete_policy ON public.ticket_attachments;
CREATE POLICY attachments_delete_policy ON public.ticket_attachments
    FOR DELETE USING (uploaded_by = auth.uid() OR public.is_admin());

-- TICKET HISTORY
DROP POLICY IF EXISTS history_select_policy ON public.ticket_history;
CREATE POLICY history_select_policy ON public.ticket_history
    FOR SELECT USING (
        public.is_approved_user() AND EXISTS (
            SELECT 1 FROM public.tickets t
            WHERE t.id::TEXT = ticket_id::TEXT
              AND (t.requester_auth_id = auth.uid() OR public.is_staff() OR public.current_user_role() = 'CONSULTA')
        )
    );

DROP POLICY IF EXISTS history_insert_policy ON public.ticket_history;
CREATE POLICY history_insert_policy ON public.ticket_history
    FOR INSERT WITH CHECK (public.is_approved_user() AND actor_auth_id = auth.uid());

-- MAINTENANCE RECORDS
DROP POLICY IF EXISTS maintenance_select_approved ON public.maintenance_records;
CREATE POLICY maintenance_select_approved ON public.maintenance_records
    FOR SELECT USING (public.is_approved_user());

DROP POLICY IF EXISTS maintenance_insert_staff ON public.maintenance_records;
CREATE POLICY maintenance_insert_staff ON public.maintenance_records
    FOR INSERT WITH CHECK (public.is_staff() AND technician_auth_id = auth.uid());

DROP POLICY IF EXISTS maintenance_update_staff ON public.maintenance_records;
CREATE POLICY maintenance_update_staff ON public.maintenance_records
    FOR UPDATE USING (public.is_staff());

-- NOTIFICATIONS
DROP POLICY IF EXISTS notifications_select_own ON public.notifications;
CREATE POLICY notifications_select_own ON public.notifications
    FOR SELECT USING (user_id = auth.uid());

DROP POLICY IF EXISTS notifications_update_own ON public.notifications;
CREATE POLICY notifications_update_own ON public.notifications
    FOR UPDATE USING (user_id = auth.uid())
    WITH CHECK (user_id = auth.uid());

DROP POLICY IF EXISTS notifications_insert_staff ON public.notifications;
CREATE POLICY notifications_insert_staff ON public.notifications
    FOR INSERT WITH CHECK (public.is_staff());

-- AUDIT LOGS (Somente leitura para Administradores; escrita controlada via servidor / Staff)
DROP POLICY IF EXISTS audit_select_admin ON public.audit_logs;
CREATE POLICY audit_select_admin ON public.audit_logs
    FOR SELECT USING (public.is_admin());

DROP POLICY IF EXISTS audit_insert_approved ON public.audit_logs;
CREATE POLICY audit_insert_approved ON public.audit_logs
    FOR INSERT WITH CHECK (public.is_staff() AND actor_auth_id = auth.uid());

-- ============================================================================
-- RPC ADMINISTRATIVA SERVER-SIDE (funciona sem precisar publicar Edge Function)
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
    v_audit_details TEXT := '';
    v_notif_title TEXT := NULL;
    v_notif_msg TEXT := NULL;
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

    IF p_target_user_id = v_actor.id AND p_action IN ('APPROVE', 'REJECT', 'SUSPEND', 'REACTIVATE') THEN
        RAISE EXCEPTION 'Nao e permitido alterar o proprio status de conta.'
            USING ERRCODE = '42501';
    END IF;

    -- Autoriza alteracao privilegiada apenas dentro desta transacao validada
    PERFORM set_config('app.allow_admin_profile_update', 'true', true);

    CASE p_action
        WHEN 'APPROVE' THEN
            UPDATE public.profiles SET status = 'APROVADO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Cadastro aprovado para ' || v_target.email;
            v_notif_title := 'Cadastro aprovado pela STI';
            v_notif_msg := 'Sua conta no HELP DESK — 4º DSup foi aprovada. Voce ja pode abrir e acompanhar chamados.';

        WHEN 'REJECT' THEN
            UPDATE public.profiles SET status = 'REJEITADO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Cadastro rejeitado para ' || v_target.email || COALESCE(': ' || NULLIF(TRIM(p_reason), ''), '');
            v_notif_title := 'Solicitacao de cadastro rejeitada';
            v_notif_msg := COALESCE(NULLIF(TRIM(p_reason), ''), 'Entre em contato com a equipe STI do 4º DSup.');

        WHEN 'SUSPEND' THEN
            UPDATE public.profiles SET status = 'SUSPENSO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Conta suspensa para ' || v_target.email || COALESCE(': ' || NULLIF(TRIM(p_reason), ''), '');

        WHEN 'REACTIVATE' THEN
            UPDATE public.profiles SET status = 'APROVADO', updated_at = NOW() WHERE id = p_target_user_id;
            v_audit_details := 'Conta reativada para ' || v_target.email;
            v_notif_title := 'Conta reativada';
            v_notif_msg := 'Seu acesso ao HELP DESK — 4º DSup foi restabelecido pela equipe STI.';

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

        WHEN 'REVOKE_DEVICE' THEN
            IF p_device_id IS NULL THEN
                RAISE EXCEPTION 'device_id obrigatorio para revogacao.';
            END IF;
            UPDATE public.user_devices
            SET is_revoked = TRUE
            WHERE id = p_device_id AND user_id = p_target_user_id;
            v_audit_details := 'Dispositivo ' || p_device_id::TEXT || ' revogado para ' || v_target.email;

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

    IF v_notif_title IS NOT NULL THEN
        INSERT INTO public.notifications (user_id, title, message, event_type, reference_id)
        VALUES (p_target_user_id, v_notif_title, v_notif_msg, p_action, p_target_user_id::TEXT);
    END IF;

    RETURN jsonb_build_object('ok', TRUE, 'action', p_action);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_manage_user(TEXT, UUID, TEXT, UUID, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_manage_user(TEXT, UUID, TEXT, UUID, TEXT) TO authenticated, service_role;

-- Storage Bucket privado para anexos autorizados
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
    'ticket-attachments',
    'ticket-attachments',
    FALSE,
    10485760,
    ARRAY['image/jpeg', 'image/png', 'image/webp', 'application/pdf']
)
ON CONFLICT (id) DO NOTHING;

-- Políticas RLS de Storage para anexos de chamados (cast ::TEXT evita conflito de tipos em owner)
DROP POLICY IF EXISTS storage_attachments_select ON storage.objects;
CREATE POLICY storage_attachments_select ON storage.objects
    FOR SELECT USING (
        bucket_id = 'ticket-attachments'
        AND public.is_approved_user()
    );

DROP POLICY IF EXISTS storage_attachments_insert ON storage.objects;
CREATE POLICY storage_attachments_insert ON storage.objects
    FOR INSERT WITH CHECK (
        bucket_id = 'ticket-attachments'
        AND public.is_approved_user()
        AND public.current_user_role() <> 'CONSULTA'
    );

DROP POLICY IF EXISTS storage_attachments_delete ON storage.objects;
CREATE POLICY storage_attachments_delete ON storage.objects
    FOR DELETE USING (
        bucket_id = 'ticket-attachments'
        AND (owner::TEXT = auth.uid()::TEXT OR public.is_admin())
    );

NOTIFY pgrst, 'reload schema';
