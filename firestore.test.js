const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const BOOTSTRAP_UID = "uid_bootstrap_admin";
const BOOTSTRAP_EMAIL = "anderbloxbr@gmail.com";
const TECH_UID = "uid_tech_01";
const TECH_EMAIL = "tech@4dsup.eb.mil.br";
const USER_UID = "uid_user_01";
const USER_EMAIL = "sgt.silva@4dsup.eb.mil.br";
const OTHER_UID = "uid_user_02";
const OTHER_EMAIL = "cb.souza@4dsup.eb.mil.br";
const MIGRATED_HASH =
  "a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 5000) {
  return new Date(Date.now() - msOffset);
}

function futureDate(msOffset = 60000) {
  return new Date(Date.now() + msOffset);
}

function ctxFor(uid, email, verified = true) {
  return testEnv
    .authenticatedContext(uid, {
      email,
      email_verified: verified,
    })
    .firestore();
}

async function seedUserWithRole(uid, email, role, status = "APROVADO") {
  const now = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("profiles").doc(uid).set({
      fullName: `Militar ${uid}`,
      warName: uid.toUpperCase(),
      email,
      bondType: "MILITAR",
      rankCode: "3SGT",
      sector: "STI",
      role,
      status,
      createdAt: now,
      updatedAt: now,
    });
    if (role === "SUPERADMIN" || role === "ADMINISTRADOR") {
      await db.collection("admins").doc(uid).set({
        userId: uid,
        role,
        grantedAt: now,
      });
    }
    if (role !== "USUARIO") {
      await db.collection("staff").doc(uid).set({
        userId: uid,
        role,
        operational: role !== "CONSULTA",
        grantedAt: now,
      });
    }
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated client is denied on all top-level collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const collections = [
    "profiles",
    "migrated_profiles",
    "admins",
    "staff",
    "tickets",
    "assets",
    "maintenance_records",
    "chat_rooms",
    "notifications",
    "user_devices",
    "audit_logs",
    "sectors",
    "military_ranks",
    "app_releases",
  ];
  for (const col of collections) {
    await assertFails(unauthDb.collection(col).get());
  }
  await assertFails(
    unauthDb.collection("tickets").doc("t1").set({
      protocol: "HD-2026-0001",
      requesterId: USER_UID,
      title: "Sem auth",
    })
  );
});

test("Bootstrap SUPERADMIN can self-provision profile, admins and staff; regular user cannot escalate role", async () => {
  const now = pastDate(2000);
  const bootstrapDb = ctxFor(BOOTSTRAP_UID, BOOTSTRAP_EMAIL, true);

  await assertSucceeds(
    bootstrapDb.collection("profiles").doc(BOOTSTRAP_UID).set({
      fullName: "Anderson Silva",
      warName: "ANDERSON",
      email: BOOTSTRAP_EMAIL,
      bondType: "MILITAR",
      rankCode: "3SGT",
      sector: "STI",
      role: "SUPERADMIN",
      status: "APROVADO",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bootstrapDb.collection("admins").doc(BOOTSTRAP_UID).set({
      userId: BOOTSTRAP_UID,
      role: "SUPERADMIN",
      grantedAt: now,
    })
  );
  await assertSucceeds(
    bootstrapDb.collection("staff").doc(BOOTSTRAP_UID).set({
      userId: BOOTSTRAP_UID,
      role: "SUPERADMIN",
      operational: true,
      grantedAt: now,
    })
  );

  // Regular user cannot self-create SUPERADMIN or APROVADO
  const userDb = ctxFor(USER_UID, USER_EMAIL, true);
  await assertFails(
    userDb.collection("profiles").doc(USER_UID).set({
      fullName: "Sgt Silva",
      email: USER_EMAIL,
      bondType: "MILITAR",
      rankCode: "3SGT",
      sector: "Almoxarifado",
      role: "SUPERADMIN",
      status: "APROVADO",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user can self-create USUARIO + PENDENTE (no @DocumentId `id` field)
  await assertSucceeds(
    userDb.collection("profiles").doc(USER_UID).set({
      fullName: "Sgt Silva",
      warName: "SILVA",
      email: USER_EMAIL,
      bondType: "MILITAR",
      rankCode: "3SGT",
      sector: "Almoxarifado",
      role: "USUARIO",
      status: "PENDENTE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user cannot self-approve or alter own role on update
  await assertFails(
    userDb.collection("profiles").doc(USER_UID).update({
      status: "APROVADO",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    userDb.collection("profiles").doc(USER_UID).update({
      role: "TECNICO",
      updatedAt: pastDate(500),
    })
  );

  // Regular user can update allowed self-editable fields
  await assertSucceeds(
    userDb.collection("profiles").doc(USER_UID).update({
      fullName: "Sgt Silva Atualizado",
      warName: "SILVA",
      sector: "Protocolo",
      updatedAt: pastDate(500),
    })
  );
});

test("Migrated Supabase profile claim preserves role/status once and blocks replay or wrong email", async () => {
  const past = pastDate(20000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("migrated_profiles").doc(MIGRATED_HASH).set({
      legacyUserId: "supa-uuid-123",
      email: TECH_EMAIL,
      fullName: "Cb Técnico Migrado",
      warName: "TECNICO",
      bondType: "MILITAR",
      rankCode: "CB",
      sector: "STI",
      role: "TECNICO",
      status: "APROVADO",
      claimed: false,
      createdAt: past,
      updatedAt: past,
    });
  });

  // Client cannot directly create migrated_profiles
  const userDb = ctxFor(USER_UID, USER_EMAIL, true);
  await assertFails(
    userDb.collection("migrated_profiles").doc("fakehash").set({
      email: USER_EMAIL,
      role: "SUPERADMIN",
      status: "APROVADO",
      claimed: false,
    })
  );

  // Wrong user cannot read or claim TECH's migrated_profile
  await assertFails(userDb.collection("migrated_profiles").doc(MIGRATED_HASH).get());

  // Unverified email cannot claim migrated_profile
  const unverifiedTechDb = ctxFor(TECH_UID, TECH_EMAIL, false);
  await assertFails(
    unverifiedTechDb.collection("migrated_profiles").doc(MIGRATED_HASH).get()
  );

  // Verified matching email can read and atomically claim via batch
  const techDb = ctxFor(TECH_UID, TECH_EMAIL, true);
  await assertSucceeds(
    techDb.collection("migrated_profiles").doc(MIGRATED_HASH).get()
  );

  const now = pastDate(1000);
  const batch = techDb.batch();
  batch.set(techDb.collection("profiles").doc(TECH_UID), {
    fullName: "Cb Técnico Migrado",
    warName: "TECNICO",
    email: TECH_EMAIL,
    bondType: "MILITAR",
    rankCode: "CB",
    sector: "STI",
    role: "TECNICO",
    status: "APROVADO",
    legacyUserId: "supa-uuid-123",
    migratedEmailHash: MIGRATED_HASH,
    createdAt: now,
    updatedAt: now,
  });
  batch.update(techDb.collection("migrated_profiles").doc(MIGRATED_HASH), {
    claimed: true,
    claimedByUid: TECH_UID,
    claimedAt: now,
    updatedAt: now,
  });
  await assertSucceeds(batch.commit());

  // Syncing staff registry document succeeds once profile is APROVADO TECNICO
  await assertSucceeds(
    techDb.collection("staff").doc(TECH_UID).set({
      userId: TECH_UID,
      role: "TECNICO",
      operational: true,
      grantedAt: now,
    })
  );

  // Second claim attempt fails because claimed == true
  const otherDb = ctxFor(OTHER_UID, TECH_EMAIL, true);
  await assertFails(
    otherDb.collection("profiles").doc(OTHER_UID).set({
      fullName: "Impostor",
      email: TECH_EMAIL,
      bondType: "MILITAR",
      rankCode: "CB",
      sector: "STI",
      role: "TECNICO",
      status: "APROVADO",
      migratedEmailHash: MIGRATED_HASH,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Tickets & subcollections: create, legacy claim, cross-user isolation, internal comments, attachments & timestamp guards", async () => {
  await seedUserWithRole(TECH_UID, TECH_EMAIL, "TECNICO", "APROVADO");
  await seedUserWithRole(USER_UID, USER_EMAIL, "USUARIO", "APROVADO");
  await seedUserWithRole(OTHER_UID, OTHER_EMAIL, "USUARIO", "APROVADO");

  const now = pastDate(5000);
  const userDb = ctxFor(USER_UID, USER_EMAIL, true);
  const otherDb = ctxFor(OTHER_UID, OTHER_EMAIL, true);
  const techDb = ctxFor(TECH_UID, TECH_EMAIL, true);

  // Create ticket mirroring Kotlin HelpDeskRepository.createTicket
  await assertSucceeds(
    userDb.collection("tickets").doc("ticket_new_1").set({
      protocol: "HD-2026-0101",
      requesterId: USER_UID,
      requesterEmail: USER_EMAIL,
      requesterName: "3º Sgt Silva",
      requesterRankCode: "3SGT",
      requesterRankLevel: 26,
      sector: "Almoxarifado",
      location: "Pavilhão B",
      title: "Impressora sem rede",
      description: "Impressora não responde ao ping na rede interna.",
      category: "Rede",
      priority: "Alta",
      status: "Aberto",
      slaDeadline: "2026-12-31T18:00:00Z",
      queueScore: 76,
      openedAt: now,
      updatedAt: now,
    })
  );

  // Reject future timestamp on ticket create
  await assertFails(
    userDb.collection("tickets").doc("ticket_future").set({
      protocol: "HD-2026-0102",
      requesterId: USER_UID,
      requesterName: "3º Sgt Silva",
      requesterRankCode: "3SGT",
      requesterRankLevel: 26,
      sector: "Almoxarifado",
      location: "Pavilhão B",
      title: "Teste timestamp futuro",
      description: "Tentativa de manipular openedAt.",
      category: "Rede",
      priority: "Alta",
      status: "Aberto",
      queueScore: 76,
      openedAt: futureDate(),
      updatedAt: now,
    })
  );

  // Kotlin owner query succeeds; unfiltered list fails for USUARIO; cross-user read fails
  await assertSucceeds(
    userDb.collection("tickets").where("requesterId", "==", USER_UID).get()
  );
  await assertFails(userDb.collection("tickets").get());
  await assertFails(otherDb.collection("tickets").doc("ticket_new_1").get());

  // Seed a migrated Supabase ticket with legacy requesterId + legacy subcollection docs
  const oldTime = pastDate(30000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("tickets").doc("ticket_legacy_1").set({
      protocol: "HD-2025-0999",
      requesterId: "legacy_supa_user_id",
      requesterEmail: USER_EMAIL,
      requesterName: "3º Sgt Silva",
      requesterRankCode: "3SGT",
      requesterRankLevel: 26,
      sector: "Almoxarifado",
      location: "Sala 2",
      title: "Chamado migrado",
      description: "Chamado criado originalmente no Supabase.",
      category: "Sistema",
      priority: "Media",
      status: "Em andamento",
      queueScore: 50,
      openedAt: oldTime,
      updatedAt: oldTime,
    });
    await db
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("comments")
      .doc("c_public")
      .set({
        ticketId: "ticket_legacy_1",
        requesterId: "legacy_supa_user_id",
        authorId: TECH_UID,
        authorName: "Cb Técnico",
        authorRole: "TECNICO",
        content: "Atendimento iniciado.",
        internal: false,
        createdAt: oldTime,
      });
    await db
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("comments")
      .doc("c_internal")
      .set({
        ticketId: "ticket_legacy_1",
        requesterId: "legacy_supa_user_id",
        authorId: TECH_UID,
        authorName: "Cb Técnico",
        authorRole: "TECNICO",
        content: "Nota interna restrita ao STI.",
        internal: true,
        createdAt: oldTime,
      });
    await db
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("history")
      .doc("h_1")
      .set({
        ticketId: "ticket_legacy_1",
        requesterId: "legacy_supa_user_id",
        actorId: TECH_UID,
        actorName: "Cb Técnico",
        action: "Status alterado",
        previousValue: "Aberto",
        newValue: "Em andamento",
        createdAt: oldTime,
      });
    await db
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("attachments")
      .doc("att_1")
      .set({
        ticketId: "ticket_legacy_1",
        requesterId: "legacy_supa_user_id",
        uploadedBy: "legacy_supa_user_id",
        fileName: "evidencia.png",
        mimeType: "image/png",
        sizeBytes: 12000,
        createdAt: oldTime,
      });
  });

  // Legacy ticket lookup by email + claim update
  await assertSucceeds(
    userDb.collection("tickets").where("requesterEmail", "==", USER_EMAIL).get()
  );
  await assertSucceeds(
    userDb.collection("tickets").doc("ticket_legacy_1").update({
      requesterId: USER_UID,
      updatedAt: pastDate(1000),
    })
  );

  // After claiming parent ticket, user can read public comments, history & attachments (matching Kotlin queries)
  await assertSucceeds(
    userDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("comments")
      .where("internal", "==", false)
      .get()
  );
  await assertSucceeds(
    userDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("history")
      .get()
  );
  await assertSucceeds(
    userDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("attachments")
      .get()
  );

  // Regular user CANNOT read internal comments or create internal comments
  await assertFails(
    userDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("comments")
      .doc("c_internal")
      .get()
  );
  await assertFails(
    userDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("comments")
      .get()
  );
  await assertFails(
    userDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("comments")
      .doc("c_user_internal")
      .set({
        ticketId: "ticket_legacy_1",
        requesterId: USER_UID,
        authorId: USER_UID,
        authorName: "3º Sgt Silva",
        authorRole: "USUARIO",
        content: "Tentando nota interna",
        internal: true,
        createdAt: pastDate(500),
      })
  );

  // Oversized attachment > 600000 bytes is rejected
  await assertFails(
    userDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("attachments")
      .doc("att_big")
      .set({
        ticketId: "ticket_legacy_1",
        requesterId: USER_UID,
        uploadedBy: USER_UID,
        fileName: "gigante.jpg",
        mimeType: "image/jpeg",
        sizeBytes: 700000,
        createdAt: pastDate(500),
      })
  );

  // Technician can read all tickets & internal comments and update status
  await assertSucceeds(techDb.collection("tickets").get());
  await assertSucceeds(
    techDb
      .collection("tickets")
      .doc("ticket_legacy_1")
      .collection("comments")
      .get()
  );
  await assertSucceeds(
    techDb.collection("tickets").doc("ticket_legacy_1").update({
      assetId: "asset_1",
      assetLabel: "PAT-001 — Estação STI-01",
      updatedAt: pastDate(320),
    })
  );
  await assertSucceeds(
    techDb.collection("tickets").doc("ticket_legacy_1").update({
      status: "Resolvido",
      solutionApplied: "Serviço de spooler reiniciado.",
      closedAt: pastDate(300),
      updatedAt: pastDate(300),
    })
  );

  // Requester cannot arbitrarily alter assetId, title/priority, or jump to Em andamento
  await assertFails(
    userDb.collection("tickets").doc("ticket_legacy_1").update({
      assetId: "asset_hijack",
      assetLabel: "Outro",
      updatedAt: pastDate(260),
    })
  );
  await assertFails(
    userDb.collection("tickets").doc("ticket_legacy_1").update({
      status: "Em andamento",
      updatedAt: pastDate(250),
    })
  );
  await assertFails(
    userDb.collection("tickets").doc("ticket_legacy_1").update({
      status: "Encerrado",
      priority: "Crítica",
      updatedAt: pastDate(250),
    })
  );

  // Other user cannot confirm or reopen another requester's ticket
  await assertFails(
    otherDb.collection("tickets").doc("ticket_legacy_1").update({
      status: "Encerrado",
      closedAt: pastDate(200),
      updatedAt: pastDate(200),
    })
  );

  // Requester can reopen Resolvido -> Aberto, and after re-resolve confirm Resolvido -> Encerrado
  await assertSucceeds(
    userDb.collection("tickets").doc("ticket_legacy_1").update({
      status: "Aberto",
      closedAt: null,
      updatedAt: pastDate(200),
    })
  );
  await assertSucceeds(
    techDb.collection("tickets").doc("ticket_legacy_1").update({
      status: "Resolvido",
      closedAt: pastDate(150),
      updatedAt: pastDate(150),
    })
  );
  await assertSucceeds(
    userDb.collection("tickets").doc("ticket_legacy_1").update({
      status: "Encerrado",
      closedAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );
});

test("Chat rooms & messages: SUPPORT_DESK, STI_TEAM isolation, and internalNote memberUids guard", async () => {
  await seedUserWithRole(TECH_UID, TECH_EMAIL, "TECNICO", "APROVADO");
  await seedUserWithRole(USER_UID, USER_EMAIL, "USUARIO", "APROVADO");
  await seedUserWithRole(OTHER_UID, OTHER_EMAIL, "USUARIO", "APROVADO");

  const now = pastDate(5000);
  const userDb = ctxFor(USER_UID, USER_EMAIL, true);
  const otherDb = ctxFor(OTHER_UID, OTHER_EMAIL, true);
  const techDb = ctxFor(TECH_UID, TECH_EMAIL, true);

  // Regular user cannot create STI_TEAM room
  await assertFails(
    userDb.collection("chat_rooms").doc("sti_room_bad").set({
      ownerUid: USER_UID,
      ownerEmail: USER_EMAIL,
      createdByName: "3º Sgt Silva",
      channelType: "STI_TEAM",
      title: "Canal Interno",
      status: "OPEN",
      memberUids: [USER_UID],
      messageCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Technician creates STI_TEAM room
  await assertSucceeds(
    techDb.collection("chat_rooms").doc("sti_main").set({
      ownerUid: TECH_UID,
      ownerEmail: TECH_EMAIL,
      createdByName: "Cb Técnico",
      channelType: "STI_TEAM",
      title: "Plantão STI",
      status: "OPEN",
      memberUids: [TECH_UID],
      messageCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user creates SUPPORT_DESK room
  const deskId = `desk_${USER_UID}`;
  await assertSucceeds(
    userDb.collection("chat_rooms").doc(deskId).set({
      ownerUid: USER_UID,
      ownerEmail: USER_EMAIL,
      createdByName: "3º Sgt Silva",
      channelType: "SUPPORT_DESK",
      title: "Atendimento Direto STI",
      sector: "Almoxarifado",
      status: "OPEN",
      memberUids: [USER_UID],
      messageCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user sends message & increments messageCount atomically
  const msgBatch = userDb.batch();
  msgBatch.set(
    userDb.collection("chat_rooms").doc(deskId).collection("messages").doc("m1"),
    {
      roomId: deskId,
      senderUid: USER_UID,
      senderName: "3º Sgt Silva",
      senderRole: "USUARIO",
      body: "Preciso de suporte no ramal.",
      internalNote: false,
      memberUids: [USER_UID],
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    }
  );
  msgBatch.update(userDb.collection("chat_rooms").doc(deskId), {
    lastMessagePreview: "Preciso de suporte no ramal.",
    lastMessageSender: "3º Sgt Silva",
    lastMessageAt: pastDate(1000),
    messageCount: 1,
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(msgBatch.commit());

  // Technician cannot send internalNote if non-staff UID is included in memberUids
  await assertFails(
    techDb.collection("chat_rooms").doc(deskId).collection("messages").doc("m_bad_internal").set({
      roomId: deskId,
      senderUid: TECH_UID,
      senderName: "Cb Técnico",
      senderRole: "TECNICO",
      body: "Nota interna com membro vazado",
      internalNote: true,
      memberUids: [USER_UID, TECH_UID],
      createdAt: pastDate(800),
      updatedAt: pastDate(800),
    })
  );

  // Technician sends internalNote safely with memberUids = [TECH_UID]
  await assertSucceeds(
    techDb.collection("chat_rooms").doc(deskId).collection("messages").doc("m_internal").set({
      roomId: deskId,
      senderUid: TECH_UID,
      senderName: "Cb Técnico",
      senderRole: "TECNICO",
      body: "Verificar switch da ala norte.",
      internalNote: true,
      memberUids: [TECH_UID],
      createdAt: pastDate(700),
      updatedAt: pastDate(700),
    })
  );

  // Kotlin member queries succeed; other user & unfiltered reads fail
  await assertSucceeds(
    userDb.collection("chat_rooms").where("memberUids", "array-contains", USER_UID).get()
  );
  await assertSucceeds(
    userDb
      .collection("chat_rooms")
      .where("ownerEmail", "==", USER_EMAIL)
      .where("channelType", "in", ["SUPPORT_DESK", "TICKET"])
      .get()
  );
  await assertSucceeds(
    userDb
      .collection("chat_rooms")
      .doc(deskId)
      .collection("messages")
      .where("memberUids", "array-contains", USER_UID)
      .get()
  );
  await assertFails(userDb.collection("chat_rooms").get());
  await assertFails(otherDb.collection("chat_rooms").doc(deskId).get());
  await assertFails(userDb.collection("chat_rooms").doc("sti_main").get());
  await assertFails(
    userDb
      .collection("chat_rooms")
      .doc(deskId)
      .collection("messages")
      .doc("m_internal")
      .get()
  );
});

test("Assets, maintenance, notifications, user_devices, audit_logs & admin catalogs enforce RBAC and immutability", async () => {
  await seedUserWithRole(BOOTSTRAP_UID, BOOTSTRAP_EMAIL, "SUPERADMIN", "APROVADO");
  await seedUserWithRole(TECH_UID, TECH_EMAIL, "TECNICO", "APROVADO");
  await seedUserWithRole(USER_UID, USER_EMAIL, "USUARIO", "APROVADO");
  await seedUserWithRole(OTHER_UID, OTHER_EMAIL, "USUARIO", "APROVADO");

  const now = pastDate(3000);
  const adminDb = ctxFor(BOOTSTRAP_UID, BOOTSTRAP_EMAIL, true);
  const techDb = ctxFor(TECH_UID, TECH_EMAIL, true);
  const userDb = ctxFor(USER_UID, USER_EMAIL, true);
  const otherDb = ctxFor(OTHER_UID, OTHER_EMAIL, true);

  // Admin writes catalogs & release
  await assertSucceeds(
    adminDb.collection("sectors").doc("sti").set({ name: "STI", active: true })
  );
  await assertSucceeds(
    adminDb.collection("military_ranks").doc("3SGT").set({
      code: "3SGT",
      label: "3º Sargento",
      shortTitle: "3º Sgt",
      category: "Praças",
      rankLevel: 26,
      commandPriority: false,
      active: true,
    })
  );
  await assertSucceeds(
    adminDb.collection("app_releases").doc("v_3").set({
      versionCode: 3,
      versionName: "1.5",
      downloadUrl: "https://example.mil.br/updates/app-debug.apk",
      releaseNotes: "Migração Firebase",
      mandatory: false,
      published: true,
      publishedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("app_releases").doc("v_4").set({
      versionCode: 4,
      versionName: "1.6",
      downloadUrl: "https://example.mil.br/updates/app-v1.6.apk",
      releaseNotes: "Rascunho aguardando publicação",
      mandatory: true,
      published: false,
      publishedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("notifications").doc("n_app_update_1").set({
      userId: USER_UID,
      userEmail: USER_EMAIL,
      title: "Nova versão v1.5 do Help Desk disponível",
      message: "Versão v1.5 (build 3) já disponível.",
      eventType: "APP_UPDATE",
      referenceId: "v_3",
      read: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // User can read catalogs & releases, cannot mutate them
  await assertSucceeds(userDb.collection("sectors").get());
  await assertSucceeds(userDb.collection("military_ranks").get());
  await assertSucceeds(userDb.collection("app_releases").get());
  await assertFails(
    userDb.collection("sectors").doc("hack").set({ name: "Hack", active: true })
  );

  // Technician creates asset & maintenance; regular user cannot create asset
  await assertFails(
    userDb.collection("assets").doc("asset_bad").set({
      patrimonyCode: "PAT-999",
      identification: "Monitor",
      assetType: "Monitor",
      manufacturer: "Dell",
      model: "P24",
      location: "STI",
      responsibleName: "Sgt",
      conditionState: "Bom",
      status: "Ativo",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    techDb.collection("assets").doc("asset_1").set({
      patrimonyCode: "PAT-001",
      identification: "Estação STI-01",
      assetType: "Computador",
      manufacturer: "Dell",
      model: "OptiPlex",
      sector: "STI",
      location: "STI",
      ipAddress: "10.67.12.10",
      responsibleName: "Cb Técnico",
      specsSummary: "i5 / 16GB / SSD 256GB",
      conditionState: "Bom",
      status: "Ativo",
      createdAt: now,
      updatedAt: now,
    })
  );
  // Asset without patrimonyCode / manufacturer / model / responsibleName succeeds
  await assertSucceeds(
    techDb.collection("assets").doc("asset_no_pat").set({
      identification: "Impressora Almoxarifado",
      assetType: "Impressora",
      sector: "Almoxarifado",
      ipAddress: "10.67.12.55",
      conditionState: "Bom",
      status: "Ativo",
      createdAt: now,
      updatedAt: now,
    })
  );
  // Staff can update all fields including adding/changing patrimonyCode, sector, ipAddress, and holder
  await assertSucceeds(
    techDb.collection("assets").doc("asset_no_pat").update({
      patrimonyCode: "PAT-777",
      assetType: "Notebook",
      sector: "1ª Seção",
      ipAddress: "10.67.12.88",
      responsibleName: "3º Sgt Azevedo",
      specsSummary: "i7 / 16GB",
      updatedAt: now,
    })
  );
  await assertSucceeds(userDb.collection("assets").get());
  await assertSucceeds(
    techDb.collection("maintenance_records").doc("maint_1").set({
      assetId: "asset_1",
      assetPatrimony: "PAT-001",
      maintenanceType: "Preventiva",
      description: "Limpeza e atualização BIOS.",
      technicianId: TECH_UID,
      technicianName: "Cb Técnico",
      status: "Concluída",
      performedAt: now,
    })
  );

  // User device registration & cross-user protection
  const devId = `${USER_UID}_inst_001`;
  await assertSucceeds(
    userDb.collection("user_devices").doc(devId).set({
      userId: USER_UID,
      installationUuid: "inst_001",
      manufacturer: "Samsung",
      model: "Galaxy A54",
      androidVersion: "14",
      apiLevel: 34,
      appVersion: "1.5",
      fcmToken: "fcm_tok_123",
      revoked: false,
      firstRegisteredAt: now,
      lastSeenAt: now,
    })
  );
  await assertSucceeds(
    userDb.collection("user_devices").where("userId", "==", USER_UID).get()
  );
  await assertFails(otherDb.collection("user_devices").doc(devId).get());

  // Notifications: user creates/reads own & marks read; cannot read other's
  await assertSucceeds(
    techDb.collection("notifications").doc("n_user_1").set({
      userId: USER_UID,
      userEmail: USER_EMAIL,
      title: "Chamado atualizado",
      message: "Seu chamado entrou em atendimento.",
      eventType: "TICKET_UPDATE",
      referenceId: "ticket_new_1",
      read: false,
      createdAt: now,
    })
  );
  await assertSucceeds(
    userDb.collection("notifications").where("userId", "==", USER_UID).get()
  );
  await assertSucceeds(
    userDb.collection("notifications").doc("n_user_1").update({
      read: true,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(otherDb.collection("notifications").doc("n_user_1").get());

  // Audit logs: staff append-only, regular user denied, updates/deletes denied even for admin
  await assertSucceeds(
    techDb.collection("audit_logs").doc("log_1").set({
      actorId: TECH_UID,
      actorEmail: TECH_EMAIL,
      action: "UPDATE_TICKET",
      entityType: "TICKET",
      entityId: "ticket_new_1",
      details: "Status alterado para Em andamento",
      createdAt: now,
    })
  );
  await assertFails(userDb.collection("audit_logs").get());
  await assertFails(
    adminDb.collection("audit_logs").doc("log_1").update({ details: "Adulterado" })
  );
  await assertFails(adminDb.collection("audit_logs").doc("log_1").delete());
});
