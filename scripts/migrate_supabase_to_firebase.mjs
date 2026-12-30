#!/usr/bin/env node
/**
 * HELP DESK — 4º DSup (Android)
 * Script de Migração Offline (Idempotente): Supabase -> Cloud Firestore (Firebase)
 *
 * Uso:
 *   npm install firebase-admin
 *   SUPABASE_URL="https://<projeto>.supabase.co" \
 *   SUPABASE_SERVICE_ROLE_KEY="<service_role_key>" \
 *   GOOGLE_APPLICATION_CREDENTIALS="/caminho/service-account.json" \
 *   node scripts/migrate_supabase_to_firebase.mjs --dry-run
 *
 * Para gravar no Firestore (sem --dry-run):
 *   node scripts/migrate_supabase_to_firebase.mjs
 *
 * Filtro opcional:
 *   node scripts/migrate_supabase_to_firebase.mjs --only=profiles,tickets,chats
 */

import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import process from 'node:process';

const DEFAULT_DATABASE_ID = 'ai-studio-android-helpdesk-8ba38f09-5b3e-4cf1-bf64-fa20ea88ea6d';
const BATCH_LIMIT = 400;

const args = process.argv.slice(2);
const isDryRun = args.includes('--dry-run');
const onlyArg = args.find((a) => a.startsWith('--only='));
const selectedScopes = onlyArg
  ? new Set(onlyArg.replace('--only=', '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean))
  : null;

function shouldRun(scope) {
  return !selectedScopes || selectedScopes.has(scope.toLowerCase());
}

function requireEnv(name) {
  const val = process.env[name]?.trim();
  if (!val) {
    throw new Error(`Variável de ambiente obrigatória ausente: ${name}`);
  }
  return val;
}

const SUPABASE_URL = requireEnv('SUPABASE_URL').replace(/\/+$/, '');
const SUPABASE_KEY = requireEnv('SUPABASE_SERVICE_ROLE_KEY');
const DATABASE_ID = process.env.FIREBASE_DATABASE_ID?.trim() || DEFAULT_DATABASE_ID;

function sha256Hex(value) {
  return crypto.createHash('sha256').update(String(value).trim().toLowerCase(), 'utf8').digest('hex');
}

function safeId(raw, prefix = 'doc') {
  const clean = String(raw ?? '').trim().replace(/[^a-zA-Z0-9_-]/g, '_').replace(/^_+|_+$/g, '');
  if (clean.length >= 1 && clean.length <= 128 && /^[a-zA-Z0-9_-]+$/.test(clean)) {
    return clean;
  }
  return `${prefix}_${sha256Hex(String(raw ?? Math.random())).slice(0, 24)}`;
}

function clampStr(value, maxLen, fallback = '') {
  const str = String(value ?? '').trim();
  if (!str) return fallback;
  return str.slice(0, maxLen);
}

function normalizeEmail(value) {
  return String(value ?? '').trim().toLowerCase().slice(0, 160);
}

function normalizeRole(value) {
  const v = String(value ?? '').trim().toUpperCase();
  if (['SUPERADMIN', 'SUPER_ADMIN'].includes(v)) return 'SUPERADMIN';
  if (['ADMINISTRADOR', 'ADMIN'].includes(v)) return 'ADMINISTRADOR';
  if (['TECNICO', 'TÉCNICO', 'TECH'].includes(v)) return 'TECNICO';
  if (['CONSULTA', 'READONLY', 'VIEWER'].includes(v)) return 'CONSULTA';
  return 'USUARIO';
}

function normalizeStatus(value) {
  const v = String(value ?? '').trim().toUpperCase();
  if (['APROVADO', 'APPROVED', 'ATIVO', 'ACTIVE'].includes(v)) return 'APROVADO';
  if (['REJEITADO', 'REJECTED', 'NEGADO'].includes(v)) return 'REJEITADO';
  if (['SUSPENSO', 'SUSPENDED', 'BLOQUEADO', 'BLOCKED', 'INATIVO'].includes(v)) return 'SUSPENSO';
  return 'PENDENTE';
}

function normalizeRankCode(value) {
  const v = String(value ?? '').trim().toUpperCase().replace(/°/g, 'º').replace(/\s+/g, ' ');
  const map = {
    'GEN EX': 'GEN EX', 'GEN_EX': 'GEN EX', 'GENERAL DE EXERCITO': 'GEN EX', 'GENERAL DE EXÉRCITO': 'GEN EX',
    'GEN DIV': 'GEN DIV', 'GEN_DIV': 'GEN DIV', 'GENERAL DE DIVISAO': 'GEN DIV', 'GENERAL DE DIVISÃO': 'GEN DIV',
    'GEN BDA': 'GEN BDA', 'GEN_BDA': 'GEN BDA', 'GENERAL DE BRIGADA': 'GEN BDA',
    'CEL': 'CEL', 'CORONEL': 'CEL',
    'TC': 'TC', '01': 'TC', 'TEN CEL': 'TC', 'TEN-CEL': 'TC', 'TENENTE CORONEL': 'TC', 'TENENTE-CORONEL': 'TC',
    'MAJ': 'MAJ', '02': 'MAJ', 'MAJOR': 'MAJ',
    'CAP': 'CAP', 'CAPITAO': 'CAP', 'CAPITÃO': 'CAP',
    '1º TEN': '1º TEN', '1 TEN': '1º TEN', '1TEN': '1º TEN', '1º TENENTE': '1º TEN', '1 TENENTE': '1º TEN',
    '2º TEN': '2º TEN', '2 TEN': '2º TEN', '2TEN': '2º TEN', 'TEN': '2º TEN', '2º TENENTE': '2º TEN', '2 TENENTE': '2º TEN',
    'ASP': 'ASP', 'ASPIRANTE': 'ASP', 'ASP OF': 'ASP', 'ASPIRANTE-A-OFICIAL': 'ASP',
    'ST': 'ST', 'SUBTEN': 'ST', 'SUB TEN': 'ST', 'SUBTENENTE': 'ST',
    '1º SGT': '1º SGT', '1 SGT': '1º SGT', '1SGT': '1º SGT', '1º SARGENTO': '1º SGT', '1 SARGENTO': '1º SGT',
    '2º SGT': '2º SGT', '2 SGT': '2º SGT', '2SGT': '2º SGT', '2º SARGENTO': '2º SGT', '2 SARGENTO': '2º SGT',
    '3º SGT': '3º SGT', '3 SGT': '3º SGT', '3SGT': '3º SGT', 'SGT': '3º SGT', '3º SARGENTO': '3º SGT', '3 SARGENTO': '3º SGT',
    'CB': 'CB', 'CABO': 'CB',
    'SD EP': 'SD EP', 'SD_EP': 'SD EP', 'SD': 'SD EP', 'SOLDADO EP': 'SD EP', 'SOLDADO': 'SD EP',
    'SD EV': 'SD EV', 'SD_EV': 'SD EV', 'SOLDADO EV': 'SD EV',
    'CIVIL': 'CIVIL', 'SC': 'CIVIL', 'SERVIDOR CIVIL': 'CIVIL',
    'TERC': 'TERC', 'TERCEIRIZADO': 'TERC', 'PRESTADOR': 'TERC'
  };
  return map[v] || 'SD EV';
}

const RANK_LEVELS = {
  'GEN EX': 190, 'GEN DIV': 180, 'GEN BDA': 170, CEL: 160, TC: 150, MAJ: 140,
  CAP: 120, '1º TEN': 110, '2º TEN': 100, ASP: 90, ST: 80,
  '1º SGT': 70, '2º SGT': 60, '3º SGT': 50, CB: 40, 'SD EP': 30, 'SD EV': 20,
  CIVIL: 10, TERC: 5
};

function normalizeBondType(bond, rankCode) {
  const b = String(bond ?? '').trim().toUpperCase();
  if (['MILITAR', 'MIL'].includes(b)) return 'MILITAR';
  if (['SERVIDOR_CIVIL', 'SERVIDOR CIVIL', 'CIVIL', 'SC'].includes(b)) return 'SERVIDOR_CIVIL';
  if (['TERCEIRIZADO', 'TERC', 'PRESTADOR'].includes(b)) return 'TERCEIRIZADO';
  if (rankCode === 'CIVIL') return 'SERVIDOR_CIVIL';
  if (rankCode === 'TERC') return 'TERCEIRIZADO';
  return 'MILITAR';
}

function normalizeTicketPriority(priority) {
  const p = String(priority ?? '').trim().toLowerCase();
  if (p === 'critica' || p === 'crítica') return 'Critica';
  if (p === 'alta') return 'Alta';
  if (p === 'baixa') return 'Baixa';
  return 'Media';
}

function normalizeTicketStatus(status) {
  const s = String(status ?? '').trim().toLowerCase();
  const map = {
    aberto: 'Aberto',
    'aguardando atendimento': 'Aguardando atendimento',
    'em andamento': 'Em andamento',
    'aguardando usuario': 'Aguardando usuario',
    'aguardando usuário': 'Aguardando usuario',
    'aguardando terceiro': 'Aguardando terceiro',
    resolvido: 'Resolvido',
    encerrado: 'Encerrado',
    cancelado: 'Cancelado'
  };
  return map[s] || 'Aberto';
}

function normalizeAssetCondition(value) {
  const v = String(value ?? '').trim().toLowerCase();
  if (v === 'novo') return 'Novo';
  if (v === 'regular') return 'Regular';
  if (v === 'desgastado') return 'Desgastado';
  if (v === 'inservivel' || v === 'inservível') return 'Inservível';
  return 'Bom';
}

function normalizeAssetStatus(value) {
  const v = String(value ?? '').trim().toLowerCase();
  if (v === 'em manutenção' || v === 'em manutencao') return 'Em Manutenção';
  if (v === 'reserva') return 'Reserva';
  if (v === 'baixado') return 'Baixado';
  return 'Ativo';
}

function normalizeMaintenanceType(value) {
  const v = String(value ?? '').trim().toLowerCase();
  if (v === 'preventiva') return 'Preventiva';
  if (v === 'upgrade') return 'Upgrade';
  if (v === 'inspeção' || v === 'inspecao') return 'Inspeção';
  return 'Corretiva';
}

function normalizeMaintenanceStatus(value) {
  const v = String(value ?? '').trim().toLowerCase();
  if (v === 'agendada') return 'Agendada';
  if (v === 'concluída' || v === 'concluida') return 'Concluída';
  if (v === 'cancelada') return 'Cancelada';
  return 'Em andamento';
}

function computeQueueScore(rankCode, priority) {
  const bonus = { Critica: 40, Alta: 30, Media: 20, Baixa: 10 }[priority] ?? 20;
  if (rankCode === 'TC') return 1000 + bonus;
  if (rankCode === 'MAJ') return 900 + bonus;
  const weight = { Critica: 320, Alta: 240, Media: 160, Baixa: 80 }[priority] ?? 160;
  return weight + (RANK_LEVELS[rankCode] ?? 20);
}

function parseDate(raw) {
  if (!raw) return new Date();
  const d = new Date(raw);
  if (Number.isNaN(d.getTime())) return new Date();
  const now = new Date();
  return d > now ? now : d;
}

async function fetchSupabaseTable(table, orderCol = 'created_at') {
  const rows = [];
  const pageSize = 1000;
  let offset = 0;

  while (true) {
    const url = new URL(`${SUPABASE_URL}/rest/v1/${table}`);
    url.searchParams.set('select', '*');
    if (orderCol) url.searchParams.set('order', `${orderCol}.asc`);
    const res = await fetch(url, {
      headers: {
        apikey: SUPABASE_KEY,
        Authorization: `Bearer ${SUPABASE_KEY}`,
        Range: `${offset}-${offset + pageSize - 1}`,
        Prefer: 'count=exact'
      }
    });
    if (res.status === 404 || res.status === 416) break;
    if (!res.ok) {
      const text = await res.text();
      // Fallback without order if column doesn't exist
      if (orderCol && res.status === 400 && text.includes('column')) {
        return fetchSupabaseTable(table, null);
      }
      throw new Error(`Supabase REST erro em "${table}" (${res.status}): ${text}`);
    }
    const batch = await res.json();
    if (!Array.isArray(batch) || batch.length === 0) break;
    rows.push(...batch);
    if (batch.length < pageSize) break;
    offset += pageSize;
  }
  return rows;
}

async function fetchSupabaseAuthUsers() {
  const usersById = new Map();
  let page = 1;
  while (true) {
    const res = await fetch(`${SUPABASE_URL}/auth/v1/admin/users?page=${page}&per_page=1000`, {
      headers: {
        apikey: SUPABASE_KEY,
        Authorization: `Bearer ${SUPABASE_KEY}`
      }
    });
    if (!res.ok) break;
    const payload = await res.json();
    const list = Array.isArray(payload?.users) ? payload.users : [];
    for (const u of list) {
      if (u?.id) usersById.set(String(u.id), u);
    }
    if (list.length < 1000) break;
    page += 1;
  }
  return usersById;
}

async function initFirestore() {
  if (isDryRun) return null;
  const adminAppModule = await import('firebase-admin/app');
  const adminFsModule = await import('firebase-admin/firestore');
  const credPath = process.env.GOOGLE_APPLICATION_CREDENTIALS || process.env.FIREBASE_SERVICE_ACCOUNT_PATH;
  if (!credPath) {
    throw new Error('Defina GOOGLE_APPLICATION_CREDENTIALS ou FIREBASE_SERVICE_ACCOUNT_PATH apontando para o JSON da conta de serviço Firebase.');
  }
  const resolved = path.resolve(credPath);
  const serviceAccount = JSON.parse(fs.readFileSync(resolved, 'utf8'));
  const app = adminAppModule.initializeApp({
    credential: adminAppModule.cert(serviceAccount)
  });
  const db = adminFsModule.getFirestore(app, DATABASE_ID);
  return { db, Timestamp: adminFsModule.Timestamp };
}

class BatchFlusher {
  constructor(db, statsKey, stats) {
    this.db = db;
    this.statsKey = statsKey;
    this.stats = stats;
    this.ops = [];
  }

  enqueue(ref, data, merge = true) {
    this.stats[this.statsKey] = (this.stats[this.statsKey] || 0) + 1;
    if (isDryRun || !this.db) return;
    this.ops.push({ ref, data, merge });
  }

  async flush() {
    if (isDryRun || !this.db || this.ops.length === 0) {
      this.ops = [];
      return;
    }
    for (let i = 0; i < this.ops.length; i += BATCH_LIMIT) {
      const chunk = this.ops.slice(i, i + BATCH_LIMIT);
      const batch = this.db.batch();
      for (const op of chunk) {
        batch.set(op.ref, op.data, { merge: op.merge });
      }
      await batch.commit();
    }
    this.ops = [];
  }
}

async function main() {
  console.log(`\n=== HELP DESK 4º DSup — Migração Supabase -> Firebase ===`);
  console.log(`Modo: ${isDryRun ? 'SIMULAÇÃO (--dry-run)' : 'GRAVAÇÃO REAL NO FIRESTORE'}`);
  console.log(`Database Firestore: ${DATABASE_ID}\n`);

  const fsCtx = await initFirestore();
  const toTs = (raw) => (fsCtx ? fsCtx.Timestamp.fromDate(parseDate(raw)) : parseDate(raw).toISOString());

  const stats = {};
  const authUsers = await fetchSupabaseAuthUsers();
  const rawProfiles = await fetchSupabaseTable('profiles', 'created_at');

  const profileById = new Map();
  for (const row of rawProfiles) {
    const authUser = authUsers.get(String(row.id));
    const email = normalizeEmail(row.email || authUser?.email);
    const rankCode = normalizeRankCode(row.rank_code);
    const bondType = normalizeBondType(row.bond_type, rankCode);
    const resolvedRank = bondType === 'SERVIDOR_CIVIL' ? 'CIVIL' : bondType === 'TERCEIRIZADO' ? 'TERC' : rankCode;
    profileById.set(String(row.id), {
      id: String(row.id),
      email,
      fullName: clampStr(row.full_name, 120, email.split('@')[0] || 'Usuário STI'),
      warName: clampStr(row.war_name, 60, ''),
      bondType,
      rankCode: resolvedRank,
      rankLevel: RANK_LEVELS[resolvedRank] ?? 20,
      sector: clampStr(row.sector, 100, 'Outro Setor'),
      role: normalizeRole(row.role),
      status: normalizeStatus(row.status),
      createdAt: row.created_at,
      updatedAt: row.updated_at || row.created_at
    });
  }

  // 1. Perfis pré-migrados -> migrated_profiles/{emailSha256}
  if (shouldRun('profiles')) {
    const flusher = new BatchFlusher(fsCtx?.db, 'migrated_profiles', stats);
    for (const p of profileById.values()) {
      if (!p.email || p.email.endsWith('@local.invalid')) continue;
      const emailHash = sha256Hex(p.email);
      if (!isDryRun && fsCtx) {
        const snap = await fsCtx.db.collection('migrated_profiles').document(emailHash).get();
        if (snap.exists && snap.data()?.claimed === true) {
          stats.migrated_profiles_already_claimed = (stats.migrated_profiles_already_claimed || 0) + 1;
          continue;
        }
      }
      const ref = fsCtx ? fsCtx.db.collection('migrated_profiles').doc(emailHash) : null;
      flusher.enqueue(ref, {
        email: p.email,
        legacyUserId: p.id,
        fullName: p.fullName.length >= 2 ? p.fullName : 'Usuário STI',
        warName: p.warName,
        bondType: p.bondType,
        rankCode: p.rankCode,
        sector: p.sector.length >= 2 ? p.sector : 'Outro Setor',
        role: p.role,
        status: p.status,
        claimed: false,
        createdAt: toTs(p.createdAt),
        updatedAt: toTs(p.updatedAt)
      }, true);
    }
    await flusher.flush();
  }

  // 2. Chamados, comentários e histórico
  const ticketRequesterMap = new Map();
  if (shouldRun('tickets')) {
    const rawTickets = await fetchSupabaseTable('tickets', 'opened_at');
    const tFlusher = new BatchFlusher(fsCtx?.db, 'tickets', stats);

    for (const row of rawTickets) {
      const ticketId = safeId(row.id, 'tkt');
      const legacyReqId = String(row.requester_auth_id || row.requester_id || 'migrated');
      const reqProfile = profileById.get(String(row.requester_auth_id || ''));
      const requesterEmail = normalizeEmail(reqProfile?.email || row.requester_email || '');
      ticketRequesterMap.set(String(row.id), legacyReqId);

      const rankCode = normalizeRankCode(row.requester_rank_code || reqProfile?.rankCode);
      const rankLevel = Number(row.requester_rank_level) || RANK_LEVELS[rankCode] || 20;
      const priority = normalizeTicketPriority(row.priority);
      const status = normalizeTicketStatus(row.status);
      const payload = {
        protocol: clampStr(row.protocol, 40, `STI-MIG-${ticketId.slice(0, 6).toUpperCase()}`),
        requesterId: clampStr(legacyReqId, 128, 'migrated'),
        requesterName: clampStr(row.requester_name || reqProfile?.fullName, 120, 'Solicitante STI'),
        requesterRankCode: rankCode,
        requesterRankLevel: rankLevel,
        sector: clampStr(row.sector || reqProfile?.sector, 100, 'Outro Setor'),
        location: clampStr(row.location || row.sector, 120, 'Não informado'),
        title: clampStr(row.title, 160, 'Chamado migrado'),
        description: clampStr(row.description, 3000, 'Registro importado do histórico anterior.'),
        category: clampStr(row.category, 60, 'Outros'),
        priority,
        status,
        queueScore: Number(row.queue_score) || computeQueueScore(rankCode, priority),
        openedAt: toTs(row.opened_at || row.created_at),
        updatedAt: toTs(row.updated_at || row.opened_at || row.created_at)
      };
      if (requesterEmail) payload.requesterEmail = requesterEmail;
      if (row.asset_id) payload.assetId = clampStr(row.asset_id, 128);
      if (row.asset_label) payload.assetLabel = clampStr(row.asset_label, 180);
      if (row.assigned_technician_auth_id || row.assigned_technician_id) {
        payload.assignedTechnicianId = clampStr(row.assigned_technician_auth_id || row.assigned_technician_id, 128);
      }
      if (row.assigned_technician_name) payload.assignedTechnicianName = clampStr(row.assigned_technician_name, 120);
      if (row.sla_deadline) payload.slaDeadline = clampStr(row.sla_deadline, 60);
      if (row.solution_applied) payload.solutionApplied = clampStr(row.solution_applied, 2000);
      if (row.closed_at) payload.closedAt = toTs(row.closed_at);

      const ref = fsCtx ? fsCtx.db.collection('tickets').doc(ticketId) : null;
      tFlusher.enqueue(ref, payload, true);
    }
    await tFlusher.flush();

    const rawComments = await fetchSupabaseTable('ticket_comments', 'created_at');
    const cFlusher = new BatchFlusher(fsCtx?.db, 'ticket_comments', stats);
    for (const row of rawComments) {
      const ticketId = safeId(row.ticket_id, 'tkt');
      const commentId = safeId(row.id, 'cmt');
      const requesterId = ticketRequesterMap.get(String(row.ticket_id)) || 'migrated';
      const ref = fsCtx ? fsCtx.db.collection('tickets').doc(ticketId).collection('comments').doc(commentId) : null;
      cFlusher.enqueue(ref, {
        ticketId,
        requesterId: clampStr(requesterId, 128, 'migrated'),
        authorId: clampStr(row.author_auth_id || row.author_id, 128, 'migrated'),
        authorName: clampStr(row.author_name, 120, 'Usuário STI'),
        authorRole: normalizeRole(row.author_role),
        content: clampStr(row.content, 2000, '.'),
        internal: Boolean(row.is_internal),
        createdAt: toTs(row.created_at)
      }, true);
    }
    await cFlusher.flush();

    const rawHistory = await fetchSupabaseTable('ticket_history', 'created_at');
    const hFlusher = new BatchFlusher(fsCtx?.db, 'ticket_history', stats);
    for (const row of rawHistory) {
      const ticketId = safeId(row.ticket_id, 'tkt');
      const entryId = safeId(row.id, 'hst');
      const requesterId = ticketRequesterMap.get(String(row.ticket_id)) || 'migrated';
      const payload = {
        ticketId,
        requesterId: clampStr(requesterId, 128, 'migrated'),
        actorId: clampStr(row.actor_auth_id || row.actor_id, 128, 'migrated'),
        actorName: clampStr(row.actor_name, 120, 'Sistema'),
        action: clampStr(row.action, 120, 'Atualização'),
        createdAt: toTs(row.created_at)
      };
      if (row.previous_value) payload.previousValue = clampStr(row.previous_value, 200);
      if (row.new_value) payload.newValue = clampStr(row.new_value, 200);
      const ref = fsCtx ? fsCtx.db.collection('tickets').doc(ticketId).collection('history').doc(entryId) : null;
      hFlusher.enqueue(ref, payload, true);
    }
    await hFlusher.flush();
  }

  // 3. Equipamentos
  if (shouldRun('assets')) {
    const rawAssets = await fetchSupabaseTable('assets', 'created_at');
    const aFlusher = new BatchFlusher(fsCtx?.db, 'assets', stats);
    for (const row of rawAssets) {
      const assetId = safeId(row.id, 'ast');
      const payload = {
        patrimonyCode: clampStr(row.patrimony_code, 60, `PAT-${assetId.slice(0, 6)}`),
        identification: clampStr(row.identification, 120, 'Equipamento STI'),
        assetType: clampStr(row.asset_type, 40, 'Outro'),
        manufacturer: clampStr(row.manufacturer, 80, 'N/A'),
        model: clampStr(row.model, 80, 'N/A'),
        location: clampStr(row.location, 100, 'Não informado'),
        responsibleName: clampStr(row.responsible_name, 100, 'Equipe STI'),
        conditionState: normalizeAssetCondition(row.condition_state),
        status: normalizeAssetStatus(row.status),
        createdAt: toTs(row.created_at),
        updatedAt: toTs(row.updated_at || row.created_at)
      };
      if (row.serial_number) payload.serialNumber = clampStr(row.serial_number, 80);
      if (row.warranty_until) payload.warrantyUntil = clampStr(row.warranty_until, 40);
      if (row.notes) payload.notes = clampStr(row.notes, 1000);
      const ref = fsCtx ? fsCtx.db.collection('assets').doc(assetId) : null;
      aFlusher.enqueue(ref, payload, true);
    }
    await aFlusher.flush();
  }

  // 4. Manutenções
  if (shouldRun('maintenance')) {
    const rawMaint = await fetchSupabaseTable('maintenance_records', 'performed_at');
    const mFlusher = new BatchFlusher(fsCtx?.db, 'maintenance_records', stats);
    for (const row of rawMaint) {
      const recId = safeId(row.id, 'mnt');
      const payload = {
        assetId: safeId(row.asset_id, 'ast'),
        assetPatrimony: clampStr(row.asset_patrimony, 60, 'PAT-000'),
        maintenanceType: normalizeMaintenanceType(row.maintenance_type),
        description: clampStr(row.description, 1500, 'Registro de manutenção'),
        technicianId: clampStr(row.technician_auth_id || row.technician_id, 128, 'migrated'),
        technicianName: clampStr(row.technician_name, 120, 'Técnico STI'),
        status: normalizeMaintenanceStatus(row.status),
        performedAt: toTs(row.performed_at || row.created_at)
      };
      if (row.parts_used) payload.partsUsed = clampStr(row.parts_used, 500);
      if (row.observations) payload.observations = clampStr(row.observations, 1000);
      if (row.result) payload.result = clampStr(row.result, 500);
      const ref = fsCtx ? fsCtx.db.collection('maintenance_records').doc(recId) : null;
      mFlusher.enqueue(ref, payload, true);
    }
    await mFlusher.flush();
  }

  // 5. Chats (salas e mensagens)
  if (shouldRun('chats')) {
    const rawRooms = await fetchSupabaseTable('chat_rooms', 'created_at');
    const roomMembersMap = new Map();
    const rFlusher = new BatchFlusher(fsCtx?.db, 'chat_rooms', stats);
    for (const row of rawRooms) {
      const roomId = safeId(row.id, 'room');
      const ownerUid = clampStr(row.created_by, 128, 'migrated');
      const ownerProfile = profileById.get(ownerUid);
      const memberSet = new Set([ownerUid]);
      if (row.assigned_staff_id) memberSet.add(String(row.assigned_staff_id));
      const memberUids = Array.from(memberSet).slice(0, 20);
      roomMembersMap.set(String(row.id), memberUids);

      const channelType = ['TICKET', 'SUPPORT_DESK', 'STI_TEAM'].includes(String(row.channel_type).toUpperCase())
        ? String(row.channel_type).toUpperCase()
        : 'SUPPORT_DESK';
      const status = String(row.status).toUpperCase() === 'CLOSED' ? 'CLOSED' : 'OPEN';
      const payload = {
        ownerUid,
        createdByName: clampStr(row.created_by_name || ownerProfile?.fullName, 120, 'Usuário STI'),
        channelType,
        title: clampStr(row.title, 120, 'Atendimento STI'),
        status,
        memberUids,
        messageCount: Number(row.message_count) || 0,
        createdAt: toTs(row.created_at),
        updatedAt: toTs(row.updated_at || row.created_at)
      };
      if (ownerProfile?.email) payload.ownerEmail = ownerProfile.email;
      if (row.subtitle) payload.subtitle = clampStr(row.subtitle, 180);
      if (row.sector) payload.sector = clampStr(row.sector, 100);
      if (row.assigned_staff_id) payload.assignedStaffId = clampStr(row.assigned_staff_id, 128);
      if (row.assigned_staff_name) payload.assignedStaffName = clampStr(row.assigned_staff_name, 120);
      if (row.last_message_preview) payload.lastMessagePreview = clampStr(row.last_message_preview, 200);
      if (row.last_message_sender) payload.lastMessageSender = clampStr(row.last_message_sender, 120);
      if (row.last_message_at) payload.lastMessageAt = toTs(row.last_message_at);

      const ref = fsCtx ? fsCtx.db.collection('chat_rooms').doc(roomId) : null;
      rFlusher.enqueue(ref, payload, true);
    }
    await rFlusher.flush();

    const rawMsgs = await fetchSupabaseTable('chat_messages', 'created_at');
    const msgFlusher = new BatchFlusher(fsCtx?.db, 'chat_messages', stats);
    for (const row of rawMsgs) {
      const roomId = safeId(row.room_id, 'room');
      const msgId = safeId(row.id, 'msg');
      const senderUid = clampStr(row.sender_id, 128, 'migrated');
      const isInternal = Boolean(row.is_internal);
      const baseMembers = roomMembersMap.get(String(row.room_id)) || [];
      const memberUids = isInternal
        ? [senderUid]
        : Array.from(new Set([...baseMembers, senderUid])).slice(0, 20);
      const ref = fsCtx ? fsCtx.db.collection('chat_rooms').doc(roomId).collection('messages').doc(msgId) : null;
      msgFlusher.enqueue(ref, {
        roomId,
        senderUid,
        senderName: clampStr(row.sender_name, 120, 'Usuário STI'),
        senderRole: normalizeRole(row.sender_role),
        body: clampStr(row.content, 1500, '.'),
        internalNote: isInternal,
        memberUids,
        createdAt: toTs(row.created_at),
        updatedAt: toTs(row.created_at)
      }, true);
    }
    await msgFlusher.flush();
  }

  // 6. Notificações
  if (shouldRun('notifications')) {
    const rawNotifs = await fetchSupabaseTable('notifications', 'created_at');
    const nFlusher = new BatchFlusher(fsCtx?.db, 'notifications', stats);
    for (const row of rawNotifs) {
      const notifId = safeId(row.id, 'ntf');
      const userId = clampStr(row.user_id, 128, 'migrated');
      const userProfile = profileById.get(userId);
      const payload = {
        userId,
        title: clampStr(row.title, 140, 'Aviso STI'),
        message: clampStr(row.message, 600, 'Atualização do Help Desk.'),
        eventType: clampStr(row.event_type, 60, 'GENERAL'),
        read: Boolean(row.is_read),
        createdAt: toTs(row.created_at),
        updatedAt: toTs(row.created_at)
      };
      if (userProfile?.email) payload.userEmail = userProfile.email;
      if (row.reference_id) payload.referenceId = clampStr(row.reference_id, 128);
      const ref = fsCtx ? fsCtx.db.collection('notifications').doc(notifId) : null;
      nFlusher.enqueue(ref, payload, true);
    }
    await nFlusher.flush();
  }

  // 7. Catálogos (Setores e Patentes)
  if (shouldRun('catalogs')) {
    const rawSectors = await fetchSupabaseTable('sectors', 'created_at');
    const sFlusher = new BatchFlusher(fsCtx?.db, 'sectors', stats);
    for (const row of rawSectors) {
      const sectorId = safeId(row.id ?? row.name, 'sec');
      const ref = fsCtx ? fsCtx.db.collection('sectors').doc(sectorId) : null;
      sFlusher.enqueue(ref, {
        name: clampStr(row.name, 100, 'Outro Setor'),
        active: row.is_active !== false,
        createdAt: toTs(row.created_at)
      }, true);
    }
    await sFlusher.flush();

    const rawRanks = await fetchSupabaseTable('military_ranks', 'sort_order');
    const rkFlusher = new BatchFlusher(fsCtx?.db, 'military_ranks', stats);
    for (const row of rawRanks) {
      const code = normalizeRankCode(row.code);
      const rankDocId = safeId(code, 'rank');
      const ref = fsCtx ? fsCtx.db.collection('military_ranks').doc(rankDocId) : null;
      rkFlusher.enqueue(ref, {
        code,
        label: clampStr(row.label, 80, code),
        shortTitle: clampStr(row.short_title, 30, code),
        category: clampStr(row.category, 60, 'Militar'),
        rankLevel: Number(row.rank_level) || RANK_LEVELS[code] || 20,
        commandPriority: Boolean(row.is_command_priority),
        active: row.is_active !== false,
        sortOrder: Number(row.sort_order) || 100
      }, true);
    }
    await rkFlusher.flush();
  }

  // 8. Releases do aplicativo
  if (shouldRun('releases')) {
    const rawReleases = await fetchSupabaseTable('app_releases', 'published_at');
    const relFlusher = new BatchFlusher(fsCtx?.db, 'app_releases', stats);
    for (const row of rawReleases) {
      const relId = safeId(row.id ?? `v${row.version_code}`, 'rel');
      const payload = {
        versionCode: Number(row.version_code) || 1,
        versionName: clampStr(row.version_name, 30, '1.0'),
        downloadUrl: clampStr(row.download_url, 400, 'https://github.com'),
        releaseNotes: clampStr(row.release_notes, 1500, ''),
        mandatory: Boolean(row.is_mandatory),
        active: row.is_active !== false,
        publishedAt: toTs(row.published_at || row.created_at)
      };
      if (row.sha256_checksum) payload.sha256Checksum = clampStr(row.sha256_checksum, 128);
      if (row.published_by) payload.publishedBy = clampStr(row.published_by, 128);
      const ref = fsCtx ? fsCtx.db.collection('app_releases').doc(relId) : null;
      relFlusher.enqueue(ref, payload, true);
    }
    await relFlusher.flush();
  }

  console.log('Resumo da migração:', JSON.stringify(stats, null, 2));
  console.log(isDryRun ? '\nSimulação concluída sem alterações no Firestore.\n' : '\nMigração concluída com sucesso!\n');
}

main().catch((err) => {
  console.error('Erro na migração:', err);
  process.exit(1);
});
