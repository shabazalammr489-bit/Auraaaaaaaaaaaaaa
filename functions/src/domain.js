"use strict";

const contract = require("../../contract/firebase-rtdb-contract.json");

const PERMISSIONS = Object.freeze([
  "users.view",
  "users.search",
  "users.profile",
  contract.adminPermissions.walletManage,
  "users.suspend",
  "users.reactivate",
  "users.ban",
  "users.unban",
  "users.request_deletion",
  "users.approve_deletion",
  "users.execute_deletion",
  "content.reports.view",
  "content.reports.manage",
  "content.moderate",
  "app.announcements.manage",
  "app.maintenance.manage",
  "app.features.manage",
  "app.configuration.manage",
  "themes.view",
  "themes.preview",
  "themes.create",
  "themes.edit",
  "themes.schedule",
  "themes.publish",
  "themes.revert",
  "analytics.view",
  "analytics.export",
  "admins.view",
  "admins.invite",
  "admins.delegated.manage",
  "admins.activity.view",
  "approvals.review",
  "security.alerts.view",
  "security.audit.view",
]);

const ACTIONS = Object.freeze({
  "users.suspend": Object.freeze({
    permission: "users.suspend",
    critical: false,
    status: "frozen",
    aiEnabled: false,
  }),
  "users.reactivate": Object.freeze({
    permission: "users.reactivate",
    critical: false,
    status: "active",
    aiEnabled: true,
  }),
  "users.ban": Object.freeze({
    permission: "users.ban",
    critical: true,
    status: "blocked",
    aiEnabled: false,
  }),
  "users.unban": Object.freeze({
    permission: "users.unban",
    critical: true,
    status: "active",
    aiEnabled: true,
  }),
  "users.request_deletion": Object.freeze({
    permission: "users.request_deletion",
    critical: true,
    status: "frozen",
    aiEnabled: false,
  }),
});

const DEFAULT_SECURITY_SETTINGS = Object.freeze({
  invitationsEnabled: true,
  emergencyLockdown: false,
  defaultApprovalMode: "always",
  maxDelegatedAdmins: 1000,
  invitationExpiryDays: 7,
  suspiciousActivityThreshold: 5,
});

const CRITICAL_ACTIONS = new Set(
  Object.entries(ACTIONS)
    .filter(([, action]) => action.critical)
    .map(([name]) => name),
);

function assertPermissionList(value) {
  if (!Array.isArray(value)) {
    throw new TypeError("Permissions must be an array.");
  }
  const permissions = [...new Set(value)];
  if (permissions.some((permission) => !PERMISSIONS.includes(permission))) {
    throw new TypeError("The permission list contains an unsupported permission.");
  }
  return permissions.sort();
}

function effectivePermissions(rolePermissions, overrides = {}) {
  const allowed = new Set(assertPermissionList(rolePermissions || []));
  if (!overrides || typeof overrides !== "object" || Array.isArray(overrides)) {
    throw new TypeError("Permission overrides must be an object.");
  }
  for (const [permission, enabled] of Object.entries(overrides)) {
    if (!PERMISSIONS.includes(permission) || typeof enabled !== "boolean") {
      throw new TypeError("A permission override is invalid.");
    }
    if (enabled) allowed.add(permission);
    else allowed.delete(permission);
  }
  return [...allowed].sort();
}

function validateApprovalPolicy(policy) {
  if (!policy || typeof policy !== "object" || Array.isArray(policy)) {
    throw new TypeError("An approval policy is required.");
  }
  const modes = new Set(["always", "selective", "trusted"]);
  if (!modes.has(policy.mode)) {
    throw new TypeError("Approval mode must be always, selective, or trusted.");
  }
  const allowedActions = [...new Set(policy.allowedActions || [])];
  if (
    allowedActions.some(
      (action) => !ACTIONS[action] || CRITICAL_ACTIONS.has(action),
    )
  ) {
    throw new TypeError("Critical or unsupported actions cannot be auto-approved.");
  }
  const maxOperationsPerDay = Number(policy.maxOperationsPerDay ?? 100);
  if (
    !Number.isInteger(maxOperationsPerDay) ||
    maxOperationsPerDay < 1 ||
    maxOperationsPerDay > 10000
  ) {
    throw new TypeError("Daily operation limit must be between 1 and 10000.");
  }
  const startsAt = policy.startsAt == null ? null : Number(policy.startsAt);
  const expiresAt = policy.expiresAt == null ? null : Number(policy.expiresAt);
  if (
    (startsAt !== null && (!Number.isFinite(startsAt) || startsAt <= 0)) ||
    (expiresAt !== null && (!Number.isFinite(expiresAt) || expiresAt <= 0)) ||
    (startsAt !== null && expiresAt !== null && expiresAt <= startsAt)
  ) {
    throw new TypeError("Approval policy dates are invalid.");
  }
  return {
    mode: policy.mode,
    allowedActions,
    maxOperationsPerDay,
    startsAt,
    expiresAt,
    notifyAfterAction: policy.notifyAfterAction !== false,
  };
}

function isAutoApprovalAllowed(policy, actionType, now = Date.now()) {
  const normalized = validateApprovalPolicy(policy);
  if (
    CRITICAL_ACTIONS.has(actionType) ||
    !ACTIONS[actionType] ||
    (normalized.startsAt !== null && now < normalized.startsAt) ||
    (normalized.expiresAt !== null && now >= normalized.expiresAt)
  ) {
    return false;
  }
  if (normalized.mode === "trusted") return true;
  return (
    normalized.mode === "selective" &&
    normalized.allowedActions.includes(actionType)
  );
}

function actionProposal(actionType, targetUid, reason, actorUid, now) {
  const action = ACTIONS[actionType];
  if (!action) throw new TypeError("This administrative action is not supported.");
  if (typeof targetUid !== "string" || !targetUid.trim() || targetUid.length > 128) {
    throw new TypeError("A valid target user ID is required.");
  }
  if (typeof reason !== "string" || reason.trim().length < 10 || reason.length > 1000) {
    throw new TypeError("Provide a reason between 10 and 1000 characters.");
  }
  return {
    actionType,
    targetUid: targetUid.trim(),
    reason: reason.trim(),
    actorUid,
    proposed: {
      status: action.status,
      aiEnabled: action.aiEnabled,
      ...(actionType === "users.request_deletion"
        ? { deletionStatus: "pending" }
        : {}),
    },
    requestedAt: now,
  };
}

function applyUserAction(actionType, reason, actorUid, timestamp) {
  const action = ACTIONS[actionType];
  if (!action) throw new TypeError("This administrative action is not supported.");
  return {
    status: action.status,
    aiEnabled: action.aiEnabled,
    freezeReason: action.aiEnabled ? "" : reason,
    adminActionUpdatedAt: timestamp,
    adminActionUpdatedBy: actorUid,
    ...(actionType === "users.request_deletion"
      ? {
          deletionStatus: "pending",
          deletionRequestedAt: timestamp,
          deletionRequestedBy: actorUid,
          deletionReason: reason,
        }
      : {}),
    ...(actionType === "users.reactivate" || actionType === "users.unban"
      ? { deletionStatus: "cancelled" }
      : {}),
  };
}

function assertActionAllowedForCurrentState(actionType, current) {
  const status = current.status || "active";
  if (actionType === "users.suspend" && ["frozen", "blocked"].includes(status)) {
    throw new TypeError("This user is already restricted.");
  }
  if (actionType === "users.reactivate" && !["frozen", "ai_restricted"].includes(status)) {
    throw new TypeError("Only a temporarily restricted user can be reactivated.");
  }
  if (actionType === "users.ban" && status === "blocked") {
    throw new TypeError("This user is already banned.");
  }
  if (actionType === "users.unban" && status !== "blocked") {
    throw new TypeError("Only a banned user can be unbanned.");
  }
  if (
    actionType === "users.request_deletion" &&
    ["pending", "approved"].includes(current.deletionStatus)
  ) {
    throw new TypeError("A deletion request already exists for this user.");
  }
}

module.exports = {
  ACTIONS,
  CRITICAL_ACTIONS,
  DEFAULT_SECURITY_SETTINGS,
  PERMISSIONS,
  actionProposal,
  applyUserAction,
  assertActionAllowedForCurrentState,
  effectivePermissions,
  isAutoApprovalAllowed,
  assertPermissionList,
  validateApprovalPolicy,
};
