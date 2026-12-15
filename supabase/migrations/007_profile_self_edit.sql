-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 007: Edição Segura do Próprio Perfil (update_own_profile)
-- ============================================================================
-- 100% idempotente e não destrutiva para o banco wjinwbdffiygedehzifl.

CREATE OR REPLACE FUNCTION public.update_own_profile(
    p_full_name TEXT,
    p_war_name TEXT DEFAULT '',
    p_sector TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_current public.profiles%ROWTYPE;
    v_clean_name TEXT := TRIM(COALESCE(p_full_name, ''));
    v_clean_war TEXT := TRIM(COALESCE(p_war_name, ''));
    v_clean_sector TEXT := TRIM(COALESCE(p_sector, ''));
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Sessão inválida. Faça login novamente.' USING ERRCODE = '42501';
    END IF;

    SELECT * INTO v_current FROM public.profiles WHERE id = v_uid LIMIT 1;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Perfil não encontrado.' USING ERRCODE = 'P0002';
    END IF;

    IF v_current.status IN ('REJEITADO', 'SUSPENSO') THEN
        RAISE EXCEPTION 'Conta suspensa ou rejeitada não pode alterar dados cadastrais.'
            USING ERRCODE = '42501';
    END IF;

    IF LENGTH(v_clean_name) < 3 OR LENGTH(v_clean_name) > 120 THEN
        RAISE EXCEPTION 'Informe um nome completo válido (entre 3 e 120 caracteres).'
            USING ERRCODE = '22023';
    END IF;

    IF LENGTH(v_clean_sector) < 2 OR LENGTH(v_clean_sector) > 100 THEN
        RAISE EXCEPTION 'Selecione um setor válido.'
            USING ERRCODE = '22023';
    END IF;

    IF COALESCE(v_current.bond_type, 'MILITAR') = 'MILITAR' AND LENGTH(v_clean_war) < 2 THEN
        RAISE EXCEPTION 'Informe seu nome de guerra (mínimo 2 caracteres).'
            USING ERRCODE = '22023';
    END IF;

    IF LENGTH(v_clean_war) > 40 THEN
        v_clean_war := LEFT(v_clean_war, 40);
    END IF;

    UPDATE public.profiles
    SET full_name = v_clean_name,
        war_name = v_clean_war,
        sector = v_clean_sector,
        updated_at = NOW()
    WHERE id = v_uid;

    -- Sincroniza metadados do usuário no auth.users (best-effort)
    BEGIN
        UPDATE auth.users
        SET raw_user_meta_data = COALESCE(raw_user_meta_data, '{}'::JSONB) || jsonb_build_object(
            'full_name', v_clean_name,
            'war_name', v_clean_war,
            'sector', v_clean_sector
        )
        WHERE id = v_uid;
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'auth.users metadata sync in update_own_profile: %', SQLERRM;
    END;

    -- Registra auditoria (best-effort)
    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (
            v_uid,
            v_current.email,
            'UPDATE_OWN_PROFILE',
            'profile',
            v_uid::TEXT,
            'Atualizou dados pessoais: nome="' || v_clean_name || '", nome_guerra="' || v_clean_war || '", setor="' || v_clean_sector || '"'
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs UPDATE_OWN_PROFILE: %', SQLERRM;
    END;

    RETURN jsonb_build_object(
        'ok', TRUE,
        'id', v_uid,
        'full_name', v_clean_name,
        'war_name', v_clean_war,
        'sector', v_clean_sector
    );
END;
$$;

REVOKE ALL ON FUNCTION public.update_own_profile(TEXT, TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.update_own_profile(TEXT, TEXT, TEXT) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
