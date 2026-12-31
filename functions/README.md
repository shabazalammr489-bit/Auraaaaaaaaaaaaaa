# Aura callable functions and RTDB schema

[`../contract/firebase-rtdb-contract.json`](../contract/firebase-rtdb-contract.json)
is the single source of truth for database paths, wallet fields/defaults/order,
callable names, required and optional request fields, response fields, and error
codes. Each callable's effective error set is the shared
`commonCallableErrors` list plus its endpoint-specific `errors` list. Android's
`FirebaseContract.kt` is generated from that file with
`node contract/generate-kotlin-contract.js`; Functions reject undeclared request
fields and validate every successful response against the same schema.
Run `npm run contract:check` from this directory to verify generated constants.
The callable functions use the contract's Firebase Admin Realtime Database URL.
All administrative and wallet writes are performed by trusted server code;
clients must not write these paths directly.

## Stable data paths

- `/adminSystem/owner` is the permanent owner-binding record. Its child maps are
  `/admins/{uid}`, `/roles/{roleId}`, `/invitations/{invitationId}`,
  `/approvals/{requestId}`, `/securityAlerts/{alertId}`,
  `/rateLimits/{hash}`, `/usage/{key}`, and
  `/settings/security`. Document IDs are RTDB keys; Firestore timestamp values
  are stored as Unix milliseconds. Collection documents are keyed maps;
  document/map keys with RTDB-forbidden characters are reversibly
  percent-escaped (ordinary Firebase UIDs and generated IDs are unchanged).
- Notifications are stored at
  `/userNotifications/{uid}/items/{notificationId}`.
- Token wallets are stored at `/users/{uid}/wallet` with the Android fields
  `freeAllowance`, `freeRemaining`, `freeUsedInCycle`, `cycleStartedAt`,
  `nextResetAt`, `referralBalance`, `bonusBalance`, `bonusExpiresAt`, `paidBalance`,
  `totalReferralGranted`, `totalReferralConsumed`, `totalPaidGranted`,
  `totalPaidConsumed`, `totalBonusGranted`,
  `totalBonusConsumed`, `totalFreeConsumed`, `totalAdminGranted`, and
  `totalAdminDeducted`. New wallets receive the contract's 1,000,000 free-token
  allowance. Consumption spends free daily, referral, bonus, then paid tokens.
  Referral rewards do not expire; expired bonus is removed and due daily cycles
  replenish the free allowance. Legacy wallet records are normalized into this
  structure without deleting the source records.
  Daily per-user and global usage counters are at
  `/tokenTransactions/usage/byUser/{uid}/daily/{YYYY-MM-DD}`.
  Global usage is at `/tokenTransactions/usage/global/daily/{YYYY-MM-DD}`.
  Global transaction history is keyed directly under
  `/tokenTransactions/{transactionId}` and mirrored at
  `/tokenTransactions/users/byUser/{uid}/transactions/{transactionId}`. The
  reserved child names `wallets`, `usage`, and `users` are not transaction IDs.
  History records retain bucket debits, balance after the operation, actor,
  hashed idempotency key, and operation.
- Account appeals are at `/accountAppeals/{appealId}`; the user record they
  reference remains `/users/{uid}`. Install reports are at
  `/riskSignals/{signalId}`. Their whitelisted aggregate is at
  `/userRiskProfiles/{uid}`. Raw install reports are never returned by a
  callable; only the aggregate response is exposed.
- Platform settings use `/admin/config/platform`; router config uses
  `/admin/config/ai`; announcements use `/admin/announcements/{id}`; feature
  locks use `/admin/feature_locks/{featureKey}`; user controls use
  `/admin/user_controls/{uid}`; administrative audit records use
  `/admin/audit/{eventId}`.
- Diagnostics use `/diagnostics/reports/{reportId}` and
  `/diagnostics/groups/{signature}`. Group membership is a keyed `reportIds`
  map. Support messages are under
  `/diagnostics/support_messages/{messageId}`.
- Wallet transactions are mirrored at
  `/tokenTransactions/users/byUser/{uid}/transactions/{transactionId}`.
  Consumption commits `/users/{uid}/wallet`, per-user usage and usage events,
  global usage events, and token history atomically in a root transaction.
  Admin grants/deductions also validate current admin role and audit in a root
  transaction. Install reports atomically update raw reports and the
  privacy-filtered risk profile. User moderation and diagnostic submissions
  that span multiple roots also use root transactions. Root transactions can
  contend with unrelated writes on large instances.

The Firestore migration script copies `adminSystem/owner`, its relevant
subcollections, admin config/announcements/feature locks/audit/user controls,
and legacy per-user notification items. It is idempotent and only fills
missing destination records/fields.
It never deletes or modifies Firestore data. Configure Firebase Admin
Application Default Credentials, review the target URL, then run
`npm run migrate:admin-firestore-to-rtdb` from this directory.

## Wallet callable contracts

All wallet callables require Firebase Authentication. Amounts are positive
whole numbers up to 1,000,000. Where used, idempotency keys are 16–128 ASCII
letters, numbers, underscores, or hyphens. Token mutation responses include a
stable `transactionId`; repeating the same request returns the prior result
with `duplicate: true`.

- `ensureWalletAndCheckReset({ uid })` is self-only. It initializes missing
  wallets, replenishes the daily free allowance and expires bonus tokens when
  due, and
  idempotently records per-user/global transaction and usage data. Returns
  `{ wallet, serverNowMs, duplicate }`.
- `consumeTokensIdempotent({ requestId, uid, totalTokens, model, provider,
  createdAtMs })` requires `uid` to equal the authenticated user and consumes
  only that user's wallet in `free_daily`, `referral`, `bonus`, `paid` order. It returns
  `{ consumed, remainingBalance, debits, transactionId, referralRewarded,
  duplicate }`;
  insufficient balance returns `consumed: false`. Repeated `requestId` values
  are idempotent and cannot be reused with changed payloads.
- `grantTokens({ uid, amount, category, reason, adminEmail, expiresAtMs })`
  grants to `bonus` or `paid`. `adminEmail` is ignored for
  authorization. When no idempotency key is supplied, a payload hash and short
  retry window provide bounded retry deduplication. The endpoint requires a
  recently authenticated owner or an active, verified administrator with
  `tokens.wallet.manage`; `users.profile` remains accepted for existing role
  compatibility. Delegated writes also honor emergency lockdown. It writes the
  user notification and audit record server-side and returns a non-empty
  object containing `notificationId`.
- `deductTokensFromScope({ uid, scope, amount, reason, adminEmail })` deducts
  only from the bucket named by `scope` (the same authorization rules as
  `grantTokens`). It never consumes other buckets to cover a shortfall and
  returns a non-empty object containing `notificationId`. The admin permission
  catalog exposes `tokens.wallet.manage` so the Head Owner can assign wallet
  operations through a role or per-admin permission override.

- `sendUserNotification({ uid, title, message, type, adminEmail, tokenAmount,
  deepLink })` requires recent authentication and owner status or an active
  verified administrator with `users.profile`; delegated writes honor
  emergency lockdown. Returns `{ uid, notificationId, sent, duplicate }`.
- `reviewAccountAppeal({ appealId, decision, reason })` is restricted to the
  recent-authenticated Head Owner. `decision` is `approve`, `reject`, or
  `under_review`.
  Approval atomically reactivates a temporarily restricted account or unbans
  a blocked account, updates the appeal, and writes the audit record. Returns
  `{ appealId, uid, status, actionType, notificationId, duplicate }`.
- `recordInstallRiskSignal({ uid, riskLevel, signals, metadata, observedAt,
  installHash, signalId, idempotencyKey })` records only for the authenticated
  user and never changes account access. `riskLevel` is `low`, `medium`,
  `high`, or `critical`; IDs and idempotency keys are optional. The server
  updates the aggregate score monotonically (10/35/70/100 by level), unions
  signal flags, and keeps any server-managed associated-account count.
  Returns `{ signalId, recorded, duplicate }`.
- `getUserRiskSignal({ uid })` permits self reads or administrators with the
  existing `security.alerts.view` permission. It returns only
  `{ installHash, riskScore, riskFlags, associatedAccountsCount,
  lastCheckedAt }`; clients cannot enumerate private profiles or read raw
  install signals.
- `getMyReferralInfo({})` returns the signed-in user's code, current
  non-expiring referral balance, reward size, and referral counts.
- `applyReferralCode({ referralCode })` attributes one inviter before the
  referred user has a successful charged AI request. The inviter and referred
  user each receive 500,000 non-expiring tokens atomically when that first
  request is charged. Referral tokens are consumed after daily-free tokens and
  before bonus and paid tokens. Duplicate attribution and self-referrals are
  rejected or returned idempotently according to the contract.

## Local test commands

Run the Functions, callable/wallet, contract, and migration-mapping checks with
Node 22 or later:

```sh
cd functions
npm test
npm run lint
npm run contract:check
cd ..
node --test migration/test/firestore-to-rtdb.test.js
```

The RTDB rules suite uses only the Firebase Emulator and the demo project ID
`demo-aura-rtdb-test`; it does not target the configured production project:

```sh
cd functions
npm run test:rules
```

The rules test SDK requires Node 24.12 or later. Firebase CLI 16.0.1 requires
Java 25 or later to run the RTDB Emulator; Java 17 is not sufficient. Its first
run downloads the emulator binary, so network or proxy restrictions may prevent
this command from starting.

## Additional Android migration callables

The `adminEmail` arguments on these endpoints are compatibility fields only;
authorization and audit identity always come from Firebase Auth and the server
loaded admin record. All admin writes require recent authentication, an active
role with the listed permission, and respect emergency lockdown for delegated
admins. The Head Owner has the existing full permission set.

- `adminUpdateUser({ uid, patch, action, note })`: `users.profile` for profile
  edits (only `displayName`, `bio`, `username`, `avatarUrl`,
  `profileVisibility`, and `locale`); action names map to the existing
  `users.suspend`, `users.reactivate`, `users.ban`, and `users.unban`
  permissions. Critical actions are Head Owner-only. Deletion requests must
  use `requestAdminAction` so they retain the approval workflow.
- `adminDeleteUserData({ uid, note })`: Head Owner-only and requires the
  user's `deletionStatus` to be `approved`. It removes known RTDB profile,
  wallet, notification, and risk data and writes an idempotent deletion log;
  token accounting history is retained. It does not delete the Firebase Auth
  identity or unknown app-specific paths.
- `adminSavePlatformSettings({ patch, adminEmail })` and
  `adminSaveRouterConfig({ patch, adminEmail })`: require
  `app.configuration.manage`; patch fields are stored under the paths above.
  Credential-like keys are rejected.
- `adminSaveAnnouncement({ id, create, fields, adminEmail })` and
  `adminDeleteAnnouncement({ id, adminEmail })`: require
  `app.announcements.manage`. Announcement fields are allowlisted and writes
  are audited.
- `adminWriteAuditEntry({ adminEmail, action, target, before, after, note })`:
  requires `admins.activity.view`; submitted email is never trusted and event
  details are marked as client-reported.
- `adminSetFeatureLock({ featureKey, locked, reason, message, adminEmail })`:
  requires `app.features.manage`; lock reasons are `development`,
  `unavailable`, `maintenance`, or `restricted`.
- `adminUpdateDiagnosticStatus({ reportId, signature, status,
  statusHistoryJson, note, adminEmail })`,
  `adminSaveDiagnosticDiagnosis({ reportId, aiDiagnosisJson })`, and
  `adminSendDiagnosticSupportMessage({ messageId, userId, reportId, title,
  message, channel, adminEmail })` require `content.reports.manage`. Status
  updates verify a stored report signature when present; support messages are
  persisted at `/diagnostics/support_messages/{messageId}` and delivered through the in-app server
  notification path. `channel` is retained as metadata; no external email or
  push provider is configured by these functions.
- `submitDiagnosticReport({ report })` is authenticated and self-only; the
  report contains `userId` and `signature` and may include `reportId` or an
  `idempotencyKey`. Anonymous submissions are not enabled. It creates the
  report and updates its signature group atomically, returning
  `{ reportId, signature, submitted, duplicate }`.

All these callables return a non-empty object. Client RTDB rules deny direct
writes to wallet, usage, transaction, audit, admin, diagnostics, and risk
records, and deny direct reads of `/userRiskProfiles`; only the callable
exposes the whitelisted risk summary from `/riskSignals`.
