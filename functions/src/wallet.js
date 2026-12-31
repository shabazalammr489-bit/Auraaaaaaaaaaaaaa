"use strict";

const firebaseContract = require("../../contract/firebase-rtdb-contract.json");
const DAY_MS = firebaseContract.wallet.resetPeriodMs;
const DEFAULT_FREE_ALLOWANCE = firebaseContract.wallet.defaultFreeAllowance;
const WALLET_FIELDS = Object.freeze([...firebaseContract.wallet.balanceFields]);

const DEFAULT_WALLET = Object.freeze({
  ...Object.fromEntries(WALLET_FIELDS.map((field) => [field, 0])),
  freeAllowance: DEFAULT_FREE_ALLOWANCE,
  freeRemaining: DEFAULT_FREE_ALLOWANCE,
});
const CATEGORIES = Object.freeze({
  free: "freeRemaining",
  free_daily: "freeRemaining",
  freeRemaining: "freeRemaining",
  referral: "referralBalance",
  referralBalance: "referralBalance",
  bonus: "bonusBalance",
  bonusBalance: "bonusBalance",
  paid: "paidBalance",
  paidBalance: "paidBalance",
  purchased: "paidBalance",
});

function assertTokenAmount(value, label = "Token amount") {
  const amount = Number(value);
  if (!Number.isSafeInteger(amount) || amount <= 0 || amount > 1_000_000) {
    throw new TypeError(`${label} must be a positive whole number no greater than 1000000.`);
  }
  return amount;
}

function normalizeCategory(value, label = "Category") {
  if (typeof value !== "string" || !Object.hasOwn(CATEGORIES, value)) {
    throw new TypeError(`${label} must be free_daily, referral, bonus, or paid.`);
  }
  return CATEGORIES[value];
}

function nonnegativeInteger(value, field) {
  const number = Number(value ?? 0);
  if (!Number.isSafeInteger(number) || number < 0) {
    throw new TypeError(`Wallet field ${field} must be a non-negative whole number.`);
  }
  return number;
}

function timestamp(value, field) {
  const raw = value && typeof value.toMillis === "function" ? value.toMillis() : value;
  const number = Number(raw ?? 0);
  if (!Number.isFinite(number) || number < 0) {
    throw new TypeError(`Wallet field ${field} must be a non-negative timestamp.`);
  }
  return number;
}

function normalizeWallet(value) {
  const source = value && typeof value === "object" && !Array.isArray(value) ? value : {};
  const legacyBuckets = source.balances && typeof source.balances === "object"
    ? source.balances
    : {};
  const freeAllowance = nonnegativeInteger(
    source.freeAllowance ?? DEFAULT_FREE_ALLOWANCE,
    "freeAllowance",
  );
  return {
    freeAllowance,
    freeRemaining: nonnegativeInteger(
      source.freeRemaining ?? legacyBuckets.free ?? legacyBuckets.earned ?? freeAllowance,
      "freeRemaining",
    ),
    freeUsedInCycle: nonnegativeInteger(source.freeUsedInCycle, "freeUsedInCycle"),
    cycleStartedAt: timestamp(source.cycleStartedAt, "cycleStartedAt"),
    nextResetAt: timestamp(source.nextResetAt, "nextResetAt"),
    referralBalance: nonnegativeInteger(source.referralBalance, "referralBalance"),
    bonusBalance: nonnegativeInteger(source.bonusBalance ?? legacyBuckets.bonus, "bonusBalance"),
    bonusExpiresAt: timestamp(source.bonusExpiresAt ?? source.expiresAtMs, "bonusExpiresAt"),
    paidBalance: nonnegativeInteger(
      source.paidBalance ?? legacyBuckets.paid ?? legacyBuckets.purchased ?? source.balance,
      "paidBalance",
    ),
    totalReferralGranted: nonnegativeInteger(source.totalReferralGranted, "totalReferralGranted"),
    totalReferralConsumed: nonnegativeInteger(source.totalReferralConsumed, "totalReferralConsumed"),
    totalPaidGranted: nonnegativeInteger(source.totalPaidGranted, "totalPaidGranted"),
    totalPaidConsumed: nonnegativeInteger(source.totalPaidConsumed, "totalPaidConsumed"),
    totalBonusGranted: nonnegativeInteger(source.totalBonusGranted, "totalBonusGranted"),
    totalBonusConsumed: nonnegativeInteger(source.totalBonusConsumed, "totalBonusConsumed"),
    totalFreeConsumed: nonnegativeInteger(source.totalFreeConsumed, "totalFreeConsumed"),
    totalAdminGranted: nonnegativeInteger(source.totalAdminGranted, "totalAdminGranted"),
    totalAdminDeducted: nonnegativeInteger(source.totalAdminDeducted, "totalAdminDeducted"),
  };
}

function prepareWallet(value, now = Date.now()) {
  const wallet = normalizeWallet(value);
  const source = value && typeof value === "object" && !Array.isArray(value) ? value : {};
  const legacyBuckets = source.balances && typeof source.balances === "object"
    ? source.balances
    : {};
  let changed = value == null;

  if (wallet.nextResetAt <= 0 && wallet.freeAllowance > 0) {
    const hasExistingFreeBalance = Object.hasOwn(source, "freeRemaining") ||
      Object.hasOwn(legacyBuckets, "free") || Object.hasOwn(legacyBuckets, "earned");
    if (value == null || !hasExistingFreeBalance) {
      wallet.freeRemaining = wallet.freeAllowance;
    }
    wallet.freeUsedInCycle = 0;
    wallet.cycleStartedAt = now;
    wallet.nextResetAt = now + DAY_MS;
    changed = true;
  } else if (wallet.nextResetAt > 0 && now >= wallet.nextResetAt) {
    const period = wallet.cycleStartedAt > 0 && wallet.nextResetAt > wallet.cycleStartedAt
      ? wallet.nextResetAt - wallet.cycleStartedAt
      : DAY_MS;
    const cyclesElapsed = Math.floor((now - wallet.nextResetAt) / period) + 1;
    wallet.cycleStartedAt = wallet.nextResetAt + (cyclesElapsed - 1) * period;
    wallet.nextResetAt += cyclesElapsed * period;
    wallet.freeRemaining = wallet.freeAllowance;
    wallet.freeUsedInCycle = 0;
    changed = true;
  }

  if (wallet.bonusBalance > 0 && wallet.bonusExpiresAt > 0 && now >= wallet.bonusExpiresAt) {
    wallet.bonusBalance = 0;
    wallet.bonusExpiresAt = 0;
    changed = true;
  }
  if (wallet.bonusBalance === 0 && wallet.bonusExpiresAt !== 0) {
    wallet.bonusExpiresAt = 0;
    changed = true;
  }
  return { wallet, changed };
}

function walletBalance(wallet) {
  return wallet.freeRemaining + wallet.referralBalance + wallet.bonusBalance + wallet.paidBalance;
}

function consumeWallet(value, amount, now = Date.now()) {
  const prepared = prepareWallet(value, now);
  const wallet = prepared.wallet;
  if (walletBalance(wallet) < amount) {
    return {
      wallet,
      debits: { free_daily: 0, referral: 0, bonus: 0, paid: 0 },
      balance: walletBalance(wallet),
      consumed: false,
      changed: prepared.changed,
    };
  }

  let remaining = amount;
  const free = Math.min(wallet.freeRemaining, remaining);
  wallet.freeRemaining -= free;
  wallet.freeUsedInCycle += free;
  wallet.totalFreeConsumed += free;
  remaining -= free;

  const referral = Math.min(wallet.referralBalance, remaining);
  wallet.referralBalance -= referral;
  wallet.totalReferralConsumed += referral;
  remaining -= referral;

  const bonus = Math.min(wallet.bonusBalance, remaining);
  wallet.bonusBalance -= bonus;
  wallet.totalBonusConsumed += bonus;
  remaining -= bonus;
  if (wallet.bonusBalance === 0) wallet.bonusExpiresAt = 0;

  const paid = remaining;
  wallet.paidBalance -= paid;
  wallet.totalPaidConsumed += paid;

  return {
    wallet,
    debits: { free_daily: free, referral, bonus, paid },
    balance: walletBalance(wallet),
    consumed: true,
    changed: true,
  };
}

function grantWallet(value, category, amount, expiresAtMs, now = Date.now()) {
  const wallet = prepareWallet(value, now).wallet;
  const field = normalizeCategory(category);
  if (field === "referralBalance") {
    throw new TypeError("Referral tokens can only be granted by the referral reward flow.");
  }
  if (field !== "bonusBalance" && expiresAtMs != null) {
    throw new TypeError("Only bonus tokens may have an expiry.");
  }
  if (field === "bonusBalance") {
    if (expiresAtMs != null && (!Number.isFinite(Number(expiresAtMs)) || Number(expiresAtMs) <= now)) {
      throw new TypeError("Bonus expiry must be in the future.");
    }
    wallet.bonusBalance += amount;
    wallet.totalBonusGranted += amount;
    if (expiresAtMs != null) {
      wallet.bonusExpiresAt = Math.max(wallet.bonusExpiresAt, Number(expiresAtMs));
    }
  } else if (field === "paidBalance") {
    wallet.paidBalance += amount;
    wallet.totalPaidGranted += amount;
  } else {
    wallet.freeRemaining += amount;
  }
  wallet.totalAdminGranted += amount;
  return { wallet, field, balance: walletBalance(wallet) };
}

function deductWallet(value, scope, amount, now = Date.now()) {
  const prepared = prepareWallet(value, now);
  const wallet = prepared.wallet;
  const field = normalizeCategory(scope, "Scope");
  if (wallet[field] < amount) {
    return {
      wallet,
      field,
      debited: false,
      balance: walletBalance(wallet),
      changed: prepared.changed,
    };
  }
  wallet[field] -= amount;
  wallet.totalAdminDeducted += amount;
  if (field === "freeRemaining") {
    wallet.freeUsedInCycle += amount;
    wallet.totalFreeConsumed += amount;
  } else if (field === "referralBalance") {
    wallet.totalReferralConsumed += amount;
  } else if (field === "bonusBalance") {
    wallet.totalBonusConsumed += amount;
    if (wallet.bonusBalance === 0) wallet.bonusExpiresAt = 0;
  } else {
    wallet.totalPaidConsumed += amount;
  }
  return { wallet, field, debited: true, balance: walletBalance(wallet), changed: true };
}

module.exports = {
  DEFAULT_WALLET,
  WALLET_FIELDS,
  assertTokenAmount,
  consumeWallet,
  deductWallet,
  grantWallet,
  normalizeCategory,
  normalizeWallet,
  prepareWallet,
  walletBalance,
};
