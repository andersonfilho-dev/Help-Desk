-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 013: Sistema Integrado de Chats em Tempo Real
--   1. Chat do Chamado (via ticket_comments em Realtime + interface de chat)
--   2. Plantão STI — Atendimento Direto (SUPPORT_DESK: Solicitante <-> Equipe STI)
--   3. Sala Interna da Equipe STI (STI_TEAM: exclusivo Técnicos e Administradores)
-- ============================================================================
-- 100% idempotente e não destrutiva.

-- 1. Tabela public.chat_rooms
CREATE TABLE IF NOT EXISTS public.chat_rooms (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    channel_type TEXT NOT NULL CHECK (channel_type IN ('SUPPORT_DESK', 'STI_TEAM')),
    title TEXT NOT NULL,
    subtitle TEXT NOT NULL DEFAULT '',
    sector TEXT NOT NULL DEFAULT '',
    created_by UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    created_by_name TEXT NOT NULL DEFAULT '',
    assigned_staff_id UUID NULL REFERENCES public.profiles(id) ON DELETE SET NULL,
    assigned_staff_name TEXT NULL,
    status TEXT NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
    last_message_preview TEXT NOT NULL DEFAULT '',
    last_message_sender TEXT NOT NULL DEFAULT '',
    last_message_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    message_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_chat_rooms_type_updated
    ON public.chat_rooms (channel_type, last_message_at DESC);

CREATE INDEX IF NOT EXISTS idx_chat_rooms_created_by
    ON public.chat_rooms (created_by, last_message_at DESC);

-- 2. Tabela public.chat_messages
CREATE TABLE IF NOT EXISTS public.chat_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_id UUID NOT NULL REFERENCES public.chat_rooms(id) ON DELETE CASCADE,
    sender_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    sender_name TEXT NOT NULL DEFAULT '',
    sender_role TEXT NOT NULL DEFAULT 'USUARIO',
    content TEXT NOT NULL CHECK (char_length(TRIM(content)) BETWEEN 1 AND 1500),
    is_internal BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_chat_messages_room_created
    ON public.chat_messages (room_id, created_at ASC);

-- 3. RLS Estrito
ALTER TABLE public.chat_rooms ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_messages ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS chat_rooms_select_policy ON public.chat_rooms;
CREATE POLICY chat_rooms_select_policy ON public.chat_rooms
    FOR SELECT USING (
        public.is_approved_user() AND (
            (channel_type = 'SUPPORT_DESK' AND (created_by = auth.uid() OR public.is_staff()))
            OR
            (channel_type = 'STI_TEAM' AND public.is_staff())
        )
    );

DROP POLICY IF EXISTS chat_rooms_insert_policy ON public.chat_rooms;
CREATE POLICY chat_rooms_insert_policy ON public.chat_rooms
    FOR INSERT WITH CHECK (
        public.is_approved_user()
        AND created_by = auth.uid()
        AND (
            (channel_type = 'SUPPORT_DESK' AND public.current_user_role() <> 'CONSULTA')
            OR
            (channel_type = 'STI_TEAM' AND public.is_staff())
        )
    );

DROP POLICY IF EXISTS chat_rooms_update_policy ON public.chat_rooms;
CREATE POLICY chat_rooms_update_policy ON public.chat_rooms
    FOR UPDATE USING (
        public.is_approved_user() AND (
            (channel_type = 'SUPPORT_DESK' AND (created_by = auth.uid() OR public.is_staff()))
            OR
            (channel_type = 'STI_TEAM' AND public.is_staff())
        )
    )
    WITH CHECK (
        public.is_approved_user() AND (
            (channel_type = 'SUPPORT_DESK' AND (created_by = auth.uid() OR public.is_staff()))
            OR
            (channel_type = 'STI_TEAM' AND public.is_staff())
        )
    );

DROP POLICY IF EXISTS chat_messages_select_policy ON public.chat_messages;
CREATE POLICY chat_messages_select_policy ON public.chat_messages
    FOR SELECT USING (
        public.is_approved_user()
        AND (NOT is_internal OR public.is_staff())
        AND EXISTS (
            SELECT 1 FROM public.chat_rooms r
            WHERE r.id = room_id
              AND (
                  (r.channel_type = 'SUPPORT_DESK' AND (r.created_by = auth.uid() OR public.is_staff()))
                  OR
                  (r.channel_type = 'STI_TEAM' AND public.is_staff())
              )
        )
    );

DROP POLICY IF EXISTS chat_messages_insert_policy ON public.chat_messages;
CREATE POLICY chat_messages_insert_policy ON public.chat_messages
    FOR INSERT WITH CHECK (
        public.is_approved_user()
        AND sender_id = auth.uid()
        AND public.current_user_role() <> 'CONSULTA'
        AND (NOT is_internal OR public.is_staff())
        AND EXISTS (
            SELECT 1 FROM public.chat_rooms r
            WHERE r.id = room_id
              AND r.status = 'OPEN'
              AND (
                  (r.channel_type = 'SUPPORT_DESK' AND (r.created_by = auth.uid() OR public.is_staff()))
                  OR
                  (r.channel_type = 'STI_TEAM' AND public.is_staff())
              )
        )
    );

-- 4. Trigger automático: atualiza resumo da sala e dispara notificação/push ao enviar mensagem
CREATE OR REPLACE FUNCTION public.trg_fn_on_chat_message_inserted()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_room public.chat_rooms%ROWTYPE;
    v_recipient_id UUID;
    v_preview TEXT := LEFT(TRIM(NEW.content), 160);
    v_sender TEXT := COALESCE(NULLIF(TRIM(NEW.sender_name), ''), 'Usuário');
BEGIN
    SELECT * INTO v_room
    FROM public.chat_rooms
    WHERE id = NEW.room_id
    LIMIT 1;

    IF NOT FOUND THEN
        RETURN NEW;
    END IF;

    UPDATE public.chat_rooms
    SET last_message_preview = CASE WHEN NEW.is_internal THEN '[Interno STI] ' || v_preview ELSE v_preview END,
        last_message_sender = v_sender,
        last_message_at = NEW.created_at,
        message_count = COALESCE(message_count, 0) + 1,
        updated_at = NOW()
    WHERE id = NEW.room_id;

    IF v_room.channel_type = 'SUPPORT_DESK' THEN
        IF NEW.sender_id = v_room.created_by THEN
            -- Mensagem do solicitante -> notifica técnico atribuído ou equipe STI ativa
            IF v_room.assigned_staff_id IS NOT NULL AND v_room.assigned_staff_id <> NEW.sender_id THEN
                PERFORM public.enqueue_notification(
                    v_room.assigned_staff_id,
                    'Nova mensagem no Plantão STI',
                    v_sender || ': ' || v_preview,
                    'CHAT_MESSAGE',
                    v_room.id::TEXT
                );
            ELSE
                FOR v_recipient_id IN
                    SELECT id FROM public.profiles
                    WHERE status = 'APROVADO'
                      AND role IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO')
                      AND id <> NEW.sender_id
                LOOP
                    PERFORM public.enqueue_notification(
                        v_recipient_id,
                        'Solicitante no Plantão STI: ' || LEFT(v_room.title, 60),
                        v_sender || ': ' || v_preview,
                        'CHAT_MESSAGE',
                        v_room.id::TEXT
                    );
                END LOOP;
            END IF;
        ELSIF NOT NEW.is_internal AND v_room.created_by <> NEW.sender_id THEN
            -- Resposta da STI para o solicitante
            PERFORM public.enqueue_notification(
                v_room.created_by,
                'Resposta da STI: ' || LEFT(v_room.title, 60),
                v_sender || ': ' || v_preview,
                'CHAT_MESSAGE',
                v_room.id::TEXT
            );
        END IF;
    ELSIF v_room.channel_type = 'STI_TEAM' THEN
        FOR v_recipient_id IN
            SELECT id FROM public.profiles
            WHERE status = 'APROVADO'
              AND role IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO')
              AND id <> NEW.sender_id
        LOOP
            PERFORM public.enqueue_notification(
                v_recipient_id,
                'Chat Equipe STI: ' || LEFT(v_room.title, 50),
                v_sender || ': ' || v_preview,
                'CHAT_MESSAGE',
                v_room.id::TEXT
            );
        END LOOP;
    END IF;

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_on_chat_message_inserted: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_on_chat_message_inserted ON public.chat_messages;
CREATE TRIGGER trg_on_chat_message_inserted
    AFTER INSERT ON public.chat_messages
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_on_chat_message_inserted();

-- 5. RPC segura para garantir a sala padrão da Equipe STI
CREATE OR REPLACE FUNCTION public.ensure_default_sti_team_room()
RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_existing_id UUID;
    v_actor_id UUID := auth.uid();
    v_actor_name TEXT;
BEGIN
    IF NOT public.is_staff() THEN
        RAISE EXCEPTION 'Acesso negado: apenas equipe STI pode acessar a sala interna.'
            USING ERRCODE = '42501';
    END IF;

    SELECT id INTO v_existing_id
    FROM public.chat_rooms
    WHERE channel_type = 'STI_TEAM'
      AND title = 'Plantão Geral — Equipe STI'
    LIMIT 1;

    IF v_existing_id IS NOT NULL THEN
        RETURN v_existing_id;
    END IF;

    SELECT COALESCE(NULLIF(TRIM(war_name), ''), NULLIF(TRIM(full_name), ''), 'Equipe STI')
    INTO v_actor_name
    FROM public.profiles
    WHERE id = v_actor_id
    LIMIT 1;

    INSERT INTO public.chat_rooms (
        channel_type,
        title,
        subtitle,
        sector,
        created_by,
        created_by_name,
        status
    )
    VALUES (
        'STI_TEAM',
        'Plantão Geral — Equipe STI',
        'Canal interno para coordenação de atendimentos e passagem de serviço',
        'STI — Tecnologia da Informação',
        v_actor_id,
        COALESCE(v_actor_name, 'Equipe STI'),
        'OPEN'
    )
    RETURNING id INTO v_existing_id;

    RETURN v_existing_id;
END;
$$;

REVOKE ALL ON FUNCTION public.ensure_default_sti_team_room() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.ensure_default_sti_team_room() TO authenticated;

-- 6. Publicação Supabase Realtime para chat_rooms, chat_messages e ticket_comments
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'chat_rooms'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.chat_rooms;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'chat_messages'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.chat_messages;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'ticket_comments'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.ticket_comments;
    END IF;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'supabase_realtime chat tables check: %', SQLERRM;
END $$;
