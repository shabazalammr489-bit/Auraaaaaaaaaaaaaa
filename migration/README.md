# Firestore to Realtime Database cutover

The Android source audit found Firestore use in the token wallet, cloud profile/usage/admin repository, diagnostic reporting, feature locks, flash routing, and authentication/profile synchronization. Cloud Functions used Admin Firestore for owner/admin records, permissions, approvals, rate limits, and audit events. The app also declared the Android Firestore SDK, Firestore rules/indexes, and Firebase deployment configuration. Privacy text and admin UI copy described Firestore-backed behavior.

The migration utility recursively visits every Firestore collection, document, and subcollection. It writes an immutable source snapshot and SHA-256 marker under `/firestoreArchive` and `/migration/firestoreToRtdb/v1`, and maps known application records to RTDB paths (including `/users/{uid}`, `/users/{uid}/wallet`, `/users/{uid}/usage/{date}`, `/tokenTransactions`, `/userNotifications/{uid}/items`, `/diagnostics/reports`, and migrated admin/config paths). RTDB-forbidden object keys are encoded with the `__rtdb_b64__` + base64url convention. The utility never deletes or modifies Firestore records.

The canonical paths and wallet field set come from
[`../contract/firebase-rtdb-contract.json`](../contract/firebase-rtdb-contract.json),
which is also consumed by the Functions wallet implementation and Android
contract generator. This prevents migration mapping from maintaining a separate
wallet schema.

## Migration and verification

1. Make and retain a Firestore export/backup. Pause app and admin writes for the cutover window so records cannot change while the collection scan is in progress.
2. Provide an application-default service account with Firestore read and RTDB read/write permissions using `GOOGLE_APPLICATION_CREDENTIALS`. Do not put credentials in the repository. Install the existing Functions dependencies with `npm ci --prefix functions`.
3. Run the migration against a staging Firebase project first. The default target is `aura-harness-447b6` and `https://aura-harness-447b6-default-rtdb.firebaseio.com`; set both `FIREBASE_PROJECT_ID` and `FIREBASE_DATABASE_URL` when selecting another project. Then run:

   ```sh
   node migration/firestore-to-rtdb.js
   node migration/firestore-to-rtdb.js --verify-only
   ```

4. Do not cut over if verification reports mismatches. While writes remain paused and before deploying the RTDB-only client, rerun with `--refresh-changed` to reconcile changed source records, then verify again. Do not use that option after RTDB has become authoritative because Firestore values would take precedence for overlapping fields.
5. Deploy the RTDB rules and Cloud Functions, then release the Android build:

   ```sh
   firebase deploy --only database,functions --project aura-harness-447b6
   ./gradlew :app:assembleDebug
   ```

   The production APK can be built with `./gradlew :app:assembleRelease` when the configured release signing and native toolchain are available.
6. Keep Firestore data, exports, rules, and indexes until application behavior, balances, transactions, usage history, admin access, and migration hashes have been independently verified. Do not remove Firestore data as part of this script.

The offline mapping and migration-idempotency tests can be run with
`node --test migration/test/firestore-to-rtdb.test.js`. The migration itself
requires live Firebase credentials and was not run as part of source
preparation.

## Rollback

Keep the original source archive, Firestore export, and the previous application/Functions release until the RTDB cutover is accepted. If rollback is needed before any RTDB-only writes, pause writes and redeploy the previous app and Functions release; Firestore remains intact. If RTDB-only writes have occurred, first enable maintenance mode and stop clients from changing data, export the current RTDB, and reconcile all changed profiles, wallet balances, token transactions, usage, notifications, and admin records back into Firestore before deploying the old release. Never switch clients back to Firestore based only on the pre-migration snapshot: that would omit post-cutover changes. Retain the RTDB export and both database copies until reconciliation is checked.
