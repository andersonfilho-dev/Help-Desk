-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 006: Sistema de Atualizações do Aplicativo (Modo de Atualização)
-- ============================================================================
-- 100% idempotente e não destrutiva para o banco wjinwbdffiygedehzifl.

-- 1. Tabela de versões publicadas do aplicativo Android
CREATE TABLE IF NOT EXISTS public.app_releases (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version_code INTEGER NOT NULL,
    version_name TEXT NOT NULL,
    download_url TEXT NOT NULL,
    release_notes TEXT NOT NULL DEFAULT '',
    is_mandatory BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    sha256_checksum TEXT,
    published_by UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
    published_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Garante compatibilidade caso public.app_releases já existisse com esquema anterior
ALTER TABLE public.app_releases
    ADD COLUMN IF NOT EXISTS version_code INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS version_name TEXT NOT NULL DEFAULT '1.0',
    ADD COLUMN IF NOT EXISTS download_url TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS release_notes TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS is_mandatory BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS sha256_checksum TEXT,
    ADD COLUMN IF NOT EXISTS published_by UUID REFERENCES public.profiles(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS published_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

-- Se existia coluna antiga created_at, sincroniza published_at para registros antigos
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'app_releases'
          AND column_name = 'created_at'
    ) THEN
        EXECUTE 'UPDATE public.app_releases SET published_at = COALESCE(created_at, published_at, NOW()) WHERE published_at IS NULL';
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_app_releases_version_code
    ON public.app_releases (version_code DESC, published_at DESC);

ALTER TABLE public.app_releases ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS app_releases_select_public ON public.app_releases;
CREATE POLICY app_releases_select_public ON public.app_releases
    FOR SELECT USING (COALESCE(is_active, TRUE) = TRUE);

GRANT SELECT ON public.app_releases TO anon, authenticated, service_role;
GRANT INSERT, UPDATE, DELETE ON public.app_releases TO service_role;

-- Adiciona app_releases ao Realtime para detecção instantânea de nova versão
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_publication_tables
        WHERE pubname = 'supabase_realtime' AND schemaname = 'public' AND tablename = 'app_releases'
    ) THEN
        ALTER PUBLICATION supabase_realtime ADD TABLE public.app_releases;
    END IF;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'supabase_realtime app_releases check: %', SQLERRM;
END $$;

-- 2. Trigger: ao publicar nova release (via painel ADM ou GitHub Actions),
--    notifica automaticamente TODOS os usuários aprovados com evento APP_UPDATE
--    Remove trigger antigo se existir para evitar notificações duplicadas.
DROP TRIGGER IF EXISTS trg_notify_app_release ON public.app_releases;
DROP TRIGGER IF EXISTS trg_notify_app_release_published ON public.app_releases;

CREATE OR REPLACE FUNCTION public.trg_fn_notify_app_release_published()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_user_id UUID;
    v_title TEXT;
    v_msg TEXT;
BEGIN
    IF COALESCE(NEW.is_active, TRUE) IS NOT TRUE THEN
        RETURN NEW;
    END IF;

    v_title := 'Nova atualização disponível: v' || TRIM(NEW.version_name);
    v_msg := COALESCE(
        NULLIF(TRIM(NEW.release_notes), ''),
        'Toque para abrir o Modo de Atualização e baixar a versão mais recente do HELP DESK — 4º DSup.'
    );

    FOR v_user_id IN
        SELECT id FROM public.profiles
        WHERE status = 'APROVADO'
    LOOP
        PERFORM public.enqueue_notification(
            v_user_id,
            v_title,
            v_msg,
            'APP_UPDATE',
            NEW.version_code::TEXT
        );
    END LOOP;

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_notify_app_release_published: %', SQLERRM;
        RETURN NEW;
END;
$$;

CREATE TRIGGER trg_notify_app_release_published
    AFTER INSERT ON public.app_releases
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_notify_app_release_published();

-- 3. RPC Administrativa segura para publicar uma nova versão pelo painel do app
-- Remove sobrecarga anterior de 5 argumentos para evitar ambiguidade no PostgREST
DROP FUNCTION IF EXISTS public.admin_publish_app_release(INTEGER, TEXT, TEXT, TEXT, BOOLEAN);

CREATE OR REPLACE FUNCTION public.admin_publish_app_release(
    p_version_code INTEGER,
    p_version_name TEXT,
    p_download_url TEXT,
    p_release_notes TEXT DEFAULT '',
    p_is_mandatory BOOLEAN DEFAULT FALSE,
    p_sha256_checksum TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_actor public.profiles%ROWTYPE;
    v_clean_url TEXT := TRIM(COALESCE(p_download_url, ''));
    v_clean_ver TEXT := TRIM(COALESCE(p_version_name, ''));
    v_release_id UUID;
BEGIN
    SELECT * INTO v_actor FROM public.profiles WHERE id = auth.uid() LIMIT 1;

    IF NOT FOUND OR v_actor.status <> 'APROVADO' OR v_actor.role NOT IN ('ADMINISTRADOR', 'SUPERADMIN') THEN
        RAISE EXCEPTION 'Acesso negado: requer ADMINISTRADOR ou SUPERADMIN aprovado.'
            USING ERRCODE = '42501';
    END IF;

    IF p_version_code IS NULL OR p_version_code < 1 THEN
        RAISE EXCEPTION 'Informe um código de versão (versionCode) válido.' USING ERRCODE = '22023';
    END IF;

    IF LENGTH(v_clean_ver) < 1 THEN
        RAISE EXCEPTION 'Informe o nome da versão (ex.: 1.1).' USING ERRCODE = '22023';
    END IF;

    IF LOWER(v_clean_url) NOT LIKE 'https://%' THEN
        RAISE EXCEPTION 'O link da atualização precisa começar com https://.' USING ERRCODE = '22023';
    END IF;

    -- Atualiza se já houver registro com o mesmo version_code; senão insere novo
    SELECT id INTO v_release_id
    FROM public.app_releases
    WHERE version_code = p_version_code
    LIMIT 1;

    IF v_release_id IS NOT NULL THEN
        UPDATE public.app_releases
        SET version_name = v_clean_ver,
            download_url = v_clean_url,
            release_notes = TRIM(COALESCE(p_release_notes, '')),
            is_mandatory = COALESCE(p_is_mandatory, FALSE),
            is_active = TRUE,
            sha256_checksum = NULLIF(TRIM(COALESCE(p_sha256_checksum, '')), ''),
            published_by = v_actor.id,
            published_at = NOW()
        WHERE id = v_release_id;
    ELSE
        INSERT INTO public.app_releases (
            version_code,
            version_name,
            download_url,
            release_notes,
            is_mandatory,
            is_active,
            sha256_checksum,
            published_by,
            published_at
        )
        VALUES (
            p_version_code,
            v_clean_ver,
            v_clean_url,
            TRIM(COALESCE(p_release_notes, '')),
            COALESCE(p_is_mandatory, FALSE),
            TRUE,
            NULLIF(TRIM(COALESCE(p_sha256_checksum, '')), ''),
            v_actor.id,
            NOW()
        )
        RETURNING id INTO v_release_id;
    END IF;

    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (
            v_actor.id,
            v_actor.email,
            'PUBLISH_APP_RELEASE',
            'app_release',
            v_release_id::TEXT,
            'Publicada versão v' || v_clean_ver || ' (build ' || p_version_code || ') — ' || v_clean_url
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs PUBLISH_APP_RELEASE: %', SQLERRM;
    END;

    RETURN jsonb_build_object(
        'ok', TRUE,
        'id', v_release_id,
        'version_code', p_version_code,
        'version_name', v_clean_ver
    );
END;
$$;

REVOKE ALL ON FUNCTION public.admin_publish_app_release(INTEGER, TEXT, TEXT, TEXT, BOOLEAN, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_publish_app_release(INTEGER, TEXT, TEXT, TEXT, BOOLEAN, TEXT) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
