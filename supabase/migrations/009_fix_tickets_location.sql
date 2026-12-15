-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 009: Garantir coluna location na tabela public.tickets (compatibilidade desktop/mobile)
-- ============================================================================
-- 100% idempotente e não destrutiva.

ALTER TABLE public.tickets
    ADD COLUMN IF NOT EXISTS location TEXT;

UPDATE public.tickets
SET location = COALESCE(sector, 'Não informado')
WHERE location IS NULL OR TRIM(location) = '';

ALTER TABLE public.tickets
    ALTER COLUMN location SET DEFAULT 'Não informado';

NOTIFY pgrst, 'reload schema';
