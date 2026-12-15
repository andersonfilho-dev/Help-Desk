# Plano de Migração e Mapa de Correspondência — Desktop (Python/Tkinter) → Android (Kotlin/Compose)

## Inventário Real do Banco Supabase (`wjinwbdffiygedehzifl`)
- **16 tabelas existentes preservadas sem remoção:** `users`, `sectors`, `tickets`, `ticket_comments`, `ticket_history`, `ticket_categories`, `priority_levels`, `assets`, `maintenance_records`, `computers`, `user_computers`, `computer_history`, `audit_logs`, `system_settings`, `password_reset_requests`, `user_migration_map`.
- **4 novas tabelas criadas de forma aditiva pela `001_initial_schema.sql`:** `profiles` (integrada ao `auth.users` com trigger exclusivo `on_auth_user_created_mobile_profile`, sem alterar `public.users`), `user_devices`, `ticket_attachments` e `notifications`.
- **Tabelas compartilhadas (`tickets`, `ticket_comments`, `ticket_history`, `assets`, `maintenance_records`, `audit_logs`):** recebem apenas colunas ausentes via `ADD COLUMN IF NOT EXISTS` com valores padrão seguros, preservando registros e tipos de chave (`UUID` ou numérico) do desktop.
- **Operações administrativas server-side:** executadas via RPC `public.admin_manage_user` (`SECURITY DEFINER`, criada pela `002_rls_policies.sql`) com fallback opcional para a Edge Function `admin-manage-user`.

## Mapa de Correspondência Funcional

| Módulo Desktop Original | Módulo Android Nativo | Camada / Responsabilidade |
|---|---|---|
| `sti_console.py` (Login / Cadastro) | `presentation/auth/` | Supabase Auth (`/auth/v1`) + fluxo obrigatório de aprovação pendente |
| `sti_console.py` (Dashboard) | `presentation/dashboard/` | KPIs reais + gráficos Canvas nativos por categoria, status e prioridade |
| `sti_console.py` (Central de Chamados) | `presentation/tickets/` | Lista filtrável, criação, detalhamento, comentários, status, atribuição, solução e anexos |
| `computer_inventory.py` | `presentation/inventory/` | Inventário patrimonial completo (Desktops, Notebooks, Monitores, Impressoras, Rede) |
| `sti_console.py` (Manutenção) | `presentation/maintenance/` | Registro e histórico de manutenções preventivas/corretivas por equipamento |
| `sti_console.py` (Painel Admin) | `presentation/admin/` | Aprovação/rejeição/suspensão, perfis, dispositivos e trilha de auditoria |
| `sti_console.py` (Relatórios) | `presentation/reports/` | Métricas por período/categoria/técnico + exportação CSV e PDF |
| `sti_console.py` (Notificações) | `presentation/notifications/` + `SupabaseRealtimeClient` | Notificações em tempo real via WebSocket Realtime + alertas locais Android |
| Identificação de PC (`computer_inventory.py`) | `core/security/DeviceIdentifierProvider.kt` | UUID persistente de instalação + fabricante/modelo/Android/API/versão app (sem IMEI/MAC) |
| `supabase_client.py` | `data/remote/` + `data/repository/HelpDeskRepository.kt` | Retrofit + OkHttp HTTPS + Bearer Refresh + RLS |
