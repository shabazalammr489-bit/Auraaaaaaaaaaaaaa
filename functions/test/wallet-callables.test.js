"use strict";

const assert = require("node:assert/strict");
const Module = require("node:module");
const test = require("node:test");

function clone(value) {
  return value == null ? value : JSON.parse(JSON.stringify(value));
}

function lookup(root, path) {
  return path.split("/").filter(Boolean).reduce((node, key) => node?.[key], root);
}

function write(root, path, value) {
  const keys = path.split("/").filter(Boolean);
  let node = root;
  for (const key of keys.slice(0, -1)) node = node[key] ||= {};
  node[keys.at(-1)] = clone(value);
}

class FakeDatabase {
  constructor(value) {
    this.value = value;
    this.counter = 0;
  }

  ref(path = "") {
    const database = this;
    return {
      push: () => ({ key: `generated-${++database.counter}` }),
      async once() {
        const value = path ? lookup(database.value, path) : database.value;
        return { val: () => clone(value) };
      },
      async set(value) {
        if (path) write(database.value, path, value);
        else database.value = clone(value);
      },
      async update(values) {
        const next = { ...(path ? lookup(database.value, path) || {} : database.value) };
        for (const [key, value] of Object.entries(values)) {
          if (value === null) delete next[key];
          else next[key] = clone(value);
        }
        if (path) write(database.value, path, next);
        else database.value = next;
      },
      async transaction(updater) {
        const current = path ? lookup(database.value, path) : database.value;
        const next = updater(clone(current));
        if (next === undefined) return { committed: false, snapshot: { val: () => clone(current) } };
        if (path) write(database.value, path, next);
        else database.value = clone(next);
        return { committed: true, snapshot: { val: () => clone(next) } };
      },
    };
  }
}

function loadFunctions(database) {
  const originalLoad = Module._load;
  const modules = {
    "firebase-admin/app": { initializeApp() {} },
    "firebase-admin/auth": {
      getAuth: () => ({ getUser: async (uid) => ({ uid }) }),
    },
    "firebase-admin/database": { getDatabase: () => database },
    "firebase-functions": { logger: { error() {} } },
    "firebase-functions/v2": { setGlobalOptions() {} },
    "firebase-functions/v2/https": {
      HttpsError: class HttpsError extends Error {
        constructor(code, message) {
          super(message);
          this.code = code;
        }
      },
      onCall: (_options, handler) => handler,
    },
  };
  Module._load = function (request, parent, isMain) {
    if (Object.hasOwn(modules, request)) return modules[request];
    return originalLoad.call(this, request, parent, isMain);
  };
  try {
    return require("../index");
  } finally {
    Module._load = originalLoad;
    delete require.cache[require.resolve("../index")];
  }
}

function authenticatedRequest(uid, data = {}) {
  return {
    data,
    auth: {
      uid,
      token: {
        email: `${uid}@example.test`,
        email_verified: true,
        auth_time: Math.floor(Date.now() / 1000),
      },
    },
  };
}

test("wallet callables use Android wallet fields and idempotent request contracts", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: {
      user: {
        wallet: {
          freeAllowance: 0,
          freeRemaining: 0,
          freeUsedInCycle: 0,
          cycleStartedAt: 0,
          nextResetAt: 0,
          bonusBalance: 3,
          bonusExpiresAt: 0,
          paidBalance: 10,
        },
      },
    },
  });
  const endpoints = loadFunctions(database);
  const grantRequest = authenticatedRequest("owner", {
    uid: "user",
    amount: 5,
    category: "paid",
    reason: "Customer support credit",
    adminEmail: "owner@example.test",
    idempotencyKey: "grant-key-12345678",
  });
  const firstGrant = await endpoints.grantTokens(grantRequest);
  const retryGrant = await endpoints.grantTokens(grantRequest);
  assert.equal(firstGrant.balance, 18);
  assert.equal(firstGrant.duplicate, false);
  assert.ok(firstGrant.notificationId);
  assert.equal(retryGrant.duplicate, true);
  assert.equal(retryGrant.notificationId, firstGrant.notificationId);
  assert.equal(database.value.users.user.wallet.paidBalance, 15);
  assert.equal(
    database.value.userNotifications.user.items[firstGrant.notificationId].type,
    "tokens_granted",
  );

  const consumed = await endpoints.consumeTokensIdempotent(
    authenticatedRequest("user", {
      uid: "user",
      totalTokens: 4,
      requestId: "consume-key-123456",
      model: "model-a",
      provider: "provider-a",
      createdAtMs: 1_700_000_000_000,
    }),
  );
  assert.equal(consumed.remainingBalance, 14);
  assert.equal(consumed.consumed, true);
  assert.deepEqual(consumed.debits, { free_daily: 0, referral: 0, bonus: 3, paid: 1 });
  const duplicateConsume = await endpoints.consumeTokensIdempotent(
    authenticatedRequest("user", {
      uid: "user",
      totalTokens: 4,
      requestId: "consume-key-123456",
      model: "model-a",
      provider: "provider-a",
      createdAtMs: 1_700_000_000_000,
    }),
  );
  assert.equal(duplicateConsume.duplicate, true);
  assert.equal(database.value.users.user.wallet.paidBalance, 14);
  const insufficient = await endpoints.consumeTokensIdempotent(
    authenticatedRequest("user", {
      uid: "user",
      totalTokens: 100,
      requestId: "insufficient-key-123",
      model: "model-a",
      provider: "provider-a",
      createdAtMs: 1_700_000_000_000,
    }),
  );
  assert.equal(insufficient.consumed, false);
  assert.equal(database.value.users.user.wallet.paidBalance, 14);
  assert.equal(Object.keys(database.value.tokenTransactions).filter((key) => /^[a-f0-9]{64}$/.test(key)).length, 3);
});

test("referral rewards atomically credit both users once after the first completed AI request", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: {
      inviter: {
        wallet: {
          freeAllowance: 0,
          freeRemaining: 0,
          freeUsedInCycle: 0,
          cycleStartedAt: 0,
          nextResetAt: 0,
          referralBalance: 0,
          bonusBalance: 0,
          bonusExpiresAt: 0,
          paidBalance: 0,
        },
      },
      referred: {
        wallet: {
          freeAllowance: 0,
          freeRemaining: 0,
          freeUsedInCycle: 0,
          cycleStartedAt: 0,
          nextResetAt: 0,
          referralBalance: 0,
          bonusBalance: 0,
          bonusExpiresAt: 0,
          paidBalance: 5,
        },
      },
    },
  });
  const endpoints = loadFunctions(database);
  const referralInfo = await endpoints.getMyReferralInfo(authenticatedRequest("inviter"));
  assert.match(referralInfo.referralCode, /^[A-F0-9]{12}$/);
  assert.equal(referralInfo.rewardTokens, 500_000);

  const applied = await endpoints.applyReferralCode(
    authenticatedRequest("referred", { referralCode: referralInfo.referralCode }),
  );
  assert.equal(applied.status, "pending");
  assert.equal(applied.duplicate, false);
  const duplicateApply = await endpoints.applyReferralCode(
    authenticatedRequest("referred", { referralCode: referralInfo.referralCode }),
  );
  assert.equal(duplicateApply.duplicate, true);

  const consumeRequest = authenticatedRequest("referred", {
    uid: "referred",
    totalTokens: 1,
    requestId: "first-ai-request-123456",
    model: "model-a",
    provider: "provider-a",
    createdAtMs: 1_700_000_000_000,
  });
  const consumed = await endpoints.consumeTokensIdempotent(consumeRequest);
  assert.equal(consumed.consumed, true);
  assert.equal(consumed.referralRewarded, true);
  assert.equal(database.value.users.inviter.wallet.referralBalance, 500_000);
  assert.equal(database.value.users.referred.wallet.referralBalance, 500_000);
  assert.equal(database.value.users.inviter.wallet.totalReferralGranted, 500_000);
  assert.equal(database.value.users.referred.wallet.totalReferralGranted, 500_000);
  assert.equal(database.value.referrals.byReferredUid.referred.status, "rewarded");
  assert.equal(
    database.value.referrals.byInviterUid.inviter.referrals.referred.status,
    "rewarded",
  );
  assert.equal(
    Object.values(database.value.tokenTransactions).filter((record) =>
      record?.operation === "referral_reward",
    ).length,
    2,
  );

  const duplicateConsume = await endpoints.consumeTokensIdempotent(consumeRequest);
  assert.equal(duplicateConsume.duplicate, true);
  assert.equal(database.value.users.inviter.wallet.referralBalance, 500_000);
  assert.equal(database.value.users.referred.wallet.referralBalance, 500_000);
  const finalInfo = await endpoints.getMyReferralInfo(authenticatedRequest("inviter"));
  assert.equal(finalInfo.rewardedReferralsCount, 1);
});

test("referral rewards require a successful charge and cannot be self-applied or applied late", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: {
      inviter: { wallet: { freeAllowance: 0, freeRemaining: 0 } },
      self: { wallet: { freeAllowance: 0, freeRemaining: 0 } },
      late: { wallet: { freeAllowance: 0, freeRemaining: 0, paidBalance: 5 } },
    },
  });
  const endpoints = loadFunctions(database);
  const ownCode = await endpoints.getMyReferralInfo(authenticatedRequest("inviter"));
  await assert.rejects(
    endpoints.applyReferralCode(authenticatedRequest("inviter", { referralCode: ownCode.referralCode })),
    (error) => error.code === "failed-precondition",
  );
  const selfCode = await endpoints.getMyReferralInfo(authenticatedRequest("self"));
  await assert.rejects(
    endpoints.applyReferralCode(authenticatedRequest("self", { referralCode: selfCode.referralCode })),
    (error) => error.code === "failed-precondition",
  );
  const lateCode = await endpoints.getMyReferralInfo(authenticatedRequest("late"));
  database.value.users.late.usage_events = {
    prior: { uid: "late", success: true, status: "success" },
  };
  await assert.rejects(
    endpoints.applyReferralCode(authenticatedRequest("late", { referralCode: ownCode.referralCode })),
    (error) => error.code === "failed-precondition",
  );
  const applied = await endpoints.applyReferralCode(
    authenticatedRequest("self", { referralCode: lateCode.referralCode }),
  );
  const failedCharge = await endpoints.consumeTokensIdempotent(
    authenticatedRequest("self", {
      uid: "self",
      totalTokens: 1,
      requestId: "insufficient-referral-123",
      model: "model-a",
      provider: "provider-a",
      createdAtMs: 1_700_000_000_000,
    }),
  );
  assert.equal(applied.status, "pending");
  assert.equal(failedCharge.consumed, false);
  assert.equal(failedCharge.referralRewarded, false);
  assert.equal(database.value.users.late.wallet.referralBalance || 0, 0);
  assert.equal(database.value.users.self.wallet.referralBalance || 0, 0);
});

test("concurrent token charges do not overspend or award a referral twice", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: {
      inviter: { wallet: { freeAllowance: 0, freeRemaining: 0 } },
      referred: { wallet: { freeAllowance: 0, freeRemaining: 0, paidBalance: 2 } },
      limited: { wallet: { freeAllowance: 0, freeRemaining: 0, paidBalance: 10 } },
    },
  });
  const endpoints = loadFunctions(database);
  const referral = await endpoints.getMyReferralInfo(authenticatedRequest("inviter"));
  await endpoints.applyReferralCode(
    authenticatedRequest("referred", { referralCode: referral.referralCode }),
  );
  const charge = (uid, requestId, totalTokens) => endpoints.consumeTokensIdempotent(
    authenticatedRequest(uid, {
      uid,
      requestId,
      totalTokens,
      model: "model-a",
      provider: "provider-a",
      createdAtMs: 1_700_000_000_000,
    }),
  );

  const referralCharges = await Promise.all([
    charge("referred", "referral-charge-0001", 1),
    charge("referred", "referral-charge-0002", 1),
  ]);
  assert.equal(referralCharges.filter((result) => result.referralRewarded).length, 1);
  assert.equal(database.value.users.inviter.wallet.referralBalance, 500_000);
  assert.equal(database.value.users.referred.wallet.totalReferralGranted, 500_000);
  assert.equal(database.value.users.referred.wallet.referralBalance, 499_999);

  const limitedCharges = await Promise.all([
    charge("limited", "limited-charge-0001", 7),
    charge("limited", "limited-charge-0002", 7),
  ]);
  assert.equal(limitedCharges.filter((result) => result.consumed).length, 1);
  assert.equal(limitedCharges.filter((result) => !result.consumed).length, 1);
  assert.equal(database.value.users.limited.wallet.paidBalance, 3);
  assert.equal(database.value.users.limited.wallet.totalPaidConsumed, 7);
});

test("scope deductions cannot spend another bucket and admin wallet writes require recent auth", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: {
      user: {
        wallet: {
          freeAllowance: 0,
          freeRemaining: 0,
          freeUsedInCycle: 0,
          cycleStartedAt: 0,
          nextResetAt: 0,
          bonusBalance: 2,
          bonusExpiresAt: 0,
          paidBalance: 8,
        },
      },
    },
  });
  const endpoints = loadFunctions(database);
  await assert.rejects(
    endpoints.deductTokensFromScope(authenticatedRequest("owner", {
      uid: "user",
      amount: 3,
      scope: "bonus",
      reason: "Scoped deduction",
      adminEmail: "owner@example.test",
      idempotencyKey: "deduct-key-123456",
    })),
    (error) => error.code === "failed-precondition",
  );
  await assert.rejects(
    endpoints.grantTokens({
      ...authenticatedRequest("owner", {
        uid: "user",
        amount: 1,
        reason: "Support credit",
        category: "bonus",
        adminEmail: "owner@example.test",
        idempotencyKey: "grant-key-1234567",
      }),
      auth: {
        ...authenticatedRequest("owner").auth,
        token: { ...authenticatedRequest("owner").auth.token, auth_time: 1 },
      },
    }),
    (error) => error.code === "failed-precondition",
  );
  assert.equal(database.value.users.user.wallet.bonusBalance, 2);
});

test("wallet-manager roles can grant tokens without profile permissions", async () => {
  const database = new FakeDatabase({
    adminSystem: {
      owner: {
        uid: "owner",
        admins: {
          walletAdmin: { status: "active", roleId: "wallet-manager" },
          legacyAdmin: { status: "active", roleId: "legacy-profile" },
          viewer: { status: "active", roleId: "viewer" },
        },
        roles: {
          "wallet-manager": { status: "active", permissions: ["tokens.wallet.manage"] },
          "legacy-profile": { status: "active", permissions: ["users.profile"] },
          viewer: { status: "active", permissions: ["users.view"] },
        },
      },
    },
    users: { user: { wallet: { freeAllowance: 0, freeRemaining: 0, paidBalance: 20 } } },
  });
  const endpoints = loadFunctions(database);
  const request = (uid, idempotencyKey) => authenticatedRequest(uid, {
    uid: "user",
    category: "bonus",
    amount: 5,
    reason: "Wallet operator reward",
    adminEmail: `${uid}@example.test`,
    idempotencyKey,
  });

  const grant = await endpoints.grantTokens(request("walletAdmin", "wallet-grant-123456"));
  assert.equal(grant.wallet.bonusBalance, 5);
  assert.equal(database.value.users.user.wallet.paidBalance, 20);
  const legacyGrant = await endpoints.grantTokens(request("legacyAdmin", "legacy-grant-123456"));
  assert.equal(legacyGrant.wallet.bonusBalance, 10);
  await assert.rejects(
    endpoints.grantTokens(request("viewer", "viewer-grant-123456")),
    (error) => error.code === "permission-denied",
  );
  assert.equal(database.value.users.user.wallet.bonusBalance, 10);
});

test("authorized admin bonus grants and scoped deductions preserve expiration and history", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: { user: { wallet: { freeAllowance: 0, freeRemaining: 0, paidBalance: 75 } } },
  });
  const endpoints = loadFunctions(database);
  const expiresAtMs = Date.now() + 10 * 24 * 60 * 60 * 1000;
  const granted = await endpoints.grantTokens(authenticatedRequest("owner", {
    uid: "user",
    category: "bonus",
    amount: 600,
    reason: "Support bonus",
    adminEmail: "owner@example.test",
    expiresAtMs,
    idempotencyKey: "bonus-grant-123456",
  }));
  assert.equal(granted.success, true);
  assert.equal(granted.wallet.bonusBalance, 600);
  assert.equal(granted.wallet.bonusExpiresAt, expiresAtMs);
  assert.equal(database.value.users.user.wallet.paidBalance, 75);

  const deducted = await endpoints.deductTokensFromScope(authenticatedRequest("owner", {
    uid: "user",
    scope: "bonus",
    amount: 200,
    reason: "Bonus correction",
    adminEmail: "owner@example.test",
    idempotencyKey: "bonus-deduct-123456",
  }));
  assert.equal(deducted.success, true);
  assert.equal(deducted.wallet.bonusBalance, 400);
  assert.equal(deducted.wallet.bonusExpiresAt, expiresAtMs);
  assert.equal(database.value.users.user.wallet.bonusBalance, 400);
  assert.equal(database.value.users.user.wallet.paidBalance, 75);
  assert.ok(database.value.tokenTransactions[granted.transactionId]);
  assert.ok(database.value.tokenTransactions[deducted.transactionId]);
});

test("ensureWalletAndCheckReset resets free allowance and expires bonus idempotently", async () => {
  const today = new Date().toISOString().slice(0, 10);
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: {
      resetUser: {
        wallet: {
          freeAllowance: 10,
          freeRemaining: 1,
          freeUsedInCycle: 9,
          cycleStartedAt: Date.now() - 2 * 24 * 60 * 60 * 1000,
          nextResetAt: Date.now() - 1,
          bonusBalance: 5,
          bonusExpiresAt: Date.now() - 1,
          paidBalance: 4,
        },
      },
    },
  });
  const endpoints = loadFunctions(database);
  const request = authenticatedRequest("resetUser", { uid: "resetUser" });
  const reset = await endpoints.ensureWalletAndCheckReset(request);
  assert.equal(reset.wallet.freeRemaining, 10);
  assert.equal(reset.wallet.bonusBalance, 0);
  assert.equal(reset.wallet.paidBalance, 4);
  assert.ok(reset.serverNowMs > 0);
  assert.ok(reset.wallet.nextResetAt > reset.serverNowMs);
  const duplicate = await endpoints.ensureWalletAndCheckReset(request);
  assert.equal(duplicate.wallet.freeRemaining, 10);
  assert.equal(duplicate.duplicate, true);
  assert.equal(
    database.value.tokenTransactions.usage.byUser.resetUser.daily[today].count,
    1,
  );
  assert.equal(
    database.value.tokenTransactions.usage.global.daily[today].resets,
    1,
  );
  assert.equal(database.value.users.resetUser.wallet.freeUsedInCycle, 0);
});

test("notification, appeal, and install-risk writes stay server-side and risk reads are scoped", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: { target: { status: "frozen", aiEnabled: false } },
    accountAppeals: {
      appeal1: { uid: "target", status: "pending" },
    },
  });
  const endpoints = loadFunctions(database);
  const sent = await endpoints.sendUserNotification(
    authenticatedRequest("owner", {
      uid: "target",
      type: "account_notice",
      title: "Appeal update",
      message: "Your account appeal is being reviewed.",
      adminEmail: "owner@example.test",
      metadata: { case: "appeal1" },
      idempotencyKey: "notice-key-1234567",
    }),
  );
  assert.equal(sent.uid, "target");
  assert.equal(
    database.value.userNotifications.target.items[sent.notificationId].message,
    "Your account appeal is being reviewed.",
  );

  const reviewed = await endpoints.reviewAccountAppeal(
    authenticatedRequest("owner", {
      appealId: "appeal1",
      decision: "approve",
      reason: "Appeal evidence verified.",
      unblockUser: true,
    }),
  );
  assert.equal(reviewed.status, "approved");
  assert.equal(database.value.users.target.status, "active");
  assert.equal(database.value.accountAppeals.appeal1.actionType, "users.reactivate");

  const signal = await endpoints.recordInstallRiskSignal(
    authenticatedRequest("target", {
      uid: "target",
      riskLevel: "high",
      signals: ["rooted_device"],
      installHash: "a".repeat(64),
      signalId: "risk-signal-1",
    }),
  );
  assert.equal(signal.recorded, true);
  assert.equal(database.value.riskSignals["risk-signal-1"].riskLevel, "high");
  const profile = await endpoints.getUserRiskSignal(authenticatedRequest("target", { uid: "target" }));
  const { lastCheckedAt, ...profileFields } = profile;
  assert.deepEqual(profileFields, {
    installHash: "a".repeat(64),
    riskScore: 70,
    riskFlags: ["rooted_device"],
    associatedAccountsCount: 0,
  });
  assert.ok(lastCheckedAt > 0);
  await assert.rejects(
    endpoints.getUserRiskSignal(authenticatedRequest("target", { uid: "owner" })),
    (error) => error.code === "permission-denied",
  );
});

test("admin migration callables write only their stable RTDB paths", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: { target: { status: "active", displayName: "Before" } },
    diagnostics: {
      reports: {
        report1: {
          reportId: "report1",
          userId: "target",
          signature: "signature-1",
          status: "new",
          statusHistory: [],
        },
      },
      groups: {},
    },
  });
  const endpoints = loadFunctions(database);
  const ownerRequest = (data) => authenticatedRequest("owner", data);

  const userUpdate = await endpoints.adminUpdateUser(ownerRequest({
    uid: "target",
    action: "profile",
    patch: { displayName: "After" },
    note: "Correcting the profile display name.",
  }));
  assert.equal(userUpdate.updated, true);
  assert.equal(database.value.users.target.displayName, "After");

  await endpoints.adminSavePlatformSettings(ownerRequest({
    patch: { maintenanceMode: true },
    adminEmail: "untrusted@example.test",
  }));
  await endpoints.adminSaveRouterConfig(ownerRequest({
    patch: { primaryModel: "model-a" },
  }));
  assert.equal(database.value.admin.config.platform.maintenanceMode, true);
  assert.equal(database.value.admin.config.ai.primaryModel, "model-a");

  await endpoints.adminSaveAnnouncement(ownerRequest({
    id: "announcement-1",
    create: true,
    fields: { title: "Notice", body: "Service update", enabled: true },
  }));
  await endpoints.adminSetFeatureLock(ownerRequest({
    featureKey: "image_generation",
    locked: true,
    reason: "unavailable",
    message: "Temporarily unavailable.",
  }));
  assert.equal(database.value.admin.announcements["announcement-1"].createdBy, "owner");
  assert.equal(database.value.admin.feature_locks.image_generation.locked, true);

  await endpoints.adminWriteAuditEntry(ownerRequest({
    adminEmail: "spoofed@example.test",
    action: "diagnostic_review",
    target: "report1",
    before: { status: "new" },
    after: { status: "resolved" },
    note: "Client reported the review event.",
  }));
  await endpoints.adminUpdateDiagnosticStatus(ownerRequest({
    reportId: "report1",
    signature: "signature-1",
    status: "resolved",
    statusHistoryJson: "[]",
    note: "Issue was reviewed.",
  }));
  await endpoints.adminSaveDiagnosticDiagnosis(ownerRequest({
    reportId: "report1",
    aiDiagnosisJson: JSON.stringify({ summary: "Configuration issue" }),
  }));
  const message = await endpoints.adminSendDiagnosticSupportMessage(ownerRequest({
    messageId: "message-1",
    userId: "target",
    reportId: "report1",
    title: "Report reviewed",
    message: "The issue has been resolved.",
    channel: "in_app",
  }));
  assert.ok(message.notificationId);
  assert.equal(database.value.diagnostics.reports.report1.status, "resolved");
  assert.equal(database.value.diagnostics.reports.report1.aiDiagnosis.summary, "Configuration issue");
  assert.equal(database.value.diagnostics.support_messages["message-1"].sentBy, "owner");

  const report = await endpoints.submitDiagnosticReport(
    authenticatedRequest("target", {
      report: {
        userId: "target",
        reportId: "report2",
        signature: "signature-1",
        title: "Application issue",
        description: "The app did not load.",
      },
    }),
  );
  assert.equal(report.reportId, "report2");
  assert.equal(database.value.diagnostics.reports.report2.userId, "target");
  assert.equal(database.value.diagnostics.groups["signature-1"].reportIds.report2, true);
  await endpoints.adminDeleteAnnouncement(ownerRequest({ id: "announcement-1" }));
  assert.equal(database.value.admin.announcements["announcement-1"], undefined);
});

test("user data deletion requires an approved request and retains a durable audit marker", async () => {
  const database = new FakeDatabase({
    adminSystem: { owner: { uid: "owner" } },
    users: {
      approvedUser: { status: "frozen", deletionStatus: "approved" },
      pendingUser: { status: "active", deletionStatus: "pending" },
    },
    userNotifications: { approvedUser: { items: { n1: { message: "private" } } } },
    userRiskProfiles: { approvedUser: { riskScore: 10 } },
    riskSignals: { r1: { uid: "approvedUser", riskLevel: "low" } },
    admin: { user_controls: { approvedUser: { adminNotice: "clear me" } } },
    tokenTransactions: {
      wallets: { byUser: { approvedUser: { balance: 2, balances: { bonus: 2 } } } },
      users: { byUser: { approvedUser: { transactions: { tx1: { amount: 1 } } } } },
    },
  });
  const endpoints = loadFunctions(database);
  const request = authenticatedRequest("owner", {
    uid: "approvedUser",
    note: "Approved account deletion request.",
  });
  await assert.rejects(
    endpoints.adminDeleteUserData({ ...request, data: { ...request.data, uid: "pendingUser" } }),
    (error) => error.code === "failed-precondition",
  );
  const deleted = await endpoints.adminDeleteUserData(request);
  assert.equal(deleted.deleted, true);
  assert.equal(database.value.users.approvedUser, undefined);
  assert.equal(database.value.userNotifications.approvedUser, undefined);
  assert.equal(database.value.userRiskProfiles.approvedUser, undefined);
  assert.equal(database.value.riskSignals.r1, undefined);
  assert.equal(database.value.admin.user_controls.approvedUser, undefined);
  assert.equal(database.value.tokenTransactions.wallets.byUser.approvedUser, undefined);
  assert.ok(database.value.tokenTransactions.users.byUser.approvedUser.transactions.tx1);
  assert.equal(database.value.accountDeletionLog.approvedUser.authAccountDeleted, false);
  const retry = await endpoints.adminDeleteUserData(request);
  assert.equal(retry.duplicate, true);
});

test("diagnostic report submission cannot impersonate another account", async () => {
  const database = new FakeDatabase({ diagnostics: { reports: {}, groups: {} } });
  const endpoints = loadFunctions(database);
  await assert.rejects(
    endpoints.submitDiagnosticReport(
      authenticatedRequest("caller", {
        report: { userId: "victim", signature: "signature", title: "Report" },
      }),
    ),
    (error) => error.code === "permission-denied",
  );
  assert.deepEqual(database.value.diagnostics.reports, {});
});

test("delegated admin callables enforce current role permissions, recent auth, and lockdown", async () => {
  const database = new FakeDatabase({
    adminSystem: {
      owner: {
        uid: "owner",
        admins: {
          moderator: { uid: "moderator", status: "active", roleId: "config-role" },
          viewer: { uid: "viewer", status: "active", roleId: "viewer-role" },
        },
        roles: {
          "config-role": {
            status: "active",
            name: "Config admin",
            permissions: ["app.configuration.manage"],
          },
          "viewer-role": {
            status: "active",
            name: "Viewer",
            permissions: ["users.view"],
          },
        },
        settings: { security: { emergencyLockdown: false } },
      },
    },
  });
  const endpoints = loadFunctions(database);
  const adminRequest = (uid, authTime = Math.floor(Date.now() / 1000)) => ({
    data: { patch: { enabled: true } },
    auth: {
      uid,
      token: {
        email: `${uid}@example.test`,
        email_verified: true,
        auth_time: authTime,
      },
    },
  });

  const saved = await endpoints.adminSavePlatformSettings(adminRequest("moderator"));
  assert.equal(saved.saved, true);
  await assert.rejects(
    endpoints.adminSavePlatformSettings(adminRequest("viewer")),
    (error) => error.code === "permission-denied",
  );
  await assert.rejects(
    endpoints.adminSavePlatformSettings(adminRequest("moderator", 1)),
    (error) => error.code === "failed-precondition",
  );
  database.value.adminSystem.owner.settings.security.emergencyLockdown = true;
  await assert.rejects(
    endpoints.adminSavePlatformSettings(adminRequest("moderator")),
    (error) => error.code === "permission-denied",
  );
});
