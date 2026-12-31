"use strict";

const crypto = require("node:crypto");
const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getDatabase } = require("firebase-admin/database");
const { logger } = require("firebase-functions");
const { setGlobalOptions } = require("firebase-functions/v2");
const { HttpsError, onCall } = require("firebase-functions/v2/https");
const { FieldValue, RtdbStore, StoreTimestamp: Timestamp } = require("./src/rtdb-store");
const {
  assertRequest,
  assertResponse,
  contractPath,
  contract: FIREBASE_CONTRACT,
} = require("./src/firebase-contract");
const {
  assertTokenAmount,
  consumeWallet,
  deductWallet,
  grantWallet,
  normalizeCategory,
  normalizeWallet,
  prepareWallet,
  WALLET_FIELDS,
  walletBalance,
} = require("./src/wallet");
const {
  ACTIONS,
  DEFAULT_SECURITY_SETTINGS,
  PERMISSIONS,
  actionProposal,
  applyUserAction,
  assertActionAllowedForCurrentState,
  effectivePermissions,
  isAutoApprovalAllowed,
  assertPermissionList,
  validateApprovalPolicy,
} = require("./src/domain");

const RTDB_URL = FIREBASE_CONTRACT.databaseUrl;
const PATHS = FIREBASE_CONTRACT.paths;
const WALLET_FIELD = PATHS.wallet.split("/").at(-1);
const adminApp = initializeApp({ databaseURL: RTDB_URL });
setGlobalOptions({ region: FIREBASE_CONTRACT.functionsRegion, maxInstances: 20 });

// The collection/doc facade below is backed exclusively by Firebase RTDB.
const db = new RtdbStore(getDatabase(adminApp, RTDB_URL));
const ownerRef = db.document(PATHS.adminOwner);
const adminsRef = db.collection(PATHS.adminAdmins);
const rolesRef = db.collection(PATHS.adminRoles);
const invitationsRef = db.collection(PATHS.adminInvitations);
const approvalsRef = db.collection(PATHS.adminApprovals);
const auditRef = db.collection(PATHS.adminAudit);
const alertsRef = db.collection(PATHS.adminSecurityAlerts);
const settingsRef = db.document(PATHS.adminSecuritySettings);

const OWNER_EMAIL = "mrshabazalam123@gmail.com";
const OWNER_BINDING_VERSION = 1;
const RECENT_AUTH_WINDOW_MS = 10 * 60 * 1000;
const RATE_WINDOW_MS = 60 * 1000;
const MAX_CALLS_PER_MINUTE = 40;
const REFERRAL_REWARD_TOKENS = 500_000;
const REFERRAL_CODE_PATTERN = /^[A-F0-9]{12}$/;
const ALLOWED_ADMIN_STATUSES = new Set(["active", "suspended", "revoked"]);
const ALLOWED_APPROVAL_DECISIONS = new Set(["approve", "reject", "request_info", "cancel"]);

function assertAuthenticated(request) {
  const auth = request.auth;
  if (!auth?.uid) throw new HttpsError("unauthenticated", "Sign in to continue.");
  return {
    uid: auth.uid,
    email: typeof auth.token.email === "string" ? auth.token.email : "",
    emailVerified: auth.token.email_verified === true,
    name: typeof auth.token.name === "string" ? auth.token.name : "",
    authTime: Number(auth.token.auth_time || 0),
    token: auth.token,
  };
}

function assertRecentAuthentication(actor) {
  const authenticatedAt = actor.authTime * 1000;
  if (
    !Number.isFinite(authenticatedAt) ||
    authenticatedAt <= 0 ||
    authenticatedAt > Date.now() ||
    Date.now() - authenticatedAt > RECENT_AUTH_WINDOW_MS
  ) {
    throw new HttpsError(
      "failed-precondition",
      "Sign out and sign in again before making this security-sensitive change.",
    );
  }
}

async function enforceRateLimit(actor, operation) {
  const key = crypto
    .createHash("sha256")
    .update(`${actor.uid}:${operation}`)
    .digest("hex");
  const ref = db.collection(PATHS.adminRateLimits).doc(key);
  const now = Date.now();
  await db.runTransaction(async (transaction) => {
    const snapshot = await transaction.get(ref);
    const data = snapshot.data() || {};
    const sameWindow =
      Number(data.windowStartedAt || 0) > 0 &&
      now - Number(data.windowStartedAt) < RATE_WINDOW_MS;
    const count = sameWindow ? Number(data.count || 0) + 1 : 1;
    if (count > MAX_CALLS_PER_MINUTE) {
      throw new HttpsError("resource-exhausted", "Too many requests. Wait a minute and try again.");
    }
    transaction.set(ref, {
      windowStartedAt: sameWindow ? data.windowStartedAt : now,
      count,
      expiresAt: Timestamp.fromMillis(now + RATE_WINDOW_MS * 2),
    });
  });
}

async function writeSecurityAlert(actor, type, description, details = {}) {
  await alertsRef.add({
    type,
    severity: type.includes("unauthorized") || type.includes("owner") ? "high" : "medium",
    actorUid: actor.uid,
    actorEmail: actor.email,
    actorName: actor.name,
    description: String(description).slice(0, 1000),
    details: sanitizeMetadata(details),
    status: "new",
    createdAt: FieldValue.serverTimestamp(),
  });
}

async function denyAndAlert(actor, type, description, details = {}) {
  try {
    await writeSecurityAlert(actor, type, description, details);
  } catch (error) {
    logger.error("Could not persist an admin security alert.", {
      actorUid: actor.uid,
      type,
      error: String(error),
    });
  }
  throw new HttpsError("permission-denied", description);
}

async function ownerSnapshot(transaction = null) {
  return transaction ? transaction.get(ownerRef) : ownerRef.get();
}

async function requireOwner(actor, { recent = false, alert = true } = {}) {
  const ownerSnapshotValue = await ownerSnapshot();
  if (!ownerSnapshotValue.exists || ownerSnapshotValue.get("uid") !== actor.uid) {
    if (alert) {
      await denyAndAlert(
        actor,
        "unauthorized_owner_operation",
        "Only the permanently bound Head Owner can perform this operation.",
      );
    }
    throw new HttpsError("permission-denied", "Only the Head Owner can perform this operation.");
  }
  if (recent) assertRecentAuthentication(actor);
  return ownerSnapshotValue.data();
}

async function loadAdminAccess(actor, transaction = null) {
  const get = (ref) => transaction ? transaction.get(ref) : ref.get();
  const boundOwner = await get(ownerRef);
  if (boundOwner.exists && boundOwner.get("uid") === actor.uid) {
    return {
      isOwner: true,
      admin: null,
      role: null,
      permissions: new Set(PERMISSIONS),
      ownerUid: actor.uid,
      settings: await loadSecuritySettings(get),
    };
  }

  const adminSnapshot = await get(adminsRef.doc(actor.uid));
  if (!adminSnapshot.exists) return { isOwner: false, admin: null, role: null, permissions: new Set(), ownerUid: boundOwner.get("uid") || "", settings: await loadSecuritySettings(get) };
  const admin = adminSnapshot.data();
  if (admin.status !== "active") {
    return { isOwner: false, admin, role: null, permissions: new Set(), ownerUid: boundOwner.get("uid") || "", settings: await loadSecuritySettings(get) };
  }
  if (admin.expiresAt && admin.expiresAt.toMillis() <= Date.now()) {
    return { isOwner: false, admin: { ...admin, status: "expired" }, role: null, permissions: new Set(), ownerUid: boundOwner.get("uid") || "", settings: await loadSecuritySettings(get) };
  }
  const roleSnapshot = await get(rolesRef.doc(admin.roleId));
  if (!roleSnapshot.exists || roleSnapshot.get("status") !== "active") {
    return { isOwner: false, admin, role: null, permissions: new Set(), ownerUid: boundOwner.get("uid") || "", settings: await loadSecuritySettings(get) };
  }
  const role = roleSnapshot.data();
  const permissions = new Set(effectivePermissions(role.permissions || [], admin.permissionOverrides || {}));
  return {
    isOwner: false,
    admin,
    role,
    permissions,
    ownerUid: boundOwner.get("uid") || "",
    settings: await loadSecuritySettings(get),
  };
}

async function loadSecuritySettings(get = (ref) => ref.get()) {
  const snapshot = await get(settingsRef);
  return { ...DEFAULT_SECURITY_SETTINGS, ...(snapshot.exists ? snapshot.data() : {}) };
}

function permissionMetadata(permissions) {
  return permissions.length === 1
    ? { permission: permissions[0] }
    : { permissions };
}

async function requirePermission(actor, permission, options = {}) {
  const requiredPermissions = Array.isArray(permission) ? permission : [permission];
  const permissionLabel = requiredPermissions.join(" or ");
  const access = await loadAdminAccess(actor);
  if (
    !access.isOwner &&
    (!access.admin || access.admin.status !== "active" ||
      !requiredPermissions.some((required) => access.permissions.has(required)))
  ) {
    await denyAndAlert(
      actor,
      "unauthorized_permission_attempt",
      `The administrator is not authorized for ${permissionLabel}.`,
      permissionMetadata(requiredPermissions),
    );
  }
  if (!access.isOwner && options.write && access.settings.emergencyLockdown) {
    await denyAndAlert(
      actor,
      "delegated_write_blocked_by_lockdown",
      "Delegated administrator writes are disabled by emergency lockdown.",
      permissionMetadata(requiredPermissions),
    );
  }
  return access;
}

async function runAuthorizedAdminTransaction(actor, permission, handler) {
  const requiredPermissions = Array.isArray(permission) ? permission : [permission];
  const permissionLabel = requiredPermissions.join(" or ");
  const initialAccess = await requirePermission(actor, permission, { write: true });
  assertRecentAuthentication(actor);
  if (!initialAccess.isOwner && !actor.emailVerified) {
    throw new HttpsError("failed-precondition", "A verified account email is required for administrator writes.");
  }
  try {
    return await db.runTransaction(async (transaction) => {
      const access = await loadAdminAccess(actor, transaction);
      if (
        !access.isOwner &&
        (
          !access.admin ||
          access.admin.status !== "active" ||
          !requiredPermissions.some((required) => access.permissions.has(required))
        )
      ) {
        throw new HttpsError("permission-denied", `The administrator no longer has permission for ${permissionLabel}.`);
      }
      if (!access.isOwner && access.settings.emergencyLockdown) {
        throw new HttpsError("failed-precondition", "Delegated administrator writes are disabled by emergency lockdown.");
      }
      return handler(transaction, access);
    }, "");
  } catch (error) {
    if (
      error instanceof HttpsError &&
      ["permission-denied", "failed-precondition"].includes(error.code)
    ) {
      try {
        await writeSecurityAlert(actor, "unauthorized_admin_write", error.message, {
          ...permissionMetadata(requiredPermissions),
        });
      } catch (alertError) {
        logger.error("Could not persist an administrator-write security alert.", {
          actorUid: actor.uid,
          ...permissionMetadata(requiredPermissions),
          error: String(alertError),
        });
      }
    }
    throw error;
  }
}

async function runOwnerTransaction(actor, handler) {
  await requireOwner(actor, { recent: true });
  return db.runTransaction(async (transaction) => {
    const owner = await ownerSnapshot(transaction);
    if (!owner.exists || owner.get("uid") !== actor.uid) {
      throw new HttpsError("permission-denied", "Only the Head Owner can perform this operation.");
    }
    return handler(transaction, owner.data());
  }, "");
}

function permissionOverrides(value = {}) {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new HttpsError("invalid-argument", "Permission overrides must be an object.");
  }
  const entries = Object.entries(value);
  if (entries.length > PERMISSIONS.length) {
    throw new HttpsError("invalid-argument", "Too many permission overrides.");
  }
  for (const [permission, enabled] of entries) {
    if (!PERMISSIONS.includes(permission) || typeof enabled !== "boolean") {
      throw new HttpsError("invalid-argument", "A permission override is invalid.");
    }
  }
  return Object.fromEntries(entries);
}

function safeString(value, label, maxLength, { minLength = 1 } = {}) {
  if (typeof value !== "string") {
    throw new HttpsError("invalid-argument", `${label} must be text.`);
  }
  const normalized = value.trim();
  if (normalized.length < minLength || normalized.length > maxLength) {
    throw new HttpsError(
      "invalid-argument",
      `${label} must be between ${minLength} and ${maxLength} characters.`,
    );
  }
  return normalized;
}

function normalizeEmail(value) {
  const email = safeString(value, "Email", 254).toLowerCase();
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    throw new HttpsError("invalid-argument", "Enter a valid email address.");
  }
  return email;
}

function serialize(value) {
  if (value instanceof Timestamp) return value.toMillis();
  if (value instanceof Date) return value.getTime();
  if (Array.isArray(value)) return value.map(serialize);
  if (value && typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value)
        .filter(([, child]) => child !== undefined)
        .map(([key, child]) => [key, serialize(child)]),
    );
  }
  return value;
}

function serializeDocument(snapshot) {
  return snapshot.exists ? { id: snapshot.id, ...serialize(snapshot.data()) } : null;
}

function sanitizeMetadata(value, depth = 0) {
  if (depth > 4 || value == null) return value == null ? null : "[truncated]";
  if (typeof value === "string") return value.slice(0, 1000);
  if (typeof value === "number" || typeof value === "boolean") return value;
  if (Array.isArray(value)) return value.slice(0, 50).map((child) => sanitizeMetadata(child, depth + 1));
  if (typeof value === "object") {
    return Object.fromEntries(
      Object.entries(value)
        .filter(([key]) => /password|token|secret|private.?key|api.?key|credential|authorization/i.test(key) === false)
        .slice(0, 50)
        .map(([key, child]) => [key.slice(0, 100), sanitizeMetadata(child, depth + 1)]),
    );
  }
  return String(value).slice(0, 1000);
}

function idempotencyDocumentId(uid, key) {
  return crypto.createHash("sha256").update(`${uid}:${key}`).digest("hex");
}

function stableHash(value) {
  return crypto.createHash("sha256").update(JSON.stringify(value)).digest("hex");
}

function auditRecord(actor, event, details, timestamp = FieldValue.serverTimestamp()) {
  return {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actorName: actor.name,
    event,
    targetType: details.targetType || "admin_system",
    targetId: details.targetId || "",
    result: details.result || "success",
    approvalType: details.approvalType || "none",
    reason: details.reason || "",
    metadata: sanitizeMetadata(details.metadata || {}),
    createdAt: timestamp,
  };
}

async function createNotification(uid, type, message, metadata = {}, notificationId = "") {
  if (!uid) return "";
  const record = {
    type,
    message: String(message).slice(0, 1000),
    metadata: sanitizeMetadata(metadata),
    read: false,
    createdAt: FieldValue.serverTimestamp(),
  };
  const items = db.collection(contractPath("userNotifications", { uid }));
  if (!notificationId) return (await items.add(record)).id;
  const ref = items.doc(notificationId);
  try {
    await ref.create(record);
  } catch (error) {
    if (!(await ref.get()).exists) throw error;
  }
  return ref.id;
}

function makeCallable(name, handler) {
  if (!Object.hasOwn(FIREBASE_CONTRACT.callables, name)) {
    throw new Error(`Callable ${name} is missing from the shared Firebase contract.`);
  }
  return onCall({ enforceAppCheck: false, maxInstances: 20 }, async (request) => {
    const actor = assertAuthenticated(request);
    try {
      await enforceRateLimit(actor, name);
      assertRequest(name, request.data);
      const response = await handler(request, actor);
      try {
        assertResponse(name, response);
      } catch (error) {
        logger.error("Callable response did not match the shared Firebase contract.", {
          operation: name,
          error: String(error),
        });
        throw new HttpsError("internal", "The server returned an invalid response.");
      }
      return response;
    } catch (error) {
      if (error?.code === "invalid-argument" && !(error instanceof HttpsError)) {
        throw new HttpsError("invalid-argument", error.message);
      }
      if (error instanceof HttpsError && error.code === "resource-exhausted") {
        try {
          await writeSecurityAlert(actor, "admin_rate_limit", `Rate limit reached for ${name}.`, {
            operation: name,
          });
        } catch (alertError) {
          logger.error("Could not persist an admin rate-limit alert.", {
            actorUid: actor.uid,
            operation: name,
            error: String(alertError),
          });
        }
      }
      throw error;
    }
  });
}

exports.claimHeadOwner = makeCallable("claimHeadOwner", async (_request, actor) => {
  const now = Timestamp.now();
  const result = await db.runTransaction(async (transaction) => {
    const snapshot = await transaction.get(ownerRef);
    if (snapshot.exists) {
      if (snapshot.get("uid") !== actor.uid) return { claimed: false, ownerUid: snapshot.get("uid") };
      return { claimed: true, ownerUid: actor.uid };
    }
    if (
      actor.email.toLowerCase() !== OWNER_EMAIL ||
      actor.emailVerified !== true
    ) {
      return { claimed: false, ownerUid: "" };
    }
    transaction.create(ownerRef, {
      uid: actor.uid,
      email: OWNER_EMAIL,
      bindingVersion: OWNER_BINDING_VERSION,
      boundAt: now,
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "owner.binding.created", {
        targetType: "owner",
        targetId: actor.uid,
        metadata: { bindingVersion: OWNER_BINDING_VERSION },
      }, now),
    );
    return { claimed: true, ownerUid: actor.uid };
  });
  if (!result.claimed) {
    await writeSecurityAlert(actor, "owner_binding_denied", "A non-owner account attempted to claim Aura ownership.");
    throw new HttpsError(
      "permission-denied",
      "This verified account is not authorized to bind Aura ownership.",
    );
  }
  const user = await getAuth().getUser(actor.uid);
  await getAuth().setCustomUserClaims(actor.uid, {
    ...(user.customClaims || {}),
    auraOwner: true,
  });
  return { isOwner: true, uid: actor.uid, tokenRefreshRequired: true };
});

exports.getMyAdminAccess = makeCallable("getMyAdminAccess", async (_request, actor) => {
  const access = await loadAdminAccess(actor);
  if (!access.isOwner && access.admin?.status === "active" && actor.emailVerified) {
    const lastActive = access.admin.lastActiveAt?.toMillis?.() || 0;
    if (Date.now() - lastActive >= 5 * 60 * 1000) {
      await adminsRef.doc(actor.uid).update({ lastActiveAt: FieldValue.serverTimestamp() });
      await auditRef.add(
        auditRecord(actor, "admin.session.active", {
          targetType: "administrator",
          targetId: actor.uid,
          metadata: { roleId: access.admin.roleId },
        }),
      );
    }
  }
  const pendingInvitation = actor.emailVerified && actor.email
    ? await invitationsRef
        .where("email", "==", actor.email.toLowerCase())
        .where("status", "==", "pending")
        .limit(1)
        .get()
    : null;
  const delegatedAuthorized =
    access.admin?.status === "active" && actor.emailVerified === true;
  return {
    authorized: access.isOwner || delegatedAuthorized,
    invitationAvailable: pendingInvitation?.empty === false,
    isOwner: access.isOwner,
    uid: actor.uid,
    status: access.isOwner
      ? "permanent_owner"
      : access.admin?.status === "active" && !actor.emailVerified
        ? "email_unverified"
        : access.admin?.status || "not_admin",
    displayName: access.isOwner ? actor.name : access.admin?.displayName || "",
    email: actor.email,
    roleId: access.admin?.roleId || "",
    roleName: access.role?.name || (access.isOwner ? "HEAD OWNER ADMIN" : ""),
    permissions: delegatedAuthorized || access.isOwner ? [...access.permissions] : [],
    approvalPolicy: access.admin?.approvalPolicy || { mode: "always", allowedActions: [] },
    emergencyLockdown: access.settings.emergencyLockdown === true,
  };
});

exports.getAdminConsoleSnapshot = makeCallable("getAdminConsoleSnapshot", async (request, actor) => {
  await requireOwner(actor);
  const pageSize = Math.max(10, Math.min(Number(request.data?.pageSize) || 50, 100));
  const cursorId = typeof request.data?.adminCursor === "string" ? request.data.adminCursor : "";
  let adminQuery = adminsRef.orderBy("createdAt", "desc").limit(pageSize + 1);
  if (cursorId) {
    const cursor = await adminsRef.doc(cursorId).get();
    if (cursor.exists) adminQuery = adminsRef.orderBy("createdAt", "desc").startAfter(cursor).limit(pageSize + 1);
  }
  const [
    adminPage,
    roles,
    invitations,
    approvals,
    audit,
    alerts,
    settings,
    activeAdminCount,
    pendingApprovalCount,
    newAlertCount,
  ] = await Promise.all([
    adminQuery.get(),
    rolesRef.orderBy("name").limit(1000).get(),
    invitationsRef.orderBy("invitedAt", "desc").limit(100).get(),
    approvalsRef.orderBy("createdAt", "desc").limit(100).get(),
    auditRef.orderBy("createdAt", "desc").limit(100).get(),
    alertsRef.orderBy("createdAt", "desc").limit(100).get(),
    settingsRef.get(),
    adminsRef.where("status", "==", "active").count().get(),
    approvalsRef.where("status", "in", ["pending", "needs_info"]).count().get(),
    alertsRef.where("status", "==", "new").count().get(),
  ]);
  const adminDocs = adminPage.docs.slice(0, pageSize);
  return {
    admins: adminDocs.map(serializeDocument),
    nextAdminCursor: adminPage.docs.length > pageSize ? adminDocs.at(-1)?.id || "" : "",
    roles: roles.docs.map(serializeDocument),
    invitations: invitations.docs.map(serializeDocument),
    approvals: approvals.docs.map(serializeDocument),
    audit: audit.docs.map(serializeDocument),
    securityAlerts: alerts.docs.map(serializeDocument),
    activeAdminCount: activeAdminCount.data().count,
    pendingApprovalCount: pendingApprovalCount.data().count,
    newSecurityAlertCount: newAlertCount.data().count,
    settings: { ...DEFAULT_SECURITY_SETTINGS, ...(settings.exists ? serialize(settings.data()) : {}) },
  };
});

exports.createAdminRole = makeCallable("createAdminRole", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const name = safeString(request.data?.name, "Role name", 80);
  const description = safeString(request.data?.description || "No description provided.", "Description", 500);
  let permissions;
  try {
    permissions = assertPermissionList(request.data?.permissions || []);
  } catch (error) {
    throw new HttpsError("invalid-argument", error.message);
  }
  const roleRef = rolesRef.doc();
  const normalizedName = name.toLocaleLowerCase("en-US");
  await db.runTransaction(async (transaction) => {
    const duplicate = await transaction.get(rolesRef.where("normalizedName", "==", normalizedName).limit(1));
    if (!duplicate.empty) throw new HttpsError("already-exists", "A role with this name already exists.");
    const now = FieldValue.serverTimestamp();
    transaction.create(roleRef, {
      name,
      normalizedName,
      description,
      permissions,
      status: "active",
      createdBy: actor.uid,
      createdAt: now,
      updatedBy: actor.uid,
      updatedAt: now,
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "role.created", {
        targetType: "role",
        targetId: roleRef.id,
        metadata: { name, permissions },
      }),
    );
  });
  return { roleId: roleRef.id };
});

exports.updateAdminRole = makeCallable("updateAdminRole", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const roleId = safeString(request.data?.roleId, "Role ID", 128);
  const name = safeString(request.data?.name, "Role name", 80);
  const description = safeString(request.data?.description, "Description", 500);
  const status = request.data?.status === "disabled" ? "disabled" : "active";
  let permissions;
  try {
    permissions = assertPermissionList(request.data?.permissions || []);
  } catch (error) {
    throw new HttpsError("invalid-argument", error.message);
  }
  const roleRef = rolesRef.doc(roleId);
  await db.runTransaction(async (transaction) => {
    const snapshot = await transaction.get(roleRef);
    if (!snapshot.exists) throw new HttpsError("not-found", "Role not found.");
    const normalizedName = name.toLocaleLowerCase("en-US");
    const duplicates = await transaction.get(
      rolesRef.where("normalizedName", "==", normalizedName).limit(2),
    );
    if (duplicates.docs.some((doc) => doc.id !== roleId)) {
      throw new HttpsError("already-exists", "A role with this name already exists.");
    }
    transaction.update(roleRef, {
      name,
      normalizedName,
      description,
      permissions,
      status,
      updatedBy: actor.uid,
      updatedAt: FieldValue.serverTimestamp(),
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "role.updated", {
        targetType: "role",
        targetId: roleId,
        metadata: { name, permissions, status },
      }),
    );
  });
  const assignedAdmins = await adminsRef.where("roleId", "==", roleId).limit(1000).get();
  await Promise.all(
    assignedAdmins.docs.map((admin) =>
      createNotification(
        admin.id,
        "admin_role_changed",
        `The Head Owner updated your ${name} role.`,
        { roleId, status },
      ),
    ),
  );
  return { roleId };
});

exports.createAdminInvitation = makeCallable("createAdminInvitation", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const email = normalizeEmail(request.data?.email);
  const displayName = safeString(request.data?.displayName, "Display name", 100);
  const description = safeString(request.data?.description || "Administrator invitation.", "Description", 500);
  const roleId = safeString(request.data?.roleId, "Role ID", 128);
  const overrides = permissionOverrides(request.data?.permissionOverrides || {});
  const expiresAtMillis = request.data?.expiresAt == null ? null : Number(request.data.expiresAt);
  const adminExpiresAtMillis =
    request.data?.adminExpiresAt == null ? null : Number(request.data.adminExpiresAt);
  const invitationRef = invitationsRef.doc();
  const invitationExpiryDays = Math.min(
    30,
    Math.max(1, Number((await loadSecuritySettings()).invitationExpiryDays) || 7),
  );
  const expiresAt = expiresAtMillis
    ? Timestamp.fromMillis(expiresAtMillis)
    : Timestamp.fromMillis(Date.now() + invitationExpiryDays * 24 * 60 * 60 * 1000);
  if (expiresAt.toMillis() <= Date.now() || expiresAt.toMillis() > Date.now() + 30 * 24 * 60 * 60 * 1000) {
    throw new HttpsError("invalid-argument", "Invitation expiry must be within the next 30 days.");
  }
  if (
    adminExpiresAtMillis !== null &&
    (!Number.isFinite(adminExpiresAtMillis) || adminExpiresAtMillis <= Date.now())
  ) {
    throw new HttpsError("invalid-argument", "Administrator permission expiry must be in the future.");
  }
  await db.runTransaction(async (transaction) => {
    const [settings, role, admins] = await Promise.all([
      transaction.get(settingsRef),
      transaction.get(rolesRef.doc(roleId)),
      transaction.get(adminsRef.where("status", "in", ["active", "suspended"]).limit(1001)),
    ]);
    const security = { ...DEFAULT_SECURITY_SETTINGS, ...(settings.exists ? settings.data() : {}) };
    if (security.emergencyLockdown || security.invitationsEnabled !== true) {
      throw new HttpsError("failed-precondition", "Administrator invitations are disabled.");
    }
    if (!role.exists || role.get("status") !== "active") {
      throw new HttpsError("failed-precondition", "Choose an active administrator role.");
    }
    if (admins.size >= Math.min(1000, Math.max(1, Number(security.maxDelegatedAdmins) || 1000))) {
      throw new HttpsError("resource-exhausted", "The configured administrator limit has been reached.");
    }
    const now = FieldValue.serverTimestamp();
    transaction.create(invitationRef, {
      email,
      displayName,
      description,
      roleId,
      permissionOverrides: overrides,
      adminExpiresAt: adminExpiresAtMillis === null ? null : Timestamp.fromMillis(adminExpiresAtMillis),
      status: "pending",
      invitedBy: actor.uid,
      invitedAt: now,
      expiresAt,
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "admin.invitation.created", {
        targetType: "invitation",
        targetId: invitationRef.id,
        metadata: { email, roleId, expiresAt: expiresAt.toMillis() },
      }),
    );
  });
  const ownerData = await ownerRef.get();
  await createNotification(ownerData.get("uid"), "admin_invitation", `Administrator invitation prepared for ${email}.`, {
    invitationId: invitationRef.id,
  });
  return { invitationId: invitationRef.id, expiresAt: expiresAt.toMillis(), status: "pending" };
});

exports.acceptAdminInvitation = makeCallable("acceptAdminInvitation", async (_request, actor) => {
  if (!actor.emailVerified || !actor.email) {
    throw new HttpsError("failed-precondition", "Verify your account email before accepting an invitation.");
  }
  const email = actor.email.toLowerCase();
  const matches = await invitationsRef
    .where("email", "==", email)
    .where("status", "==", "pending")
    .limit(2)
    .get();
  if (matches.empty) throw new HttpsError("not-found", "No pending invitation matches this verified account.");
  if (matches.size > 1) throw new HttpsError("failed-precondition", "Multiple pending invitations require owner review.");
  const invite = matches.docs[0];
  const adminRef = adminsRef.doc(actor.uid);
  const result = await db.runTransaction(async (transaction) => {
    const [inviteSnapshot, existingAdmin, roleSnapshot, ownerSnapshotValue, settingsSnapshot, adminsSnapshot] = await Promise.all([
      transaction.get(invite.ref),
      transaction.get(adminRef),
      transaction.get(rolesRef.doc(invite.get("roleId"))),
      transaction.get(ownerRef),
      transaction.get(settingsRef),
      transaction.get(adminsRef.where("status", "in", ["active", "suspended"]).limit(1001)),
    ]);
    if (ownerSnapshotValue.get("uid") === actor.uid) {
      throw new HttpsError("failed-precondition", "The permanent Head Owner cannot accept a delegated administrator invitation.");
    }
    if (existingAdmin.exists) throw new HttpsError("already-exists", "This account already has an administrator record.");
    if (!inviteSnapshot.exists || inviteSnapshot.get("status") !== "pending") {
      throw new HttpsError("failed-precondition", "This invitation is no longer available.");
    }
    if (
      inviteSnapshot.get("email") !== email ||
      inviteSnapshot.get("expiresAt").toMillis() <= Date.now()
    ) {
      throw new HttpsError("failed-precondition", "This invitation has expired or does not match your verified account.");
    }
    if (!roleSnapshot.exists || roleSnapshot.get("status") !== "active") {
      throw new HttpsError("failed-precondition", "This invitation's role is no longer active.");
    }
    const security = {
      ...DEFAULT_SECURITY_SETTINGS,
      ...(settingsSnapshot.exists ? settingsSnapshot.data() : {}),
    };
    if (security.emergencyLockdown) {
      throw new HttpsError("failed-precondition", "Emergency lockdown prevents new administrator access.");
    }
    if (adminsSnapshot.size >= Math.min(1000, Math.max(1, Number(security.maxDelegatedAdmins) || 1000))) {
      throw new HttpsError("resource-exhausted", "The configured administrator limit has been reached.");
    }
    const now = Timestamp.now();
    transaction.create(adminRef, {
      uid: actor.uid,
      email,
      displayName: inviteSnapshot.get("displayName"),
      description: inviteSnapshot.get("description"),
      roleId: inviteSnapshot.get("roleId"),
      permissionOverrides: inviteSnapshot.get("permissionOverrides") || {},
      ...(inviteSnapshot.get("adminExpiresAt")
        ? { expiresAt: inviteSnapshot.get("adminExpiresAt") }
        : {}),
      status: "active",
      approvalPolicy: {
        mode: security.defaultApprovalMode || "always",
        allowedActions: [],
        maxOperationsPerDay: 100,
      },
      invitedAt: inviteSnapshot.get("invitedAt"),
      acceptedAt: now,
      createdAt: now,
      createdBy: inviteSnapshot.get("invitedBy"),
      lastActiveAt: now,
    });
    transaction.update(invite.ref, {
      status: "accepted",
      acceptedBy: actor.uid,
      acceptedAt: now,
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "admin.invitation.accepted", {
        targetType: "administrator",
        targetId: actor.uid,
        metadata: {
          invitationId: invite.id,
          roleId: inviteSnapshot.get("roleId"),
        },
      }, now),
    );
    return {
      ownerUid: ownerSnapshotValue.get("uid") || "",
      roleName: roleSnapshot.get("name"),
    };
  });
  await createNotification(result.ownerUid, "admin_invitation_accepted", `${actor.email} accepted an administrator invitation.`, {
    adminUid: actor.uid,
  });
  return { accepted: true, roleName: result.roleName };
});

exports.revokeAdminInvitation = makeCallable("revokeAdminInvitation", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const invitationId = safeString(request.data?.invitationId, "Invitation ID", 128);
  const invitationRef = invitationsRef.doc(invitationId);
  await db.runTransaction(async (transaction) => {
    const snapshot = await transaction.get(invitationRef);
    if (!snapshot.exists) throw new HttpsError("not-found", "Invitation not found.");
    if (snapshot.get("status") !== "pending") {
      throw new HttpsError("failed-precondition", "Only a pending invitation can be revoked.");
    }
    transaction.update(invitationRef, {
      status: "revoked",
      revokedBy: actor.uid,
      revokedAt: FieldValue.serverTimestamp(),
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "admin.invitation.revoked", {
        targetType: "invitation",
        targetId: invitationId,
        metadata: { email: snapshot.get("email") || "" },
      }),
    );
  });
  return { invitationId, status: "revoked" };
});

exports.updateAdminAssignment = makeCallable("updateAdminAssignment", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const adminUid = safeString(request.data?.adminUid, "Administrator UID", 128);
  const roleId = safeString(request.data?.roleId, "Role ID", 128);
  if (adminUid === actor.uid) {
    throw new HttpsError("failed-precondition", "The permanent Head Owner account cannot be delegated.");
  }
  const update = {
    roleId,
    assignmentUpdatedBy: actor.uid,
    assignmentUpdatedAt: FieldValue.serverTimestamp(),
  };
  if ("displayName" in (request.data || {})) {
    update.displayName = safeString(request.data.displayName, "Display name", 100);
  }
  if ("description" in (request.data || {})) {
    update.description = safeString(request.data.description, "Description", 500);
  }
  if ("permissionOverrides" in (request.data || {})) {
    update.permissionOverrides = permissionOverrides(request.data.permissionOverrides);
  }
  if ("expiresAt" in (request.data || {})) {
    const expiresAt = request.data.expiresAt == null ? null : Number(request.data.expiresAt);
    if (expiresAt !== null && (!Number.isFinite(expiresAt) || expiresAt <= Date.now())) {
      throw new HttpsError("invalid-argument", "Administrator expiry must be in the future or empty.");
    }
    update.expiresAt = expiresAt === null ? FieldValue.delete() : Timestamp.fromMillis(expiresAt);
  }
  const adminRef = adminsRef.doc(adminUid);
  const roleRef = rolesRef.doc(roleId);
  let email = "";
  await db.runTransaction(async (transaction) => {
    const [boundOwner, admin, role] = await Promise.all([
      transaction.get(ownerRef),
      transaction.get(adminRef),
      transaction.get(roleRef),
    ]);
    if (boundOwner.get("uid") === adminUid) {
      throw new HttpsError("failed-precondition", "The permanent Head Owner account cannot be modified.");
    }
    if (!admin.exists) throw new HttpsError("not-found", "Administrator not found.");
    if (!role.exists || role.get("status") !== "active") {
      throw new HttpsError("failed-precondition", "Choose an active role.");
    }
    email = admin.get("email") || "";
    transaction.update(adminRef, update);
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "admin.assignment.updated", {
        targetType: "administrator",
        targetId: adminUid,
        metadata: {
          email,
          roleId,
          displayName: update.displayName || admin.get("displayName") || "",
          permissionOverrides:
            update.permissionOverrides || admin.get("permissionOverrides") || {},
          expiresAt:
            update.expiresAt instanceof Timestamp ? update.expiresAt.toMillis() : null,
        },
      }),
    );
  });
  await createNotification(adminUid, "admin_assignment_changed", "Your Aura administrator role or permissions changed.", {
    roleId,
  });
  return { adminUid, roleId };
});

exports.setAdminStatus = makeCallable("setAdminStatus", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const adminUid = safeString(request.data?.adminUid, "Administrator UID", 128);
  const status = request.data?.status;
  if (!ALLOWED_ADMIN_STATUSES.has(status)) {
    throw new HttpsError("invalid-argument", "Status must be active, suspended, or revoked.");
  }
  if (adminUid === actor.uid) {
    throw new HttpsError("failed-precondition", "The permanent Head Owner account cannot be modified here.");
  }
  const adminRef = adminsRef.doc(adminUid);
  let email = "";
  await db.runTransaction(async (transaction) => {
    const [ownerSnapshotValue, adminSnapshot] = await Promise.all([
      transaction.get(ownerRef),
      transaction.get(adminRef),
    ]);
    if (ownerSnapshotValue.get("uid") === adminUid) {
      throw new HttpsError("failed-precondition", "The permanent Head Owner account cannot be modified.");
    }
    if (!adminSnapshot.exists) throw new HttpsError("not-found", "Administrator not found.");
    email = adminSnapshot.get("email") || "";
    transaction.update(adminRef, {
      status,
      statusChangedBy: actor.uid,
      statusChangedAt: FieldValue.serverTimestamp(),
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, `admin.${status}`, {
        targetType: "administrator",
        targetId: adminUid,
        metadata: { email },
      }),
    );
  });
  await createNotification(adminUid, "admin_access_changed", `Your Aura administrator access is now ${status}.`, { status });
  return { adminUid, status };
});

exports.setAdminApprovalPolicy = makeCallable("setAdminApprovalPolicy", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const adminUid = safeString(request.data?.adminUid, "Administrator UID", 128);
  if (adminUid === actor.uid) {
    throw new HttpsError("failed-precondition", "The owner does not use delegated approval policies.");
  }
  let policy;
  try {
    policy = validateApprovalPolicy(request.data?.policy);
  } catch (error) {
    throw new HttpsError("invalid-argument", error.message);
  }
  const adminRef = adminsRef.doc(adminUid);
  await db.runTransaction(async (transaction) => {
    const snapshot = await transaction.get(adminRef);
    if (!snapshot.exists) throw new HttpsError("not-found", "Administrator not found.");
    transaction.update(adminRef, {
      approvalPolicy: policy,
      approvalPolicyUpdatedBy: actor.uid,
      approvalPolicyUpdatedAt: FieldValue.serverTimestamp(),
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "admin.approval_policy.updated", {
        targetType: "administrator",
        targetId: adminUid,
        metadata: policy,
      }),
    );
  });
  await createNotification(adminUid, "approval_policy_changed", "Your administrative approval policy was updated.", {
    mode: policy.mode,
  });
  return { adminUid, policy };
});

exports.setAdminSecuritySettings = makeCallable("setAdminSecuritySettings", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const input = request.data?.settings;
  if (!input || typeof input !== "object" || Array.isArray(input)) {
    throw new HttpsError("invalid-argument", "Security settings are required.");
  }
  const settings = {};
  if ("invitationsEnabled" in input) {
    if (typeof input.invitationsEnabled !== "boolean") throw new HttpsError("invalid-argument", "Invitation setting must be boolean.");
    settings.invitationsEnabled = input.invitationsEnabled;
  }
  if ("defaultApprovalMode" in input) {
    if (!["always", "selective", "trusted"].includes(input.defaultApprovalMode)) {
      throw new HttpsError("invalid-argument", "Default approval mode is invalid.");
    }
    settings.defaultApprovalMode = input.defaultApprovalMode;
  }
  if ("maxDelegatedAdmins" in input) {
    const count = Number(input.maxDelegatedAdmins);
    if (!Number.isInteger(count) || count < 1 || count > 1000) {
      throw new HttpsError("invalid-argument", "Administrator limit must be between 1 and 1000.");
    }
    settings.maxDelegatedAdmins = count;
  }
  if ("invitationExpiryDays" in input) {
    const days = Number(input.invitationExpiryDays);
    if (!Number.isInteger(days) || days < 1 || days > 30) {
      throw new HttpsError("invalid-argument", "Invitation expiry must be between 1 and 30 days.");
    }
    settings.invitationExpiryDays = days;
  }
  if ("suspiciousActivityThreshold" in input) {
    const threshold = Number(input.suspiciousActivityThreshold);
    if (!Number.isInteger(threshold) || threshold < 1 || threshold > 20) {
      throw new HttpsError("invalid-argument", "Suspicious activity threshold must be between 1 and 20.");
    }
    settings.suspiciousActivityThreshold = threshold;
  }
  if (Object.keys(settings).length === 0) {
    throw new HttpsError("invalid-argument", "No supported security setting was provided.");
  }
  await db.runTransaction(async (transaction) => {
    const now = Timestamp.now();
    transaction.set(
      settingsRef,
      {
        ...settings,
        updatedBy: actor.uid,
        updatedAt: now,
      },
      { merge: true },
    );
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "security.settings.updated", { metadata: settings }, now),
    );
  });
  return { settings: { ...DEFAULT_SECURITY_SETTINGS, ...(await loadSecuritySettings()) } };
});

exports.setEmergencyLockdown = makeCallable("setEmergencyLockdown", async (request, actor) => {
  await requireOwner(actor, { recent: true });
  const enabled = request.data?.enabled;
  const reason = safeString(request.data?.reason || "Emergency security response.", "Reason", 500);
  if (typeof enabled !== "boolean") throw new HttpsError("invalid-argument", "Lockdown state must be boolean.");
  const now = Timestamp.now();
  await db.runTransaction(async (transaction) => {
    transaction.set(
      settingsRef,
      {
        emergencyLockdown: enabled,
        lockdownChangedBy: actor.uid,
        lockdownChangedAt: now,
        lockdownReason: enabled ? reason : "",
        updatedBy: actor.uid,
        updatedAt: now,
      },
      { merge: true },
    );
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, enabled ? "security.lockdown.activated" : "security.lockdown.released", {
        targetType: "security_settings",
        reason,
        metadata: { enabled },
      }, now),
    );
  });
  const ownerData = await ownerRef.get();
  const adminDocs = await adminsRef.where("status", "==", "active").limit(1000).get();
  const recipients = new Set([ownerData.get("uid"), ...adminDocs.docs.map((doc) => doc.id)].filter(Boolean));
  await Promise.all(
    [...recipients].map((uid) =>
      createNotification(
        uid,
        enabled ? "emergency_lockdown" : "emergency_lockdown_released",
        enabled
          ? "Emergency lockdown is active. Delegated administrator writes are blocked."
          : "Emergency lockdown has been released by the Head Owner.",
        { reason },
      ),
    ),
  );
  return { emergencyLockdown: enabled };
});

exports.requestAdminAction = makeCallable("requestAdminAction", async (request, actor) => {
  const actionType = safeString(request.data?.actionType, "Action type", 80);
  if (!ACTIONS[actionType]) {
    throw new HttpsError("invalid-argument", "This administrative action is not supported.");
  }
  const targetUid = safeString(request.data?.targetUid, "Target user ID", 128);
  const reason = safeString(request.data?.reason, "Reason", 1000, { minLength: 10 });
  const idempotencyKey = safeString(request.data?.idempotencyKey, "Idempotency key", 80, { minLength: 16 });
  if (!/^[A-Za-z0-9_-]+$/.test(idempotencyKey)) {
    throw new HttpsError("invalid-argument", "Idempotency key format is invalid.");
  }
  const proposal = actionProposal(actionType, targetUid, reason, actor.uid, Date.now());
  if (actionType === "users.ban" || actionType === "users.unban" || actionType === "users.request_deletion") {
    const owner = await ownerRef.get();
    if (owner.exists && owner.get("uid") === actor.uid) assertRecentAuthentication(actor);
  }
  const payloadHash = stableHash({ actionType, targetUid, reason: proposal.reason });
  const approvalId = idempotencyDocumentId(actor.uid, idempotencyKey);
  const approvalRef = approvalsRef.doc(approvalId);
  const targetRef = db.document(contractPath("user", { uid: targetUid }));
  const usageRef = db.collection(PATHS.adminUsage).doc(`${actor.uid}_${new Date().toISOString().slice(0, 10)}`);
  const now = Timestamp.now();
  let outcome;

  try {
    outcome = await db.runTransaction(async (transaction) => {
      const ownerSnapshotValue = await transaction.get(ownerRef);
      if (!ownerSnapshotValue.exists) {
        throw new HttpsError("failed-precondition", "Head Owner binding has not been initialized.");
      }
      const ownerUid = ownerSnapshotValue.get("uid");
      const isOwner = actor.uid === ownerUid;
      const reads = [transaction.get(settingsRef), transaction.get(targetRef), transaction.get(approvalRef), transaction.get(usageRef)];
      const adminRef = adminsRef.doc(actor.uid);
      reads.push(isOwner ? Promise.resolve(null) : transaction.get(adminRef));
      const [settingsSnapshot, targetSnapshot, priorRequest, usageSnapshot, adminSnapshot] = await Promise.all(reads);
      const settings = { ...DEFAULT_SECURITY_SETTINGS, ...(settingsSnapshot.exists ? settingsSnapshot.data() : {}) };
      let roleId = "";
      let roleName = "";
      let actionPermissions = new Set();

      if (priorRequest.exists) {
        if (priorRequest.get("payloadHash") !== payloadHash || priorRequest.get("requestedBy") !== actor.uid) {
          throw new HttpsError("already-exists", "This idempotency key was already used for a different action.");
        }
        return {
          requestId: approvalId,
          status: priorRequest.get("status"),
          approvalType: priorRequest.get("approvalType") || "pending",
          duplicate: true,
        };
      }

      if (!targetSnapshot.exists) throw new HttpsError("not-found", "Target user was not found.");
      if (targetUid === ownerUid) {
        throw new HttpsError("failed-precondition", "The permanent Head Owner account cannot be modified by user actions.");
      }
      if (targetUid === actor.uid) {
        throw new HttpsError("failed-precondition", "Administrators cannot run protected user actions on themselves.");
      }
      if (!isOwner) {
        if (!adminSnapshot.exists || adminSnapshot.get("status") !== "active") {
          throw new HttpsError("permission-denied", "Administrator access is inactive.");
        }
        if (adminSnapshot.get("expiresAt")?.toMillis?.() <= Date.now()) {
          throw new HttpsError("permission-denied", "Administrator access has expired.");
        }
        if (settings.emergencyLockdown) {
          throw new HttpsError("failed-precondition", "Emergency lockdown blocks delegated administrator writes.");
        }
        const roleSnapshot = await transaction.get(rolesRef.doc(adminSnapshot.get("roleId")));
        if (!roleSnapshot.exists || roleSnapshot.get("status") !== "active") {
          throw new HttpsError("permission-denied", "The administrator's role is inactive.");
        }
        roleId = adminSnapshot.get("roleId");
        roleName = roleSnapshot.get("name") || "";
        const permissions = new Set(
          effectivePermissions(
            roleSnapshot.get("permissions") || [],
            adminSnapshot.get("permissionOverrides") || {},
          ),
        );
        actionPermissions = permissions;
        if (!permissions.has(ACTIONS[actionType]?.permission)) {
          throw new HttpsError("permission-denied", "The administrator lacks permission for this action.");
        }
      }

      const actorAdmin = adminSnapshot?.exists ? adminSnapshot.data() : null;
      if (!isOwner && !actor.emailVerified) {
        throw new HttpsError("permission-denied", "A verified account email is required for administrator actions.");
      }
      const rawPolicy = actorAdmin?.approvalPolicy || {
        mode: settings.defaultApprovalMode || "always",
        allowedActions: [],
        maxOperationsPerDay: 100,
      };
      const policy = validateApprovalPolicy(rawPolicy);
      const automatic = !isOwner && isAutoApprovalAllowed(policy, actionType);
      const requiresApproval = !isOwner && !automatic;
      const before = {
        status: targetSnapshot.get("status") || "active",
        aiEnabled: targetSnapshot.get("aiEnabled") !== false,
        deletionStatus: targetSnapshot.get("deletionStatus") || "",
      };
      try {
        assertActionAllowedForCurrentState(actionType, before);
      } catch (error) {
        throw new HttpsError("failed-precondition", error.message);
      }

      const currentCount = Number(usageSnapshot.get("count") || 0);
      if (automatic && currentCount >= policy.maxOperationsPerDay) {
        throw new HttpsError("resource-exhausted", "The administrator's daily auto-approved action limit has been reached.");
      }
      const actorName = actorAdmin?.displayName || actor.name || actor.email;
      if (isOwner) roleName = "HEAD OWNER ADMIN";
      const status = requiresApproval ? "pending" : automatic ? "auto_approved" : "approved";
      const approvalType = requiresApproval ? "owner_required" : automatic ? "automatic" : "owner";
      const target = {
        uid: targetUid,
        displayName: targetSnapshot.get("displayName") || "",
        email: targetSnapshot.get("email") || "",
      };
      const requestRecord = {
        requestedBy: actor.uid,
        adminName: actorName,
        adminEmail: actor.email,
        adminRole: roleName,
        roleId,
        actionPermissions: [...actionPermissions],
        actionType,
        targetType: "user",
        target,
        targetId: targetUid,
        reason: proposal.reason,
        previous: before,
        proposed: proposal.proposed,
        potentialImpact: "One user account; no chat or uploaded-file content is read or changed.",
        payloadHash,
        approvalStatus: status,
        status,
        approvalType,
        createdAt: now,
        updatedAt: now,
      };
      if (requiresApproval) {
        transaction.create(approvalRef, requestRecord);
        transaction.create(
          auditRef.doc(),
          auditRecord(actor, "admin_action.requested", {
            targetType: "user",
            targetId: targetUid,
            reason: proposal.reason,
            result: "pending",
            approvalType,
            metadata: { requestId: approvalId, actionType, previous: before, proposed: proposal.proposed },
          }, now),
        );
        return { requestId: approvalId, status, approvalType, ownerUid };
      }
      const userUpdate = applyUserAction(actionType, proposal.reason, actor.uid, now);
      if (isOwner && actionType === "users.request_deletion") {
        userUpdate.deletionStatus = "approved";
        userUpdate.deletionApprovedAt = now;
        userUpdate.deletionApprovedBy = actor.uid;
        userUpdate.deletionApprovalReason = "Directly approved by the Head Owner.";
      }
      transaction.update(targetRef, userUpdate);
      transaction.create(approvalRef, {
        ...requestRecord,
        reviewedBy: isOwner ? actor.uid : null,
        reviewedAt: isOwner ? now : null,
        decisionReason: isOwner ? "Executed directly by the Head Owner." : "Allowed by the configured auto-approval policy.",
        executedAt: now,
        result: "success",
      });

      if (automatic) {
        transaction.set(
          usageRef,
          {
            count: currentCount + 1,
            updatedAt: now,
            actorUid: actor.uid,
          },
          { merge: true },
        );
      }
      transaction.create(
        auditRef.doc(),
        auditRecord(actor, automatic ? "admin_action.auto_approved" : "admin_action.owner_executed", {
          targetType: "user",
          targetId: targetUid,
          reason: proposal.reason,
          result: "success",
          approvalType,
          metadata: { requestId: approvalId, actionType, previous: before, proposed: proposal.proposed },
        }, now),
      );
      return {
        requestId: approvalId,
        status,
        approvalType,
        ownerUid,
        target,
        notifyOwnerAfterAction: policy.notifyAfterAction,
      };
    });
  } catch (error) {
    if (error instanceof HttpsError && ["permission-denied", "failed-precondition"].includes(error.code)) {
      try {
        await writeSecurityAlert(actor, "unauthorized_action_attempt", error.message, { actionType, targetUid });
      } catch (alertError) {
        logger.error("Could not persist the denied-action security alert.", {
          actorUid: actor.uid,
          actionType,
          error: String(alertError),
        });
      }
    }
    throw error;
  }
  if (outcome.status === "pending") {
    await createNotification(outcome.ownerUid, "approval_request", `${actor.email} requested ${actionType} for ${outcome.requestId}.`, {
      requestId: outcome.requestId,
      actionType,
    });
  } else if (outcome.approvalType === "automatic" && outcome.notifyOwnerAfterAction) {
    await createNotification(outcome.ownerUid, "auto_approved_action", `${actor.email} automatically performed ${actionType}.`, {
      requestId: outcome.requestId,
      actionType,
      target: outcome.target,
    });
  }
  return {
    requestId: outcome.requestId,
    status: outcome.status,
    approvalType: outcome.approvalType,
    duplicate: outcome.duplicate === true,
  };
});

exports.submitAdminActionInformation = makeCallable("submitAdminActionInformation", async (request, actor) => {
  const requestId = safeString(request.data?.requestId, "Request ID", 128);
  const information = safeString(request.data?.information, "Additional information", 1000, { minLength: 10 });
  const approvalRef = approvalsRef.doc(requestId);
  let ownerUid = "";
  let actionType = "";
  await db.runTransaction(async (transaction) => {
    const [boundOwner, approval, settings] = await Promise.all([
      transaction.get(ownerRef),
      transaction.get(approvalRef),
      transaction.get(settingsRef),
    ]);
    if (!approval.exists) throw new HttpsError("not-found", "Approval request not found.");
    if (approval.get("requestedBy") !== actor.uid || approval.get("status") !== "needs_info") {
      throw new HttpsError("permission-denied", "This request is not awaiting information from your account.");
    }
    if (!actor.emailVerified) {
      throw new HttpsError("failed-precondition", "A verified account email is required.");
    }
    if (settings.get("emergencyLockdown") === true) {
      throw new HttpsError("failed-precondition", "Emergency lockdown blocks delegated request updates.");
    }
    const adminSnapshot = await transaction.get(adminsRef.doc(actor.uid));
    if (!adminSnapshot.exists || adminSnapshot.get("status") !== "active") {
      throw new HttpsError("permission-denied", "Administrator access is inactive.");
    }
    if (adminSnapshot.get("expiresAt")?.toMillis?.() <= Date.now()) {
      throw new HttpsError("permission-denied", "Administrator access has expired.");
    }
    const roleSnapshot = await transaction.get(rolesRef.doc(adminSnapshot.get("roleId")));
    if (!roleSnapshot.exists || roleSnapshot.get("status") !== "active") {
      throw new HttpsError("permission-denied", "The administrator's role is inactive.");
    }
    const action = approval.get("actionType");
    const permissions = new Set(
      effectivePermissions(
        roleSnapshot.get("permissions") || [],
        adminSnapshot.get("permissionOverrides") || {},
      ),
    );
    if (!permissions.has(ACTIONS[action]?.permission)) {
      throw new HttpsError("permission-denied", "The administrator no longer has the required permission.");
    }
    const reason = `${approval.get("reason")}\nAdditional information: ${information}`;
    const payloadHash = stableHash({
      actionType: action,
      targetUid: approval.get("targetId"),
      reason,
    });
    transaction.update(approvalRef, {
      reason,
      payloadHash,
      status: "pending",
      approvalStatus: "pending",
      updatedAt: FieldValue.serverTimestamp(),
      additionalInformationSubmittedAt: FieldValue.serverTimestamp(),
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "admin_action.information_submitted", {
        targetType: approval.get("targetType"),
        targetId: approval.get("targetId"),
        reason: information,
        result: "pending",
        metadata: { requestId },
      }),
    );
    ownerUid = boundOwner.get("uid") || "";
    actionType = action;
  });
  await createNotification(ownerUid, "approval_request_updated", `${actor.email} provided more information for ${actionType}.`, {
    requestId,
    actionType,
  });
  return { requestId, status: "pending" };
});

exports.reviewAdminAction = makeCallable("reviewAdminAction", async (request, actor) => {
  const decision = request.data?.decision;
  const requestId = safeString(request.data?.requestId, "Request ID", 128);
  if (!ALLOWED_APPROVAL_DECISIONS.has(decision)) {
    throw new HttpsError("invalid-argument", "Choose approve, reject, request_info, or cancel.");
  }
  const decisionReason = safeString(request.data?.reason, "Decision reason", 1000, {
    minLength: decision === "approve" ? 1 : 5,
  });
  const approvalRef = approvalsRef.doc(requestId);
  let requesterUid = "";
  let finalStatus = "";
  let target = null;
  let actionType = "";
  if (decision !== "cancel") {
    await requireOwner(actor, { recent: true });
  }
  await db.runTransaction(async (transaction) => {
    const [ownerSnapshotValue, approvalSnapshot] = await Promise.all([
      transaction.get(ownerRef),
      transaction.get(approvalRef),
    ]);
    if (!approvalSnapshot.exists) throw new HttpsError("not-found", "Approval request not found.");
    const item = approvalSnapshot.data();
    requesterUid = item.requestedBy;
    actionType = item.actionType;
    target = item.target;
    const isOwner = ownerSnapshotValue.get("uid") === actor.uid;
    if (decision === "cancel" && (!isOwner && item.requestedBy !== actor.uid)) {
      throw new HttpsError("permission-denied", "Only the requester or Head Owner can cancel this request.");
    }
    if (decision !== "cancel" && !isOwner) {
      throw new HttpsError("permission-denied", "Only the Head Owner can review this request.");
    }
    if (item.status !== "pending") {
      if (
        (decision === "approve" && item.status === "approved") ||
        (decision === "reject" && item.status === "rejected") ||
        (decision === "request_info" && item.status === "needs_info") ||
        (decision === "cancel" && item.status === "cancelled")
      ) {
        finalStatus = item.status;
        return;
      }
      throw new HttpsError("failed-precondition", "This request is no longer pending.");
    }
    if (decision === "cancel") {
      transaction.update(approvalRef, {
        status: "cancelled",
        approvalStatus: "cancelled",
        updatedAt: FieldValue.serverTimestamp(),
        decisionReason,
        cancelledBy: actor.uid,
      });
      transaction.create(
        auditRef.doc(),
        auditRecord(actor, "admin_action.cancelled", {
          targetType: item.targetType,
          targetId: item.targetId,
          reason: decisionReason,
          result: "cancelled",
          metadata: { requestId },
        }),
      );
      finalStatus = "cancelled";
      return;
    }
    if (decision === "request_info") {
      transaction.update(approvalRef, {
        status: "needs_info",
        approvalStatus: "needs_info",
        updatedAt: FieldValue.serverTimestamp(),
        decisionReason,
        reviewedBy: actor.uid,
        reviewedAt: FieldValue.serverTimestamp(),
      });
      transaction.create(
        auditRef.doc(),
        auditRecord(actor, "admin_action.more_information_requested", {
          targetType: item.targetType,
          targetId: item.targetId,
          reason: decisionReason,
          result: "needs_info",
          metadata: { requestId },
        }),
      );
      finalStatus = "needs_info";
      return;
    }
    if (decision === "reject") {
      transaction.update(approvalRef, {
        status: "rejected",
        approvalStatus: "rejected",
        updatedAt: FieldValue.serverTimestamp(),
        decisionReason,
        reviewedBy: actor.uid,
        reviewedAt: FieldValue.serverTimestamp(),
      });
      transaction.create(
        auditRef.doc(),
        auditRecord(actor, "admin_action.rejected", {
          targetType: item.targetType,
          targetId: item.targetId,
          reason: decisionReason,
          result: "rejected",
          metadata: { requestId },
        }),
      );
      finalStatus = "rejected";
      return;
    }

    const settings = await transaction.get(settingsRef);
    if (settings.get("emergencyLockdown") === true) {
      throw new HttpsError("failed-precondition", "Emergency lockdown prevents approving delegated actions.");
    }
    const requesterRef = adminsRef.doc(item.requestedBy);
    const targetRef = db.document(contractPath("user", { uid: item.targetId }));
    const [requester, role, targetSnapshot, boundOwner] = await Promise.all([
      transaction.get(requesterRef),
      transaction.get(rolesRef.doc(item.roleId || "")),
      transaction.get(targetRef),
      transaction.get(ownerRef),
    ]);
    if (!requester.exists || requester.get("status") !== "active") {
      throw new HttpsError("failed-precondition", "The requesting administrator is no longer active.");
    }
    if (requester.get("expiresAt")?.toMillis?.() <= Date.now()) {
      throw new HttpsError("failed-precondition", "The requesting administrator's access has expired.");
    }
    if (!role.exists || role.get("status") !== "active") {
      throw new HttpsError("failed-precondition", "The requesting administrator's role is no longer active.");
    }
    const permissions = new Set(
      effectivePermissions(role.get("permissions") || [], requester.get("permissionOverrides") || {}),
    );
    if (!permissions.has(ACTIONS[item.actionType]?.permission)) {
      throw new HttpsError("failed-precondition", "The requesting administrator no longer has the required permission.");
    }
    if (!targetSnapshot.exists || item.targetId === boundOwner.get("uid")) {
      throw new HttpsError("failed-precondition", "The target is missing or protected.");
    }
    if (
      stableHash({
        actionType: item.actionType,
        targetUid: item.targetId,
        reason: item.reason,
      }) !== item.payloadHash
    ) {
      throw new HttpsError("failed-precondition", "The request payload changed; request fresh approval.");
    }
    const before = {
      status: targetSnapshot.get("status") || "active",
      aiEnabled: targetSnapshot.get("aiEnabled") !== false,
      deletionStatus: targetSnapshot.get("deletionStatus") || "",
    };
    const previous = item.previous || {};
    if (before.status !== previous.status || before.aiEnabled !== previous.aiEnabled) {
      throw new HttpsError(
        "failed-precondition",
        "The target account changed after this request. Submit a new request for fresh approval.",
      );
    }
    try {
      assertActionAllowedForCurrentState(item.actionType, before);
    } catch (error) {
      throw new HttpsError("failed-precondition", error.message);
    }
    const now = Timestamp.now();
    const userUpdate = applyUserAction(item.actionType, item.reason, item.requestedBy, now);
    if (item.actionType === "users.request_deletion") {
      userUpdate.deletionStatus = "approved";
      userUpdate.deletionApprovedAt = now;
      userUpdate.deletionApprovedBy = actor.uid;
      userUpdate.deletionApprovalReason = decisionReason;
    }
    transaction.update(targetRef, userUpdate);
    transaction.update(approvalRef, {
      status: "approved",
      approvalStatus: "approved",
      approvalType: "owner",
      reviewedBy: actor.uid,
      reviewedAt: now,
      updatedAt: now,
      decisionReason,
      previousAtExecution: before,
      executedAt: now,
      result: "success",
    });
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, "admin_action.approved_and_executed", {
        targetType: item.targetType,
        targetId: item.targetId,
        reason: decisionReason,
        result: "success",
        approvalType: "owner",
        metadata: { requestId, actionType: item.actionType, requestedBy: item.requestedBy, previous: before },
      }, now),
    );
    finalStatus = "approved";
  });
  if (requesterUid && requesterUid !== actor.uid) {
    await createNotification(
      requesterUid,
      `admin_action_${finalStatus}`,
      `Your ${actionType} request was ${finalStatus.replace("_", " ")}. ${decisionReason}`,
      { requestId, status: finalStatus, target },
    );
  }
  return { requestId, status: finalStatus };
});

exports.markAdminNotificationRead = makeCallable("markAdminNotificationRead", async (request, actor) => {
  const notificationId = safeString(request.data?.notificationId, "Notification ID", 128);
  const ref = db.document(contractPath("notification", {
    uid: actor.uid,
    notificationId,
  }));
  await db.runTransaction(async (transaction) => {
    const notification = await transaction.get(ref);
    if (!notification.exists) throw new HttpsError("not-found", "Notification not found.");
    transaction.update(ref, { read: true, readAt: FieldValue.serverTimestamp() });
  });
  return { read: true };
});

async function ensureReferralCode(uid) {
  const userRef = db.document(contractPath("user", { uid }));
  for (let attempt = 0; attempt < 8; attempt += 1) {
    const candidate = crypto.randomBytes(6).toString("hex").toUpperCase();
    const code = await db.runTransaction(async (transaction) => {
      const userSnapshot = await transaction.get(userRef);
      const storedCode = userSnapshot.get("referralCode");
      const chosenCode = typeof storedCode === "string" && REFERRAL_CODE_PATTERN.test(storedCode)
        ? storedCode
        : candidate;
      const codeRef = db.collection(PATHS.referralCodes).doc(chosenCode);
      const codeSnapshot = await transaction.get(codeRef);
      if (codeSnapshot.exists) {
        if (codeSnapshot.get("uid") !== uid) {
          if (chosenCode === storedCode) {
            throw new HttpsError("failed-precondition", "The account referral code is already assigned to another user.");
          }
          return "";
        }
        if (chosenCode !== storedCode) {
          transaction.set(userRef, { ...(userSnapshot.data() || {}), uid, referralCode: chosenCode });
        }
        return chosenCode;
      }
      transaction.create(codeRef, { uid, createdAt: Date.now() });
      transaction.set(userRef, { ...(userSnapshot.data() || {}), uid, referralCode: chosenCode });
      return chosenCode;
    }, "");
    if (code) return code;
  }
  throw new HttpsError("resource-exhausted", "Could not allocate a unique referral code.");
}

exports.getMyReferralInfo = makeCallable("getMyReferralInfo", async (_request, actor) => {
  if (!actor.emailVerified) {
    throw new HttpsError("failed-precondition", "Verify your account email before using referrals.");
  }
  const [referralCode, walletSnapshot, referralSnapshot] = await Promise.all([
    ensureReferralCode(actor.uid),
    db.document(contractPath("user", { uid: actor.uid })).get(),
    db.collection(contractPath("referralsForInviter", { inviterUid: actor.uid })).get(),
  ]);
  const wallet = walletSnapshot.get(WALLET_FIELD) || {};
  const referralRows = referralSnapshot.docs.map((document) => document.data());
  return {
    referralCode,
    rewardTokens: REFERRAL_REWARD_TOKENS,
    referralBalance: Number(wallet.referralBalance) || 0,
    rewardedReferralsCount: referralRows.filter((item) => item.status === "rewarded").length,
    pendingReferralsCount: referralRows.filter((item) => item.status === "pending").length,
  };
});

exports.applyReferralCode = makeCallable("applyReferralCode", async (request, actor) => {
  if (!actor.emailVerified) {
    throw new HttpsError("failed-precondition", "Verify your account email before applying a referral code.");
  }
  let referralCode;
  try {
    referralCode = safeString(request.data?.referralCode, "Referral code", 32).toUpperCase();
  } catch (error) {
    throw new HttpsError("invalid-argument", error.message);
  }
  if (!REFERRAL_CODE_PATTERN.test(referralCode)) {
    throw new HttpsError("invalid-argument", "Referral code format is invalid.");
  }
  const codeRef = db.collection(PATHS.referralCodes).doc(referralCode);
  const codeSnapshot = await codeRef.get();
  if (!codeSnapshot.exists) throw new HttpsError("not-found", "Referral code not found.");
  const inviterUid = safeString(codeSnapshot.get("uid"), "Referral owner UID", 128);
  if (inviterUid === actor.uid) {
    throw new HttpsError("failed-precondition", "You cannot apply your own referral code.");
  }
  let inviterAuth;
  try {
    inviterAuth = await getAuth().getUser(inviterUid);
  } catch {
    throw new HttpsError("not-found", "The referral owner account no longer exists.");
  }
  if (
    inviterAuth.disabled === true ||
    (typeof inviterAuth.email === "string" &&
      inviterAuth.email.toLowerCase() === actor.email.toLowerCase())
  ) {
    throw new HttpsError("failed-precondition", "This referral code cannot be used by this account.");
  }

  const userRef = db.document(contractPath("user", { uid: actor.uid }));
  const inviterRef = db.document(contractPath("user", { uid: inviterUid }));
  const claimRef = db.document(contractPath("referralByReferredUid", { referredUid: actor.uid }));
  const inviterIndexRef = db.document(contractPath("referralForInviter", {
    inviterUid,
    referredUid: actor.uid,
  }));
  const userHistory = db.collection(contractPath("userTokenTransactions", { uid: actor.uid }));
  const userUsageEvents = db.collection(contractPath("userUsageEventsRoot", { uid: actor.uid }));

  return db.runTransaction(async (transaction) => {
    const [
      currentCode,
      existingClaim,
      userSnapshot,
      inviterSnapshot,
      successfulEvents,
      successfulTransactions,
    ] = await Promise.all([
      transaction.get(codeRef),
      transaction.get(claimRef),
      transaction.get(userRef),
      transaction.get(inviterRef),
      transaction.get(userUsageEvents.where("success", "==", true).limit(1)),
      transaction.get(
        userHistory.where("operation", "==", "consume").where("status", "==", "consumed").limit(1),
      ),
    ]);
    if (!currentCode.exists || currentCode.get("uid") !== inviterUid) {
      throw new HttpsError("not-found", "Referral code not found.");
    }
    if (existingClaim.exists) {
      if (existingClaim.get("referralCode") !== referralCode) {
        throw new HttpsError("already-exists", "This account already has a referral attribution.");
      }
      return {
        applied: true,
        status: existingClaim.get("status"),
        rewardTokens: REFERRAL_REWARD_TOKENS,
        duplicate: true,
      };
    }
    if (!inviterSnapshot.exists) {
      throw new HttpsError("failed-precondition", "The referral owner profile is unavailable.");
    }
    if (
      successfulEvents.size > 0 ||
      successfulTransactions.size > 0 ||
      Number(userSnapshot.get("totalRequests") || 0) > 0
    ) {
      throw new HttpsError("failed-precondition", "Referral codes must be applied before the first completed AI request.");
    }
    if (userSnapshot.get("referredByUid")) {
      throw new HttpsError("already-exists", "This account already has a referral attribution.");
    }
    const now = Date.now();
    const referral = {
      referredUid: actor.uid,
      inviterUid,
      referralCode,
      status: "pending",
      rewardTokens: REFERRAL_REWARD_TOKENS,
      createdAt: now,
    };
    transaction.set(userRef, {
      ...(userSnapshot.data() || {}),
      uid: actor.uid,
      referredByUid: inviterUid,
      referralCodeApplied: referralCode,
      referralAppliedAt: now,
    });
    transaction.create(claimRef, referral);
    transaction.create(inviterIndexRef, referral);
    return {
      applied: true,
      status: "pending",
      rewardTokens: REFERRAL_REWARD_TOKENS,
      duplicate: false,
    };
  }, "");
});

function walletReferences(uid) {
  const accountingRef = db.collection(PATHS.tokenTransactions);
  return {
    userRef: db.document(contractPath("user", { uid })),
    legacyWalletRef: db.collection(PATHS.legacyWallets).doc(uid),
    referralClaimRef: db.document(contractPath("referralByReferredUid", { referredUid: uid })),
    historyCollection: accountingRef,
    userHistoryCollection: db.collection(contractPath("userTokenTransactions", { uid })),
    userUsageCollection: db.collection(contractPath("userUsageRoot", { uid })),
    userUsageEventCollection: db.collection(contractPath("userUsageEventsRoot", { uid })),
    usageCollection: db.collection(contractPath("userDailyTokenUsageRoot", { uid })),
    globalUsageCollection: db.collection(PATHS.globalDailyTokenUsageRoot),
    globalUsageEventCollection: db.collection(PATHS.globalUsageEvents),
  };
}

function isCanonicalWallet(raw, wallet) {
  return raw && typeof raw === "object" &&
    WALLET_FIELDS.every((field) => raw[field] === wallet[field]) &&
    Object.keys(raw).every((field) => WALLET_FIELDS.includes(field));
}

function tokenOperationKey(requestData, operation, uid, payload, now) {
  const supplied = requestData.idempotencyKey ?? requestData.requestId;
  if (supplied != null && supplied !== "") {
    try {
      return safeString(supplied, "Idempotency key", 128, { minLength: 8 });
    } catch (error) {
      throw new HttpsError("invalid-argument", error.message);
    }
  }
  const retryWindow = Math.floor(now / (2 * 60 * 1000));
  return `auto-${stableHash({ operation, uid, payload, retryWindow })}`;
}

function validateWalletAmount(value) {
  try {
    return assertTokenAmount(value);
  } catch (error) {
    throw new HttpsError("invalid-argument", error.message);
  }
}

async function mutateWallet(request, actor, operation) {
  const isConsumption = operation === "consume";
  const targetUid = isConsumption
    ? safeString(request.data?.uid ?? actor.uid, "User ID", 128)
    : safeString(request.data?.uid, "User ID", 128);
  if (isConsumption && targetUid !== actor.uid) {
    throw new HttpsError("permission-denied", "Users can only consume their own token balance.");
  }
  const amount = validateWalletAmount(
    isConsumption ? request.data?.totalTokens ?? request.data?.amount : request.data?.amount,
  );
  let category = "";
  if (!isConsumption) {
    try {
      category = normalizeCategory(
        operation === "grant"
          ? request.data?.category ?? request.data?.bucket
          : request.data?.scope,
        operation === "grant" ? "Category" : "Scope",
      );
    } catch (error) {
      throw new HttpsError("invalid-argument", error.message);
    }
  }
  const reason = isConsumption
    ? "User token consumption."
    : safeString(request.data?.reason, "Reason", 500, { minLength: 3 });
  const walletAdminPermissions = [FIREBASE_CONTRACT.adminPermissions.walletManage, "users.profile"];
  if (isConsumption) {
    safeString(request.data?.requestId ?? request.data?.idempotencyKey, "Request ID", 128, {
      minLength: 8,
    });
  } else {
    const access = await requirePermission(actor, walletAdminPermissions, { write: true });
    assertRecentAuthentication(actor);
    if (!access.isOwner && !actor.emailVerified) {
      throw new HttpsError(
        "failed-precondition",
        "A verified account email is required for administrator wallet operations.",
      );
    }
    try {
      await getAuth().getUser(targetUid);
    } catch {
      throw new HttpsError("not-found", "Target user was not found.");
    }
  }

  const now = Date.now();
  const expiresAtMs = request.data?.expiresAtMs == null || Number(request.data.expiresAtMs) === 0
    ? null
    : Number(request.data.expiresAtMs);
  if (operation === "grant" && category !== "bonusBalance" && expiresAtMs != null) {
    throw new HttpsError("invalid-argument", "Only bonus token grants may have an expiry.");
  }
  const metadata = isConsumption
    ? {
        requestId: request.data?.requestId ?? request.data?.idempotencyKey,
        totalTokens: amount,
        model: safeString(request.data?.model ?? "unknown", "Model", 128),
        provider: safeString(request.data?.provider ?? "unknown", "Provider", 128),
        createdAtMs: Number(request.data?.createdAtMs) || now,
      }
    : { category, reason, expiresAtMs };
  const idempotencyKey = tokenOperationKey(request.data || {}, operation, targetUid, metadata, now);
  const transactionId = idempotencyDocumentId(targetUid, idempotencyKey);
  const payloadHash = stableHash({ operation, targetUid, amount, metadata });
  const refs = walletReferences(targetUid);
  const historyRef = refs.historyCollection.doc(transactionId);
  const userHistoryRef = refs.userHistoryCollection.doc(transactionId);
  const today = new Date(now).toISOString().slice(0, 10);
  const usageRef = refs.usageCollection.doc(today);
  const globalUsageRef = refs.globalUsageCollection.doc(today);
  const userUsageRef = refs.userUsageCollection.doc(today);
  const userUsageEventRef = refs.userUsageEventCollection.doc(transactionId);
  const globalUsageEventRef = refs.globalUsageEventCollection.doc(transactionId);
  let response;

  try {
    response = await db.runTransaction(async (transaction) => {
      const [
        existing,
        userSnapshot,
        legacySnapshot,
        usageSnapshot,
        globalUsageSnapshot,
        userUsageSnapshot,
        referralClaimSnapshot,
      ] =
        await Promise.all([
          transaction.get(historyRef),
          transaction.get(refs.userRef),
          transaction.get(refs.legacyWalletRef),
          transaction.get(usageRef),
          transaction.get(globalUsageRef),
          transaction.get(userUsageRef),
          isConsumption ? transaction.get(refs.referralClaimRef) : Promise.resolve(null),
        ]);
      if (!isConsumption) {
        const currentAccess = await loadAdminAccess(actor, transaction);
        if (
          !currentAccess.isOwner &&
          (!currentAccess.admin ||
            currentAccess.admin.status !== "active" ||
            !walletAdminPermissions.some((permission) => currentAccess.permissions.has(permission)))
        ) {
          throw new HttpsError(
            "permission-denied",
            "The administrator no longer has wallet-management permission.",
          );
        }
        if (!currentAccess.isOwner && currentAccess.settings.emergencyLockdown) {
          throw new HttpsError(
            "failed-precondition",
            "Delegated wallet writes are disabled by emergency lockdown.",
          );
        }
      }
      if (existing.exists) {
        const prior = existing.data();
        if (prior.payloadHash !== payloadHash) {
          throw new HttpsError(
            "already-exists",
            "This idempotency key was already used for a different wallet operation.",
          );
        }
        return serialize({ ...prior.response, duplicate: true });
      }

      const rawWallet = userSnapshot.get(WALLET_FIELD) ??
        (legacySnapshot.exists ? legacySnapshot.data() : null);
      let prepared;
      try {
        prepared = prepareWallet(rawWallet, now);
      } catch (error) {
        throw new HttpsError("failed-precondition", error.message);
      }
      let wallet = prepared.wallet;
      let debits = {};
      let consumed = false;
      let operationBalance = walletBalance(wallet);
      if (operation === "consume") {
        const result = consumeWallet(wallet, amount, now);
        wallet = result.wallet;
        debits = result.debits;
        consumed = result.consumed;
        operationBalance = result.balance;
      } else if (operation === "grant") {
        try {
          ({ wallet, balance: operationBalance } =
            grantWallet(wallet, category, amount, expiresAtMs, now));
        } catch (error) {
          throw new HttpsError("invalid-argument", error.message);
        }
      } else {
        const result = deductWallet(wallet, category, amount, now);
        wallet = result.wallet;
        operationBalance = result.balance;
        if (!result.debited) {
          throw new HttpsError("failed-precondition", "Insufficient tokens in the requested scope.");
        }
        debits[category] = amount;
      }

      const walletAfterOperation = { ...wallet };
      let referralReward = null;
      if (
        isConsumption &&
        consumed &&
        referralClaimSnapshot?.exists &&
        referralClaimSnapshot.get("status") === "pending"
      ) {
        const inviterUid = referralClaimSnapshot.get("inviterUid");
        if (typeof inviterUid === "string" && inviterUid && inviterUid !== targetUid) {
          const inviterRefs = walletReferences(inviterUid);
          const inviterIndexRef = db.document(contractPath("referralForInviter", {
            inviterUid,
            referredUid: targetUid,
          }));
          const [inviterSnapshot, inviterIndexSnapshot, inviterUsageSnapshot] = await Promise.all([
            transaction.get(inviterRefs.userRef),
            transaction.get(inviterIndexRef),
            transaction.get(inviterRefs.userUsageCollection.doc(today)),
          ]);
          const inviterRawWallet = inviterSnapshot.get(WALLET_FIELD) ??
            (await transaction.get(inviterRefs.legacyWalletRef)).data();
          let inviterWallet;
          try {
            inviterWallet = prepareWallet(inviterRawWallet, now).wallet;
          } catch (error) {
            throw new HttpsError("failed-precondition", error.message);
          }
          wallet.referralBalance += REFERRAL_REWARD_TOKENS;
          wallet.totalReferralGranted += REFERRAL_REWARD_TOKENS;
          inviterWallet.referralBalance += REFERRAL_REWARD_TOKENS;
          inviterWallet.totalReferralGranted += REFERRAL_REWARD_TOKENS;
          if (
            Object.values(wallet).some((value) => !Number.isSafeInteger(value) || value < 0) ||
            Object.values(inviterWallet).some((value) => !Number.isSafeInteger(value) || value < 0)
          ) {
            throw new HttpsError("resource-exhausted", "The referral token balance is too large.");
          }
          referralReward = {
            inviterUid,
            inviterRefs,
            inviterIndexRef,
            inviterIndexSnapshot,
            inviterSnapshot,
            inviterUsageSnapshot,
            inviterWallet,
            rewardTokens: REFERRAL_REWARD_TOKENS,
          };
        }
      }
      if (Object.values(wallet).some((value) => !Number.isSafeInteger(value) || value < 0)) {
        throw new HttpsError("resource-exhausted", "The token wallet balance is too large.");
      }
      const walletChanged = !isCanonicalWallet(rawWallet, wallet);
      const walletRecord = {
        ...wallet,
        updatedAt: now,
        updatedBy: actor.uid,
      };
      if (walletChanged || !userSnapshot.exists) {
        transaction.set(refs.userRef, {
          ...(userSnapshot.data() || {}),
          uid: targetUid,
          [WALLET_FIELD]: walletRecord,
        });
      }

      const status = isConsumption ? (consumed ? "consumed" : "insufficient_funds") : operation;
      const record = {
        transactionId,
        uid: targetUid,
        actorUid: actor.uid,
        operation,
        status,
        amount,
        category: category || null,
        debits,
        reason,
        metadata,
        idempotencyKeyHash: crypto.createHash("sha256").update(idempotencyKey).digest("hex"),
        payloadHash,
        balanceAfter: operationBalance,
        walletAfter: walletAfterOperation,
        createdAt: now,
      };
      const result = isConsumption
        ? {
            consumed,
            remainingBalance: operationBalance,
            debits,
            transactionId,
            referralRewarded: referralReward != null,
            duplicate: false,
          }
        : operation === "grant"
          ? {
              success: true,
              uid: targetUid,
              granted: amount,
              category: request.data?.category ?? request.data?.bucket ?? category,
              balance: operationBalance,
              wallet: serialize(wallet),
              transactionId,
              duplicate: false,
            }
          : {
              success: true,
              uid: targetUid,
              deducted: amount,
              scope: request.data?.scope ?? category,
              balance: operationBalance,
              wallet: serialize(wallet),
              transactionId,
              duplicate: false,
            };
      record.response = result;
      transaction.create(historyRef, record);
      transaction.create(userHistoryRef, record);

      const consumesTokens = (isConsumption && consumed) || operation === "deduct";
      const usageUpdate = {
        date: today,
        count: Number(usageSnapshot.get("count") || 0) + 1,
        tokensConsumed: Number(usageSnapshot.get("tokensConsumed") || 0) +
          (consumesTokens ? amount : 0),
        tokensGranted: Number(usageSnapshot.get("tokensGranted") || 0) +
          (operation === "grant" ? amount : 0) +
          (referralReward ? REFERRAL_REWARD_TOKENS : 0),
        failedRequests: Number(usageSnapshot.get("failedRequests") || 0) +
          (isConsumption && !consumed ? 1 : 0),
        updatedAt: now,
      };
      const globalUsageUpdate = {
        ...usageUpdate,
        count: Number(globalUsageSnapshot.get("count") || 0) + 1,
        tokensConsumed: Number(globalUsageSnapshot.get("tokensConsumed") || 0) +
          (consumesTokens ? amount : 0),
        tokensGranted: Number(globalUsageSnapshot.get("tokensGranted") || 0) +
          (operation === "grant" ? amount : 0) +
          (referralReward ? 2 * REFERRAL_REWARD_TOKENS : 0),
        failedRequests: Number(globalUsageSnapshot.get("failedRequests") || 0) +
          (isConsumption && !consumed ? 1 : 0),
      };
      transaction.set(usageRef, usageUpdate);
      transaction.set(globalUsageRef, globalUsageUpdate);
      if (isConsumption) {
        const consumedTokens = consumed ? amount : 0;
        const eventStatus = consumed ? "success" : "insufficient_funds";
        const usageEvent = {
          uid: targetUid,
          userId: targetUid,
          model: metadata.model,
          provider: metadata.provider,
          totalTokens: consumedTokens,
          status: eventStatus,
          success: consumed,
          timestamp: now,
          clientCreatedAt: metadata.createdAtMs,
          requestId: metadata.requestId,
          transactionId,
          debits,
          referralRewarded: referralReward != null,
        };
        const currentUserUsage = userUsageSnapshot.data() || {};
        transaction.set(userUsageRef, {
          ...currentUserUsage,
          date: today,
          requests: Number(userUsageSnapshot.get("requests") || 0) + 1,
          totalTokens: Number(userUsageSnapshot.get("totalTokens") || 0) + consumedTokens,
          freeTokens: Number(currentUserUsage.freeTokens || 0) + (consumed ? debits.free_daily : 0),
          referralTokens: Number(currentUserUsage.referralTokens || 0) + (consumed ? debits.referral : 0),
          bonusTokens: Number(currentUserUsage.bonusTokens || 0) + (consumed ? debits.bonus : 0),
          paidTokens: Number(currentUserUsage.paidTokens || 0) + (consumed ? debits.paid : 0),
          referralTokensGranted: Number(currentUserUsage.referralTokensGranted || 0) +
            (referralReward ? REFERRAL_REWARD_TOKENS : 0),
          failedRequests: Number(userUsageSnapshot.get("failedRequests") || 0) +
            (consumed ? 0 : 1),
          updatedAt: now,
        });
        transaction.create(userUsageEventRef, usageEvent);
        transaction.create(globalUsageEventRef, usageEvent);
        if (referralReward) {
          const {
            inviterUid,
            inviterRefs,
            inviterIndexRef,
            inviterIndexSnapshot,
            inviterSnapshot,
            inviterUsageSnapshot,
            inviterWallet,
          } = referralReward;
          const inviterUser = {
            ...(inviterSnapshot.data() || {}),
            uid: inviterUid,
            [WALLET_FIELD]: { ...inviterWallet, updatedAt: now, updatedBy: "referral" },
          };
          transaction.set(inviterRefs.userRef, inviterUser);
          const inviterUsage = inviterUsageSnapshot.data() || {};
          transaction.set(inviterRefs.userUsageCollection.doc(today), {
            ...inviterUsage,
            date: today,
            referralTokensGranted: Number(inviterUsage.referralTokensGranted || 0) +
              REFERRAL_REWARD_TOKENS,
            updatedAt: now,
          });
          const referralTransaction = (uid, rewardWallet, role) => {
            const rewardTransactionId = idempotencyDocumentId(uid, `referral-reward:${targetUid}`);
            const rewardRecord = {
              transactionId: rewardTransactionId,
              uid,
              actorUid: "system:referral",
              operation: "referral_reward",
              status: "granted",
              amount: REFERRAL_REWARD_TOKENS,
              category: "referral",
              referralDelta: REFERRAL_REWARD_TOKENS,
              referralRole: role,
              referredUid: targetUid,
              reason: "Referral reward for the first completed AI request.",
              balanceAfter: walletBalance(rewardWallet),
              walletAfter: rewardWallet,
              createdAt: now,
            };
            const recipientRefs = walletReferences(uid);
            transaction.create(
              recipientRefs.historyCollection.doc(rewardTransactionId),
              rewardRecord,
            );
            transaction.create(
              recipientRefs.userHistoryCollection.doc(rewardTransactionId),
              rewardRecord,
            );
            const notificationId = idempotencyDocumentId(uid, `referral-notification:${targetUid}`);
            transaction.create(
              db.document(contractPath("notification", { uid, notificationId })),
              {
                title: "Referral reward received",
                type: "referral_reward",
                message: `${REFERRAL_REWARD_TOKENS.toLocaleString("en-US")} referral tokens were added to your wallet.`,
                metadata: { transactionId: rewardTransactionId },
                read: false,
                createdAt: now,
                createdBy: "system:referral",
              },
            );
          };
          referralTransaction(targetUid, wallet, "referred");
          referralTransaction(inviterUid, inviterWallet, "inviter");
          transaction.update(refs.referralClaimRef, {
            status: "rewarded",
            rewardedAt: now,
            rewardTokens: REFERRAL_REWARD_TOKENS,
          });
          if (inviterIndexSnapshot.exists) {
            transaction.update(inviterIndexRef, {
              status: "rewarded",
              rewardedAt: now,
              rewardTokens: REFERRAL_REWARD_TOKENS,
            });
          }
        }
      }
      if (!isConsumption) {
        transaction.create(
          auditRef.doc(transactionId),
          auditRecord(actor, `wallet.${operation}`, {
            targetType: "wallet",
            targetId: targetUid,
            reason,
            metadata: {
              transactionId,
              amount,
              category,
              balance: operationBalance,
              result: "success",
            },
          }, now),
        );
      }
      return result;
    }, "");
  } catch (error) {
    if (
      !isConsumption &&
      error instanceof HttpsError &&
      ["permission-denied", "failed-precondition"].includes(error.code)
    ) {
      try {
        await writeSecurityAlert(actor, "unauthorized_wallet_operation", error.message, {
          operation,
          targetUid,
        });
      } catch (alertError) {
        logger.error("Could not persist the denied wallet security alert.", {
          actorUid: actor.uid,
          operation,
          error: String(alertError),
        });
      }
    }
    throw error;
  }

  if (!isConsumption) {
    const categoryLabel = {
      freeRemaining: "free_daily",
      bonusBalance: "bonus",
      paidBalance: "paid",
    }[category];
    const notificationId = await createNotification(
      targetUid,
      operation === "grant" ? "tokens_granted" : "tokens_deducted",
      operation === "grant"
        ? `${amount} tokens were added to your ${categoryLabel} balance.`
        : `${amount} tokens were deducted from your ${categoryLabel} balance.`,
      { transactionId, amount, category, operation },
      transactionId,
    );
    response.notificationId = notificationId;
  }
  return response;
}

exports.consumeTokensIdempotent = makeCallable("consumeTokensIdempotent", async (request, actor) =>
  mutateWallet(request, actor, "consume"),
);

exports.grantTokens = makeCallable("grantTokens", async (request, actor) =>
  mutateWallet(request, actor, "grant"),
);

exports.deductTokensFromScope = makeCallable("deductTokensFromScope", async (request, actor) =>
  mutateWallet(request, actor, "deduct"),
);

exports.ensureWalletAndCheckReset = makeCallable("ensureWalletAndCheckReset", async (request, actor) => {
  const uid = safeString(request.data?.uid, "User ID", 128);
  if (uid !== actor.uid) {
    throw new HttpsError("permission-denied", "Users can only ensure their own token wallet.");
  }
  const now = Date.now();
  const today = new Date(now).toISOString().slice(0, 10);
  const refs = walletReferences(uid);
  const ensureKey = `ensure:${uid}:${today}`;
  const ensureId = idempotencyDocumentId(uid, ensureKey);
  const ensureRef = refs.historyCollection.doc(ensureId);
  const userEnsureRef = refs.userHistoryCollection.doc(ensureId);
  const usageRef = refs.usageCollection.doc(today);
  const globalUsageRef = refs.globalUsageCollection.doc(today);

  return db.runTransaction(async (transaction) => {
    const [userSnapshot, legacySnapshot, existing, userUsage, globalUsage] = await Promise.all([
      transaction.get(refs.userRef),
      transaction.get(refs.legacyWalletRef),
      transaction.get(ensureRef),
      transaction.get(usageRef),
      transaction.get(globalUsageRef),
    ]);
    const rawWallet = userSnapshot.get(WALLET_FIELD) ??
      (legacySnapshot.exists ? legacySnapshot.data() : null);
    let prepared;
    try {
      prepared = prepareWallet(rawWallet, now);
    } catch (error) {
      throw new HttpsError("failed-precondition", error.message);
    }
    const wallet = prepared.wallet;
    const changed = !isCanonicalWallet(rawWallet, wallet);
    if (changed || !userSnapshot.exists) {
      transaction.set(refs.userRef, {
        ...(userSnapshot.data() || {}),
        uid,
        [WALLET_FIELD]: {
          ...wallet,
          updatedAt: now,
          updatedBy: actor.uid,
        },
      });
    }
    const priorResetAt = Number(rawWallet?.nextResetAt?.toMillis?.() ?? rawWallet?.nextResetAt ?? 0);
    const reset = priorResetAt > 0 && priorResetAt <= now && wallet.nextResetAt > priorResetAt;
    if (!existing.exists) {
      const record = {
        transactionId: ensureId,
        uid,
        actorUid: actor.uid,
        operation: "wallet_ensure",
        status: "checked",
        amount: 0,
        reason: "Wallet initialization/check.",
        idempotencyKeyHash: crypto.createHash("sha256").update(ensureKey).digest("hex"),
        payloadHash: stableHash({ uid, operation: "wallet_ensure", date: today }),
        balanceAfter: walletBalance(wallet),
        walletAfter: wallet,
        createdAt: now,
        response: { wallet: serialize(wallet), serverNowMs: now },
      };
      transaction.create(ensureRef, record);
      transaction.create(userEnsureRef, record);
      transaction.set(usageRef, {
        date: today,
        count: Number(userUsage.get("count") || 0) + 1,
        resets: Number(userUsage.get("resets") || 0) + (reset ? 1 : 0),
        tokensConsumed: Number(userUsage.get("tokensConsumed") || 0),
        tokensGranted: Number(userUsage.get("tokensGranted") || 0),
        updatedAt: now,
      });
      transaction.set(globalUsageRef, {
        date: today,
        count: Number(globalUsage.get("count") || 0) + 1,
        resets: Number(globalUsage.get("resets") || 0) + (reset ? 1 : 0),
        tokensConsumed: Number(globalUsage.get("tokensConsumed") || 0),
        tokensGranted: Number(globalUsage.get("tokensGranted") || 0),
        updatedAt: now,
      });
    } else if (reset) {
      transaction.set(usageRef, {
        ...userUsage.data(),
        resets: Number(userUsage.get("resets") || 0) + 1,
        updatedAt: now,
      });
      transaction.set(globalUsageRef, {
        ...globalUsage.data(),
        resets: Number(globalUsage.get("resets") || 0) + 1,
        updatedAt: now,
      });
    }
    return {
      wallet: serialize(wallet),
      serverNowMs: now,
      duplicate: existing.exists,
    };
  }, "");
});

exports.sendUserNotification = makeCallable("sendUserNotification", async (request, actor) => {
  const uid = safeString(request.data?.uid, "User ID", 128);
  const type = safeString(request.data?.type ?? "admin_notice", "Notification type", 80);
  const title = safeString(request.data?.title ?? "Aura notification", "Notification title", 160);
  const message = safeString(request.data?.message, "Notification message", 1000);
  const metadata = sanitizeMetadata({
    ...(request.data?.metadata || {}),
    ...(request.data?.tokenAmount == null ? {} : { tokenAmount: request.data.tokenAmount }),
    ...(request.data?.deepLink == null ? {} : { deepLink: request.data.deepLink }),
  });
  try {
    await getAuth().getUser(uid);
  } catch {
    throw new HttpsError("not-found", "Target user was not found.");
  }
  const idempotencyKey = request.data?.idempotencyKey == null
    ? `auto-${stableHash({
        uid,
        title,
        type,
        message,
        metadata,
        retryWindow: Math.floor(Date.now() / (2 * 60 * 1000)),
      })}`
    : safeString(request.data.idempotencyKey, "Idempotency key", 128, { minLength: 8 });
  if (!/^[A-Za-z0-9_-]+$/.test(idempotencyKey)) {
    throw new HttpsError("invalid-argument", "Idempotency key format is invalid.");
  }
  const notificationId = idempotencyDocumentId(uid, `notification:${idempotencyKey}`);
  const notificationRef = db.document(contractPath("notification", { uid, notificationId }));
  return runAuthorizedAdminTransaction(actor, "users.profile", async (transaction) => {
    const [existingNotification, existingAudit] = await Promise.all([
      transaction.get(notificationRef),
      transaction.get(auditRef.doc(notificationId)),
    ]);
    if (existingNotification.exists) {
      if (
        existingNotification.get("title") !== title ||
        existingNotification.get("type") !== type ||
        existingNotification.get("message") !== message ||
        stableHash(existingNotification.get("metadata") || {}) !== stableHash(metadata)
      ) {
        throw new HttpsError("already-exists", "This notification key was already used for a different message.");
      }
      return { uid, notificationId, sent: true, duplicate: true };
    }
    const now = Date.now();
    transaction.create(notificationRef, {
      title,
      type,
      message,
      metadata,
      read: false,
      createdAt: now,
    });
    if (!existingAudit.exists) {
      transaction.create(
        auditRef.doc(notificationId),
        auditRecord(actor, "user.notification.sent", {
          targetType: "user",
          targetId: uid,
          metadata: { notificationId, type },
        }, now),
      );
    }
    return { uid, notificationId, sent: true, duplicate: false };
  });
});

exports.reviewAccountAppeal = makeCallable("reviewAccountAppeal", async (request, actor) => {
  const appealId = safeString(request.data?.appealId, "Appeal ID", 128);
  const requestedStatus = request.data?.newStatus;
  const decision = request.data?.decision ?? (
    requestedStatus === "approved" ? "approve" :
      requestedStatus === "rejected" ? "reject" :
        requestedStatus === "under_review" ? "under_review" : null
  );
  if (!["approve", "reject", "under_review"].includes(decision)) {
    throw new HttpsError("invalid-argument", "Decision must be approve, reject, or under_review.");
  }
  const reason = safeString(request.data?.reason ?? request.data?.adminResponse, "Review reason", 1000, {
    minLength: decision === "approve" || decision === "under_review" ? 1 : 5,
  });
  const unblockUser = request.data?.unblockUser === true;
  await requireOwner(actor, { recent: true });
  const appealRef = db.collection(PATHS.accountAppeals).doc(appealId);
  let userUid = "";
  let actionType = "";
  const result = await db.runTransaction(async (transaction) => {
    const [boundOwner, appealSnapshot] = await Promise.all([
      transaction.get(ownerRef),
      transaction.get(appealRef),
    ]);
    if (!boundOwner.exists || boundOwner.get("uid") !== actor.uid) {
      throw new HttpsError("permission-denied", "Only the Head Owner can review account appeals.");
    }
    if (!appealSnapshot.exists) throw new HttpsError("not-found", "Account appeal not found.");
    const appeal = appealSnapshot.data();
    userUid = appeal.uid || appeal.userUid || appeal.userId || "";
    if (!userUid) throw new HttpsError("failed-precondition", "The appeal has no associated user.");
    if (appeal.status !== "pending") {
      if (
        (decision === "approve" && appeal.status === "approved") ||
        (decision === "reject" && appeal.status === "rejected") ||
        (decision === "under_review" && appeal.status === "under_review")
      ) {
        actionType = appeal.actionType || "";
        return { status: appeal.status, duplicate: true };
      }
      throw new HttpsError("failed-precondition", "This appeal is no longer pending.");
    }
    const now = Date.now();
    let update = {
      status: decision === "approve" ? "approved" : "rejected",
      reviewedBy: actor.uid,
      reviewedAt: now,
      reviewReason: reason,
      adminResponse: reason,
    };
    if (decision === "under_review") {
      update.status = "under_review";
    } else if (decision === "approve" && unblockUser) {
      const targetRef = db.document(contractPath("user", { uid: userUid }));
      const [ownerRecord, targetSnapshot] = await Promise.all([
        transaction.get(ownerRef),
        transaction.get(targetRef),
      ]);
      if (!targetSnapshot.exists || userUid === ownerRecord.get("uid")) {
        throw new HttpsError("failed-precondition", "The appealed account is missing or protected.");
      }
      const current = {
        status: targetSnapshot.get("status") || "active",
        aiEnabled: targetSnapshot.get("aiEnabled") !== false,
        deletionStatus: targetSnapshot.get("deletionStatus") || "",
      };
      actionType = current.status === "blocked" ? "users.unban" : "users.reactivate";
      try {
        assertActionAllowedForCurrentState(actionType, current);
      } catch (error) {
        throw new HttpsError("failed-precondition", error.message);
      }
      transaction.update(targetRef, applyUserAction(actionType, reason, actor.uid, now));
      update = { ...update, actionType };
    } else if (decision === "approve") {
      actionType = "none";
      update.actionType = actionType;
    }
    transaction.update(appealRef, update);
    transaction.create(
      auditRef.doc(),
      auditRecord(actor, `account_appeal.${decision}`, {
        targetType: "account_appeal",
        targetId: appealId,
        reason,
        metadata: { uid: userUid, actionType },
      }, now),
    );
    return { status: update.status, duplicate: false };
  });
  const notificationId = userUid
    ? await createNotification(
        userUid,
        `account_appeal_${result.status}`,
        result.status === "approved"
          ? "Your account appeal was approved and access was restored."
          : "Your account appeal was reviewed and rejected.",
        { appealId, reason },
        idempotencyDocumentId(userUid, `appeal-review:${appealId}:${result.status}`),
      )
    : "";
  return { appealId, uid: userUid, status: result.status, actionType, notificationId, duplicate: result.duplicate };
});

exports.recordInstallRiskSignal = makeCallable("recordInstallRiskSignal", async (request, actor) => {
  const uid = safeString(request.data?.uid, "User ID", 128);
  if (uid !== actor.uid) {
    throw new HttpsError("permission-denied", "Install-risk signals can only be recorded for the authenticated account.");
  }
  const riskLevel = request.data?.riskLevel ?? "low";
  if (!["low", "medium", "high", "critical"].includes(riskLevel)) {
    throw new HttpsError("invalid-argument", "Risk level must be low, medium, high, or critical.");
  }
  const signalTypes = request.data?.signals || [];
  if (!Array.isArray(signalTypes) || signalTypes.length > 32) {
    throw new HttpsError("invalid-argument", "Signals must be an array of at most 32 entries.");
  }
  const normalizedSignals = [...new Set(signalTypes.map((signal) =>
    safeString(signal, "Signal", 80),
  ))];
  if (normalizedSignals.some((signal) => !/^[A-Za-z0-9._-]+$/.test(signal))) {
    throw new HttpsError("invalid-argument", "Signal names contain unsupported characters.");
  }
  const metadata = sanitizeMetadata(request.data?.metadata || {});
  const clientObservedAt = request.data?.observedAt == null ? null : Number(request.data.observedAt);
  const now = Date.now();
  if (
    clientObservedAt !== null &&
    (!Number.isFinite(clientObservedAt) ||
      clientObservedAt < now - 30 * 24 * 60 * 60 * 1000 ||
      clientObservedAt > now + 5 * 60 * 1000)
  ) {
    throw new HttpsError("invalid-argument", "Observed time must be within the last 30 days.");
  }
  const installHash = request.data?.installHash == null
    ? ""
    : safeString(request.data.installHash, "Install hash", 128);
  if (installHash && !/^[A-Fa-f0-9]{32,128}$/.test(installHash)) {
    throw new HttpsError("invalid-argument", "Install hash must be 32 to 128 hexadecimal characters.");
  }
  const payloadHash = stableHash({
    riskLevel,
    signals: normalizedSignals,
    metadata,
    clientObservedAt,
    installHash,
  });
  const suppliedId = request.data?.signalId == null
    ? ""
    : safeString(request.data.signalId, "Signal ID", 128);
  const idempotencyKey = request.data?.idempotencyKey == null
    ? payloadHash
    : safeString(request.data.idempotencyKey, "Idempotency key", 128, { minLength: 16 });
  if (!/^[A-Za-z0-9_-]+$/.test(idempotencyKey)) {
    throw new HttpsError("invalid-argument", "Idempotency key format is invalid.");
  }
  const signalId = suppliedId || (request.data?.idempotencyKey
    ? idempotencyDocumentId(actor.uid, `risk:${idempotencyKey}`)
    : payloadHash);
  const recordRef = db.collection(PATHS.riskSignals).doc(signalId);
  const entry = {
    signalId,
    uid: actor.uid,
    riskLevel,
    signals: normalizedSignals,
    metadata,
    clientObservedAt,
    receivedAt: now,
    idempotencyKeyHash: crypto.createHash("sha256").update(idempotencyKey).digest("hex"),
    payloadHash,
  };
  const profileRef = db.document(contractPath("userRiskProfile", { uid: actor.uid }));
  if (installHash) entry.installHash = installHash;
  return db.runTransaction(async (transaction) => {
    const [existing, profileSnapshot] = await Promise.all([
      transaction.get(recordRef),
      transaction.get(profileRef),
    ]);
    if (existing.exists) {
      if (existing.get("payloadHash") !== payloadHash) {
        throw new HttpsError("already-exists", "This signal ID was already used for a different risk signal.");
      }
      return { signalId, recorded: true, duplicate: true };
    }
    transaction.create(recordRef, entry);
    const previousProfile = profileSnapshot.data() || {};
    const scoreByLevel = { low: 10, medium: 35, high: 70, critical: 100 };
    const oldScore = Number(previousProfile.riskScore);
    const riskFlags = new Set(
      Array.isArray(previousProfile.riskFlags)
        ? previousProfile.riskFlags.filter((flag) => typeof flag === "string")
        : [],
    );
    normalizedSignals.forEach((signal) => riskFlags.add(signal));
    transaction.set(profileRef, {
      ...previousProfile,
      installHash: installHash || previousProfile.installHash || "",
      riskScore: Math.min(100, Math.max(Number.isFinite(oldScore) ? oldScore : 0, scoreByLevel[riskLevel])),
      riskFlags: [...riskFlags].slice(0, 100).sort(),
      associatedAccountsCount:
        Number.isSafeInteger(previousProfile.associatedAccountsCount) &&
        previousProfile.associatedAccountsCount >= 0
          ? previousProfile.associatedAccountsCount
          : 0,
      lastCheckedAt: now,
    });
    return { signalId, recorded: true, duplicate: false };
  }, "");
});

exports.getUserRiskSignal = makeCallable("getUserRiskSignal", async (request, actor) => {
  const uid = safeString(request.data?.uid, "User ID", 128);
  if (uid !== actor.uid) {
    await requirePermission(actor, "security.alerts.view");
  }
  const snapshot = await db.document(contractPath("userRiskProfile", { uid })).get();
  const profile = snapshot.data() || {};
  const score = Number(profile.riskScore);
  const associatedAccountsCount = Number(profile.associatedAccountsCount);
  return {
    installHash: typeof profile.installHash === "string" ? profile.installHash : "",
    riskScore: Number.isFinite(score) ? Math.max(0, Math.min(100, score)) : 0,
    riskFlags: Array.isArray(profile.riskFlags)
      ? profile.riskFlags.filter((flag) => typeof flag === "string").slice(0, 100)
      : [],
    associatedAccountsCount:
      Number.isSafeInteger(associatedAccountsCount) && associatedAccountsCount >= 0
        ? associatedAccountsCount
        : 0,
    lastCheckedAt: profile.lastCheckedAt instanceof Timestamp
      ? profile.lastCheckedAt.toMillis()
      : Number(profile.lastCheckedAt) || 0,
  };
});

function safeUserProfilePatch(value) {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new HttpsError("invalid-argument", "A profile patch object is required.");
  }
  const allowed = new Set(["displayName", "bio", "username", "avatarUrl", "profileVisibility", "locale"]);
  const patch = {};
  for (const [key, child] of Object.entries(value)) {
    if (!allowed.has(key)) {
      throw new HttpsError("invalid-argument", `User profile field ${key} cannot be changed through this endpoint.`);
    }
    if (child === null) {
      patch[key] = FieldValue.delete();
    } else if (typeof child !== "string" || child.length > 1000) {
      throw new HttpsError("invalid-argument", `${key} must be text no longer than 1000 characters.`);
    } else {
      if (key === "profileVisibility" && !["public", "friends", "private"].includes(child)) {
        throw new HttpsError("invalid-argument", "Profile visibility must be public, friends, or private.");
      }
      patch[key] = child.trim();
    }
  }
  if (Object.keys(patch).length === 0) {
    throw new HttpsError("invalid-argument", "Provide at least one supported profile field.");
  }
  return patch;
}

function safeConfigPatch(value, label) {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new HttpsError("invalid-argument", `${label} patch must be an object.`);
  }
  const entries = Object.entries(value);
  if (entries.length === 0 || entries.length > 100) {
    throw new HttpsError("invalid-argument", `${label} patch must contain 1 to 100 fields.`);
  }
  if (entries.some(([key]) =>
    !/^[A-Za-z0-9_-]{1,80}$/.test(key) ||
    /password|token|secret|private.?key|api.?key|credential|authorization/i.test(key),
  )) {
    throw new HttpsError("invalid-argument", `${label} patch contains an unsupported or secret field.`);
  }
  return sanitizeMetadata(value);
}

function parseJsonObject(value, label, maxLength = 100_000) {
  if (typeof value === "string") {
    if (value.length > maxLength) throw new HttpsError("invalid-argument", `${label} is too large.`);
    try {
      value = JSON.parse(value);
    } catch {
      throw new HttpsError("invalid-argument", `${label} must contain valid JSON.`);
    }
  }
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new HttpsError("invalid-argument", `${label} must be a JSON object.`);
  }
  if (JSON.stringify(value).length > maxLength) {
    throw new HttpsError("invalid-argument", `${label} is too large.`);
  }
  return sanitizeMetadata(value);
}

function adminAudit(actor, event, targetType, targetId, reason, metadata, now = Date.now()) {
  return auditRecord(actor, event, {
    targetType,
    targetId,
    reason,
    metadata: {
      ...sanitizeMetadata(metadata || {}),
      source: "callable",
    },
  }, now);
}

exports.adminUpdateUser = makeCallable("adminUpdateUser", async (request, actor) => {
  const uid = safeString(request.data?.uid, "User ID", 128);
  const actionInput = safeString(request.data?.action, "Action", 80);
  const actionType = ACTIONS[actionInput]
    ? actionInput
    : ACTIONS[`users.${actionInput}`]
      ? `users.${actionInput}`
      : actionInput;
  const note = safeString(request.data?.note, "Note", 1000, { minLength: 5 });
  const isProfileEdit = ["profile", "edit", "update"].includes(actionType);
  const patch = isProfileEdit
    ? safeUserProfilePatch(request.data?.patch)
    : request.data?.patch == null || Object.keys(request.data.patch).length === 0
      ? {}
      : (() => {
          throw new HttpsError("invalid-argument", "Action-based user changes do not accept a client patch.");
        })();
  const action = ACTIONS[actionType];
  if (!isProfileEdit && !action) {
    throw new HttpsError("invalid-argument", "Choose a supported profile update or user action.");
  }
  if (actionType === "users.request_deletion") {
    throw new HttpsError(
      "failed-precondition",
      "Use requestAdminAction to submit deletion through the approval workflow.",
    );
  }
  const permission = isProfileEdit ? "users.profile" : action.permission;
  const critical = !isProfileEdit && action.critical;
  const handler = async (transaction) => {
    const userRef = db.document(contractPath("user", { uid }));
    const userControlsRef = db.collection(PATHS.adminUserControlsRoot).doc(uid);
    const [boundOwner, userSnapshot, userControlsSnapshot] = await Promise.all([
      transaction.get(ownerRef),
      transaction.get(userRef),
      transaction.get(userControlsRef),
    ]);
    if (!userSnapshot.exists) throw new HttpsError("not-found", "User not found.");
    if (uid === boundOwner.get("uid") || uid === actor.uid) {
      throw new HttpsError("failed-precondition", "The permanent owner and the acting administrator are protected.");
    }
    const now = Date.now();
    let updatedStatus = userSnapshot.get("status") || "active";
    let updatedAiEnabled = userSnapshot.get("aiEnabled") !== false;
    if (isProfileEdit) {
      transaction.update(userRef, {
        ...patch,
        adminProfileUpdatedAt: now,
        adminProfileUpdatedBy: actor.uid,
      });
    } else {
      const current = {
        status: userSnapshot.get("status") || "active",
        aiEnabled: userSnapshot.get("aiEnabled") !== false,
        deletionStatus: userSnapshot.get("deletionStatus") || "",
      };
      try {
        assertActionAllowedForCurrentState(actionType, current);
      } catch (error) {
        throw new HttpsError("failed-precondition", error.message);
      }
      const userUpdate = applyUserAction(actionType, note, actor.uid, now);
      transaction.update(userRef, userUpdate);
      updatedStatus = userUpdate.status ?? updatedStatus;
      updatedAiEnabled = userUpdate.aiEnabled ?? updatedAiEnabled;
    }
    transaction.set(userControlsRef, {
      ...(userControlsSnapshot.data() || {}),
      adminAction: isProfileEdit ? "profile" : actionType,
      adminActionAt: now,
      adminActionBy: actor.uid,
      adminNote: note,
      accountStatus: updatedStatus,
      aiEnabled: updatedAiEnabled,
    });
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, "admin.user.updated", "user", uid, note, {
        action: isProfileEdit ? "profile" : actionType,
        changedFields: Object.keys(patch),
      }, now),
    );
    return { uid, action: isProfileEdit ? "profile" : actionType, updated: true };
  };
  if (critical) {
    return runOwnerTransaction(actor, handler);
  }
  return runAuthorizedAdminTransaction(actor, permission, handler);
});

exports.adminDeleteUserData = makeCallable("adminDeleteUserData", async (request, actor) => {
  const uid = safeString(request.data?.uid, "User ID", 128);
  const note = safeString(request.data?.note, "Deletion note", 1000, { minLength: 10 });
  return runOwnerTransaction(actor, async (transaction, owner) => {
    if (uid === owner.uid || uid === actor.uid) {
      throw new HttpsError("failed-precondition", "The permanent Head Owner account cannot be deleted.");
    }
    const userRef = db.document(contractPath("user", { uid }));
    const deletionLogRef = db.collection(PATHS.accountDeletionLog).doc(uid);
    const [userSnapshot, priorDeletion] = await Promise.all([
      transaction.get(userRef),
      transaction.get(deletionLogRef),
    ]);
    if (priorDeletion.exists) return { uid, deleted: true, duplicate: true };
    if (!userSnapshot.exists) throw new HttpsError("not-found", "User not found.");
    if (userSnapshot.get("deletionStatus") !== "approved") {
      throw new HttpsError("failed-precondition", "User data can only be deleted after an approved deletion request.");
    }
    const now = Date.now();
    transaction.delete(userRef);
    transaction.delete(db.collection(PATHS.userNotificationsRoot).doc(uid));
    transaction.delete(db.document(contractPath("userRiskProfile", { uid })));
    transaction.delete(db.collection(PATHS.adminUserControlsRoot).doc(uid));
    const riskSignals = await transaction.get(db.collection(PATHS.riskSignals).where("uid", "==", uid));
    for (const signal of riskSignals.docs) transaction.delete(signal.ref);
    transaction.delete(
      db.collection(PATHS.legacyWallets).doc(uid),
    );
    const appeals = await transaction.get(db.collection(PATHS.accountAppeals));
    for (const appeal of appeals.docs) {
      if (appeal.get("uid") === uid || appeal.get("userUid") === uid) {
        transaction.delete(appeal.ref);
      }
    }
    transaction.create(deletionLogRef, {
      uid,
      deletedBy: actor.uid,
      deletedAt: now,
      note,
      authAccountDeleted: false,
    });
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, "admin.user.data_deleted", "user", uid, note, {
        authAccountDeleted: false,
      }, now),
    );
    return { uid, deleted: true, duplicate: false };
  });
});

async function saveAdminConfig(request, actor, key, permission, event) {
  const patch = safeConfigPatch(request.data?.patch, key);
  const ref = db.collection(PATHS.adminConfigRoot).doc(key);
  return runAuthorizedAdminTransaction(actor, permission, async (transaction) => {
    const snapshot = await transaction.get(ref);
    const now = Date.now();
    const values = {
      ...(snapshot.data() || {}),
      ...patch,
      updatedAt: now,
      updatedBy: actor.uid,
      updatedByEmail: actor.email,
    };
    transaction.set(ref, values);
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, event, "admin/config", key, "", { changedFields: Object.keys(patch) }, now),
    );
    return { saved: true, settings: serialize(values) };
  });
}

exports.adminSavePlatformSettings = makeCallable("adminSavePlatformSettings", async (request, actor) =>
  saveAdminConfig(request, actor, "platform", "app.configuration.manage", "platform.settings.updated"),
);

exports.adminSaveRouterConfig = makeCallable("adminSaveRouterConfig", async (request, actor) =>
  saveAdminConfig(request, actor, "ai", "app.configuration.manage", "router.config.updated"),
);

exports.adminSaveAnnouncement = makeCallable("adminSaveAnnouncement", async (request, actor) => {
  const id = safeString(request.data?.id, "Announcement ID", 128);
  if (typeof request.data?.create !== "boolean") {
    throw new HttpsError("invalid-argument", "Create must be a boolean.");
  }
  const rawFields = request.data.fields && typeof request.data.fields === "object"
    ? request.data.fields
    : Object.fromEntries(
        Object.entries(request.data || {}).filter(([key]) =>
          !["id", "create", "adminEmail", "fields"].includes(key),
        ),
      );
  const allowed = new Set([
    "title", "body", "message", "description", "enabled", "status",
    "startAt", "endAt", "publishAt", "targetAudience", "imageUrl", "actionUrl",
    "level", "published", "isPopup", "ctaLabel", "ctaUrl", "dismissible",
  ]);
  if (!rawFields || typeof rawFields !== "object" || Array.isArray(rawFields)) {
    throw new HttpsError("invalid-argument", "Announcement fields must be an object.");
  }
  const fields = {};
  for (const [key, value] of Object.entries(rawFields)) {
    if (!allowed.has(key)) throw new HttpsError("invalid-argument", `Unsupported announcement field: ${key}`);
    if (["enabled", "published", "isPopup", "dismissible"].includes(key) && typeof value !== "boolean") {
      throw new HttpsError("invalid-argument", `${key} must be boolean.`);
    }
    if (["startAt", "endAt", "publishAt"].includes(key) &&
      value != null && (!Number.isFinite(Number(value)) || Number(value) <= 0)) {
      throw new HttpsError("invalid-argument", `${key} must be a positive timestamp.`);
    }
    fields[key] = sanitizeMetadata(value);
  }
  if (!Object.keys(fields).length) throw new HttpsError("invalid-argument", "Announcement fields are required.");
  if (fields.status && !["draft", "scheduled", "published", "disabled"].includes(fields.status)) {
    throw new HttpsError("invalid-argument", "Announcement status is invalid.");
  }
  if (request.data.create && !(fields.title && (fields.body || fields.message))) {
    throw new HttpsError("invalid-argument", "A new announcement requires a title and body or message.");
  }
  const ref = db.collection(PATHS.adminAnnouncements).doc(id);
  return runAuthorizedAdminTransaction(actor, "app.announcements.manage", async (transaction) => {
    const snapshot = await transaction.get(ref);
    if (request.data.create && snapshot.exists) {
      throw new HttpsError("already-exists", "Announcement already exists.");
    }
    if (!request.data.create && !snapshot.exists) {
      throw new HttpsError("not-found", "Announcement not found.");
    }
    const now = Date.now();
    const announcement = {
      ...(snapshot.data() || {}),
      ...fields,
      ...(request.data.create ? { createdAt: now, createdBy: actor.uid } : {}),
      updatedAt: now,
      updatedBy: actor.uid,
    };
    transaction.set(ref, announcement);
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, request.data.create ? "announcement.created" : "announcement.updated", "announcement", id, "", {
        changedFields: Object.keys(fields),
      }, now),
    );
    return { id, saved: true, announcement: serialize(announcement) };
  });
});

exports.adminDeleteAnnouncement = makeCallable("adminDeleteAnnouncement", async (request, actor) => {
  const id = safeString(request.data?.id, "Announcement ID", 128);
  return runAuthorizedAdminTransaction(actor, "app.announcements.manage", async (transaction) => {
    const ref = db.collection(PATHS.adminAnnouncements).doc(id);
    const snapshot = await transaction.get(ref);
    if (!snapshot.exists) throw new HttpsError("not-found", "Announcement not found.");
    transaction.delete(ref);
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, "announcement.deleted", "announcement", id, "", {}),
    );
    return { id, deleted: true };
  });
});

exports.adminWriteAuditEntry = makeCallable("adminWriteAuditEntry", async (request, actor) => {
  const action = safeString(request.data?.action, "Audit action", 120);
  const target = safeString(request.data?.target, "Audit target", 256);
  const note = safeString(request.data?.note || "Client-reported administrative event.", "Note", 1000, {
    minLength: 5,
  });
  const before = sanitizeMetadata(request.data?.before || {});
  const after = sanitizeMetadata(request.data?.after || {});
  return runAuthorizedAdminTransaction(actor, "admins.activity.view", async (transaction) => {
    const ref = auditRef.doc();
    transaction.create(
      ref,
      adminAudit(actor, "admin.client_reported", "client_reported", target, note, {
        action,
        before,
        after,
        claimedAdminEmailIgnored: typeof request.data?.adminEmail === "string",
      }),
    );
    return { auditId: ref.id, recorded: true };
  });
});

exports.adminSetFeatureLock = makeCallable("adminSetFeatureLock", async (request, actor) => {
  const featureKey = safeString(request.data?.featureKey, "Feature key", 128);
  if (typeof request.data?.locked !== "boolean") {
    throw new HttpsError("invalid-argument", "Locked must be a boolean.");
  }
  const reason = safeString(request.data?.reason ?? "unavailable", "Lock reason", 80, {
    minLength: 3,
  });
  if (!["development", "unavailable", "maintenance", "restricted"].includes(reason)) {
    throw new HttpsError(
      "invalid-argument",
      "Lock reason must be development, unavailable, maintenance, or restricted.",
    );
  }
  const message = String(request.data?.message || "").trim().slice(0, 1000);
  const ref = db.collection(PATHS.adminFeatureLocks).doc(featureKey);
  return runAuthorizedAdminTransaction(actor, "app.features.manage", async (transaction) => {
    const now = Date.now();
    const value = {
      featureKey,
      locked: request.data.locked,
      reason,
      message: message.slice(0, 500),
      updatedAt: now,
      updatedBy: actor.uid,
    };
    transaction.set(ref, value);
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, request.data.locked ? "feature.locked" : "feature.unlocked", "feature", featureKey, reason, {
        message,
      }, now),
    );
    return { featureKey, locked: request.data.locked };
  });
});

function parseStatusHistory(value) {
  if (value == null || value === "") return [];
  let history;
  try {
    history = typeof value === "string" ? JSON.parse(value) : value;
  } catch {
    throw new HttpsError("invalid-argument", "Status history must be valid JSON.");
  }
  if (!Array.isArray(history) || history.length > 100) {
    throw new HttpsError("invalid-argument", "Status history must be an array of at most 100 records.");
  }
  return history.map((entry) => sanitizeMetadata(entry));
}

exports.adminUpdateDiagnosticStatus = makeCallable("adminUpdateDiagnosticStatus", async (request, actor) => {
  const reportId = safeString(request.data?.reportId, "Report ID", 128);
  const signature = safeString(request.data?.signature, "Report signature", 256);
  const status = safeString(request.data?.status, "Diagnostic status", 40);
  if (!["new", "open", "reviewing", "in_progress", "investigating", "resolved", "closed", "dismissed", "escalated", "reviewed"].includes(status)) {
    throw new HttpsError("invalid-argument", "Diagnostic status is invalid.");
  }
  const note = safeString(request.data?.note || "Diagnostic status updated.", "Note", 1000, { minLength: 5 });
  const suppliedHistory = parseStatusHistory(request.data?.statusHistoryJson);
  const ref = db.collection(PATHS.diagnosticReports).doc(reportId);
  return runAuthorizedAdminTransaction(actor, "content.reports.manage", async (transaction) => {
    const snapshot = await transaction.get(ref);
    if (!snapshot.exists) throw new HttpsError("not-found", "Diagnostic report not found.");
    const storedSignature = snapshot.get("signature") || snapshot.get("groupSignature") || "";
    if (storedSignature && storedSignature !== signature) {
      throw new HttpsError("permission-denied", "Diagnostic report signature did not match.");
    }
    const previousHistory = Array.isArray(snapshot.get("statusHistory"))
      ? snapshot.get("statusHistory")
      : suppliedHistory;
    const now = Date.now();
    const statusHistory = [
      ...previousHistory.slice(-99),
      { status, note, adminUid: actor.uid, adminEmail: actor.email, createdAt: now },
    ];
    transaction.update(ref, {
      status,
      statusHistory,
      statusHistoryJson: JSON.stringify(statusHistory),
      note,
      updatedAt: now,
      updatedBy: actor.uid,
    });
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, "diagnostic.status.updated", "diagnostic_report", reportId, note, { status }, now),
    );
    return { reportId, status, statusHistory };
  });
});

exports.adminSaveDiagnosticDiagnosis = makeCallable("adminSaveDiagnosticDiagnosis", async (request, actor) => {
  const reportId = safeString(request.data?.reportId, "Report ID", 128);
  const diagnosis = parseJsonObject(request.data?.aiDiagnosisJson, "AI diagnosis");
  const diagnosisJson = JSON.stringify(diagnosis);
  const ref = db.collection(PATHS.diagnosticReports).doc(reportId);
  return runAuthorizedAdminTransaction(actor, "content.reports.manage", async (transaction) => {
    const snapshot = await transaction.get(ref);
    if (!snapshot.exists) throw new HttpsError("not-found", "Diagnostic report not found.");
    const now = Date.now();
    transaction.update(ref, {
      aiDiagnosis: diagnosis,
      aiDiagnosisJson: diagnosisJson,
      diagnosisUpdatedAt: now,
      diagnosisUpdatedBy: actor.uid,
    });
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, "diagnostic.diagnosis.updated", "diagnostic_report", reportId, "", {}),
    );
    return { reportId, saved: true };
  });
});

exports.adminSendDiagnosticSupportMessage = makeCallable("adminSendDiagnosticSupportMessage", async (request, actor) => {
  const messageId = safeString(request.data?.messageId, "Message ID", 128);
  const uid = safeString(request.data?.userId, "User ID", 128);
  const reportId = safeString(request.data?.reportId, "Report ID", 128);
  const title = safeString(request.data?.title, "Title", 200);
  const message = safeString(request.data?.message, "Message", 2000, { minLength: 1 });
  const channel = safeString(request.data?.channel, "Channel", 40);
  if (!["in_app", "push", "email", "both"].includes(channel)) {
    throw new HttpsError("invalid-argument", "Channel must be in_app, push, email, or both.");
  }
  const reportRef = db.collection(PATHS.diagnosticReports).doc(reportId);
  const messageRef = db.collection(PATHS.diagnosticSupportMessages).doc(messageId);
  const result = await runAuthorizedAdminTransaction(actor, "content.reports.manage", async (transaction) => {
    const [report, existing] = await Promise.all([
      transaction.get(reportRef),
      transaction.get(messageRef),
    ]);
    if (!report.exists) throw new HttpsError("not-found", "Diagnostic report not found.");
    if ((report.get("userId") || report.get("uid")) !== uid) {
      throw new HttpsError("failed-precondition", "The support recipient does not match the report owner.");
    }
    if (existing.exists) {
      if (
        existing.get("userId") !== uid ||
        existing.get("reportId") !== reportId ||
        existing.get("title") !== title ||
        existing.get("message") !== message ||
        existing.get("channel") !== channel
      ) {
        throw new HttpsError("already-exists", "This message ID was already used for a different support message.");
      }
      return { duplicate: true };
    }
    const now = Date.now();
    transaction.create(messageRef, {
      messageId,
      userId: uid,
      reportId,
      title,
      message,
      channel,
      sentBy: actor.uid,
      sentByEmail: actor.email,
      createdAt: now,
    });
    transaction.create(
      auditRef.doc(),
      adminAudit(actor, "diagnostic.support_message.sent", "diagnostic_report", reportId, "", {
        messageId,
        userId: uid,
        channel,
      }, now),
    );
    return { duplicate: false };
  });
  const notificationId = await createNotification(
    uid,
    "diagnostic_support_message",
    title,
    { reportId, messageId, message, channel },
    idempotencyDocumentId(uid, `diagnostic-message:${messageId}`),
  );
  return { messageId, reportId, uid, sent: true, duplicate: result.duplicate, notificationId };
});

exports.submitDiagnosticReport = makeCallable("submitDiagnosticReport", async (request, actor) => {
  const rawReport = request.data?.report;
  if (!rawReport || typeof rawReport !== "object" || Array.isArray(rawReport)) {
    throw new HttpsError("invalid-argument", "A diagnostic report object is required.");
  }
  const userId = safeString(request.data?.userId || rawReport.userId, "User ID", 128);
  if (userId !== actor.uid) {
    throw new HttpsError("permission-denied", "Diagnostic reports must be submitted for the authenticated account.");
  }
  const signature = safeString(request.data?.signature || rawReport.signature, "Report signature", 256);
  const idempotencyKey = request.data?.idempotencyKey || rawReport.idempotencyKey;
  const requestedReportId = request.data?.reportId || rawReport.reportId;
  const reportId = requestedReportId == null
    ? idempotencyDocumentId(actor.uid, safeString(idempotencyKey, "Idempotency key", 128, { minLength: 16 }))
    : safeString(requestedReportId, "Report ID", 128);
  const payload = Object.fromEntries(
    Object.entries(rawReport).filter(([key]) =>
      !["userId", "signature", "reportId", "idempotencyKey"].includes(key),
    ),
  );
  const reportPayload = safeConfigPatch(payload, "Diagnostic report");
  const payloadHash = stableHash({ userId, signature, reportPayload });
  const reportRef = db.collection(PATHS.diagnosticReports).doc(reportId);
  const groupRef = db.collection(PATHS.diagnosticGroups).doc(signature);
  return db.runTransaction(async (transaction) => {
    const [existing, groupSnapshot] = await Promise.all([
      transaction.get(reportRef),
      transaction.get(groupRef),
    ]);
    if (existing.exists) {
      if (existing.get("payloadHash") !== payloadHash || existing.get("userId") !== actor.uid) {
        throw new HttpsError("already-exists", "This report ID was already used for a different report.");
      }
      return { reportId, signature, submitted: true, duplicate: true };
    }
    const now = Date.now();
    const report = {
      ...reportPayload,
      reportId,
      userId,
      signature,
      status: "new",
      createdAt: now,
      submittedAt: now,
      payloadHash,
    };
    const group = groupSnapshot.data() || {};
    const reportIds = {
      ...(group.reportIds || {}),
      [reportId]: true,
    };
    transaction.create(reportRef, report);
    transaction.set(groupRef, {
      ...group,
      signature,
      reportIds,
      reportCount: Object.keys(reportIds).length,
      updatedAt: now,
    });
    return { reportId, signature, submitted: true, duplicate: false };
  }, "diagnostics");
});
