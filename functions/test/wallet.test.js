"use strict";

const assert = require("node:assert/strict");
const test = require("node:test");
const {
  assertTokenAmount,
  consumeWallet,
  deductWallet,
  grantWallet,
  normalizeCategory,
  normalizeWallet,
  prepareWallet,
  walletBalance,
} = require("../src/wallet");

test("token amounts and wallet categories reject unsafe or fractional inputs", () => {
  assert.equal(assertTokenAmount("12"), 12);
  assert.equal(normalizeCategory("free_daily"), "freeRemaining");
  assert.equal(normalizeCategory("bonus"), "bonusBalance");
  assert.equal(normalizeCategory("paid"), "paidBalance");
  assert.throws(() => assertTokenAmount(0), /positive whole number/);
  assert.throws(() => assertTokenAmount(1.5), /positive whole number/);
  assert.equal(normalizeCategory("referral"), "referralBalance");
  assert.throws(() => normalizeCategory("bad.bucket"), /free_daily, referral, bonus, or paid/);
});

test("consumption follows free, referral, bonus, paid priority and updates exact counters", () => {
  const result = consumeWallet({
    freeAllowance: 4,
    freeRemaining: 2,
    freeUsedInCycle: 2,
    cycleStartedAt: 100,
    nextResetAt: 1000,
    referralBalance: 1,
    bonusBalance: 3,
    bonusExpiresAt: 5000,
    paidBalance: 10,
  }, 8, 500);
  assert.equal(result.consumed, true);
  assert.deepEqual(result.debits, { free_daily: 2, referral: 1, bonus: 3, paid: 2 });
  assert.equal(result.balance, 8);
  assert.equal(result.wallet.totalFreeConsumed, 2);
  assert.equal(result.wallet.totalReferralConsumed, 1);
  assert.equal(result.wallet.totalBonusConsumed, 3);
  assert.equal(result.wallet.totalPaidConsumed, 2);
  assert.equal(result.wallet.freeRemaining, 0);
  assert.equal(result.wallet.paidBalance, 8);
});

test("wallet reset replenishes daily free tokens and expires bonus balances", () => {
  const result = prepareWallet({
    freeAllowance: 12,
    freeRemaining: 1,
    freeUsedInCycle: 11,
    cycleStartedAt: 100,
    nextResetAt: 200,
    bonusBalance: 5,
    bonusExpiresAt: 300,
  }, 350);
  assert.equal(result.changed, true);
  assert.equal(result.wallet.freeRemaining, 12);
  assert.equal(result.wallet.freeUsedInCycle, 0);
  assert.equal(result.wallet.nextResetAt, 400);
  assert.equal(result.wallet.bonusBalance, 0);
  assert.equal(result.wallet.bonusExpiresAt, 0);
});

test("grants and scoped deductions preserve bucket and admin accounting semantics", () => {
  const granted = grantWallet({
    freeAllowance: 10,
    freeRemaining: 8,
    bonusBalance: 2,
    bonusExpiresAt: 5_000,
    paidBalance: 4,
  }, "bonus", 3, 10_000, 1_000);
  assert.equal(granted.wallet.bonusBalance, 5);
  assert.equal(granted.wallet.bonusExpiresAt, 10_000);
  assert.equal(granted.wallet.totalBonusGranted, 3);
  assert.equal(granted.wallet.totalAdminGranted, 3);

  const deducted = deductWallet(granted.wallet, "paid", 2, 1_000);
  assert.equal(deducted.debited, true);
  assert.equal(deducted.wallet.paidBalance, 2);
  assert.equal(deducted.wallet.totalPaidConsumed, 2);
  assert.equal(deducted.wallet.totalAdminDeducted, 2);
  assert.equal(walletBalance(deducted.wallet), 15);
});

test("legacy balances normalize without dropping the new wallet counters", () => {
  const wallet = normalizeWallet({
    balances: { bonus: 2, purchased: 5, earned: 3 },
    freeAllowance: 10,
  });
  assert.equal(wallet.freeRemaining, 3);
  assert.equal(wallet.bonusBalance, 2);
  assert.equal(wallet.paidBalance, 5);
  assert.equal(wallet.totalAdminGranted, 0);
});

test("new wallets receive the standard free allowance and referral grants do not expire", () => {
  const initialized = prepareWallet(null, 10_000).wallet;
  assert.equal(initialized.freeAllowance, 1_000_000);
  assert.equal(initialized.freeRemaining, 1_000_000);
  assert.equal(initialized.nextResetAt, 10_000 + 24 * 60 * 60 * 1000);

  const normalized = normalizeWallet({ referralBalance: 500_000 });
  assert.equal(normalized.referralBalance, 500_000);
  assert.equal(normalized.totalReferralGranted, 0);
  assert.throws(
    () => grantWallet(normalized, "referral", 500_000, null, 10_000),
    /only be granted by the referral reward flow/,
  );
});
