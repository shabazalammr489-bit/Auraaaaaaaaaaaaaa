"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const {
  actionProposal,
  applyUserAction,
  assertActionAllowedForCurrentState,
  effectivePermissions,
  isAutoApprovalAllowed,
  validateApprovalPolicy,
} = require("../src/domain");

test("effective permissions apply explicit overrides without accepting unknown keys", () => {
  assert.deepEqual(
    effectivePermissions(
      ["users.view", "users.suspend"],
      { "users.suspend": false, "themes.view": true },
    ),
    ["themes.view", "users.view"],
  );
  assert.throws(
    () => effectivePermissions(["admin.owner"], {}),
    /unsupported permission/,
  );
  assert.throws(
    () => effectivePermissions(["users.view"], { "security.root": true }),
    /override is invalid/,
  );
});

test("critical actions never receive automatic approval", () => {
  const trusted = {
    mode: "trusted",
    allowedActions: [],
    maxOperationsPerDay: 50,
  };
  assert.equal(isAutoApprovalAllowed(trusted, "users.suspend"), true);
  assert.equal(isAutoApprovalAllowed(trusted, "users.ban"), false);
  assert.equal(isAutoApprovalAllowed(trusted, "users.request_deletion"), false);
});

test("selective automatic approval obeys action scope and expiry", () => {
  const selective = {
    mode: "selective",
    allowedActions: ["users.reactivate"],
    maxOperationsPerDay: 10,
    expiresAt: 2000,
  };
  assert.equal(isAutoApprovalAllowed(selective, "users.reactivate", 1500), true);
  assert.equal(isAutoApprovalAllowed(selective, "users.suspend", 1500), false);
  assert.equal(isAutoApprovalAllowed(selective, "users.reactivate", 2000), false);
});

test("approval policies reject critical actions and excessive limits", () => {
  assert.throws(
    () =>
      validateApprovalPolicy({
        mode: "selective",
        allowedActions: ["users.ban"],
        maxOperationsPerDay: 10,
      }),
    /Critical or unsupported/,
  );
  assert.throws(
    () =>
      validateApprovalPolicy({
        mode: "trusted",
        allowedActions: [],
        maxOperationsPerDay: 10001,
      }),
    /Daily operation limit/,
  );
});

test("action requests require a target and reason and produce safe user updates", () => {
  assert.throws(
    () => actionProposal("users.ban", "target-uid", "short", "admin-uid", 1),
    /reason between/,
  );
  const proposal = actionProposal(
    "users.ban",
    "target-uid",
    "Repeated account abuse",
    "admin-uid",
    1,
  );
  assert.deepEqual(proposal.proposed, { status: "blocked", aiEnabled: false });
  assert.deepEqual(
    applyUserAction("users.reactivate", "Reviewed and cleared", "owner-uid", 10),
    {
      status: "active",
      aiEnabled: true,
      freezeReason: "",
      adminActionUpdatedAt: 10,
      adminActionUpdatedBy: "owner-uid",
      deletionStatus: "cancelled",
    },
  );
});

test("user action permissions cannot turn a temporary restore into an unban", () => {
  assert.throws(
    () => assertActionAllowedForCurrentState("users.reactivate", { status: "blocked" }),
    /temporarily restricted/,
  );
  assert.doesNotThrow(
    () => assertActionAllowedForCurrentState("users.unban", { status: "blocked" }),
  );
  assert.throws(
    () =>
      assertActionAllowedForCurrentState("users.request_deletion", {
        status: "frozen",
        deletionStatus: "pending",
      }),
    /already exists/,
  );
});
