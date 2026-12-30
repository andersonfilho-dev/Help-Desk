# Guia de Migração: Supabase -> Firebase (HELP DESK — 4º DSup)

Este guia descreve como concluir a ativação no Console do Firebase e executar a migração única dos usuários, chamados, chats, equipamentos, manutenções e notificações do projeto Supabase antigo para o Cloud Firestore.

---

## 1. Configuração no Console do Firebase

1. Acesse o projeto **`gen-lang-client-0195824743`** no **Firebase Console**.
2. Em **Authentication → Sign-in method**, certifique-se de que o provedor **Google** está **Ativado** (o *Web Client ID* já está vinculado em `app/google-services.json`).
3. Em **Configurações do Projeto → Seus aplicativos → Android** (`com.aistudio.helpdeskdsup.m4k9rz`), verifique se o certificado **SHA-1** de debug (ou da chave de distribuição) está cadastrado:
   - **SHA-1 debug padrão do projeto:** `d3cf179fafe16d9e6083faf06553674449501273`
4. Em **Firestore Database**, utilize o banco provisionado **`ai-studio-android-helpdesk-8ba38f09-5b3e-4cf1-bf64-fa20ea88ea6d`** (região `us-west2`). As regras de segurança (`firestore.rules`) são publicadas automaticamente pelo ambiente.
5. Para gerar a credencial de servidor necessária ao script de migração offline:
   - Abra **Configurações do Projeto → Contas de serviço → Gerar nova chave privada** e salve o arquivo JSON **fora do repositório Git**.

---

## 2. Como Executar o Script de Migração (Supabase → Firestore)

O script `scripts/migrate_supabase_to_firebase.mjs` é **idempotente**: você pode executá-lo em modo de simulação (`--dry-run`) primeiro e reexecutá-lo com segurança caso algum lote seja interrompido (contas já reivindicadas no Firebase não são sobrescritas).

### Pré-requisitos no computador/servidor de execução
- Node.js 20+ instalado.
- Instalar o SDK administrativo em uma pasta isolada ou temporária (ou no diretório de execução):
  ```bash
  npm install firebase-admin
  ```

### Passo 1 — Simulação (`--dry-run`, não grava nada)
```bash
SUPABASE_URL="https://<SEU-PROJETO>.supabase.co" \
SUPABASE_SERVICE_ROLE_KEY="<SUA_CHAVE_SERVICE_ROLE_SUPABASE>" \
GOOGLE_APPLICATION_CREDENTIALS="/caminho/seguro/firebase-adminsdk.json" \
node scripts/migrate_supabase_to_firebase.mjs --dry-run
```

### Passo 2 — Execução Real
```bash
SUPABASE_URL="https://<SEU-PROJETO>.supabase.co" \
SUPABASE_SERVICE_ROLE_KEY="<SUA_CHAVE_SERVICE_ROLE_SUPABASE>" \
GOOGLE_APPLICATION_CREDENTIALS="/caminho/seguro/firebase-adminsdk.json" \
node scripts/migrate_supabase_to_firebase.mjs
```

### Execução parcial opcional
Para migrar apenas grupos específicos:
```bash
node scripts/migrate_supabase_to_firebase.mjs --only=profiles,tickets,chats
```
Escopos aceitos: `profiles`, `tickets`, `assets`, `maintenance`, `chats`, `notifications`, `catalogs`, `releases`.

---

## 3. Como os Usuários Já Criados Entram no App Novo

1. O script grava cada usuário existente do Supabase em **`migrated_profiles/{sha256(email)}`** mantendo:
   - nome completo, nome de guerra, vínculo funcional, posto/graduação, setor, perfil (`SUPERADMIN`, `ADMINISTRADOR`, `TECNICO`, `USUARIO`, `CONSULTA`) e status (`APROVADO`, `PENDENTE`, etc.).
2. Os **chamados**, **salas de chat** e **notificações** migrados preservam o `requesterEmail` / `ownerEmail` / `userEmail`.
3. Quando o militar ou servidor civil abre o aplicativo atualizado e toca em **Entrar com Google** usando o **mesmo e-mail** cadastrado anteriormente:
   - O app verifica automaticamente `migrated_profiles/{sha256(email)}` (exigindo e-mail verificado pelo Google).
   - Em uma única transação atômica, cria o perfil definitivo `profiles/{firebaseUid}` com o mesmo cargo/status aprovado (sem precisar esperar nova aprovação) e marca `migrated_profiles` como reivindicado (`claimed: true`).
   - Se for `TECNICO`, `CONSULTA`, `ADMINISTRADOR` ou `SUPERADMIN` aprovado, registra automaticamente sua entrada em `staff/{uid}` e/ou `admins/{uid}`.
   - Vincula automaticamente ao novo `firebaseUid` os chamados, salas de chat (`SUPPORT_DESK`/`TICKET`) e notificações anteriores do usuário.

---

## 4. Segurança

- **Nunca** inclua a chave `SUPABASE_SERVICE_ROLE_KEY` ou o arquivo JSON da Conta de Serviço Firebase no código Android (`app/`), no `metadata.json` ou no repositório Git.
- A conta bootstrap inicial `anderbloxbr@gmail.com` possui acesso `SUPERADMIN` automático no primeiro login Google verificado.
