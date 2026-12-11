# My Finance Personal — Cloudflare API

This is an isolated backend for the existing app. It does not change the Android app or its Google Drive backup.

## Required Worker secrets / variables

Set these in Cloudflare Worker > Settings > Variables and Secrets:

- `GOOGLE_CLIENT_ID` — the OAuth **Web application client ID** used as the audience of Google ID tokens.
- `SESSION_SECRET` — a randomly generated secret of at least 32 bytes. Store as a secret, never commit it.
- `ALLOWED_ORIGINS` — comma-separated exact browser origins allowed to call the API (for example, the deployed website origin). Leave unset only while testing non-browser endpoints; browser calls will be rejected until configured.

## Endpoints

- `GET /health` — service health check.
- `POST /auth/google` — verifies a Google ID token with Google, creates/updates the account, initializes a 90-day trial once, and returns a 12-hour signed bearer session.
- `GET /api/me` — authenticated account and entitlement summary.
- `GET /api/data` — authenticated user's finance data.
- `PUT /api/data` — version-checked update of authenticated user's finance data.

The user ID is always taken from the verified signed session, never from request JSON. Data writes use optimistic version checks to avoid silently overwriting another device's changes.

## Important launch limitations

- Configure a Google OAuth Web client ID before enabling sign-in. The existing Android Drive sign-in is not an ID-token login and must not be treated as one.
- Android must request an ID token using the same Web client ID before it can use `/auth/google`.
- Website login UI and sync integration are not yet wired into the existing app.
- Payment provider verification and Google Play Billing are not implemented. Do not mark a paid subscription active from client input.
- The 90-day trial is created once per Google subject; production abuse prevention and subscription entitlement policy still need review.
- Add account deletion, rate limiting, security monitoring, privacy policy, and legal disclosures before public launch.
