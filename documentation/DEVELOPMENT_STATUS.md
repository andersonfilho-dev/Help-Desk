# Status de Desenvolvimento — HELP DESK 4º DSup Mobile

## Concluído nesta entrega
- Identidade visual institucional azul-marinho (`#0A192F`), tipografia local (`Plus Jakarta Sans` + `JetBrains Mono`), ícone adaptativo customizado e banners.
- Migrations SQL não-destrutivas (`supabase/migrations/001_initial_schema.sql`, `002_rls_policies.sql`) e Edge Function administrativa (`supabase/functions/admin-manage-user/index.ts`).
- Núcleo de rede HTTPS Supabase (Auth, PostgREST, Edge Functions, Storage, WebSocket Realtime), armazenamento cifrado de sessão com Android Keystore + DataStore e monitoramento de conectividade.
- Identificação transparente de celular (UUID persistente + metadados permitidos; sem IMEI/IMSI/MAC) com suporte a múltiplos dispositivos e revogação.
- Módulos completos em Jetpack Compose:
  - Autenticação (Login, Cadastro com revisão de dados e coleta do dispositivo, Recuperação de senha, Tela de bloqueio para conta Pendente/Rejeitada/Suspensa).
  - Dashboard responsivo com KPIs reais e gráficos nativos (Status, Categoria, Prioridade).
  - Central de Chamados (busca, filtros, criação, detalhamento, comentários, atribuição/assumir atendimento, atualização de status, registro de solução, encerramento, anexos via Photo Picker).
  - Inventário Patrimonial e Gestão de Manutenção com histórico por equipamento.
  - Painel Administrativo (usuários pendentes/aprovados/rejeitados/suspensos, aprovação/rejeição/suspensão/reativação, perfis, revogação de dispositivos, trilha de auditoria).
  - Relatórios Gerenciais com exportação CSV e PDF.
  - Central de Notificações + Realtime + Perfil e Dispositivos Vinculados.

## Revisão Geral e Correções Aplicadas
- **Banco e Trigger de Cadastro (`001_initial_schema.sql` / `002_rls_policies.sql`):**
  - Trigger `handle_new_auth_user()` blindado com `NULLIF`, `ON CONFLICT (id) DO UPDATE` e tratamento seguro de exceções para eliminar `HTTP 500 (Database error saving new user)` mesmo em bases com tabelas pré-existentes.
  - Permissões explícitas de `SCHEMA public`, `SEQUENCE ticket_protocol_seq`, publicação `supabase_realtime` para `tickets`/`notifications`, política RLS de fallback `profiles_insert_own_pending` (exclusivamente `role = 'USUARIO'`, `status = 'PENDENTE'`) e políticas RLS de `storage.objects` para o bucket privado `ticket-attachments`.
- **Edge Function `admin-manage-user`:** verificação de erro em todas as operações no banco, bloqueio de autoalteração de status e cabeçalhos `Content-Type` + CORS preflight.
- **Diagnóstico de Erros e Fluxo de Cadastro:** criado `SupabaseErrorParser` para exibir a causa real de erros GoTrue/PostgREST (ex.: trigger SQL, SMTP/Confirm Email, rate limit 429, RLS 403), detecção de e-mail já cadastrado (`identities` vazio), remoção de cabeçalho `Content-Type` duplicado no upload de anexos e limpeza de sessão em falhas de cadastro.
- **UI, Navegação e Estado Reativo:**
  - `RegistrationScreen` e `TicketDetailScreen` modularizados em arquivos dedicados (< 500 linhas).
  - `BackHandler` adicionado ao fluxo de cadastro, visibilidade de senha nos campos de cadastro, contraste alto no `InlineErrorBanner` em modo escuro, banner limpo `"Rede disponível • HTTPS"` na tela de login e atualização sem piscar (`refreshAccountStatus`) na tela de conta pendente.
  - Diálogos de detalhe de equipamento (`InventoryScreen`), dispositivos/perfil de usuário (`AdminScreen`) e solução aplicada (`TicketDetailScreen`) sincronizados em tempo real por ID.

## Checklist para Ativação no Supabase
1. Confirmar `SUPABASE_URL` e `SUPABASE_ANON_KEY` no painel **Secrets** do AI Studio.
2. Executar novamente as migrations atualizadas `supabase/migrations/001_initial_schema.sql` e `002_rls_policies.sql` no **SQL Editor** do Supabase (são idempotentes e não destrutivas).
3. Republicar a Edge Function `supabase/functions/admin-manage-user/index.ts`.
4. Se o projeto Supabase não tiver SMTP próprio configurado, desativar **Confirm email** em **Authentication → Providers → Email** (a aprovação administrativa já protege o acesso).
5. Opcional: enviar o ZIP do backup desktop para conferência final de eventuais tabelas legadas no PostgreSQL.
