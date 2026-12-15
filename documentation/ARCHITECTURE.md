# Arquitetura — HELP DESK 4º DSup (Android Nativo)

## Visão Geral
Aplicação Android nativa desenvolvida em **Kotlin + Jetpack Compose + Material 3**, estruturada em **MVVM + Clean Architecture** com separação estrita entre camadas:

- `core/` — Infraestrutura transversal:
  - `network/` — Cliente HTTPS (Retrofit + OkHttp), interceptors de autenticação Bearer/apikey, renovação automática de sessão, monitoramento de conectividade (`NetworkMonitor`) e cliente WebSocket `SupabaseRealtimeClient`.
  - `security/` — `SecureSessionStore` (Android Keystore AES-GCM + DataStore Preferences), `DeviceIdentifierProvider` (UUID de instalação persistente + metadados técnicos estritamente permitidos, sem IMEI/IMSI/MAC).
  - `export/` — `ReportExporter` (geração local de CSV e PDF via `android.graphics.pdf.PdfDocument` compartilhados por `FileProvider`).
  - `designsystem/` — Tema institucional azul-marinho (`Color.kt`, `Type.kt`, `Theme.kt`) e componentes reutilizáveis.
- `domain/` — Regras de negócio independentes de UI:
  - `model/` — Modelos de domínio (`UserProfile`, `UserRole`, `AccountStatus`, `Ticket`, `TicketCategory`, `TicketStatus`, `TicketPriority`, `Asset`, `MaintenanceRecord`, `AppNotification`, `AuditLog`, `UserDevice`, `DashboardMetrics`, `ReportSummary`).
  - `policy/` — `RbacPolicy` (matriz centralizada de permissões por perfil, alinhada ao RLS do servidor).
- `data/` — Acesso remoto ao Supabase:
  - `remote/` — Interfaces Retrofit para Supabase Auth (`/auth/v1`), PostgREST (`/rest/v1`), Edge Functions (`/functions/v1`) e Storage (`/storage/v1`).
  - `repository/` — `HelpDeskRepository` coordenando sessão, dispositivo, chamados, comentários, anexos, inventário, manutenção, notificações, relatórios e ações administrativas.
- `presentation/` — Interface Jetpack Compose + ViewModels (`StateFlow`):
  - `navigation/` — Fluxo autenticado vs. pendente/suspenso/login + navegação inferior de 5 abas (`Início`, `Chamados`, `Inventário`, `Alertas`, `Perfil`) e rotas secundárias (`Administração`, `Relatórios`, `Manutenção`, `Detalhe de Chamado`).
  - Telas modulares para cada módulo operacional.

## Diretriz de Segurança
- A interface nunca executa SQL direto e nunca confia em alterações locais de `role` ou `status`.
- Apenas `SUPABASE_URL` e `SUPABASE_ANON_KEY` entram via `BuildConfig` (configurados no painel Secrets). A chave `service_role` nunca existe no APK.
- Todas as tabelas possuem RLS habilitada (`supabase/migrations/002_rls_policies.sql`) e operações administrativas passam pela Edge Function `admin-manage-user`.
