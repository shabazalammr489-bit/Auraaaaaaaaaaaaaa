"use strict";

const crypto = require("node:crypto");
const { contract, contractPath } = require("../functions/src/firebase-contract");

const RTDB_KEY_PREFIX = "__rtdb_b64__";
const WALLET_FIELDS = new Set(Object.keys(contract.wallet.fields));

function stable(value) {
  if (Array.isArray(value)) return `[${value.map(stable).join(",")}]`;
  if (value && typeof value === "object") {
    return `{${Object.keys(value).sort().map((key) => `${JSON.stringify(key)}:${stable(value[key])}`).join(",")}}`;
  }
  return JSON.stringify(value);
}

function digest(value) {
  return crypto.createHash("sha256").update(stable(value)).digest("hex");
}

function encodePathSegment(value) {
  return Buffer.from(value, "utf8").toString("base64url") || "_";
}

function encodeRtdbKeys(value) {
  if (Array.isArray(value)) return value.map(encodeRtdbKeys);
  if (!value || typeof value !== "object") return value;
  return Object.fromEntries(Object.entries(value).map(([key, child]) => {
    const safeKey = /[.#$\[\]/]/.test(key) || key.startsWith(RTDB_KEY_PREFIX)
      ? RTDB_KEY_PREFIX + Buffer.from(key, "utf8").toString("base64url")
      : key;
    return [safeKey, encodeRtdbKeys(child)];
  }));
}

function mappedWrites(segments, data) {
  const [collection, id, subcollection, subId] = segments;
  const writes = [];
  const record = (target, value) => {
    if (target.split("/").some((part) => !part || /[.#$\[\]]/.test(part))) {
      throw new Error(`Firestore path cannot be represented safely in RTDB: ${target}`);
    }
    writes.push({ target, value: encodeRtdbKeys(value) });
  };

  if (collection === "users" && id && !subcollection) {
    const profile = { ...data };
    const wallet = {};
    for (const field of WALLET_FIELDS) {
      if (Object.hasOwn(profile, field)) {
        wallet[field] = profile[field];
        delete profile[field];
      }
    }
    record(contractPath("user", { uid: id }), profile);
    if (Object.keys(wallet).length) record(contractPath("wallet", { uid: id }), wallet);
  } else if (collection === "users" && id && subcollection === "usage" && subId) {
    record(contractPath("dailyUsage", { uid: id, date: subId }), data);
  } else if (collection === "users" && id && subcollection === "usage_events" && subId) {
    record(`${contractPath("usageEvents", { uid: id })}/${subId}`, data);
  } else if (collection === "tokenTransactions" && id) {
    record(`${contract.paths.tokenTransactions}/${id}`, data);
  } else if (collection === "userNotifications" && id && subcollection === "items" && subId) {
    record(contractPath("notification", { uid: id, notificationId: subId }), data);
  } else if (collection === "notifications" && id) {
    record(`notifications/${id}`, data);
  } else if (collection === "accountAppeals" && id) {
    record(contractPath("accountAppeal", { appealId: id }), data);
  } else if (collection === "riskSignals" && id) {
    record(`${contract.paths.riskSignals}/${id}`, data);
  } else if (collection === "usageEvents" && id) {
    record(`${contract.paths.globalUsageEvents}/${id}`, data);
  } else if (collection === "adminAudit" && id) {
    record(contractPath("adminAuditEntry", { eventId: id }), data);
  } else if (collection === "announcements" && id) {
    record(contractPath("adminAnnouncement", { id }), data);
  } else if (collection === "config" && id) {
    record(contractPath("adminConfig", { key: id }), data);
  } else if ((collection === "feature_locks" || collection === "featureLocks") && id) {
    record(contractPath("adminFeatureLock", { featureKey: id }), data);
  } else if (id && ["user_controls", "adminUserControls"].includes(collection)) {
    record(contractPath("adminUserControls", { uid: id }), data);
  } else if (collection === "platformSettings" && id === "current") {
    record(contractPath("adminConfig", { key: "platform" }), data);
  } else if (collection === "routerConfig" && id === "current") {
    record(contractPath("adminConfig", { key: "ai" }), data);
  } else if (collection === "adminSystem" && id === "owner") {
    record(`${contract.paths.adminOwner}${segments.length > 2 ? `/${segments.slice(2).join("/")}` : ""}`, data);
  } else if (collection === "diagnosticReports" && id) {
    record(contractPath("diagnosticReport", { reportId: id }), data);
  } else if (collection === "bugGroups" && id) {
    record(contractPath("diagnosticGroup", { signature: id }), data);
  } else if (collection === "supportMessages" && id) {
    record(contractPath("diagnosticSupportMessage", { messageId: id }), data);
  }

  return writes;
}

function deepMerge(existing, incoming) {
  if (!existing || typeof existing !== "object" || Array.isArray(existing)) return incoming;
  if (!incoming || typeof incoming !== "object" || Array.isArray(incoming)) return incoming;
  const merged = { ...existing };
  for (const [key, value] of Object.entries(incoming)) {
    merged[key] =
      value && typeof value === "object" && !Array.isArray(value) &&
      existing[key] && typeof existing[key] === "object" && !Array.isArray(existing[key])
        ? deepMerge(existing[key], value)
        : value;
  }
  return merged;
}

function containsDeep(actual, expected) {
  if (Array.isArray(expected)) return stable(actual) === stable(expected);
  if (expected === null) return actual == null;
  if (!expected || typeof expected !== "object") return actual === expected;
  if (!actual || typeof actual !== "object" || Array.isArray(actual)) return false;
  return Object.entries(expected).every(([key, value]) => containsDeep(actual[key], value));
}

function migrationRecordDisposition({
  markerExists,
  archiveExists,
  markerHash,
  archiveHash,
  sourceHash,
  refreshChanged,
}) {
  if (!markerExists || refreshChanged) return "migrate";
  if (!archiveExists || markerHash !== sourceHash || archiveHash !== sourceHash) {
    return "mismatch";
  }
  return "skip";
}

module.exports = {
  containsDeep,
  deepMerge,
  digest,
  encodePathSegment,
  encodeRtdbKeys,
  migrationRecordDisposition,
  mappedWrites,
};
