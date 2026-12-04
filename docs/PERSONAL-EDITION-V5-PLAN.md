# My Finance Personal Edition V5 — Build Plan

## Goal
A private Android APK for one owner, usable on multiple Android phones with Google sign-in and cloud sync. This is not the public multi-user product yet.

## Existing app baseline
- The current `main` branch remains unchanged.
- The existing V4 app is a GitHub Pages PWA.
- Its records are stored in browser `localStorage`; it is not a native APK and cannot read Android SMS.
- V5 work is isolated on branch `personal-edition-v5`.

## V5 scope
1. Native Android app (Kotlin).
2. Google account sign-in; only the owner's allowlisted Gmail account can access the private finance data.
3. Cloud sync of structured finance records between the owner's devices.
4. Explicit Android SMS permission, granted by the user at runtime.
5. On-device SMS parsing for bank, UPI, card, loan-disbursal, EMI and balance/outstanding messages.
6. Review queue before importing uncertain transactions; duplicate detection.
7. Loan register: lender, loan type, sanctioned/disbursed amount, EMI, tenure, interest, paid principal, outstanding, next due date.
8. Credit-card register and statement/payment tracking.
9. Dashboard, income/expense, accounts, loans, EMI calendar, investments, assets, reports and export.
10. Keep V4 data import/export available during migration.

## Privacy and safety requirements
- Do not upload the SMS inbox or raw SMS body to cloud.
- Parse messages locally; sync only normalized finance entries and the minimum source metadata needed for deduplication/audit.
- Exclude OTP, authentication, promotional and personal messages.
- Never initiate payments or send SMS.
- Never treat a loan amount or balance inferred from one message as authoritative without a review/confirmation flow.
- Store only masked account/card identifiers; never collect PIN, CVV, passwords or OTPs.
- Encrypt traffic; enforce per-user database access rules; provide sign-out and data export/delete.
- SMS access requires a clear in-app explanation and Android runtime permission. Google Play distribution has additional restricted-permission review; sideload APK is the initial target.

## Cloud architecture
- Firebase Authentication with Google sign-in.
- Cloud Firestore, with records scoped to the authenticated UID.
- Firebase configuration and OAuth client setup must be supplied by the owner before a real signed APK can be built.
- Restrict sign-in to the owner's confirmed Gmail address until the owner explicitly chooses otherwise.

## Release gates
1. Owner confirms the exact Google account to allowlist.
2. Owner creates/chooses a Firebase project and supplies its Android app configuration (`google-services.json`) through a private, secure route; do not commit secrets to a public repository.
3. Implement native Android shell, sign-in, Firestore rules and SMS permission/parser.
4. Test with sample/redacted SMS and validate duplicates, reversals, refunds, transfers, card payments and EMI classifications.
5. Build a debug APK for owner testing; then a signed release APK after validation.
6. Confirm cloud sync and restore on a second Android device before declaring complete.

## Current status
- Branch created: `personal-edition-v5`.
- No APK has been built or deployed yet.
- No Gmail inbox access is required; Gmail identity is for sign-in only. SMS access is a separate Android permission.
