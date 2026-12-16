-- ============================================================================
-- HELP DESK — 4º DSup (Edição Mobile Android)
-- Migration 012: Bucket de Armazenamento Supabase para APKs de Atualização
-- ============================================================================

INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES (
    'app-releases',
    'app-releases',
    TRUE,
    104857600, -- 100 MB
    ARRAY['application/vnd.android.package-archive', 'application/octet-stream', 'application/zip']
)
ON CONFLICT (id) DO NOTHING;

DROP POLICY IF EXISTS storage_app_releases_select ON storage.objects;
CREATE POLICY storage_app_releases_select ON storage.objects
    FOR SELECT USING (bucket_id = 'app-releases');

DROP POLICY IF EXISTS storage_app_releases_insert ON storage.objects;
CREATE POLICY storage_app_releases_insert ON storage.objects
    FOR INSERT WITH CHECK (
        bucket_id = 'app-releases'
        AND public.is_admin()
    );

DROP POLICY IF EXISTS storage_app_releases_delete ON storage.objects;
CREATE POLICY storage_app_releases_delete ON storage.objects
    FOR DELETE USING (
        bucket_id = 'app-releases'
        AND public.is_admin()
    );

NOTIFY pgrst, 'reload schema';
