# HELP DESK — 4º DSup
## Guia de Implantação — Notificações Push (FCM HTTP v1 + Supabase)

Este documento descreve a configuração final de backend e os procedimentos de teste em dispositivo Android real para o sistema de notificações push em segundo plano.

---

## 1. Arquitetura Implementada

```
Evento no HELP DESK (tickets / ticket_comments / profiles / send_admin_notification)
  └─▶ Trigger PostgreSQL -> public.notifications (histórico persistido)
        └─▶ Trigger trg_enqueue_push_outbox -> public.notification_outbox (idempotente)
              └─▶ Database Webhook / pg_cron -> Edge Function send-push-notification
                    ├─▶ Valida destinatário e autorização em public.profiles
                    ├─▶ Consulta tokens ativos em public.device_tokens
                    ├─▶ Assina JWT RS256 e obtém OAuth2 Google (escopo firebase.messaging)
                    ├─▶ Envia via FCM HTTP v1 (projects/helpdesk-c8aa4/messages:send)
                    ├─▶ Desativa tokens inválidos (UNREGISTERED / INVALID_ARGUMENT)
                    └─▶ Registra auditoria em public.notification_delivery_logs
                          └─▶ Android exibe notificação no canal correto (mesmo app fechado)
                                └─▶ Ao tocar: MainActivity -> PendingDeepLinkHolder -> valida sessão/RBAC -> abre tela do evento
```

---

## 2. Configuração Firebase (Projeto `helpdesk-c8aa4`)

1. O arquivo cliente `app/google-services.json` já está instalado com o `applicationId` real `com.aistudio.helpdeskdsup.m4k9rz`.
2. No **Firebase Console** (`helpdesk-c8aa4`):
   - Acesse **Configurações do projeto → Contas de serviço**.
   - Clique em **Gerar nova chave privada** (download do JSON da Service Account).
   - **NUNCA** coloque este arquivo JSON no código Android, no Git ou em tabelas públicas.

---

## 3. Banco de Dados Supabase (Migration `010`)

Execute no **SQL Editor** do projeto Supabase (`wjinwbdffiygedehzifl`):

- Arquivo: `supabase/migrations/010_fcm_push_notifications.sql`

Essa migration cria de forma idempotente:
- `public.device_tokens` + políticas RLS restritas ao próprio usuário (e leitura/revogação administrativa).
- `public.notification_outbox` (fila confiável com `dedupe_key UNIQUE`, controle de tentativas e timestamps `sent_at` / `delivered_at` / `opened_at`, bloqueada para clientes via RLS).
- `public.notification_delivery_logs` (auditoria técnica sem exposição de segredos).
- Triggers `trg_enqueue_push_outbox` e `trg_sync_device_revocation_to_tokens`.
- RPCs `claim_pending_push_outbox` (`service_role`) e `mark_notification_opened` (`authenticated`).

---

## 4. Secrets e Deploy da Edge Function `send-push-notification`

### 4.1 Configurar Secrets no Supabase

```bash
# 1. Gere um segredo aleatório forte para o webhook/cron
openssl rand -hex 32

# 2. Configure os secrets no projeto Supabase
supabase secrets set PUSH_PROCESSOR_SECRET="<SEU_SEGREDO_GERADO>"
supabase secrets set FIREBASE_SERVICE_ACCOUNT_JSON='{"type":"service_account","project_id":"helpdesk-c8aa4",...}'
```

*(Alternativamente, você pode configurar `FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL` e `FIREBASE_PRIVATE_KEY` separadamente.)*

### 4.2 Publicar a Edge Function

```bash
supabase functions deploy send-push-notification --no-verify-jwt
```

> A própria Edge Function exige autenticação rigorosa via cabeçalho `x-push-secret` (igual a `PUSH_PROCESSOR_SECRET`) ou `Authorization: Bearer <SUPABASE_SERVICE_ROLE_KEY>`, bloqueando chamadas não autorizadas do cliente Android.

### 4.3 Configurar Entrega Imediata (Database Webhook) + Retentativa (Cron)

1. **Entrega imediata (Supabase Dashboard → Database → Webhooks → Create a new hook):**
   - **Name:** `dispatch_push_on_outbox_insert`
   - **Table:** `public.notification_outbox`
   - **Events:** `INSERT`
   - **Type:** `HTTP Request` (`POST`)
   - **URL:** `https://wjinwbdffiygedehzifl.supabase.co/functions/v1/send-push-notification`
   - **Headers:**
     - `Content-Type: application/json`
     - `x-push-secret: <SEU_PUSH_PROCESSOR_SECRET>`
2. **Retentativa automática para falhas temporárias do FCM (pg_cron / Scheduled Function a cada 2 minutos):**
   - Enviar `POST https://wjinwbdffiygedehzifl.supabase.co/functions/v1/send-push-notification` com cabeçalho `x-push-secret` e corpo `{"limit": 25}`.

---

## 5. Canais Android Configurados

| Canal ID | Nome exibido no Android | Importância | Eventos |
| :--- | :--- | :--- | :--- |
| `helpdesk_tickets` | **Chamados** | Alta | Novo chamado, técnico atribuído, resolvido, encerrado |
| `helpdesk_support` | **Atendimento** | Padrão | Alteração de status, aguardando usuário, comentários e respostas |
| `helpdesk_announcements` | **Comunicados** | Alta | Comunicados oficiais da STI e atualizações do app |
| `helpdesk_security` | **Segurança da conta** | Alta | Cadastro pendente/aprovado/rejeitado/suspenso, perfil alterado, dispositivo revogado |

Todas as notificações utilizam `VISIBILITY_PRIVATE` com versão pública genérica para a tela bloqueada (`HELP DESK — 4º DSup · Nova atualização disponível no aplicativo.`).

---

## 6. Protocolo de Testes em Dispositivo Android Real (15 Cenários Obrigatórios)

| # | Cenário | Procedimento | Critério de Aprovação |
|---|---|---|---|
| 1 | App aberto | Atualizar status/comentar chamado com app em primeiro plano | Notificação exibida e lista sincronizada via `PushRefreshBus` |
| 2 | App em segundo plano | Minimizar app e disparar atualização de chamado | Push entregue pelo FCM no canal correto |
| 3 | App fechado normalmente | Fechar o app na lista de recentes e disparar evento | Push entregue pelo FCM sem o app rodando |
| 4 | Tela bloqueada | Bloquear tela e disparar evento | Apenas aviso discreto público visível na tela bloqueada |
| 5 | Dispositivo sem internet | Ativar modo avião, gerar evento | Outbox registra envio; FCM retém até TTL (24h) |
| 6 | Conexão restabelecida | Desativar modo avião | Push entregue e app sincroniza histórico do Supabase |
| 7 | Permissão negada | Negar `POST_NOTIFICATIONS` no Android 13+ | App funciona normalmente; banner na Central orienta ativar ou abrir Configurações |
| 8 | Token FCM renovado | Limpar dados/reinstalar app | `onNewToken` atualiza `device_tokens` mantendo `active = true` |
| 9 | 2+ dispositivos no mesmo usuário | Logar no mesmo usuário em 2 celulares | Ambos recebem o push; `device_tokens` mantém 2 linhas ativas |
| 10 | Logout | Encerrar sessão no Perfil | `device_tokens.active` passa para `false`; dispositivo para de receber push |
| 11 | Revogação de dispositivo | Revogar aparelho no Perfil/Admin | Trigger marca `device_tokens.active = false`; dispositivo não recebe mais push |
| 12 | Usuário sem autorização | Tocar em link administrativo com conta `USUARIO` | Navegação bloqueada por `RbacPolicy`; redirecionado com segurança |
| 13 | Notificação duplicada | Repetir mesmo evento/tentativa | `dedupe_key` na outbox e cache local impedem duplicidade |
| 14 | Falha temporária FCM | Simular indisponibilidade temporária | Outbox marca `FAILED` e agenda `next_attempt_at` com backoff exponencial |
| 15 | Deep link de chamado | Tocar na notificação com app fechado (e também deslogado) | Se logado, abre direto o chamado; se deslogado, preserva intenção após login e valida autorização |
