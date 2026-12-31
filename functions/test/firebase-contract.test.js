"use strict";

const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const path = require("node:path");
const test = require("node:test");
const contract = require("../../contract/firebase-rtdb-contract.json");
const { assertRequest, assertResponse, contractPath } = require("../src/firebase-contract");
const { DEFAULT_WALLET, WALLET_FIELDS } = require("../src/wallet");

test("Android contract source is current and wallet fields match the server implementation", () => {
  const generated = spawnSync(
    process.execPath,
    [path.resolve(__dirname, "../../contract/generate-kotlin-contract.js"), "--check"],
    { encoding: "utf8" },
  );
  assert.equal(generated.status, 0, generated.stderr || generated.stdout);
  assert.deepEqual(contract.wallet.balanceFields, WALLET_FIELDS);
  assert.equal(contract.wallet.defaultFreeAllowance, DEFAULT_WALLET.freeAllowance);
});

test("database path templates require their declared parameters", () => {
  assert.equal(contractPath("wallet", { uid: "user-1" }), "users/user-1/wallet");
  assert.throws(() => contractPath("wallet"), /requires parameter uid/);
  assert.throws(() => contractPath("wallet", { uid: "user-1", extra: true }), /undeclared parameter/);
});

test("callable request and response validators enforce the shared schema", () => {
  assertRequest("consumeTokensIdempotent", {
    requestId: "request-1",
    uid: "user-1",
    totalTokens: 1,
    model: "model",
    provider: "provider",
    createdAtMs: 1,
  });
  assert.throws(
    () => assertRequest("consumeTokensIdempotent", { uid: "user-1" }),
    (error) => error.code === "invalid-argument",
  );
  assert.throws(
    () => assertRequest("grantTokens", {
      uid: "user-1",
      category: "bonus",
      amount: 0,
      reason: "test",
      adminEmail: "owner@example.test",
    }),
    (error) => error.code === "invalid-argument",
  );
  assert.throws(
    () => assertRequest("getMyReferralInfo", { unexpected: true }),
    (error) => error.code === "invalid-argument",
  );
  assertResponse("getMyReferralInfo", {
    referralCode: "AABBCCDDEEFF",
    rewardTokens: contract.referrals.rewardTokensPerUser,
    referralBalance: 0,
    rewardedReferralsCount: 0,
    pendingReferralsCount: 0,
  });
  assert.throws(
    () => assertResponse("getMyReferralInfo", { referralCode: "AABBCCDDEEFF" }),
    /invalid referralCode|invalid rewardTokens|invalid referralBalance|invalid rewardedReferralsCount|invalid pendingReferralsCount/,
  );
  assert.throws(
    () => assertResponse("getMyReferralInfo", {
      referralCode: "AABBCCDDEEFF",
      rewardTokens: contract.referrals.rewardTokensPerUser,
      referralBalance: 0,
      rewardedReferralsCount: 0,
      pendingReferralsCount: 0,
      unexpected: true,
    }),
    /undeclared response field unexpected/,
  );
});
