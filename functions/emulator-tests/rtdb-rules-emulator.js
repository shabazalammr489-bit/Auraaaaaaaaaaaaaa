"use strict";

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { after, before, beforeEach, test } = require("node:test");
const {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} = require("@firebase/rules-unit-testing");
require("firebase/compat/database");

const PROJECT_ID = "demo-aura-rtdb-test";
const DATABASE_URL = `https://${PROJECT_ID}-default-rtdb.firebaseio.com`;
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    database: {
      host: "127.0.0.1",
      port: 9000,
      rules: fs.readFileSync(path.resolve(__dirname, "../../app/database.rules.json"), "utf8"),
    },
  });
});

after(async () => {
  await testEnv?.cleanup();
});

beforeEach(async () => {
  await testEnv.clearDatabase();
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.database(DATABASE_URL).ref("/").set({
      users: {
        alice: {
          uid: "alice",
          displayName: "Alice",
          wallet: {
            freeAllowance: 1_000_000,
            freeRemaining: 400_000,
            referralBalance: 500_000,
            bonusBalance: 25_000,
            paidBalance: 80_000,
          },
          usage: { "2026-12-31": { totalTokens: 10, requests: 1 } },
        },
        bob: {
          uid: "bob",
          displayName: "Bob",
          wallet: { freeRemaining: 900_000, referralBalance: 0, bonusBalance: 0, paidBalance: 0 },
        },
      },
      tokenTransactions: {
        tx_alice: { uid: "alice", amount: 10, createdAt: 1 },
        tx_bob: { uid: "bob", amount: 20, createdAt: 2 },
      },
      adminSystem: {
        owner: {
          uid: "head-owner",
          admins: { moderator: { status: "active", roleId: "support" } },
        },
      },
      support: {
        settings: {
          availability: { online: true },
          permissions: { text: true, voice: false, files: false, images: false, zip: false },
        },
      },
    });
  });
});

test("users can read their own profile and wallet, but not another user's private data", async () => {
  const alice = testEnv.authenticatedContext("alice").database(DATABASE_URL);
  const anonymous = testEnv.unauthenticatedContext().database(DATABASE_URL);
  const wallet = await assertSucceeds(alice.ref("users/alice/wallet").once("value"));
  assert.equal(wallet.child("referralBalance").val(), 500_000);
  await assertSucceeds(alice.ref("users/alice/displayName").once("value"));
  await assertFails(alice.ref("users/bob").once("value"));
  await assertFails(anonymous.ref("users/alice/wallet").once("value"));
});

test("clients cannot change authoritative balances, usage, or transaction history", async () => {
  const alice = testEnv.authenticatedContext("alice").database(DATABASE_URL);
  const moderator = testEnv.authenticatedContext("moderator", {
    email: "mod@example.test",
    email_verified: true,
  }).database(DATABASE_URL);
  await assertFails(alice.ref("users/alice/wallet/bonusBalance").set(1_000_000));
  await assertFails(alice.ref("users/alice/wallet/paidBalance").set(0));
  await assertFails(alice.ref("users/alice/wallet/referralBalance").set(0));
  await assertFails(alice.ref("users/alice/usage/2026-12-31/totalTokens").set(0));
  await assertFails(alice.ref("tokenTransactions/forged").set({ uid: "alice", amount: 1_000_000 }));
  await assertFails(moderator.ref("users/alice/wallet/bonusBalance").set(0));
});

test("users can update only their own allowed profile fields and query only their transactions", async () => {
  const alice = testEnv.authenticatedContext("alice").database(DATABASE_URL);
  await assertSucceeds(alice.ref("users/alice/displayName").set("Alice Updated"));
  await assertFails(alice.ref("users/bob/displayName").set("Compromised"));
  const ownTransactions = await assertSucceeds(
    alice.ref("tokenTransactions").orderByChild("uid").equalTo("alice").once("value"),
  );
  assert.deepEqual(Object.keys(ownTransactions.val()).sort(), ["tx_alice"]);
  await assertFails(
    alice.ref("tokenTransactions").orderByChild("uid").equalTo("bob").once("value"),
  );
  await assertFails(alice.ref("tokenTransactions").once("value"));
});

test("support chat remains scoped to its conversation owner", async () => {
  const alice = testEnv.authenticatedContext("alice").database(DATABASE_URL);
  const bob = testEnv.authenticatedContext("bob").database(DATABASE_URL);
  await assertSucceeds(alice.ref("support/conversations/alice").set({
    userId: "alice",
    updatedAt: Date.now(),
    status: "open",
    lastMessage: "Need help",
  }));
  await assertSucceeds(alice.ref("support/messages/alice/message-1").set({
    senderId: "alice",
    senderRole: "user",
    type: "text",
    createdAt: Date.now(),
    deliveryStatus: "sent",
    text: "Need help",
  }));
  await assertFails(bob.ref("support/conversations/alice").once("value"));
  await assertFails(bob.ref("support/messages/alice/message-2").set({
    senderId: "bob",
    senderRole: "user",
    type: "text",
    createdAt: Date.now(),
    deliveryStatus: "sent",
    text: "Not my conversation",
  }));
});

