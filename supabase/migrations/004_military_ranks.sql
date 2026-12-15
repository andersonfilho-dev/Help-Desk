-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 004: Patentes Militares + Fila Mesclada (Prioridade + Hierarquia)
--                com Precedência Absoluta para o 01 (TC) e 02 (MAJ)
-- ============================================================================
-- 100% idempotente e não destrutiva para o banco wjinwbdffiygedehzifl.
--
-- REGRA OFICIAL DA FILA:
--   1) 01 (TC — Tenente-Coronel): passa na frente de TODOS (score 1010..1040).
--   2) 02 (MAJ — Major): passa na frente de TODOS os demais, logo após o 01 (score 910..940).
--   3) Demais patentes: fila MESCLADA = peso da prioridade do chamado
--      (Crítica=320, Alta=240, Média=160, Baixa=80) + nível hierárquico da patente (10..190).

-- 1. Tabela de referência de patentes do Exército Brasileiro (+ Civil)
CREATE TABLE IF NOT EXISTS public.military_ranks (
    code TEXT PRIMARY KEY,
    label TEXT NOT NULL,
    category TEXT NOT NULL,
    rank_level INTEGER NOT NULL,
    is_command_priority BOOLEAN NOT NULL DEFAULT FALSE
);

INSERT INTO public.military_ranks (code, label, category, rank_level, is_command_priority)
VALUES
    ('TC',      'Tenente-Coronel (01)',          'Comando — 01 e 02 (Prioridade Máxima)', 150, TRUE),
    ('MAJ',     'Major (02)',                    'Comando — 01 e 02 (Prioridade Máxima)', 140, TRUE),
    ('GEN EX',  'General de Exército',           'Oficiais-Generais e Coronel',           190, FALSE),
    ('GEN DIV', 'General de Divisão',            'Oficiais-Generais e Coronel',           180, FALSE),
    ('GEN BDA', 'General de Brigada',            'Oficiais-Generais e Coronel',           170, FALSE),
    ('CEL',     'Coronel',                       'Oficiais-Generais e Coronel',           160, FALSE),
    ('CAP',     'Capitão',                       'Oficiais Intermediários e Subalternos', 120, FALSE),
    ('1º TEN',  '1º Tenente',                    'Oficiais Intermediários e Subalternos', 110, FALSE),
    ('2º TEN',  '2º Tenente',                    'Oficiais Intermediários e Subalternos', 100, FALSE),
    ('ASP',     'Aspirante-a-Oficial',           'Oficiais Intermediários e Subalternos',  90, FALSE),
    ('ST',      'Subtenente',                    'Subtenentes e Sargentos',                80, FALSE),
    ('1º SGT',  '1º Sargento',                   'Subtenentes e Sargentos',                70, FALSE),
    ('2º SGT',  '2º Sargento',                   'Subtenentes e Sargentos',                60, FALSE),
    ('3º SGT',  '3º Sargento',                   'Subtenentes e Sargentos',                50, FALSE),
    ('CB',      'Cabo',                          'Cabos e Soldados',                       40, FALSE),
    ('SD EP',   'Soldado (Efetivo Profissional)','Cabos e Soldados',                       30, FALSE),
    ('SD EV',   'Soldado (Efetivo Variável)',    'Cabos e Soldados',                       20, FALSE),
    ('CIVIL',   'Servidor Civil / Colaborador',  'Civil',                                  10, FALSE)
ON CONFLICT (code) DO UPDATE SET
    label = EXCLUDED.label,
    category = EXCLUDED.category,
    rank_level = EXCLUDED.rank_level,
    is_command_priority = EXCLUDED.is_command_priority;

ALTER TABLE public.military_ranks ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS military_ranks_select_all ON public.military_ranks;
CREATE POLICY military_ranks_select_all ON public.military_ranks
    FOR SELECT USING (TRUE);

GRANT SELECT ON public.military_ranks TO anon, authenticated, service_role;

-- 2. Funções puras de normalização, peso hierárquico e score mesclado da fila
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
        ELSE 20
    END;
$$;

CREATE OR REPLACE FUNCTION public.compute_ticket_queue_score(
    p_rank_code TEXT,
    p_priority TEXT
)
RETURNS INTEGER
LANGUAGE plpgsql
IMMUTABLE
AS $$
DECLARE
    v_rank TEXT := public.normalize_rank_code(p_rank_code);
    v_prio TEXT := LOWER(TRIM(COALESCE(p_priority, 'media')));
    v_prio_bonus INTEGER;
    v_prio_weight INTEGER;
BEGIN
    v_prio_bonus := CASE
        WHEN v_prio IN ('critica', 'crítica') THEN 40
        WHEN v_prio = 'alta' THEN 30
        WHEN v_prio IN ('media', 'média') THEN 20
        ELSE 10
    END;

    -- SOMENTE 01 (TC) e 02 (MAJ) passam na frente de quem for
    IF v_rank = 'TC' THEN
        RETURN 1000 + v_prio_bonus;
    ELSIF v_rank = 'MAJ' THEN
        RETURN 900 + v_prio_bonus;
    END IF;

    -- Demais patentes: mescla prioridade técnica do chamado + hierarquia militar
    v_prio_weight := CASE
        WHEN v_prio IN ('critica', 'crítica') THEN 320
        WHEN v_prio = 'alta' THEN 240
        WHEN v_prio IN ('media', 'média') THEN 160
        ELSE 80
    END;

    RETURN v_prio_weight + public.military_rank_level(v_rank);
END;
$$;

-- 3. Colunas de patente e pontuação da fila em public.profiles e public.tickets
ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS rank_code TEXT NOT NULL DEFAULT 'SD EV';

ALTER TABLE public.profiles
    ADD COLUMN IF NOT EXISTS rank_level INTEGER NOT NULL DEFAULT 20;

ALTER TABLE public.tickets
    ADD COLUMN IF NOT EXISTS requester_rank_code TEXT NOT NULL DEFAULT 'SD EV';

ALTER TABLE public.tickets
    ADD COLUMN IF NOT EXISTS requester_rank_level INTEGER NOT NULL DEFAULT 20;

ALTER TABLE public.tickets
    ADD COLUMN IF NOT EXISTS queue_score INTEGER NOT NULL DEFAULT 180;

-- Normaliza e recalcula dados já existentes
UPDATE public.profiles
SET rank_code = public.normalize_rank_code(rank_code),
    rank_level = public.military_rank_level(rank_code);

UPDATE public.tickets t
SET requester_rank_code = COALESCE(p.rank_code, public.normalize_rank_code(t.requester_rank_code)),
    requester_rank_level = COALESCE(p.rank_level, public.military_rank_level(t.requester_rank_code))
FROM public.profiles p
WHERE t.requester_auth_id = p.id;

UPDATE public.tickets
SET queue_score = public.compute_ticket_queue_score(requester_rank_code, priority);

-- 4. Trigger em public.profiles: deriva rank_level no servidor e protege patente após aprovação
CREATE OR REPLACE FUNCTION public.trg_fn_sync_profile_rank()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    NEW.rank_code := public.normalize_rank_code(NEW.rank_code);
    NEW.rank_level := public.military_rank_level(NEW.rank_code);

    IF TG_OP = 'UPDATE'
       AND current_setting('request.jwt.claim.role', true) = 'authenticated'
       AND COALESCE(current_setting('app.allow_admin_profile_update', true), '') <> 'true'
       AND OLD.status = 'APROVADO'
       AND NEW.rank_code IS DISTINCT FROM OLD.rank_code THEN
        RAISE EXCEPTION 'Alteracao de patente apos aprovacao requer autorizacao administrativa da STI.'
            USING ERRCODE = '42501';
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_sync_profile_rank ON public.profiles;
CREATE TRIGGER trg_sync_profile_rank
    BEFORE INSERT OR UPDATE ON public.profiles
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_sync_profile_rank();

-- 5. Trigger de cadastro (auth.users -> public.profiles) gravando a patente informada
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
    v_rank_code TEXT;
    v_rank_level INTEGER;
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
    v_rank_code := public.normalize_rank_code(NEW.raw_user_meta_data->>'rank_code');
    v_rank_level := public.military_rank_level(v_rank_code);

    BEGIN
        INSERT INTO public.profiles (id, full_name, email, sector, rank_code, rank_level, role, status)
        VALUES (NEW.id, v_name, v_email, v_sector, v_rank_code, v_rank_level, 'USUARIO', 'PENDENTE')
        ON CONFLICT (id) DO UPDATE SET
            full_name = EXCLUDED.full_name,
            sector = EXCLUDED.sector,
            rank_code = EXCLUDED.rank_code,
            rank_level = EXCLUDED.rank_level,
            updated_at = NOW();
    EXCEPTION
        WHEN unique_violation THEN
            UPDATE public.profiles
            SET full_name = COALESCE(NULLIF(full_name, ''), v_name),
                sector = COALESCE(NULLIF(sector, ''), v_sector),
                rank_code = v_rank_code,
                rank_level = v_rank_level,
                updated_at = NOW()
            WHERE LOWER(email) = v_email;
        WHEN OTHERS THEN
            RAISE WARNING 'handle_new_auth_user_mobile falhou para %: %', NEW.id, SQLERRM;
    END;

    RETURN NEW;
END;
$$;

-- 6. Trigger em public.tickets: carimba patente, aplica prioridade 01 (TC) / 02 (MAJ) e calcula queue_score
CREATE OR REPLACE FUNCTION public.trg_fn_stamp_ticket_rank()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_profile_rank TEXT;
    v_profile_level INTEGER;
BEGIN
    IF TG_OP = 'INSERT' AND NEW.requester_auth_id IS NOT NULL THEN
        SELECT rank_code, rank_level
        INTO v_profile_rank, v_profile_level
        FROM public.profiles
        WHERE id = NEW.requester_auth_id
        LIMIT 1;
    END IF;

    NEW.requester_rank_code := COALESCE(v_profile_rank, public.normalize_rank_code(NEW.requester_rank_code));
    NEW.requester_rank_level := COALESCE(v_profile_level, public.military_rank_level(NEW.requester_rank_code));

    -- Somente 01 (TC) e 02 (MAJ) recebem elevação automática para prioridade Alta (se aberta como Baixa/Média)
    IF NEW.requester_rank_code IN ('TC', 'MAJ')
       AND LOWER(COALESCE(NEW.priority, 'media')) IN ('baixa', 'media', 'média') THEN
        NEW.priority := 'Alta';
    END IF;

    NEW.queue_score := public.compute_ticket_queue_score(NEW.requester_rank_code, NEW.priority);

    RETURN NEW;
EXCEPTION
    WHEN OTHERS THEN
        RAISE WARNING 'trg_fn_stamp_ticket_rank: %', SQLERRM;
        RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_stamp_ticket_rank ON public.tickets;
CREATE TRIGGER trg_stamp_ticket_rank
    BEFORE INSERT OR UPDATE OF priority, requester_rank_code, requester_rank_level ON public.tickets
    FOR EACH ROW
    EXECUTE FUNCTION public.trg_fn_stamp_ticket_rank();

-- 7. Atualiza notificação de novo chamado destacando 01 (TC) e 02 (MAJ)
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
    v_rank TEXT;
BEGIN
    v_proto := COALESCE(NULLIF(TRIM(NEW.protocol), ''), 'STI-' || UPPER(LEFT(NEW.id::TEXT, 6)));
    v_priority := COALESCE(NULLIF(TRIM(NEW.priority), ''), 'Media');
    v_rank := public.normalize_rank_code(NEW.requester_rank_code);

    v_title := CASE
        WHEN v_rank = 'TC' THEN '[PRIORIDADE 01 • TC] Chamado ' || v_proto
        WHEN v_rank = 'MAJ' THEN '[PRIORIDADE 02 • MAJ] Chamado ' || v_proto
        WHEN LOWER(v_priority) IN ('critica', 'crítica') THEN 'Chamado CRÍTICO (' || v_rank || '): ' || v_proto
        WHEN LOWER(v_priority) = 'alta' THEN 'Chamado Alta (' || v_rank || '): ' || v_proto
        ELSE 'Novo chamado (' || v_rank || '): ' || v_proto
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
            COALESCE(NEW.title, 'Sem título') || ' • ' || v_rank || ' ' || COALESCE(NEW.requester_name, 'Usuário') || ' (' || COALESCE(NEW.sector, 'Setor') || ').',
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

-- 8. RPC Administrativa para alterar patente de usuário e recalcular fila dos chamados abertos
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
    v_new_level := public.military_rank_level(v_normalized_rank);

    PERFORM set_config('app.allow_admin_profile_update', 'true', true);

    UPDATE public.profiles
    SET rank_code = v_normalized_rank,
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
            'Patente de ' || v_target.email || ' alterada de ' || COALESCE(v_target.rank_code, '-') || ' para ' || v_normalized_rank
        );
    EXCEPTION
        WHEN OTHERS THEN
            RAISE WARNING 'audit_logs CHANGE_RANK: %', SQLERRM;
    END;

    PERFORM public.enqueue_notification(
        p_target_user_id,
        'Patente atualizada pela STI',
        'Sua patente cadastrada foi atualizada para ' || v_normalized_rank || '.',
        'ROLE_CHANGED',
        p_target_user_id::TEXT
    );

    RETURN jsonb_build_object('ok', TRUE, 'rank_code', v_normalized_rank, 'rank_level', v_new_level);
END;
$$;

REVOKE ALL ON FUNCTION public.admin_update_user_rank(UUID, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.admin_update_user_rank(UUID, TEXT) TO authenticated, service_role;

-- 9. Índices para consulta e ordenação rápida da fila mesclada
CREATE INDEX IF NOT EXISTS idx_tickets_queue_score_opened
    ON public.tickets (queue_score DESC, opened_at DESC);

CREATE INDEX IF NOT EXISTS idx_profiles_rank_level
    ON public.profiles (rank_level DESC);

NOTIFY pgrst, 'reload schema';
