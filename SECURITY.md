# MorBil Security Policy

## Supported versions

Security reports should identify the affected release, commit, Android version, and deployment environment where known. The current development branch is `main`. No formal support or patch lifecycle is promised until the Owner publishes one.

## Reporting a vulnerability

**Do not report exploitable vulnerabilities in public GitHub issues, discussions, pull requests, or social media.**

Use GitHub's **Report a vulnerability** / private vulnerability reporting feature for this repository, if enabled. If that feature is unavailable, contact:

- Security contact: [SECURITY CONTACT EMAIL — OWNER TO CONFIGURE]

Do not invent or guess a contact address. The repository Owner must configure a monitored security contact and enable private vulnerability reporting in GitHub repository settings.

Please include:
- a concise description and impact;
- affected commit, release, component, and environment;
- reproducible steps or a minimal proof of concept;
- relevant logs with passwords, access tokens, API keys, personal data, and other secrets removed; and
- any suggested mitigation.

Allow the Owner a reasonable opportunity to investigate and remediate before public disclosure. Do not access, alter, or exfiltrate other users' data; disrupt production services; or perform testing beyond what is necessary to demonstrate the issue. Good-faith reports are appreciated. No bug-bounty payment or legal safe-harbour is promised by this policy.

## Response expectations

The Owner should acknowledge a report within 5 business days, provide an initial triage assessment when practical, coordinate a remediation and disclosure timeline with the reporter, and notify affected users when warranted. These are operational targets, not a guarantee.

## Security controls observed in the repository

The following is a source-level review of the repository state on 2026-12-08, not a penetration test or a review of live Supabase project settings:

- Android authentication uses Supabase Auth. The reviewed client code does not persist account passwords; session material is encrypted using Android Keystore-backed AES-GCM before DataStore persistence.
- The Android client uses the Supabase publishable/anon key with the user's access token. A publishable key is expected to be present in a client application; it is not a substitute for database Row Level Security.
- The checked-in SQL schema enables RLS on the application and security tables reviewed. Owner-scoped policies protect profiles, RSVPs, gatherings, notes, security state, sessions, and activity. Sensitive OTP, TOTP, recovery-code, and rate-limit tables revoke access from `public`, `anon`, and `authenticated` and grant access to `service_role`.
- The reviewed storage setup creates a private `morbil-profile-media` bucket with per-user folder policies and a 5 MiB file-size limit plus image MIME-type allow-list.
- The `morbil-security` Edge Function is configured with `verify_jwt = false`; the function performs its own bearer-token validation for authenticated actions. This makes its internal authorization checks security-critical.
- The Android client uses parameterized HTTP/PostgREST requests. No client-side raw SQL execution was identified in the reviewed paths. SQL functions reviewed use typed parameters; security-definer functions generally pin their search path and explicitly restrict execution where sensitive.
- A repository-only review cannot verify live RLS state, Auth provider settings, deployed Edge Function secrets, bucket policies, production logs, or the effective permissions of the deployed database.

## Findings and required follow-up

The following items remain open and require owner/operator action or deeper testing:

1. **Committed environment example contained live project identifiers.** The previous `.env.example` contained the project's Supabase URL and publishable client key. These are not service-role credentials, but the example has been changed to placeholders. Treat the publishable key as public by design; rely on RLS and rotate it only if there is evidence of misuse or the project requires key replacement.
2. **Separate cryptographic secrets are not enforced by the current Edge Function source.** `OTP_PEPPER` and `TOTP_ENCRYPTION_KEY` fall back to `SUPABASE_SERVICE_ROLE_KEY`. Configure independent, high-entropy values as Supabase Edge Function secrets. Before changing `TOTP_ENCRYPTION_KEY` on a live deployment, plan a migration for any existing encrypted TOTP secrets; changing it without migration can make existing authenticator enrolments unreadable.
3. **Wildcard CORS.** The Edge Function currently returns `Access-Control-Allow-Origin: *`. This is broad for a browser-facing endpoint. It is less relevant to the current native Android client, but must be restricted to exact trusted origins before any browser/web client uses the function.
4. **Public health action.** The Edge Function's `health` action is reachable without a user JWT and returns provider readiness and sender-validation information. It does not return provider credentials, but the Owner should decide whether this operational information should remain public.
5. **Error detail exposure.** Some client-side PostgREST error handling surfaces server-provided messages. Review production error responses to ensure database names, schema details, provider responses, and personal data are not returned to end users.
6. **Android backup configuration.** The manifest enables backup and references sample backup rules. Review the effective Android cloud-backup and device-transfer rules for DataStore/session material before release. Do not disable backup or alter data migration behavior without testing the app's intended restore experience.
7. **Gathering membership authorization.** The SQL policies allow a gathering host to update a gathering row. Perform adversarial tests to confirm the host cannot use updates to add unauthorized members or manipulate `member_uids` in a way that grants unintended access to gathering notes or private data.
8. **Rate-limit trust boundary.** Edge Function rate-limit keys use request IP headers. Verify that the deployed Supabase gateway overwrites/normalizes these headers and that clients cannot spoof the address used for abuse controls.
9. **Live configuration and dependency status unverified.** Confirm Supabase Auth email/password and email-confirmation settings, production RLS, storage policies, Edge Function deployment/secrets, and run dependency/security scanning against the resolved Gradle dependency graph. Dependabot is configured here but has not yet produced or verified alerts.

No service-role key or email-provider credential was found in the specific source/configuration files inspected for this review. This is not a guarantee that no secret exists elsewhere in the repository or its Git history. Run GitHub secret scanning and a full-history secret scan. If any privileged credential was ever committed, revoke/rotate it immediately; deleting it from the latest tree does not make it safe.

## Supabase secret configuration

Keep the following values in Supabase Edge Function Secrets / the Supabase dashboard only. Never put them in Android `.env`, Gradle BuildConfig, source control, client logs, or app resources:

- `SUPABASE_URL` — project URL (not a privileged secret, but configure server-side).
- `SUPABASE_SERVICE_ROLE_KEY` — privileged server-only key; never expose to the Android app.
- `OTP_PEPPER` — independent high-entropy secret.
- `TOTP_ENCRYPTION_KEY` — independent high-entropy encryption key; manage rotation with a data migration.
- The selected email provider credential, e.g. `RESEND_API_KEY`, `BREVO_API_KEY`, `SENDGRID_API_KEY`, `POSTMARK_SERVER_TOKEN`, or `MAILGUN_API_KEY`.
- `MORBIL_FROM_EMAIL`, `MORBIL_VERIFIED_DOMAIN`, and optional `MORBIL_REPLY_TO` / `MORBIL_LOGO_URL` as applicable.

Use the Supabase Dashboard's Edge Function Secrets settings or the Supabase CLI's `supabase secrets set NAME=VALUE` workflow. Enter real values only in the trusted secret manager, never in this repository.

## Release checklist

- [ ] Enable GitHub private vulnerability reporting and configure a monitored security contact.
- [ ] Enable GitHub secret scanning and push protection where available; scan current files and full Git history.
- [ ] Confirm the Supabase service-role key is used only by the deployed Edge Function/server.
- [ ] Configure independent `OTP_PEPPER` and `TOTP_ENCRYPTION_KEY` values and plan safe TOTP-key rotation.
- [ ] Verify RLS and storage policies against the live Supabase project using separate test accounts.
- [ ] Test Edge Function authorization for every action, including invalid, expired, revoked, and cross-user sessions.
- [ ] Restrict CORS if a browser client is introduced; decide whether the health action should be public.
- [ ] Review Android backup/restore behavior for session data.
- [ ] Run Gradle dependency checks and review Dependabot alerts before release.
- [ ] Complete owner/contact/legal placeholders in the proprietary notices.
