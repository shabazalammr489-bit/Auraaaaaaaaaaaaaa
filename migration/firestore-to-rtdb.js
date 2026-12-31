"use strict";

const path = require("node:path");
const { createRequire } = require("node:module");
const contract = require("../contract/firebase-rtdb-contract.json");
const {
  containsDeep,
  deepMerge,
  digest,
  encodePathSegment,
  encodeRtdbKeys,
  migrationRecordDisposition,
  mappedWrites,
} = require("./migration-core");

const functionsRequire = createRequire(path.resolve(__dirname, "../functions/package.json"));
const { applicationDefault, initializeApp } = functionsRequire("firebase-admin/app");
const { getDatabase } = functionsRequire("firebase-admin/database");
const { FieldPath, getFirestore, Timestamp } = functionsRequire("firebase-admin/firestore");

const DATABASE_URL =
  process.env.FIREBASE_DATABASE_URL ||
  contract.databaseUrl;
const PROJECT_ID = process.env.FIREBASE_PROJECT_ID || contract.projectId;
const PAGE_SIZE = 200;
const MIGRATION_ROOT = "migration/firestoreToRtdb/v1";

initializeApp({
  credential: applicationDefault(),
  databaseURL: DATABASE_URL,
  projectId: PROJECT_ID,
});

const firestore = getFirestore();
const database = getDatabase();

function cleanValue(value) {
  if (value instanceof Timestamp) return value.toMillis();
  if (value instanceof Date) return value.getTime();
  if (Buffer.isBuffer(value)) return value.toString("base64");
  if (Array.isArray(value)) return value.map(cleanValue);
  if (value && typeof value === "object") {
    if (typeof value.path === "string" && value.constructor?.name === "DocumentReference") {
      return { firestoreDocumentPath: value.path };
    }
    return Object.fromEntries(
      Object.entries(value)
        .filter(([, child]) => child !== undefined)
        .map(([key, child]) => [key, cleanValue(child)]),
    );
  }
  if (typeof value === "number" && !Number.isFinite(value)) {
    throw new Error("Firestore data contains a non-finite number.");
  }
  return value;
}

async function migrateDocument(snapshot, options, counts) {
  const firestorePath = snapshot.ref.path;
  const sourceData = cleanValue(snapshot.data() || {});
  const hash = digest({ path: firestorePath, data: sourceData });
  const markerKey = digest(firestorePath);
  const markerPath = `${MIGRATION_ROOT}/records/${markerKey}`;
  const archivePath = `firestoreArchive/${encodePathSegment(firestorePath)}`;
  const marker = await database.ref(markerPath).get();
  const archived = await database.ref(archivePath).get();

  if (options.verifyOnly) {
    const mapped = mappedWrites(firestorePath.split("/"), sourceData);
    const missingMapping = [];
    for (const { target, value } of mapped) {
      const current = await database.ref(target).get();
      if (!current.exists() || !containsDeep(current.val(), value)) missingMapping.push(target);
    }
    if (
      !archived.exists() ||
      archived.child("sourceHash").val() !== hash ||
      !marker.exists() ||
      marker.child("sourceHash").val() !== hash ||
      missingMapping.length
    ) {
      counts.mismatches.push(firestorePath);
    } else {
      counts.verified += 1;
    }
    return;
  }

  const disposition = migrationRecordDisposition({
    markerExists: marker.exists(),
    archiveExists: archived.exists(),
    markerHash: marker.child("sourceHash").val(),
    archiveHash: archived.child("sourceHash").val(),
    sourceHash: hash,
    refreshChanged: options.refreshChanged,
  });
  if (disposition === "mismatch") {
    counts.mismatches.push(firestorePath);
    return;
  }
  if (disposition === "skip") {
    counts.skipped += 1;
    return;
  }

  const updates = {
    [archivePath]: {
      firestorePath,
      sourceHash: hash,
      sourceJson: JSON.stringify(sourceData),
      verifiedAt: Date.now(),
    },
    [markerPath]: {
      firestorePath,
      sourceHash: hash,
      migratedAt: Date.now(),
    },
  };
  for (const { target, value } of mappedWrites(firestorePath.split("/"), sourceData)) {
    const current = await database.ref(target).get();
    updates[target] = deepMerge(current.val(), value);
  }
  await database.ref().update(updates);
  counts.migrated += 1;
}

async function walkCollection(collection, segments, options, counts) {
  let cursor = null;
  for (;;) {
    let query = collection.orderBy(FieldPath.documentId()).limit(PAGE_SIZE);
    if (cursor) query = query.startAfter(cursor);
    const page = await query.get();
    if (page.empty) return;
    for (const doc of page.docs) {
      await migrateDocument(doc, options, counts);
      counts.scanned += 1;
      const children = await doc.ref.listCollections();
      for (const child of children) {
        await walkCollection(child, [...segments, doc.id, child.id], options, counts);
      }
    }
    cursor = page.docs[page.docs.length - 1].id;
    if (page.size < PAGE_SIZE) return;
  }
}

async function main() {
  const options = {
    verifyOnly: process.argv.includes("--verify-only"),
    refreshChanged: process.argv.includes("--refresh-changed"),
  };
  const counts = { scanned: 0, migrated: 0, skipped: 0, verified: 0, mismatches: [] };
  const rootCollections = await firestore.listCollections();
  for (const collection of rootCollections) {
    await walkCollection(collection, [collection.id], options, counts);
  }
  console.log(JSON.stringify({
    projectId: PROJECT_ID,
    databaseUrl: DATABASE_URL,
    mode: options.verifyOnly ? "verify-only" : options.refreshChanged ? "refresh-changed" : "migrate",
    ...counts,
  }, null, 2));
  if (counts.mismatches.length) {
    console.error("Migration verification found missing or changed Firestore records; source data was not deleted.");
    process.exitCode = 2;
  }
}

if (require.main === module) {
  main().catch((error) => {
    console.error("Firestore to Realtime Database migration failed.", error);
    process.exitCode = 1;
  });
}

module.exports = {
  cleanValue,
};
