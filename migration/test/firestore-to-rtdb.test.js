"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const {
  deepMerge,
  encodeRtdbKeys,
  encodePathSegment,
  migrationRecordDisposition,
  mappedWrites,
} = require("../migration-core");

test("user documents migrate wallet fields separately from profile data", () => {
  const writes = mappedWrites(["users", "user-1"], {
    uid: "user-1",
    email: "user@example.test",
    freeRemaining: 42,
    bonusBalance: 7,
    bonusExpiresAt: 1_800_000_000_000,
    paidBalance: 19,
    referralBalance: 23,
    updatedAt: 1_700_000_000_000,
    updatedBy: "admin-1",
  });
  assert.deepEqual(writes, [
    { target: "users/user-1", value: { uid: "user-1", email: "user@example.test" } },
    {
      target: "users/user-1/wallet",
      value: {
        freeRemaining: 42,
        bonusBalance: 7,
        bonusExpiresAt: 1_800_000_000_000,
        paidBalance: 19,
        referralBalance: 23,
        updatedAt: 1_700_000_000_000,
        updatedBy: "admin-1",
      },
    },
  ]);
});

test("wallet usage, transactions, and notifications keep their stable IDs", () => {
  assert.deepEqual(
    mappedWrites(["users", "user-1", "usage", "2026-12-31"], { totalTokens: 5 }),
    [{ target: "users/user-1/usage/2026-12-31", value: { totalTokens: 5 } }],
  );
  assert.deepEqual(
    mappedWrites(["tokenTransactions", "req_abc"], { uid: "user-1" }),
    [{ target: "tokenTransactions/req_abc", value: { uid: "user-1" } }],
  );
  assert.deepEqual(
    mappedWrites(["userNotifications", "user-1", "items", "notif_1"], { title: "Hi" }),
    [{ target: "userNotifications/user-1/items/notif_1", value: { title: "Hi" } }],
  );
  assert.deepEqual(
    mappedWrites(["users", "user-1", "usage_events", "event_1"], { totalTokens: 5 }),
    [{ target: "users/user-1/usage_events/event_1", value: { totalTokens: 5 } }],
  );
});

test("admin identities, invitations, approvals, and roles keep their RTDB paths", () => {
  for (const [collection, id, expectedPath] of [
    ["admins", "admin-1", "adminSystem/owner/admins/admin-1"],
    ["roles", "support-role", "adminSystem/owner/roles/support-role"],
    ["invitations", "invite-1", "adminSystem/owner/invitations/invite-1"],
    ["approvals", "approval-1", "adminSystem/owner/approvals/approval-1"],
  ]) {
    assert.deepEqual(
      mappedWrites(["adminSystem", "owner", collection, id], { status: "active" }),
      [{ target: expectedPath, value: { status: "active" } }],
    );
  }
});

test("migration markers prevent duplicate writes and detect changed sources", () => {
  const firstHash = "a".repeat(64);
  const changedHash = "b".repeat(64);
  const matchingMarker = {
    markerExists: true,
    archiveExists: true,
    markerHash: firstHash,
    archiveHash: firstHash,
    sourceHash: firstHash,
    refreshChanged: false,
  };
  assert.equal(migrationRecordDisposition({ ...matchingMarker, markerExists: false }), "migrate");
  assert.equal(migrationRecordDisposition(matchingMarker), "skip");
  assert.equal(
    migrationRecordDisposition({ ...matchingMarker, sourceHash: changedHash }),
    "mismatch",
  );
  assert.equal(
    migrationRecordDisposition({
      ...matchingMarker,
      sourceHash: changedHash,
      refreshChanged: true,
    }),
    "migrate",
  );
  assert.equal(
    migrationRecordDisposition({ ...matchingMarker, archiveExists: false }),
    "mismatch",
  );
});

test("admin user controls migrate to Android's protected admin path", () => {
  assert.deepEqual(
    mappedWrites(["user_controls", "user-1"], { accountStatus: "frozen" }),
    [{ target: "admin/user_controls/user-1", value: { accountStatus: "frozen" } }],
  );
  assert.deepEqual(
    mappedWrites(["platformSettings", "current"], { maintenanceMode: true }),
    [{ target: "admin/config/platform", value: { maintenanceMode: true } }],
  );
  assert.deepEqual(
    mappedWrites(["routerConfig", "current"], { primaryModel: "model-a" }),
    [{ target: "admin/config/ai", value: { primaryModel: "model-a" } }],
  );
  assert.deepEqual(
    mappedWrites(["featureLocks", "chat"], { locked: true }),
    [{ target: "admin/feature_locks/chat", value: { locked: true } }],
  );
});

test("refreshing migrated documents merges fields without dropping existing RTDB data", () => {
  assert.deepEqual(
    deepMerge(
      { profile: { displayName: "Before", role: "user" }, wallet: { paidBalance: 10 } },
      { profile: { displayName: "After" } },
    ),
    { profile: { displayName: "After", role: "user" }, wallet: { paidBalance: 10 } },
  );
});

test("archive path encoding is deterministic and safe for RTDB keys", () => {
  const key = encodePathSegment("users/user.1/usage/2026-12-31");
  assert.equal(key, encodePathSegment("users/user.1/usage/2026-12-31"));
  assert.doesNotMatch(key, /[.#$\[\]/]/);
});

test("Firestore map keys containing RTDB-forbidden characters are reversibly encoded", () => {
  const encoded = encodeRtdbKeys({ "openrouter/model.v1": { enabled: true } });
  const encodedKey = Object.keys(encoded)[0];
  assert.equal(encodedKey, "__rtdb_b64__" + Buffer.from("openrouter/model.v1").toString("base64url"));
  assert.deepEqual(encoded[encodedKey], { enabled: true });
});
