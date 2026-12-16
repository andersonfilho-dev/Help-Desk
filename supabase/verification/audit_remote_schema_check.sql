-- ============================================================================
-- HELP DESK — 4º DSup
-- Script SOMENTE LEITURA de Verificação do Banco Remoto (wjinwbdffiygedehzifl)
-- Execute no SQL Editor do Supabase para auditar o estado real de produção.
-- ============================================================================

-- 1. Tabelas e status de RLS no schema public
SELECT
    n.nspname AS schema_name,
    c.relname AS table_name,
    c.relrowsecurity AS rls_enabled,
    c.relforcerowsecurity AS rls_forced
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND c.relkind = 'r'
ORDER BY c.relname;

-- 2. Políticas RLS ativas em public e storage.objects
SELECT
    schemaname,
    tablename,
    policyname,
    permissive,
    roles,
    cmd,
    qual,
    with_check
FROM pg_policies
WHERE schemaname IN ('public', 'storage')
ORDER BY schemaname, tablename, policyname;

-- 3. Funções SECURITY DEFINER e funções administrativas/críticas
SELECT
    n.nspname AS schema_name,
    p.proname AS function_name,
    pg_get_function_identity_arguments(p.oid) AS args,
    p.prosecdef AS security_definer,
    p.proconfig AS config
FROM pg_proc p
JOIN pg_namespace n ON n.oid = p.pronamespace
WHERE n.nspname = 'public'
  AND p.proname IN (
      'admin_manage_user',
      'admin_update_user_rank',
      'admin_manage_sector',
      'admin_toggle_rank',
      'admin_publish_app_release',
      'send_admin_notification',
      'update_own_profile',
      'prevent_profile_privilege_escalation',
      'trg_fn_enforce_ticket_insert_security',
      'trg_fn_enforce_ticket_update_security',
      'trg_fn_enforce_user_device_security',
      'trg_fn_enqueue_push_outbox',
      'claim_pending_push_outbox',
      'mark_notification_opened',
      'generate_unique_ticket_protocol'
  )
ORDER BY p.proname;

-- 4. Triggers ativos nas tabelas críticas
SELECT
    event_object_table AS table_name,
    trigger_name,
    action_timing,
    event_manipulation,
    action_statement
FROM information_schema.triggers
WHERE event_object_schema = 'public'
  AND event_object_table IN ('profiles', 'user_devices', 'tickets', 'ticket_comments', 'notifications')
ORDER BY event_object_table, trigger_name;

-- 5. Verificação de colunas obrigatórias em public.tickets e public.user_devices
SELECT
    table_name,
    column_name,
    data_type,
    is_nullable,
    column_default
FROM information_schema.columns
WHERE table_schema = 'public'
  AND (
      (table_name = 'tickets' AND column_name IN ('protocol', 'location', 'requester_auth_id', 'assigned_technician_auth_id', 'queue_score'))
      OR (table_name = 'user_devices' AND column_name IN ('id', 'user_id', 'installation_uuid', 'fcm_token', 'is_revoked', 'last_seen_at'))
  )
ORDER BY table_name, column_name;

-- 6. Saúde da fila push e dispositivos FCM ativos
SELECT
    COUNT(*) FILTER (WHERE is_revoked = FALSE AND fcm_token IS NOT NULL AND fcm_token <> '') AS active_fcm_devices,
    COUNT(*) FILTER (WHERE is_revoked = TRUE AND fcm_token IS NOT NULL) AS revoked_with_stale_token
FROM public.user_devices;
