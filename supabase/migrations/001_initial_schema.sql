-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 001: Schema Relacional Não-Destrutivo (compatível com base desktop)
-- ============================================================================
-- IMPORTANTE:
-- - Script 100% idempotente e NÃO-DESTRUTIVO.
-- - Preserva integralmente as 16 tabelas existentes do projeto desktop
--   (users, sectors, computers, user_computers, computer_history, etc.),
--   inclusive colunas legadas INTEGER (requester_id, author_id, actor_id, etc.).
-- - Cria as 4 tabelas novas do mobile (profiles, user_devices,
--   ticket_attachments, notifications) e adiciona colunas UUID *_auth_id
--   para integrar o Supabase Auth sem conflito de tipos com o desktop.

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Permissões de schema necessárias para PostgREST e Supabase Auth
GRANT USAGE ON SCHEMA public TO postgres, anon, authenticated, service_role;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'supabase_auth_admin') THEN
        EXECUTE 'GRANT USAGE ON SCHEMA public TO supabase_auth_admin';
    END IF;
END $$;

-- ============================================================================
-- 1. PERFIS MOBILE/AUTH (nova tabela, integrada ao auth.users sem tocar em public.users)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.profiles (
    id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    full_name TEXT NOT NULL DEFAULT '',
    email TEXT NOT NULL UNIQUE,
    sector TEXT NOT NULL DEFAULT 'Não informado',
    role TEXT NOT NULL DEFAULT 'USUARIO'
        CHECK (role IN ('SUPERADMIN', 'ADMINISTRADOR', 'TECNICO', 'USUARIO', 'CONSULTA')),
    status TEXT NOT NULL DEFAULT 'PENDENTE'
        CHECK (status IN ('PENDENTE', 'APROVADO', 'REJEITADO', 'SUSPENSO')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS full_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS email TEXT;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS sector TEXT NOT NULL DEFAULT 'Não informado';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS role TEXT NOT NULL DEFAULT 'USUARIO';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'PENDENTE';
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- ============================================================================
-- 2. DISPOSITIVOS MÓVEIS VINCULADOS (nova tabela — SEM IMEI/IMSI/MAC)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.user_devices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    installation_uuid TEXT NOT NULL,
    manufacturer TEXT NOT NULL,
    model TEXT NOT NULL,
    android_version TEXT NOT NULL,
    api_level INTEGER NOT NULL,
    app_version TEXT NOT NULL,
    fcm_token TEXT,
    is_revoked BOOLEAN NOT NULL DEFAULT FALSE,
    first_registered_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, installation_uuid)
);

-- ============================================================================
-- 3. INVENTÁRIO PATRIMONIAL (compartilhada com desktop — preservação total)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.assets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patrimony_code TEXT NOT NULL UNIQUE,
    identification TEXT NOT NULL,
    asset_type TEXT NOT NULL DEFAULT 'Outro',
    manufacturer TEXT NOT NULL DEFAULT '',
    model TEXT NOT NULL DEFAULT '',
    serial_number TEXT,
    location TEXT NOT NULL DEFAULT 'Não informado',
    responsible_name TEXT NOT NULL DEFAULT '',
    condition_state TEXT NOT NULL DEFAULT 'Bom',
    status TEXT NOT NULL DEFAULT 'Ativo',
    warranty_until TEXT,
    notes TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS patrimony_code TEXT NOT NULL DEFAULT '';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS identification TEXT NOT NULL DEFAULT '';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS asset_type TEXT NOT NULL DEFAULT 'Outro';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS manufacturer TEXT NOT NULL DEFAULT '';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS model TEXT NOT NULL DEFAULT '';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS serial_number TEXT;
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS location TEXT NOT NULL DEFAULT 'Não informado';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS responsible_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS condition_state TEXT NOT NULL DEFAULT 'Bom';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'Ativo';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS warranty_until TEXT;
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS notes TEXT NOT NULL DEFAULT '';
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.assets ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- Sequência de protocolo de chamados
CREATE SEQUENCE IF NOT EXISTS public.ticket_protocol_seq START 1;
GRANT USAGE, SELECT ON SEQUENCE public.ticket_protocol_seq TO authenticated, service_role;

-- ============================================================================
-- 4. CENTRAL DE CHAMADOS (compartilhada com desktop — preservação total)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.tickets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    protocol TEXT NOT NULL UNIQUE DEFAULT ('STI-' || TO_CHAR(NOW(), 'YYYY') || '-' || LPAD(nextval('public.ticket_protocol_seq')::TEXT, 4, '0')),
    requester_auth_id UUID REFERENCES public.profiles(id),
    requester_name TEXT NOT NULL DEFAULT '',
    sector TEXT NOT NULL DEFAULT 'Não informado',
    title TEXT NOT NULL DEFAULT '',
    description TEXT NOT NULL DEFAULT '',
    category TEXT NOT NULL DEFAULT 'Outros',
    priority TEXT NOT NULL DEFAULT 'Media',
    asset_id TEXT,
    asset_label TEXT,
    assigned_technician_auth_id UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
    assigned_technician_name TEXT,
    status TEXT NOT NULL DEFAULT 'Aberto',
    sla_deadline TIMESTAMPTZ,
    solution_applied TEXT,
    opened_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    closed_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS protocol TEXT DEFAULT ('STI-' || TO_CHAR(NOW(), 'YYYY') || '-' || LPAD(nextval('public.ticket_protocol_seq')::TEXT, 4, '0'));
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS requester_auth_id UUID REFERENCES public.profiles(id);
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS requester_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS sector TEXT NOT NULL DEFAULT 'Não informado';
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS title TEXT NOT NULL DEFAULT '';
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '';
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS category TEXT NOT NULL DEFAULT 'Outros';
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS priority TEXT NOT NULL DEFAULT 'Media';
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS asset_id TEXT;
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS asset_label TEXT;
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS assigned_technician_auth_id UUID REFERENCES public.profiles(id) ON DELETE SET NULL;
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS assigned_technician_name TEXT;
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'Aberto';
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS sla_deadline TIMESTAMPTZ;
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS solution_applied TEXT;
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS opened_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS closed_at TIMESTAMPTZ;
ALTER TABLE public.tickets ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- ============================================================================
-- 5. COMENTÁRIOS EM CHAMADOS (compartilhada com desktop)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.ticket_comments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id TEXT NOT NULL,
    author_auth_id UUID REFERENCES public.profiles(id),
    author_name TEXT NOT NULL DEFAULT '',
    author_role TEXT NOT NULL DEFAULT 'USUARIO',
    content TEXT NOT NULL DEFAULT '',
    is_internal BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.ticket_comments ADD COLUMN IF NOT EXISTS ticket_id TEXT;
ALTER TABLE public.ticket_comments ADD COLUMN IF NOT EXISTS author_auth_id UUID REFERENCES public.profiles(id);
ALTER TABLE public.ticket_comments ADD COLUMN IF NOT EXISTS author_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.ticket_comments ADD COLUMN IF NOT EXISTS author_role TEXT NOT NULL DEFAULT 'USUARIO';
ALTER TABLE public.ticket_comments ADD COLUMN IF NOT EXISTS content TEXT NOT NULL DEFAULT '';
ALTER TABLE public.ticket_comments ADD COLUMN IF NOT EXISTS is_internal BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE public.ticket_comments ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- ============================================================================
-- 6. ANEXOS DE CHAMADOS (nova tabela — compatível com ticket.id UUID ou INTEGER)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.ticket_attachments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id TEXT NOT NULL,
    uploaded_by UUID NOT NULL REFERENCES public.profiles(id),
    file_name TEXT NOT NULL,
    storage_path TEXT NOT NULL,
    mime_type TEXT NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0 AND size_bytes <= 10485760),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 7. HISTÓRICO DE CHAMADOS (compartilhada com desktop)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.ticket_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ticket_id TEXT NOT NULL,
    actor_auth_id UUID REFERENCES public.profiles(id),
    actor_name TEXT NOT NULL DEFAULT '',
    action TEXT NOT NULL DEFAULT '',
    previous_value TEXT,
    new_value TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.ticket_history ADD COLUMN IF NOT EXISTS ticket_id TEXT;
ALTER TABLE public.ticket_history ADD COLUMN IF NOT EXISTS actor_auth_id UUID REFERENCES public.profiles(id);
ALTER TABLE public.ticket_history ADD COLUMN IF NOT EXISTS actor_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.ticket_history ADD COLUMN IF NOT EXISTS action TEXT NOT NULL DEFAULT '';
ALTER TABLE public.ticket_history ADD COLUMN IF NOT EXISTS previous_value TEXT;
ALTER TABLE public.ticket_history ADD COLUMN IF NOT EXISTS new_value TEXT;
ALTER TABLE public.ticket_history ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- ============================================================================
-- 8. MANUTENÇÃO DE EQUIPAMENTOS (compartilhada com desktop)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.maintenance_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id TEXT NOT NULL,
    asset_patrimony TEXT NOT NULL DEFAULT '',
    maintenance_type TEXT NOT NULL DEFAULT 'Corretiva',
    description TEXT NOT NULL DEFAULT '',
    technician_auth_id UUID REFERENCES public.profiles(id),
    technician_name TEXT NOT NULL DEFAULT '',
    performed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    status TEXT NOT NULL DEFAULT 'Em andamento',
    parts_used TEXT NOT NULL DEFAULT '',
    observations TEXT NOT NULL DEFAULT '',
    result TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS asset_id TEXT;
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS asset_patrimony TEXT NOT NULL DEFAULT '';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS maintenance_type TEXT NOT NULL DEFAULT 'Corretiva';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS description TEXT NOT NULL DEFAULT '';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS technician_auth_id UUID REFERENCES public.profiles(id);
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS technician_name TEXT NOT NULL DEFAULT '';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS performed_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'Em andamento';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS parts_used TEXT NOT NULL DEFAULT '';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS observations TEXT NOT NULL DEFAULT '';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS result TEXT NOT NULL DEFAULT '';
ALTER TABLE public.maintenance_records ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- ============================================================================
-- 9. NOTIFICAÇÕES IN-APP / REALTIME (nova tabela)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    message TEXT NOT NULL,
    event_type TEXT NOT NULL,
    reference_id TEXT,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- ============================================================================
-- 10. AUDITORIA INSTITUCIONAL (compartilhada com desktop — preserva registros)
-- ============================================================================
CREATE TABLE IF NOT EXISTS public.audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_auth_id UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
    actor_email TEXT NOT NULL DEFAULT '',
    action TEXT NOT NULL DEFAULT '',
    entity_type TEXT NOT NULL DEFAULT '',
    entity_id TEXT,
    details TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.audit_logs ADD COLUMN IF NOT EXISTS actor_auth_id UUID REFERENCES public.profiles(id) ON DELETE SET NULL;
ALTER TABLE public.audit_logs ADD COLUMN IF NOT EXISTS actor_email TEXT NOT NULL DEFAULT '';
ALTER TABLE public.audit_logs ADD COLUMN IF NOT EXISTS action TEXT NOT NULL DEFAULT '';
ALTER TABLE public.audit_logs ADD COLUMN IF NOT EXISTS entity_type TEXT NOT NULL DEFAULT '';
ALTER TABLE public.audit_logs ADD COLUMN IF NOT EXISTS entity_id TEXT;
ALTER TABLE public.audit_logs ADD COLUMN IF NOT EXISTS details TEXT NOT NULL DEFAULT '';
ALTER TABLE public.audit_logs ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- ============================================================================
-- COMPATIBILIDADE NÃO-DESTRUTIVA COM COLUNAS INTEGER LEGADAS DO DESKTOP
-- Permite inserções via *_auth_id (UUID) sem violar NOT NULL de FKs inteiras antigas
-- ============================================================================
DO $$
DECLARE
    rec RECORD;
BEGIN
    FOR rec IN
        SELECT table_name, column_name
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND is_nullable = 'NO'
          AND data_type IN ('integer', 'bigint', 'smallint')
          AND (
              (table_name = 'tickets' AND column_name IN ('requester_id', 'user_id', 'created_by', 'sector_id', 'category_id', 'priority_id', 'assigned_to', 'assigned_technician_id'))
              OR (table_name = 'ticket_comments' AND column_name IN ('author_id', 'user_id', 'created_by'))
              OR (table_name = 'ticket_history' AND column_name IN ('actor_id', 'user_id', 'changed_by'))
              OR (table_name = 'maintenance_records' AND column_name IN ('technician_id', 'user_id', 'created_by'))
              OR (table_name = 'audit_logs' AND column_name IN ('actor_id', 'user_id'))
          )
    LOOP
        EXECUTE format('ALTER TABLE public.%I ALTER COLUMN %I DROP NOT NULL', rec.table_name, rec.column_name);
    END LOOP;
END $$;

-- ============================================================================
-- TRIGGERS SEGUROS (nomes exclusivos para não sobrescrever triggers do desktop)
-- ============================================================================
CREATE OR REPLACE FUNCTION public.handle_new_auth_user_mobile()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_email TEXT;
    v_name TEXT;
    v_sector TEXT;
BEGIN
    v_email := COALESCE(NULLIF(LOWER(TRIM(NEW.email)), ''), NEW.id::TEXT || '@local.invalid');
    v_name := COALESCE(
        NULLIF(TRIM(NEW.raw_user_meta_data->>'full_name'), ''),
        NULLIF(split_part(v_email, '@', 1), ''),
        'Usuário STI'
    );
    v_sector := COALESCE(
        NULLIF(TRIM(NEW.raw_user_meta_data->>'sector'), ''),
        'Não informado'
    );

    BEGIN
        INSERT INTO public.profiles (id, full_name, email, sector, role, status)
        VALUES (NEW.id, v_name, v_email, v_sector, 'USUARIO', 'PENDENTE')
        ON CONFLICT (id) DO UPDATE SET
            full_name = EXCLUDED.full_name,
            sector = EXCLUDED.sector,
            updated_at = NOW();
    EXCEPTION
        WHEN unique_violation THEN
            UPDATE public.profiles
            SET full_name = COALESCE(NULLIF(full_name, ''), v_name),
                sector = COALESCE(NULLIF(sector, ''), v_sector),
                updated_at = NOW()
            WHERE LOWER(email) = v_email;
        WHEN OTHERS THEN
            RAISE WARNING 'handle_new_auth_user_mobile falhou para %: %', NEW.id, SQLERRM;
    END;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created_mobile_profile ON auth.users;
CREATE TRIGGER on_auth_user_created_mobile_profile
    AFTER INSERT ON auth.users
    FOR EACH ROW EXECUTE FUNCTION public.handle_new_auth_user_mobile();

-- Trigger: impede auto-aprovação e escalada de privilégio por clientes autenticados
CREATE OR REPLACE FUNCTION public.prevent_profile_privilege_escalation()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND COALESCE(current_setting('app.allow_admin_profile_update', true), '') <> 'true' THEN
        IF NEW.role IS DISTINCT FROM OLD.role OR NEW.status IS DISTINCT FROM OLD.status THEN
            RAISE EXCEPTION 'Alteracao de perfil ou status exige operacao administrativa autenticada no servidor.';
        END IF;
    END IF;
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_prevent_privilege_escalation ON public.profiles;
CREATE TRIGGER trg_prevent_privilege_escalation
    BEFORE UPDATE ON public.profiles
    FOR EACH ROW EXECUTE FUNCTION public.prevent_profile_privilege_escalation();

-- Habilitar publicação Realtime para chamados e notificações (idempotente)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_publication WHERE pubname = 'supabase_realtime') THEN
        IF NOT EXISTS (
            SELECT 1 FROM pg_publication_tables
            WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'tickets'
        ) THEN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.tickets;
        END IF;
        IF NOT EXISTS (
            SELECT 1 FROM pg_publication_tables
            WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'notifications'
        ) THEN
            ALTER PUBLICATION supabase_realtime ADD TABLE public.notifications;
        END IF;
    END IF;
END $$;

-- Índices operacionais
CREATE INDEX IF NOT EXISTS idx_tickets_requester_auth ON public.tickets(requester_auth_id);
CREATE INDEX IF NOT EXISTS idx_tickets_technician_auth ON public.tickets(assigned_technician_auth_id);
CREATE INDEX IF NOT EXISTS idx_tickets_status ON public.tickets(status);
CREATE INDEX IF NOT EXISTS idx_comments_ticket ON public.ticket_comments(ticket_id);
CREATE INDEX IF NOT EXISTS idx_attachments_ticket ON public.ticket_attachments(ticket_id);
CREATE INDEX IF NOT EXISTS idx_maintenance_asset ON public.maintenance_records(asset_id);
CREATE INDEX IF NOT EXISTS idx_notifications_user ON public.notifications(user_id, is_read);
CREATE INDEX IF NOT EXISTS idx_audit_logs_created ON public.audit_logs(created_at DESC);

-- Permissões explícitas de tabela para PostgREST (acesso efetivo sempre restringido por RLS)
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO authenticated, service_role;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO authenticated, service_role;

-- Backfill idempotente: garante perfil PENDENTE para contas já existentes em auth.users
INSERT INTO public.profiles (id, full_name, email, sector, role, status)
SELECT
    u.id,
    COALESCE(
        NULLIF(TRIM(u.raw_user_meta_data->>'full_name'), ''),
        NULLIF(split_part(COALESCE(u.email, ''), '@', 1), ''),
        'Usuário STI'
    ),
    COALESCE(NULLIF(LOWER(TRIM(u.email)), ''), u.id::TEXT || '@local.invalid'),
    COALESCE(NULLIF(TRIM(u.raw_user_meta_data->>'sector'), ''), 'Não informado'),
    'USUARIO',
    'PENDENTE'
FROM auth.users u
WHERE NOT EXISTS (
    SELECT 1 FROM public.profiles p
    WHERE p.id = u.id OR LOWER(p.email) = LOWER(COALESCE(u.email, ''))
)
ON CONFLICT (id) DO NOTHING;

-- Atualiza imediatamente o cache de schema do PostgREST para evitar HTTP 404 (PGRST205)
NOTIFY pgrst, 'reload schema';
