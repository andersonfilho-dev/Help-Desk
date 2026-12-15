-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 005: Identificação Funcional (Vínculo + Posto/Graduação + Nome de Guerra)
--                e Catálogos Administráveis (Setores e Postos/Graduações)
-- ============================================================================
-- 100% idempotente e não destrutiva para o banco wjinwbdffiygedehzifl.
-- Compatível com tabelas legadas com id INTEGER ou UUID (usa ::TEXT).

-- 1. Evolução de public.profiles com vínculo, nome de guerra e aceite de termos
ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS bond_type TEXT NOT NULL DEFAULT 'MILITAR';

ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS war_name TEXT NOT NULL DEFAULT '';

ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS terms_accepted_at TIMESTAMPTZ;

-- 2. Evolução do catálogo public.military_ranks (Oficiais, Praças e Vínculos Civis)
CREATE TABLE IF NOT EXISTS public.military_ranks (
    code TEXT PRIMARY KEY,
    label TEXT NOT NULL,
    category TEXT NOT NULL,
    rank_level INTEGER NOT NULL,
    is_command_priority BOOLEAN NOT NULL DEFAULT FALSE
);

ALTER TABLE public.military_ranks
    ADD COLUMN IF NOT EXISTS short_title TEXT NOT NULL DEFAULT '';

ALTER TABLE public.military_ranks
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE public.military_ranks
    ADD COLUMN IF NOT EXISTS sort_order INTEGER NOT NULL DEFAULT 100;

INSERT INTO public.military_ranks (code, label, short_title, category, rank_level, is_command_priority, is_active, sort_order)
VALUES
    ('GEN EX',  'General de Exército',            'Gen Ex',  'Oficiais',       190, FALSE, TRUE,  10),
    ('GEN DIV', 'General de Divisão',             'Gen Div', 'Oficiais',       180, FALSE, TRUE,  20),
    ('GEN BDA', 'General de Brigada',             'Gen Bda', 'Oficiais',       170, FALSE, TRUE,  30),
    ('CEL',     'Coronel',                        'Cel',     'Oficiais',       160, FALSE, TRUE,  40),
    ('TC',      'Tenente-Coronel',                'TC',      'Oficiais',       150, TRUE,  TRUE,  50),
    ('MAJ',     'Major',                          'Maj',     'Oficiais',       140, TRUE,  TRUE,  60),
    ('CAP',     'Capitão',                        'Cap',     'Oficiais',       120, FALSE, TRUE,  70),
    ('1º TEN',  '1º Tenente',                     '1º Ten',  'Oficiais',       110, FALSE, TRUE,  80),
    ('2º TEN',  '2º Tenente',                     '2º Ten',  'Oficiais',       100, FALSE, TRUE,  90),
    ('ASP',     'Aspirante-a-Oficial',            'Asp',     'Oficiais',        90, FALSE, TRUE, 100),
    ('ST',      'Subtenente',                     'ST',      'Praças',          80, FALSE, TRUE, 110),
    ('1º SGT',  '1º Sargento',                    '1º Sgt',  'Praças',          70, FALSE, TRUE, 120),
    ('2º SGT',  '2º Sargento',                    '2º Sgt',  'Praças',          60, FALSE, TRUE, 130),
    ('3º SGT',  '3º Sargento',                    '3º Sgt',  'Praças',          50, FALSE, TRUE, 140),
    ('CB',      'Cabo',                           'Cb',      'Praças',          40, FALSE, TRUE, 150),
    ('SD EP',   'Soldado (Efetivo Profissional)', 'Sd',      'Praças',          30, FALSE, TRUE, 160),
    ('SD EV',   'Soldado (Efetivo Variável)',     'Sd',      'Praças',          20, FALSE, TRUE, 170),
    ('CIVIL',   'Servidor Civil',                 'SC',      'Vínculo Civil',   10, FALSE, TRUE, 180),
    ('TERC',    'Terceirizado',                   'Terc.',   'Vínculo Civil',    5, FALSE, TRUE, 190)
ON CONFLICT (code) DO UPDATE SET
    label = EXCLUDED.label,
    short_title = EXCLUDED.short_title,
    category = EXCLUDED.category,
    rank_level = EXCLUDED.rank_level,
    is_command_priority = EXCLUDED.is_command_priority,
    sort_order = EXCLUDED.sort_order;

ALTER TABLE public.military_ranks ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS military_ranks_select_all ON public.military_ranks;
CREATE POLICY military_ranks_select_all ON public.military_ranks
    FOR SELECT USING (TRUE);

GRANT SELECT ON public.military_ranks TO anon, authenticated, service_role;

-- 3. Catálogo de setores administrável (compatível com public.sectors existente)
CREATE TABLE IF NOT EXISTS public.sectors (
    id BIGSERIAL PRIMARY KEY,
    name TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE public.sectors
    ADD COLUMN IF NOT EXISTS name TEXT;

ALTER TABLE public.sectors
    ADD COLUMN IF NOT EXISTS is_active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE public.sectors
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

INSERT INTO public.sectors (name)
SELECT v.name
FROM (
    VALUES
        ('STI — Tecnologia da Informação'),
        ('Comando / Subcomando'),
        ('1ª Seção — Pessoal (S1)'),
        ('2ª Seção — Inteligência (S2)'),
        ('3ª Seção — Operações (S3)'),
        ('4ª Seção — Logística / Suprimento (S4)'),
        ('SALC — Aquisições e Licitações'),
        ('Fiscalização Administrativa'),
        ('Tesouraria / Contabilidade'),
        ('Almoxarifado / Depósitos'),
        ('Seção de Saúde'),
        ('Outro Setor')
) AS v(name)
WHERE NOT EXISTS (
    SELECT 1 FROM public.sectors s
    WHERE LOWER(TRIM(COALESCE(s.name, ''))) = LOWER(TRIM(v.name))
);

ALTER TABLE public.sectors ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS sectors_select_public ON public.sectors;
CREATE POLICY sectors_select_public ON public.sectors
    FOR SELECT USING (TRUE);

GRANT SELECT ON public.sectors TO anon, authenticated, service_role;

-- 4. Atualização das funções de normalização e nível (incluindo TERCEIRIZADO)
CREATE OR REPLACE FUNCTION public.normalize_bond_type(p_bond TEXT, p_rank_code TEXT DEFAULT NULL)
RETURNS TEXT
LANGUAGE plpgsql
IMMUTABLE
AS $$
DECLARE
    v_clean TEXT := UPPER(TRIM(COALESCE(p_bond, '')));
    v_rank TEXT := UPPER(TRIM(COALESCE(p_rank_code, '')));
BEGIN
    RETURN CASE
        WHEN v_clean IN ('MILITAR', 'MIL') THEN 'MILITAR'
        WHEN v_clean IN ('SERVIDOR_CIVIL', 'SERVIDOR CIVIL', 'CIVIL', 'SC') THEN 'SERVIDOR_CIVIL'
        WHEN v_clean IN ('TERCEIRIZADO', 'TERC', 'PRESTADOR') THEN 'TERCEIRIZADO'
        WHEN v_rank IN ('CIVIL', 'SC', 'SERVIDOR CIVIL') THEN 'SERVIDOR_CIVIL'
        WHEN v_rank IN ('TERC', 'TERCEIRIZADO') THEN 'TERCEIRIZADO'
        ELSE 'MILITAR'
    END;
END;
$$;

CREATE OR REPLACE FUNCTION public.normalize_rank_code(p_code TEXT)
RETURNS TEXT
LANGUAGE plpgsql
IMMUTABLE
AS $$
DECLARE
    v_clean TEXT := UPPER(TRIM(COALESCE(p_code, '')));
BEGIN
    v_clean := REPLACE(REPLACE(v_clean, '°', 'º'), '  ', ' ');
    RETURN CASE
        WHEN v_clean IN ('GEN EX', 'GEN_EX', 'GENERAL DE EXERCITO', 'GENERAL DE EXÉRCITO') THEN 'GEN EX'
        WHEN v_clean IN ('GEN DIV', 'GEN_DIV', 'GENERAL DE DIVISAO', 'GENERAL DE DIVISÃO') THEN 'GEN DIV'
        WHEN v_clean IN ('GEN BDA', 'GEN_BDA', 'GENERAL DE BRIGADA') THEN 'GEN BDA'
        WHEN v_clean IN ('CEL', 'CORONEL') THEN 'CEL'
        WHEN v_clean IN ('TC', '01', 'TEN CEL', 'TEN-CEL', 'TENENTE CORONEL', 'TENENTE-CORONEL') THEN 'TC'
        WHEN v_clean IN ('MAJ', '02', 'MAJOR') THEN 'MAJ'
        WHEN v_clean IN ('CAP', 'CAPITAO', 'CAPITÃO') THEN 'CAP'
        WHEN v_clean IN ('1º TEN', '1 TEN', '1TEN', '1º TENENTE', '1 TENENTE') THEN '1º TEN'
        WHEN v_clean IN ('2º TEN', '2 TEN', '2TEN', 'TEN', '2º TENENTE', '2 TENENTE') THEN '2º TEN'
        WHEN v_clean IN ('ASP', 'ASPIRANTE', 'ASP OF', 'ASPIRANTE-A-OFICIAL') THEN 'ASP'
        WHEN v_clean IN ('ST', 'SUBTEN', 'SUB TEN', 'SUBTENENTE') THEN 'ST'
        WHEN v_clean IN ('1º SGT', '1 SGT', '1SGT', '1º SARGENTO', '1 SARGENTO') THEN '1º SGT'
        WHEN v_clean IN ('2º SGT', '2 SGT', '2SGT', '2º SARGENTO', '2 SARGENTO') THEN '2º SGT'
        WHEN v_clean IN ('3º SGT', '3 SGT', '3SGT', 'SGT', '3º SARGENTO', '3 SARGENTO') THEN '3º SGT'
        WHEN v_clean IN ('CB', 'CABO') THEN 'CB'
        WHEN v_clean IN ('SD EP', 'SD_EP', 'SD', 'SOLDADO EP', 'SOLDADO') THEN 'SD EP'
        WHEN v_clean IN ('SD EV', 'SD_EV', 'SOLDADO EV') THEN 'SD EV'
        WHEN v_clean IN ('CIVIL', 'SC', 'SERVIDOR CIVIL') THEN 'CIVIL'
        WHEN v_clean IN ('TERC', 'TERCEIRIZADO') THEN 'TERC'
        ELSE 'SD EV'
    END;
END;
$$;

CREATE OR REPLACE FUNCTION public.military_rank_level(p_code TEXT)
RETURNS INTEGER
LANGUAGE sql
IMMUTABLE
AS $$
    SELECT CASE public.normalize_rank_code(p_code)
        WHEN 'GEN EX'  THEN 190
        WHEN 'GEN DIV' THEN 180
        WHEN 'GEN BDA' THEN 170
        WHEN 'CEL'     THEN 160
        WHEN 'TC'      THEN 150
        WHEN 'MAJ'     THEN 140
        WHEN 'CAP'     THEN 120
        WHEN '1º TEN'  THEN 110
        WHEN '2º TEN'  THEN 100
        WHEN 'ASP'     THEN 90
        WHEN 'ST'      THEN 80
        WHEN '1º SGT'  THEN 70
        WHEN '2º SGT'  THEN 60
        WHEN '3º SGT'  THEN 50
        WHEN 'CB'      THEN 40
        WHEN 'SD EP'   THEN 30
        WHEN 'SD EV'   THEN 20
        WHEN 'CIVIL'   THEN 10
        WHEN 'TERC'    THEN 5
        ELSE 20
    END;
$$;

-- 5. Trigger em public.profiles normalizando vínculo, patente e nome de guerra
CREATE OR REPLACE FUNCTION public.trg_fn_sync_profile_rank()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    NEW.bond_type := public.normalize_bond_type(NEW.bond_type, NEW.rank_code);

    IF NEW.bond_type = 'SERVIDOR_CIVIL' THEN
        NEW.rank_code := 'CIVIL';
    ELSIF NEW.bond_type = 'TERCEIRIZADO' THEN
        NEW.rank_code := 'TERC';
    ELSE
        NEW.rank_code := public.normalize_rank_code(NEW.rank_code);
    END IF;

    NEW.rank_level := public.military_rank_level(NEW.rank_code);
    NEW.war_name := TRIM(COALESCE(NEW.war_name, ''));

    IF TG_OP = 'UPDATE'
       AND current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND COALESCE(current_setting('app.allow_admin_profile_update', true), '') <> 'true'
       AND OLD.status = 'APROVADO'
       AND (NEW.rank_code IS DISTINCT FROM OLD.rank_code OR NEW.bond_type IS DISTINCT FROM OLD.bond_type) THEN
        RAISE EXCEPTION 'Alteracao de patente ou vinculo apos aprovacao requer autorizacao administrativa da STI.'
            USING ERRCODE = '42501';
    END IF;

    RETURN NEW;
END;
$$;

-- 6. Trigger de cadastro (auth.users -> public.profiles) gravando vínculo, patente e nome de guerra
CREATE OR REPLACE FUNCTION public.handle_new_auth_user_mobile()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_email TEXT;
    v_name TEXT;
    v_war_name TEXT;
    v_sector TEXT;
    v_bond_type TEXT;
    v_rank_code TEXT;
    v_rank_level INTEGER;
    v_terms_at TIMESTAMPTZ;
BEGIN
    v_email := COALESCE(NULLIF(LOWER(TRIM(NEW.email)), ''), NEW.id::TEXT || '@local.invalid');
    v_name := COALESCE(
        NULLIF(TRIM(NEW.raw_user_meta_data->>'full_name'), ''),
        NULLIF(split_part(v_email, '@', 1), ''),
        'Usuário STI'
    );
    v_war_name := TRIM(COALESCE(NEW.raw_user_meta_data->>'war_name', ''));
    v_sector := COALESCE(
        NULLIF(TRIM(NEW.raw_user_meta_data->>'sector'), ''),
        'Não informado'
    );
    v_bond_type := public.normalize_bond_type(
        NEW.raw_user_meta_data->>'bond_type',
        NEW.raw_user_meta_data->>'rank_code'
    );

    IF v_bond_type = 'SERVIDOR_CIVIL' THEN
        v_rank_code := 'CIVIL';
    ELSIF v_bond_type = 'TERCEIRIZADO' THEN
        v_rank_code := 'TERC';
    ELSE
        v_rank_code := public.normalize_rank_code(NEW.raw_user_meta_data->>'rank_code');
    END IF;

    v_rank_level := public.military_rank_level(v_rank_code);
    v_terms_at := CASE
        WHEN COALESCE(NEW.raw_user_meta_data->>'terms_accepted', '') IN ('true', '1', 'sim') THEN NOW()
        ELSE NULL
    END;

    BEGIN
        INSERT INTO public.profiles (
            id, full_name, war_name, bond_type, email, sector, rank_code, rank_level, role, status, terms_accepted_at
        )
        VALUES (
            NEW.id, v_name, v_war_name, v_bond_type, v_email, v_sector, v_rank_code, v_rank_level, 'USUARIO', 'PENDENTE', v_terms_at
        )
        ON CONFLICT (id) DO UPDATE SET
            full_name = EXCLUDED.full_name,
            war_name = EXCLUDED.war_name,
            bond_type = EXCLUDED.bond_type,
            sector = EXCLUDED.sector,
            rank_code = EXCLUDED.rank_code,
            rank_level = EXCLUDED.rank_level,
            terms_accepted_at = COALESCE(EXCLUDED.terms_accepted_at, public.profiles.terms_accepted_at),
            updated_at = NOW();
    EXCEPTION
        WHEN unique_violation THEN
            UPDATE public.profiles
            SET full_name = COALESCE(NULLIF(full_name, ''), v_name),
                war_name = COALESCE(NULLIF(war_name, ''), v_war_name),
                bond_type = v_bond_type,
                sector = COALESCE(NULLIF(sector, ''), v_sector),
                rank_code = v_rank_code,
                rank_level = v_rank_level,
                terms_accepted_at = COALESCE(v_terms_at, terms_accepted_at),
                updated_at = NOW()
            WHERE LOWER(email) = v_email;
        WHEN OTHERS THEN
            RAISE WARNING 'handle_new_auth_user_mobile falhou para %: %', NEW.id, SQLERRM;
    END;

    RETURN NEW;
END;
$$;

-- 7. Atualiza notificação de novo cadastro para exibir patente + nome de guerra
CREATE OR REPLACE FUNCTION public.trg_fn_notify_new_registration()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_admin_id UUID;
    v_display TEXT;
BEGIN
    IF UPPER(TRIM(COALESCE(NEW.status, ''))) = 'PENDENTE' THEN
        v_display := CASE
            WHEN NEW.bond_type = 'MILITAR' AND NULLIF(TRIM(NEW.war_name), '') IS NOT NULL
                THEN NEW.rank_code || ' ' || TRIM(NEW.war_name) || ' (' || COALESCE(NULLIF(TRIM(NEW.full_name), ''), NEW.email) || ')'
            ELSE COALESCE(NULLIF(TRIM(NEW.full_name), ''), NEW.email)
        END;

        FOR v_admin_id IN
            SELECT id FROM public.profiles
            WHERE status = 'APROVADO'
              AND role IN ('SUPERADMIN', 'ADMINISTRADOR')
              AND id <> NEW.id
        LOOP
            PERFORM public.enqueue_notification(
                v_admin_id,
                'Novo cadastro aguardando aprovação',
                v_display || ' • ' || COALESCE(NULLIF(TRIM(NEW.sector), ''), 'Setor não informado') || ' solicitou acesso ao Help Desk.',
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

-- 8. Atualiza RPC admin_update_user_rank para sincronizar bond_type automaticamente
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
    v_new_bond TEXT;
    v_new_level INTEGER;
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

    v_normalized_rank := public.normalize_rank_code(p_new_rank_code);
    v_new_bond := CASE
        WHEN v_normalized_rank = 'CIVIL' THEN 'SERVIDOR_CIVIL'
        WHEN v_normalized_rank = 'TERC' THEN 'TERCEIRIZADO'
        ELSE 'MILITAR'
    END;
    v_new_level := public.military_rank_level(v_normalized_rank);

    PERFORM set_config('app.allow_admin_profile_update', 'true', true);

    UPDATE public.profiles
    SET bond_type = v_new_bond,
        rank_code = v_normalized_rank,
        rank_level = v_new_level,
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
        'Identificação funcional atualizada',
        'Seu posto/vínculo cadastrado foi atualizado para ' || v_normalized_rank || '.',
        'ROLE_CHANGED',
        p_target_user_id::TEXT
    );

    RETURN jsonb_build_object('ok', TRUE, 'rank_code', v_normalized_rank, 'bond_type', v_new_bond, 'rank_level', v_new_level);
END;
$$;

-- 9. RPC Administrativa para gerenciar Setores (criar, ativar/desativar, remover)
CREATE OR REPLACE FUNCTION public.admin_manage_sector(
    p_action TEXT,
    p_name TEXT DEFAULT NULL,
    p_sector_id TEXT DEFAULT NULL
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_actor public.profiles%ROWTYPE;
    v_action TEXT := UPPER(TRIM(COALESCE(p_action, '')));
    v_clean_name TEXT := TRIM(COALESCE(p_name, ''));
BEGIN
    SELECT * INTO v_actor FROM public.profiles WHERE id = auth.uid() LIMIT 1;

    IF NOT FOUND OR v_actor.status <> 'APROVADO' OR v_actor.role NOT IN ('ADMINISTRADOR', 'SUPERADMIN') THEN
        RAISE EXCEPTION 'Acesso negado: requer ADMINISTRADOR ou SUPERADMIN aprovado.'
            USING ERRCODE = '42501';
    END IF;

    IF v_action = 'CREATE' THEN
        IF LENGTH(v_clean_name) < 2 THEN
            RAISE EXCEPTION 'Informe um nome de setor válido.' USING ERRCODE = '22023';
        END IF;
        IF EXISTS (SELECT 1 FROM public.sectors WHERE LOWER(TRIM(name)) = LOWER(v_clean_name)) THEN
            UPDATE public.sectors SET is_active = TRUE WHERE LOWER(TRIM(name)) = LOWER(v_clean_name);
        ELSE
            INSERT INTO public.sectors (name, is_active) VALUES (v_clean_name, TRUE);
        END IF;
    ELSIF v_action = 'TOGGLE' THEN
        UPDATE public.sectors
        SET is_active = NOT COALESCE(is_active, TRUE)
        WHERE id::TEXT = p_sector_id;
    ELSIF v_action = 'DELETE' THEN
        DELETE FROM public.sectors WHERE id::TEXT = p_sector_id;
    ELSE
        RAISE EXCEPTION 'Ação de setor não suportada: %', v_action USING ERRCODE = '22023';
    END IF;

    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (
            v_actor.id,
            v_actor.email,
            'SECTOR_' || v_action,
            'sector',
            COALESCE(p_sector_id, v_clean_name),
            'Catálogo de setores atualizado (' || v_action || '): ' || COALESCE(NULLIF(v_clean_name, ''), COALESCE(p_sector_id, ''))
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs SECTOR_%: %', v_action, SQLERRM;
    END;

    RETURN jsonb_build_object('ok', TRUE, 'action', v_action);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_manage_sector(TEXT, TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_manage_sector(TEXT, TEXT, TEXT) TO authenticated, service_role;

-- 10. RPC Administrativa para ativar/desativar Postos e Graduações disponíveis no cadastro
CREATE OR REPLACE FUNCTION public.admin_toggle_rank(
    p_rank_code TEXT,
    p_is_active BOOLEAN
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_actor public.profiles%ROWTYPE;
    v_code TEXT := public.normalize_rank_code(p_rank_code);
BEGIN
    SELECT * INTO v_actor FROM public.profiles WHERE id = auth.uid() LIMIT 1;

    IF NOT FOUND OR v_actor.status <> 'APROVADO' OR v_actor.role NOT IN ('ADMINISTRADOR', 'SUPERADMIN') THEN
        RAISE EXCEPTION 'Acesso negado: requer ADMINISTRADOR ou SUPERADMIN aprovado.'
            USING ERRCODE = '42501';
    END IF;

    UPDATE public.military_ranks
    SET is_active = COALESCE(p_is_active, TRUE)
    WHERE code = v_code;

    BEGIN
        INSERT INTO public.audit_logs (actor_auth_id, actor_email, action, entity_type, entity_id, details)
        VALUES (
            v_actor.id,
            v_actor.email,
            'RANK_TOGGLE',
            'military_rank',
            v_code,
            'Patente ' || v_code || CASE WHEN COALESCE(p_is_active, TRUE) THEN ' ativada' ELSE ' ocultada' END || ' no cadastro.'
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs RANK_TOGGLE: %', SQLERRM;
    END;

    RETURN jsonb_build_object('ok', TRUE, 'code', v_code, 'is_active', COALESCE(p_is_active, TRUE));
END;
$$;

REVOKE ALL ON FUNCTION public.admin_toggle_rank(TEXT, BOOLEAN) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_toggle_rank(TEXT, BOOLEAN) TO authenticated, service_role;

NOTIFY pgrst, 'reload schema';
