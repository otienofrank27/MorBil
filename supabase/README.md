# MorBil Supabase Backend, Zero-Trust RLS & Branded Email OTP Setup

> **Development Mode Note:** In development mode, MorBil keeps all existing Supabase Auth + local DataStore fallback behavior active when `schema.sql` and the `morbil-security` Edge Function have not yet been deployed. Deploy the SQL schema and Edge Function below once application development is finished.

## 1. Run Database Schema, Indexes, Atomic OTP RPCs & RLS Policies
Open your Supabase project's **SQL Editor** and run `supabase/schema.sql`. This creates (idempotently):
- **Security State & Audit**: `user_security_state`, `user_sessions`, `login_activity` (user-scoped read-only RLS, column-level protection on `session_token_hash`)
- **Backend-Only Secrets & Challenges**: `email_otp_challenges` (purpose-scoped: `'EMAIL_VERIFY'` | `'PASSWORD_RESET'`), `user_totp_secrets`, `user_recovery_codes`, `security_rate_limits` (locked strictly to `service_role` only — never accessible to mobile/anon clients)
- **Atomic RPCs**: `sec_lookup_unverified_user`, `sec_lookup_user_for_recovery`, `sec_issue_email_otp`, and `sec_rollback_email_otp` (`service_role` only) for single-roundtrip OTP issuance without race conditions
- **App Domain Tables & Storage**: `profiles` (including banner/notification/location preference columns), `event_rsvps`, `gatherings`, `gathering_notes`, and private `morbil-profile-media` storage policies — all gated by `public.has_verified_morbil_session()` until Email OTP + Mandatory 2FA verification succeeds
- **Indexes & Triggers**: Query indexes on sessions, activity logs, OTP expiration/purpose, RSVPs, gatherings GIN `member_uids`, case-insensitive usernames, plus automatic `set_updated_at()` triggers

## 2. Authenticate Your MorBil Sending Domain (SPF, DKIM & DMARC)
All verification and password-recovery emails are sent strictly as **6-digit OTP codes** (never links) with the sender display name **MorBil** from a domain you own. Never spoof third-party domains or send from free webmail addresses.

1. In your transactional email provider (**Resend**, **Brevo**, **SendGrid**, **Postmark**, or **Mailgun**), register a dedicated sending domain or subdomain you own (for example, `mail.morbil.com` or `morbil.com`).
2. Add the provider's **DKIM**, **SPF**, and **DMARC** DNS records at your DNS provider:
   - **DMARC (`TXT` record on `_dmarc.yourdomain`)**:
     ```text
     v=DMARC1; p=quarantine; rua=mailto:dmarc@yourdomain; adkim=s; aspf=s; pct=100
     ```
3. Verify the DNS records in your provider dashboard until status shows **Verified**.

## 3. Configure Supabase Edge Function Secrets (Server-Only)
Use `supabase/functions/.env.example` as your secret reference (never place these keys in the root `.env`, `.env.example`, or Android `BuildConfig`):

```bash
supabase secrets set \
  RESEND_API_KEY=re_xxxxxxxxxxxxx \
  MORBIL_FROM_EMAIL="no-reply@mail.yourdomain.com" \
  MORBIL_VERIFIED_DOMAIN="mail.yourdomain.com" \
  MORBIL_REPLY_TO="support@mail.yourdomain.com" \
  TOTP_ENCRYPTION_KEY="$(openssl rand -hex 32)" \
  OTP_PEPPER="$(openssl rand -hex 32)"
```

Supported email provider secrets (set at least one; multiple keys enable automatic failover in `emailDelivery.ts`):
- `RESEND_API_KEY` (Resend)
- `BREVO_API_KEY` (Brevo)
- `SENDGRID_API_KEY` (SendGrid)
- `POSTMARK_SERVER_TOKEN` (Postmark)
- `MAILGUN_API_KEY` + `MAILGUN_DOMAIN` (Mailgun)
- Optional: `EMAIL_PROVIDER` (`auto`, `resend`, `brevo`, `sendgrid`, `postmark`, `mailgun`), `MORBIL_REPLY_TO`, `MORBIL_LOGO_URL`

## 4. Deploy the Security Edge Function (When Ready After Development)

`supabase/config.toml` pre-configures `[functions.morbil-security] verify_jwt = false` so pre-auth flows (`register_and_send_otp`, `send_email_otp`, `verify_email_otp`, `request_password_recovery`, `complete_password_recovery`) work while all authenticated routes validate JWTs inside `index.ts`:

```bash
supabase functions deploy morbil-security --no-verify-jwt
```

Optional post-deploy smoke check:
```bash
curl -X POST https://<your-project-ref>.supabase.co/functions/v1/morbil-security \
  -H "Content-Type: application/json" \
  -d '{"action":"health"}'
```

## 5. Supabase Auth Provider Settings (OTP Code Only, No Confirmation Link)
Because MorBil's `morbil-security` Edge Function creates new accounts via `register_and_send_otp` (`admin.auth.admin.createUser` with `email_confirm: false`) and handles both email verification and password recovery via 6-digit OTPs, users receive **only** branded MorBil 6-digit OTP codes and never generic confirmation links.
If you also configure native Supabase Auth fallback templates, set **Custom SMTP** under **Authentication -> Emails -> SMTP Settings** with sender name `MorBil` and your verified domain, and use `supabase/email_templates/morbil_otp_verification.html` (`{{ .Token }}`).
