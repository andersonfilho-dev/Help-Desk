-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 008: Correção robusta do campo protocol na tabela public.tickets
-- ============================================================================
-- 100% idempotente e não destrutiva.

CREATE SEQUENCE IF NOT EXISTS public.ticket_protocol_seq START 1;
GRANT USAGE, SELECT ON SEQUENCE public.ticket_protocol_seq TO authenticated, service_role;

ALTER TABLE public.tickets
    ADD COLUMN IF NOT EXISTS protocol TEXT;

-- Preenche protocolos nulos ou vazios para evitar violação de not-null constraint
UPDATE public.tickets
SET protocol = 'STI-' || TO_CHAR(COALESCE(opened_at, NOW()), 'YYYY') || '-' || LPAD(nextval('public.ticket_protocol_seq')::TEXT, 4, '0')
WHERE protocol IS NULL OR TRIM(protocol) = '';

ALTER TABLE public.tickets
    ALTER COLUMN protocol SET NOT NULL,
    ALTER COLUMN protocol SET DEFAULT ('STI-' || TO_CHAR(NOW(), 'YYYY') || '-' || LPAD(nextval('public.ticket_protocol_seq')::TEXT, 4, '0'));

NOTIFY pgrst, 'reload schema';
