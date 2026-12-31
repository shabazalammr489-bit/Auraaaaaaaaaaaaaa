"use strict";

const { initializeApp } = require("firebase-admin/app");
const { FieldPath, getFirestore } = require("firebase-admin/firestore");
const { getDatabase } = require("firebase-admin/database");
const { encodeRtdbKey } = require("../src/rtdb-store");
const { contract, contractPath } = require("../src/firebase-contract");

const RTDB_URL = contract.databaseUrl;
const PATHS = contract.paths;
const PAGE_SIZE = 500;
const DIRECT_COLLECTIONS = [
  ["admins", PATHS.adminAdmins],
  ["roles", PATHS.adminRoles],
  ["invitations", PATHS.adminInvitations],
  ["approvals", PATHS.adminApprovals],
  ["securityAlerts", PATHS.adminSecurityAlerts],
  ["rateLimits", PATHS.adminRateLimits],
  ["usage", PATHS.adminUsage],
];
const ADMIN_COLLECTIONS = [
  ["adminAudit", PATHS.adminAudit],
  ["announcements", PATHS.adminAnnouncements],
  ["config", PATHS.adminConfigRoot],
  ["featureLocks", PATHS.adminFeatureLocks],
  ["feature_locks", PATHS.adminFeatureLocks],
  ["user_controls", PATHS.adminUserControlsRoot],
  ["adminUserControls", PATHS.adminUserControlsRoot],
];

function assertSafeKey(key) {
  if (!key) throw new Error("Firestore document ID cannot be empty.");
}

function toRtdb(value) {
  if (value == null) return null;
  if (typeof value.toMillis === "function") return value.toMillis();
  if (value instanceof Date) return value.getTime();
  if (Array.isArray(value)) return value.map(toRtdb);
  if (typeof value === "object") {
    const result = {};
    for (const [key, child] of Object.entries(value)) {
      assertSafeKey(key);
      if (child !== undefined && child !== null) result[encodeRtdbKey(key)] = toRtdb(child);
    }
    return result;
  }
  if (typeof value === "number" && !Number.isFinite(value)) {
    throw new Error("Firestore data contains a non-finite number.");
  }
  return value;
}

function mergeMissing(current, source) {
  if (current == null) return { value: source, changed: true };
  if (
    !source ||
    typeof source !== "object" ||
    Array.isArray(source) ||
    !current ||
    typeof current !== "object" ||
    Array.isArray(current)
  ) {
    return { value: current, changed: false };
  }
  const merged = { ...current };
  let changed = false;
  for (const [key, value] of Object.entries(source)) {
    if (!(key in merged)) {
      merged[key] = value;
      changed = true;
    } else if (value && typeof value === "object" && !Array.isArray(value)) {
      const nested = mergeMissing(merged[key], value);
      if (nested.changed) {
        merged[key] = nested.value;
        changed = true;
      }
    }
  }
  return { value: changed ? merged : current, changed };
}

async function copyIfMissing(destination, value, counters) {
  let changed = false;
  const result = await destination.transaction((current) => {
    const merged = mergeMissing(current, value);
    changed = merged.changed;
    return changed ? merged.value : undefined;
  });
  if (result.committed) counters.copied += 1;
  else counters.skippedExisting += 1;
}

async function copyCollection(database, source, destinationPath, counters) {
  let cursor = null;
  while (true) {
    let query = source.orderBy(FieldPath.documentId()).limit(PAGE_SIZE);
    if (cursor) query = query.startAfter(cursor);
    const page = await query.get();
    if (page.empty) return;
    for (const document of page.docs) {
      assertSafeKey(document.id);
      const value = toRtdb(document.data());
      await copyIfMissing(
        database.ref(`${destinationPath}/${encodeRtdbKey(document.id)}`),
        value,
        counters,
      );
    }
    if (page.size < PAGE_SIZE) return;
    cursor = page.docs.at(-1);
  }
}

async function main() {
  const app = initializeApp({ databaseURL: RTDB_URL });
  const firestore = getFirestore();
  const database = getDatabase(app, RTDB_URL);
  const ownerDocument = firestore.collection(PATHS.adminSystem).doc("owner");
  const ownerSnapshot = await ownerDocument.get();
  if (!ownerSnapshot.exists) {
    throw new Error("Firestore adminSystem/owner does not exist; nothing was migrated.");
  }
  const counters = { copied: 0, skippedExisting: 0 };
  const ownerRef = database.ref(PATHS.adminOwner);
  const ownerFields = toRtdb(ownerSnapshot.data());
  const ownerResult = await ownerRef.transaction((current) => {
    const merged = current && typeof current === "object" ? { ...current } : {};
    let changed = false;
    for (const [key, value] of Object.entries(ownerFields)) {
      if (!(key in merged)) {
        merged[key] = value;
        changed = true;
      }
    }
    return changed || current == null ? merged : undefined;
  });
  if (ownerResult.committed) counters.copied += 1;

  for (const [collectionName, destinationPath] of DIRECT_COLLECTIONS) {
    await copyCollection(
      database,
      ownerDocument.collection(collectionName),
      destinationPath,
      counters,
    );
  }
  await copyCollection(
    database,
    ownerDocument.collection("audit"),
    PATHS.adminAudit,
    counters,
  );
  for (const [sourceCollection, destinationPath] of ADMIN_COLLECTIONS) {
    await copyCollection(
      database,
      firestore.collection(sourceCollection),
      destinationPath,
      counters,
    );
  }
  for (const [sourceCollection, destinationId] of [
    ["platformSettings", "platform"],
    ["routerConfig", "ai"],
  ]) {
    const snapshot = await firestore.collection(sourceCollection).doc("current").get();
    if (snapshot.exists) {
      await copyIfMissing(
        database.ref(contractPath("adminConfig", { key: destinationId })),
        toRtdb(snapshot.data()),
        counters,
      );
    }
  }
  const settings = await ownerDocument.collection("settings").doc("security").get();
  if (settings.exists) {
    await copyIfMissing(
      database.ref(PATHS.adminSecuritySettings),
      toRtdb(settings.data()),
      counters,
    );
  }
  const notificationUsers = await ownerDocument.collection("notifications").get();
  for (const user of notificationUsers.docs) {
    assertSafeKey(user.id);
    await copyCollection(
      database,
      user.ref.collection("items"),
      contractPath("userNotifications", { uid: encodeRtdbKey(user.id) }),
      counters,
    );
  }
  console.log(JSON.stringify({
    destination: RTDB_URL,
    ownerPath: `/${PATHS.adminOwner}`,
    adminPaths: [
      `/${PATHS.adminConfigRoot}/{platform|ai}`,
      `/${PATHS.adminAnnouncements}/{id}`,
      `/${PATHS.adminFeatureLocks}/{key}`,
      `/${PATHS.adminAudit}/{eventId}`,
      `/${PATHS.adminUserControlsRoot}/{uid}`,
    ],
    notificationPath: `/${PATHS.userNotificationsRoot}/{uid}/items`,
    copied: counters.copied,
    skippedExisting: counters.skippedExisting,
    firestoreDeleted: false,
  }, null, 2));
}

main().catch((error) => {
  console.error("Admin data migration failed; Firestore was not modified.", error);
  process.exitCode = 1;
});
