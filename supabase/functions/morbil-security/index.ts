// MorBil Supabase Edge Function: Email OTP, TOTP 2FA, Recovery Codes, Device Sessions & Security Controls
// Deploy with: supabase functions deploy morbil-security --no-verify-jwt
// (JWT authentication is verified inside this function for all authenticated endpoints.)

import { createClient, type SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2";
import {
  buildBrandedOtpEmail,
  type OtpEmailPurpose,
  validateMorBilSenderIdentity,
} from "./emailTemplate.ts";
import {
  dispatchOtpEmailWithFailover,
  type EmailDeliveryResult,
  type EmailProviderConfig,
  resolveConfiguredProviders,
} from "./emailDelivery.ts";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const OTP_PEPPER = Deno.env.get("OTP_PEPPER") ?? SUPABASE_SERVICE_ROLE_KEY;
const TOTP_ENCRYPTION_KEY = Deno.env.get("TOTP_ENCRYPTION_KEY") ?? SUPABASE_SERVICE_ROLE_KEY;
const EMAIL_PROVIDER = Deno.env.get("EMAIL_PROVIDER") ?? "auto";
const RESEND_API_KEY = Deno.env.get("RESEND_API_KEY") ?? "";
const BREVO_API_KEY = Deno.env.get("BREVO_API_KEY") ?? "";
const SENDGRID_API_KEY = Deno.env.get("SENDGRID_API_KEY") ?? "";
const POSTMARK_SERVER_TOKEN = Deno.env.get("POSTMARK_SERVER_TOKEN") ?? "";
const MAILGUN_API_KEY = Deno.env.get("MAILGUN_API_KEY") ?? "";
const MAILGUN_DOMAIN = Deno.env.get("MAILGUN_DOMAIN") ?? "";
const MORBIL_FROM_EMAIL = Deno.env.get("MORBIL_FROM_EMAIL") ?? "";
const MORBIL_VERIFIED_DOMAIN = Deno.env.get("MORBIL_VERIFIED_DOMAIN") ?? "";
const MORBIL_REPLY_TO = Deno.env.get("MORBIL_REPLY_TO") ?? "";
const MORBIL_LOGO_URL = Deno.env.get("MORBIL_LOGO_URL") ?? "";
const ALLOW_SANDBOX_SENDER = (Deno.env.get("ALLOW_SANDBOX_SENDER") ?? "").toLowerCase() === "true";

function buildEmailProviderConfig(): EmailProviderConfig {
  return {
    preferredProvider: EMAIL_PROVIDER,
    fromEmail: MORBIL_FROM_EMAIL,
    verifiedDomain: MORBIL_VERIFIED_DOMAIN,
    replyTo: MORBIL_REPLY_TO,
    allowSandboxSender: ALLOW_SANDBOX_SENDER,
    resendApiKey: RESEND_API_KEY,
    brevoApiKey: BREVO_API_KEY,
    sendgridApiKey: SENDGRID_API_KEY,
    postmarkServerToken: POSTMARK_SERVER_TOKEN,
    mailgunApiKey: MAILGUN_API_KEY,
    mailgunDomain: MAILGUN_DOMAIN,
  };
}

const OTP_EXPIRY_SECONDS = 600; // 10 minutes
const OTP_COOLDOWN_SECONDS = 60;
const OTP_MAX_SENDS_PER_HOUR = 6;
const OTP_MAX_ATTEMPTS = 5;
const TWOFA_MAX_ATTEMPTS = 5;
const LOCKOUT_MINUTES = 15;

const BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
const RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

const CORS_HEADERS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-morbil-session",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function jsonResponse(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
    },
  });
}

function getClientIpPrefix(req: Request): string {
  const fwd = req.headers.get("x-forwarded-for") ?? req.headers.get("cf-connecting-ip") ?? "";
  const firstIp = fwd.split(",")[0]?.trim() ?? "";
  if (!firstIp) return "unknown";
  if (firstIp.includes(".")) {
    const parts = firstIp.split(".");
    return parts.length === 4 ? `${parts[0]}.${parts[1]}.${parts[2]}.0/24` : "ipv4";
  }
  if (firstIp.includes(":")) {
    return `${firstIp.split(":").slice(0, 3).join(":")}::/48`;
  }
  return "unknown";
}

function bytesToHex(bytes: Uint8Array): string {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

function hexToBytes(hex: string): Uint8Array {
  const bytes = new Uint8Array(hex.length / 2);
  for (let i = 0; i < bytes.length; i++) {
    bytes[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return bytes;
}

async function sha256Hex(input: string): Promise<string> {
  const data = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return bytesToHex(new Uint8Array(digest));
}

function timingSafeEqualHex(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

function generateSecure6DigitOtp(): string {
  const limit = Math.floor(0xffffffff / 1_000_000) * 1_000_000;
  const buf = new Uint32Array(1);
  while (true) {
    crypto.getRandomValues(buf);
    if (buf[0] < limit) {
      return (buf[0] % 1_000_000).toString().padStart(6, "0");
    }
  }
}

function generateRandomToken(byteLength = 32): string {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return btoa(String.fromCharCode(...bytes))
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");
}

function encodeBase32(bytes: Uint8Array): string {
  let bits = 0;
  let value = 0;
  let output = "";
  for (const byte of bytes) {
    value = (value << 8) | byte;
    bits += 8;
    while (bits >= 5) {
      output += BASE32_ALPHABET[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  if (bits > 0) {
    output += BASE32_ALPHABET[(value << (5 - bits)) & 31];
  }
  return output;
}

function decodeBase32(input: string): Uint8Array {
  const clean = input.toUpperCase().replace(/[^A-Z2-7]/g, "");
  let bits = 0;
  let value = 0;
  const bytes: number[] = [];
  for (const ch of clean) {
    const idx = BASE32_ALPHABET.indexOf(ch);
    if (idx === -1) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      bytes.push((value >>> (bits - 8)) & 255);
      bits -= 8;
    }
  }
  return new Uint8Array(bytes);
}

async function deriveAesKey(): Promise<CryptoKey> {
  const raw = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(TOTP_ENCRYPTION_KEY),
  );
  return crypto.subtle.importKey("raw", raw, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
}

async function encryptSecret(plainText: string): Promise<string> {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await deriveAesKey();
  const cipherBuf = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv },
    key,
    new TextEncoder().encode(plainText),
  );
  return `${bytesToHex(iv)}.${bytesToHex(new Uint8Array(cipherBuf))}`;
}

async function decryptSecret(stored: string): Promise<string> {
  const [ivHex, cipherHex] = stored.split(".");
  if (!ivHex || !cipherHex) throw new Error("Corrupted TOTP cipher payload.");
  const key = await deriveAesKey();
  const plainBuf = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: hexToBytes(ivHex) },
    key,
    hexToBytes(cipherHex),
  );
  return new TextDecoder().decode(plainBuf);
}

async function computeHotp(secretBytes: Uint8Array, counter: number): Promise<string> {
  const counterBuf = new ArrayBuffer(8);
  const view = new DataView(counterBuf);
  const high = Math.floor(counter / 0x1_0000_0000);
  const low = counter >>> 0;
  view.setUint32(0, high, false);
  view.setUint32(4, low, false);

  const key = await crypto.subtle.importKey(
    "raw",
    secretBytes,
    { name: "HMAC", hash: "SHA-1" },
    false,
    ["sign"],
  );
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, counterBuf));
  const offset = sig[sig.length - 1] & 0x0f;
  const binCode =
    ((sig[offset] & 0x7f) << 24) |
    ((sig[offset + 1] & 0xff) << 16) |
    ((sig[offset + 2] & 0xff) << 8) |
    (sig[offset + 3] & 0xff);
  return (binCode % 1_000_000).toString().padStart(6, "0");
}

async function verifyTotpWithReplayGuard(
  base32Secret: string,
  code: string,
  lastUsedStep: number,
): Promise<{ valid: boolean; matchedStep: number }> {
  if (!/^\d{6}$/.test(code)) return { valid: false, matchedStep: 0 };
  const secretBytes = decodeBase32(base32Secret);
  const currentStep = Math.floor(Date.now() / 1000 / 30);

  for (const delta of [-1, 0, 1]) {
    const candidateStep = currentStep + delta;
    if (candidateStep <= lastUsedStep) continue;
    const expected = await computeHotp(secretBytes, candidateStep);
    if (timingSafeEqualHex(expected, code)) {
      return { valid: true, matchedStep: candidateStep };
    }
  }
  return { valid: false, matchedStep: 0 };
}

function generateRecoveryCodes(count = 10): string[] {
  const alphabetLen = RECOVERY_ALPHABET.length;
  const maxByte = Math.floor(256 / alphabetLen) * alphabetLen;
  const codes: string[] = [];
  const oneByte = new Uint8Array(1);

  for (let c = 0; c < count; c++) {
    let raw = "";
    while (raw.length < 8) {
      crypto.getRandomValues(oneByte);
      if (oneByte[0] < maxByte) {
        raw += RECOVERY_ALPHABET[oneByte[0] % alphabetLen];
      }
    }
    codes.push(`${raw.slice(0, 4)}-${raw.slice(4, 8)}`);
  }
  return codes;
}

function normalizeRecoveryCode(raw: string): string {
  return raw.toUpperCase().replace(/[^A-Z0-9]/g, "");
}

async function resolveRecipientName(
  admin: SupabaseClient,
  userId: string,
  metadata: Record<string, unknown>,
): Promise<string | null> {
  const fromMeta = [metadata.full_name, metadata.display_name, metadata.name]
    .find((v): v is string => typeof v === "string" && v.trim().length > 0);
  if (fromMeta) return fromMeta;

  const { data: profile } = await admin
    .from("profiles")
    .select("full_name, display_name")
    .eq("id", userId)
    .maybeSingle();

  if (profile) {
    const fromProfile = (profile.full_name || profile.display_name || "").trim();
    if (fromProfile) return fromProfile;
  }
  return null;
}

async function computeOtpHash(userId: string, otpCode: string, purpose: OtpEmailPurpose): Promise<string> {
  if (purpose === "PASSWORD_RESET") {
    return await sha256Hex(`${userId}:PASSWORD_RESET:${otpCode}:${OTP_PEPPER}`);
  }
  return await sha256Hex(`${userId}:${otpCode}:${OTP_PEPPER}`);
}

async function sendOtpEmail(params: {
  recipientEmail: string;
  recipientName: string | null;
  otpCode: string;
  expiresAtIso: string;
  purpose?: OtpEmailPurpose;
}): Promise<EmailDeliveryResult> {
  const emailContent = buildBrandedOtpEmail({
    recipientName: params.recipientName,
    otpCode: params.otpCode,
    expiryMinutes: OTP_EXPIRY_SECONDS / 60,
    expiresAtIso: params.expiresAtIso,
    logoUrl: MORBIL_LOGO_URL,
    purpose: params.purpose,
  });

  return await dispatchOtpEmailWithFailover({
    cfg: buildEmailProviderConfig(),
    recipientEmail: params.recipientEmail,
    content: emailContent,
  });
}

function mapEmailDeliveryErrorMessage(code: string): string {
  switch (code) {
    case "EMAIL_DELIVERY_NOT_CONFIGURED":
      return "Email delivery service is not configured yet. Set RESEND_API_KEY, BREVO_API_KEY, SENDGRID_API_KEY, POSTMARK_SERVER_TOKEN, or MAILGUN_API_KEY in Supabase Edge Function Secrets.";
    case "SENDER_IDENTITY_NOT_CONFIGURED":
    case "SENDER_IDENTITY_INVALID":
    case "SENDER_DOMAIN_UNVERIFIED":
    case "SENDER_DOMAIN_MISMATCH":
    case "SENDER_DOMAIN_UNVERIFIED_AT_PROVIDER":
      return "Verified MorBil sending domain is not configured. Set MORBIL_FROM_EMAIL to a verified address on your MorBil domain with SPF, DKIM, and DMARC.";
    case "EMAIL_PROVIDER_AUTH_FAILED":
      return "Email API credentials were rejected by the provider. Check your Edge Function API key secret.";
    case "EMAIL_PROVIDER_RATE_LIMITED":
      return "Email delivery provider is temporarily busy. Please tap Resend Code in a moment.";
    case "EMAIL_DELIVERY_TIMEOUT":
      return "Email delivery provider took too long to respond. Please tap Resend Code to try again.";
    default:
      return "Failed to deliver verification email. Please check your address and try again.";
  }
}

async function issueAndDispatchEmailOtp(params: {
  admin: SupabaseClient;
  userId: string;
  userEmail: string;
  userMetadata: Record<string, unknown>;
  purpose?: OtpEmailPurpose;
  alreadyVerifiedHint?: boolean;
  otpLockedUntilHint?: string | null;
}): Promise<{ ok: true; delivery: EmailDeliveryResult } | { ok: false; status: number; body: Record<string, unknown> }> {
  const { admin, userId, userEmail, userMetadata } = params;
  const purpose: OtpEmailPurpose = params.purpose === "PASSWORD_RESET" ? "PASSWORD_RESET" : "EMAIL_VERIFY";

  if (purpose === "EMAIL_VERIFY" && params.alreadyVerifiedHint) {
    return { ok: false, status: 409, body: { error: "Email is already verified." } };
  }
  if (params.otpLockedUntilHint && new Date(params.otpLockedUntilHint).getTime() > Date.now()) {
    const secs = Math.ceil((new Date(params.otpLockedUntilHint).getTime() - Date.now()) / 1000);
    return {
      ok: false,
      status: 429,
      body: {
        error: `Too many failed verification attempts. Try again in ${Math.ceil(secs / 60)} minute(s).`,
        retry_after_seconds: secs,
      },
    };
  }

  const otpCode = generateSecure6DigitOtp();
  const otpHash = await computeOtpHash(userId, otpCode, purpose);
  const now = new Date();
  let challengeId: string | null = null;
  let expiresAtIso = new Date(now.getTime() + OTP_EXPIRY_SECONDS * 1000).toISOString();
  let recipientName: string | null = null;
  let usedAtomicRpc = false;

  const { data: rpcRows, error: rpcError } = await admin.rpc("sec_issue_email_otp", {
    p_user_id: userId,
    p_email: userEmail,
    p_otp_hash: otpHash,
    p_max_attempts: OTP_MAX_ATTEMPTS,
    p_expiry_seconds: OTP_EXPIRY_SECONDS,
    p_cooldown_seconds: OTP_COOLDOWN_SECONDS,
    p_max_sends_per_hour: OTP_MAX_SENDS_PER_HOUR,
    p_purpose: purpose,
  });

  if (!rpcError && rpcRows) {
    usedAtomicRpc = true;
    const row = Array.isArray(rpcRows) ? rpcRows[0] : rpcRows;
    if (!row || row.status !== "OK") {
      const status = row?.status ?? "";
      const retry = Number(row?.retry_after_seconds ?? 60);
      if (status === "ALREADY_VERIFIED") {
        return { ok: false, status: 409, body: { error: "Email is already verified." } };
      }
      if (status === "OTP_LOCKED") {
        return {
          ok: false,
          status: 429,
          body: {
            error: `Too many failed verification attempts. Try again in ${Math.ceil(retry / 60)} minute(s).`,
            retry_after_seconds: retry,
          },
        };
      }
      if (status === "COOLDOWN") {
        return {
          ok: false,
          status: 429,
          body: { error: `Please wait ${retry}s before requesting another code.`, retry_after_seconds: retry },
        };
      }
      return {
        ok: false,
        status: 429,
        body: { error: "Hourly verification email limit reached. Please try again shortly.", retry_after_seconds: retry },
      };
    }
    challengeId = row.challenge_id ?? null;
    recipientName = row.recipient_name ?? null;
    if (row.expires_at) expiresAtIso = new Date(row.expires_at).toISOString();
  } else {
    // Fallback if SQL schema has not yet been re-run with sec_issue_email_otp
    const state = await ensureSecurityState(admin, userId);
    if (purpose === "EMAIL_VERIFY" && state.email_verified) {
      return { ok: false, status: 409, body: { error: "Email is already verified." } };
    }
    const lockedUntilVal = purpose === "PASSWORD_RESET" ? state.recovery_locked_until : state.otp_locked_until;
    if (lockedUntilVal && new Date(lockedUntilVal).getTime() > now.getTime()) {
      const secs = Math.ceil((new Date(lockedUntilVal).getTime() - now.getTime()) / 1000);
      return {
        ok: false,
        status: 429,
        body: {
          error: `Too many failed verification attempts. Try again in ${Math.ceil(secs / 60)} minute(s).`,
          retry_after_seconds: secs,
        },
      };
    }

    const rateKey = `${purpose === "PASSWORD_RESET" ? "pw_reset_send" : "otp_send"}:${userId}`;
    const [lastChallengeRes, rateRowRes, resolvedName] = await Promise.all([
      admin
        .from("email_otp_challenges")
        .select("created_at")
        .eq("user_id", userId)
        .eq("purpose", purpose)
        .order("created_at", { ascending: false })
        .limit(1)
        .maybeSingle(),
      admin
        .from("security_rate_limits")
        .select("*")
        .eq("rate_key", rateKey)
        .maybeSingle(),
      resolveRecipientName(admin, userId, userMetadata),
    ]);
    recipientName = resolvedName;

    const lastChallenge = lastChallengeRes.data;
    if (lastChallenge) {
      const elapsed = (now.getTime() - new Date(lastChallenge.created_at).getTime()) / 1000;
      if (elapsed < OTP_COOLDOWN_SECONDS) {
        const wait = Math.ceil(OTP_COOLDOWN_SECONDS - elapsed);
        return {
          ok: false,
          status: 429,
          body: { error: `Please wait ${wait}s before requesting another code.`, retry_after_seconds: wait },
        };
      }
    }

    const rateRow = rateRowRes.data;
    if (rateRow?.locked_until && new Date(rateRow.locked_until).getTime() > now.getTime()) {
      const wait = Math.ceil((new Date(rateRow.locked_until).getTime() - now.getTime()) / 1000);
      return {
        ok: false,
        status: 429,
        body: { error: "Hourly verification email limit reached. Please try again shortly.", retry_after_seconds: wait },
      };
    }

    const windowStartMs = rateRow ? new Date(rateRow.window_started_at).getTime() : 0;
    const expiredWindow = !rateRow || now.getTime() - windowStartMs >= 3600 * 1000;
    const nextCount = expiredWindow ? 1 : (rateRow.request_count ?? 0) + 1;
    if (!expiredWindow && nextCount > OTP_MAX_SENDS_PER_HOUR) {
      const retryAfter = Math.max(1, Math.ceil((windowStartMs + 3600 * 1000 - now.getTime()) / 1000));
      return {
        ok: false,
        status: 429,
        body: { error: "Hourly verification email limit reached. Please try again shortly.", retry_after_seconds: retryAfter },
      };
    }

    const nowIso = now.toISOString();
    await Promise.all([
      admin.from("security_rate_limits").upsert({
        rate_key: rateKey,
        window_started_at: expiredWindow ? nowIso : rateRow.window_started_at,
        request_count: nextCount,
        locked_until: null,
        updated_at: nowIso,
      }),
      admin
        .from("email_otp_challenges")
        .update({ consumed_at: nowIso })
        .eq("user_id", userId)
        .eq("purpose", purpose)
        .is("consumed_at", null),
    ]);

    const { data: insertedChallenge, error: insertErr } = await admin
      .from("email_otp_challenges")
      .insert({
        user_id: userId,
        email: userEmail,
        purpose,
        otp_hash: otpHash,
        attempts: 0,
        max_attempts: OTP_MAX_ATTEMPTS,
        expires_at: expiresAtIso,
      })
      .select("id")
      .single();
    if (insertErr) throw insertErr;
    challengeId = insertedChallenge?.id ?? null;
  }

  try {
    const delivery = await sendOtpEmail({
      recipientEmail: userEmail,
      recipientName,
      otpCode,
      expiresAtIso,
      purpose,
    });
    return { ok: true, delivery };
  } catch (emailErr) {
    scheduleBackground(
      (async () => {
        if (usedAtomicRpc && challengeId) {
          await admin.rpc("sec_rollback_email_otp", {
            p_challenge_id: challengeId,
            p_user_id: userId,
          });
        } else if (challengeId) {
          await admin.from("email_otp_challenges").delete().eq("id", challengeId);
        }
      })(),
    );
    const code = emailErr instanceof Error ? emailErr.message : "";
    return {
      ok: false,
      status: 503,
      body: { error: mapEmailDeliveryErrorMessage(code), error_code: code || "EMAIL_DELIVERY_FAILED" },
    };
  }
}

function scheduleBackground(task: Promise<unknown>) {
  const safeTask = task.catch((err) => {
    console.error("Background task failed:", err);
  });
  const edgeRuntime = (globalThis as { EdgeRuntime?: { waitUntil?: (p: Promise<unknown>) => void } }).EdgeRuntime;
  if (edgeRuntime && typeof edgeRuntime.waitUntil === "function") {
    edgeRuntime.waitUntil(safeTask);
  }
}

async function logActivity(
  admin: SupabaseClient,
  userId: string,
  eventType: string,
  summary: string,
  deviceName = "",
  sessionId: string | null = null,
  suspicious = false,
) {
  await admin.from("login_activity").insert({
    user_id: userId,
    session_id: sessionId,
    event_type: eventType,
    device_name: deviceName.slice(0, 120),
    summary: summary.slice(0, 280),
    suspicious,
  });
}

async function ensureSecurityState(admin: SupabaseClient, userId: string) {
  const { data } = await admin
    .from("user_security_state")
    .select("*")
    .eq("user_id", userId)
    .maybeSingle();
  if (data) return data;
  const { data: inserted, error } = await admin
    .from("user_security_state")
    .upsert({ user_id: userId, email_verified: false, totp_enrolled: false })
    .select("*")
    .single();
  if (error) throw error;
  return inserted;
}

async function resolveSessionByHeader(admin: SupabaseClient, req: Request, userId: string) {
  const rawToken = req.headers.get("x-morbil-session")?.trim() ?? "";
  if (rawToken.length < 16) return null;
  const tokenHash = await sha256Hex(rawToken);
  const { data } = await admin
    .from("user_sessions")
    .select("*")
    .eq("user_id", userId)
    .eq("session_token_hash", tokenHash)
    .maybeSingle();
  return data;
}

async function checkRateLimit(
  admin: SupabaseClient,
  rateKey: string,
  maxRequests: number,
  windowSeconds: number,
): Promise<{ allowed: boolean; retryAfterSeconds: number }> {
  const now = new Date();
  const { data: row } = await admin
    .from("security_rate_limits")
    .select("*")
    .eq("rate_key", rateKey)
    .maybeSingle();

  if (row?.locked_until) {
    const lockedMs = new Date(row.locked_until).getTime();
    if (lockedMs > now.getTime()) {
      return { allowed: false, retryAfterSeconds: Math.ceil((lockedMs - now.getTime()) / 1000) };
    }
  }

  const windowStartMs = row ? new Date(row.window_started_at).getTime() : 0;
  const expiredWindow = !row || now.getTime() - windowStartMs >= windowSeconds * 1000;
  const nextCount = expiredWindow ? 1 : (row.request_count ?? 0) + 1;

  if (!expiredWindow && nextCount > maxRequests) {
    const retryAfter = Math.max(1, Math.ceil((windowStartMs + windowSeconds * 1000 - now.getTime()) / 1000));
    return { allowed: false, retryAfterSeconds: retryAfter };
  }

  await admin.from("security_rate_limits").upsert({
    rate_key: rateKey,
    window_started_at: expiredWindow ? now.toISOString() : row.window_started_at,
    request_count: nextCount,
    locked_until: null,
    updated_at: now.toISOString(),
  });
  return { allowed: true, retryAfterSeconds: 0 };
}

async function ensureInitialProfileFromMetadata(
  admin: SupabaseClient,
  userId: string,
  email: string,
  metadata: Record<string, unknown>,
) {
  const { data: existing } = await admin
    .from("profiles")
    .select("id")
    .eq("id", userId)
    .maybeSingle();
  if (existing) return;

  const fullName = typeof metadata.full_name === "string" ? metadata.full_name.trim().slice(0, 60) : "";
  const rawUsername = typeof metadata.username === "string" ? metadata.username.trim().toLowerCase() : "";
  const homeCity = typeof metadata.home_city === "string" && metadata.home_city.trim()
    ? metadata.home_city.trim().slice(0, 60)
    : "Nairobi";
  const bio = typeof metadata.bio === "string" && metadata.bio.trim() ? metadata.bio.trim().slice(0, 200) : null;
  const categories = Array.isArray(metadata.favorite_categories)
    ? metadata.favorite_categories.filter((c): c is string => typeof c === "string").slice(0, 6)
    : ["CONCERT", "SOCIAL"];

  if (fullName.length < 2 || !/^[a-zA-Z0-9_.]{3,30}$/.test(rawUsername) || !email) {
    return;
  }

  const { error } = await admin.from("profiles").insert({
    id: userId,
    user_id: userId,
    full_name: fullName,
    display_name: fullName,
    username: rawUsername,
    email,
    home_city: homeCity,
    bio,
    favorite_categories: categories,
  });

  if (error) {
    // If username collides, append deterministic suffix from userId so registration stays smooth
    if (error.code === "23505") {
      const suffix = userId.replace(/-/g, "").slice(0, 5);
      const fallbackUsername = `${rawUsername.slice(0, 24)}_${suffix}`;
      await admin.from("profiles").insert({
        id: userId,
        user_id: userId,
        full_name: fullName,
        display_name: fullName,
        username: fallbackUsername,
        email,
        home_city: homeCity,
        bio,
        favorite_categories: categories,
      });
    }
  }
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }
  if (req.method !== "POST") {
    return jsonResponse(405, { error: "Method not allowed" });
  }
  if (!SUPABASE_URL || !SUPABASE_SERVICE_ROLE_KEY) {
    return jsonResponse(500, { error: "Supabase service credentials missing on server." });
  }

  let body: Record<string, unknown>;
  try {
    body = (await req.json()) as Record<string, unknown>;
  } catch {
    return jsonResponse(400, { error: "Invalid JSON payload." });
  }

  const action = typeof body.action === "string" ? body.action.trim() : "";
  if (!action) {
    return jsonResponse(400, { error: "Missing action." });
  }

  if (action === "health") {
    const cfg = buildEmailProviderConfig();
    const providers = resolveConfiguredProviders(cfg);
    let senderValid = false;
    let senderError: string | null = null;
    try {
      validateMorBilSenderIdentity(cfg.fromEmail, cfg.verifiedDomain, cfg.allowSandboxSender);
      senderValid = true;
    } catch (err) {
      senderError = err instanceof Error ? err.message : "SENDER_IDENTITY_INVALID";
    }
    return jsonResponse(200, {
      ok: true,
      providers_configured: providers,
      email_delivery_ready: providers.length > 0 && senderValid,
      sender_valid: senderValid,
      sender_error: senderError,
    });
  }

  const admin = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, {
    auth: { autoRefreshToken: false, persistSession: false },
  });

  if (action === "register_and_send_otp") {
    const rawEmail = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
    const password = typeof body.password === "string" ? body.password : "";
    const fullName = typeof body.full_name === "string" ? body.full_name.trim().slice(0, 60) : "";
    const username = typeof body.username === "string" ? body.username.trim().replace(/^@/, "").toLowerCase() : "";
    const homeCity = typeof body.home_city === "string" && body.home_city.trim()
      ? body.home_city.trim().slice(0, 60)
      : "Nairobi";
    const bio = typeof body.bio === "string" && body.bio.trim() ? body.bio.trim().slice(0, 200) : null;
    const rawInterests = Array.isArray(body.favorite_categories) ? body.favorite_categories : ["CONCERT", "SOCIAL"];
    const favoriteCategories = rawInterests
      .filter((c): c is string => typeof c === "string" && c.trim().length > 0)
      .slice(0, 6);

    if (!rawEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(rawEmail) || rawEmail.length > 120) {
      return jsonResponse(400, { error: "Enter a valid email address." });
    }
    if (password.length < 8 || password.length > 128) {
      return jsonResponse(400, { error: "Password must be between 8 and 128 characters." });
    }
    if (fullName.length < 2) {
      return jsonResponse(400, { error: "Enter your full name (2 to 60 characters)." });
    }
    if (!/^[a-zA-Z0-9_.]{3,30}$/.test(username)) {
      return jsonResponse(400, { error: "Username must be 3–30 characters using letters, numbers, dots, or underscores." });
    }

    const ipRateKey = `reg:${await sha256Hex(`${getClientIpPrefix(req)}:${rawEmail}`)}`;
    const rate = await checkRateLimit(admin, ipRateKey, 6, 3600);
    if (!rate.allowed) {
      return jsonResponse(429, {
        error: "Too many signup attempts right now. Please wait a moment and try again.",
        retry_after_seconds: rate.retryAfterSeconds,
      });
    }

    const { data: existingUsername } = await admin
      .from("profiles")
      .select("id")
      .ilike("username", username)
      .maybeSingle();
    if (existingUsername) {
      return jsonResponse(409, {
        error: "That username is already taken. Try a different @username.",
      });
    }

    const userMetadata: Record<string, unknown> = {
      full_name: fullName,
      username,
      home_city: homeCity,
      favorite_categories: favoriteCategories.length > 0 ? favoriteCategories : ["CONCERT", "SOCIAL"],
    };
    if (bio) userMetadata.bio = bio;

    // Create account via Admin API so GoTrue does NOT dispatch a confirmation link email.
    const { data: createdData, error: createErr } = await admin.auth.admin.createUser({
      email: rawEmail,
      password,
      email_confirm: false,
      user_metadata: userMetadata,
    });

    if (createErr || !createdData?.user) {
      const msg = (createErr?.message ?? "").toLowerCase();
      if (msg.includes("already") || msg.includes("exists") || createErr?.status === 422) {
        return jsonResponse(409, {
          error: "An account with this email already exists. Try logging in instead.",
        });
      }
      console.error("register_and_send_otp createUser error:", createErr);
      return jsonResponse(400, { error: createErr?.message || "Unable to create account." });
    }

    const createdUserId = createdData.user.id;
    const dispatchResult = await issueAndDispatchEmailOtp({
      admin,
      userId: createdUserId,
      userEmail: rawEmail,
      userMetadata,
    });

    if (!dispatchResult.ok) {
      // Clean up the brand-new unverified user so retry registration isn't blocked
      await admin.auth.admin.deleteUser(createdUserId).catch((e) => {
        console.error("Cleanup failed for unverified user after email failure:", e);
      });
      return jsonResponse(dispatchResult.status, dispatchResult.body);
    }

    scheduleBackground(
      logActivity(
        admin,
        createdUserId,
        "EMAIL_OTP_SENT",
        `Account created and 6-digit OTP code sent via ${dispatchResult.delivery.provider} to ${rawEmail}.`,
      ),
    );

    return jsonResponse(200, {
      created: true,
      otp_sent: true,
      email: rawEmail,
      expires_in_seconds: OTP_EXPIRY_SECONDS,
      cooldown_seconds: OTP_COOLDOWN_SECONDS,
      delivery_provider: dispatchResult.delivery.provider,
    });
  }

  if (action === "request_password_recovery") {
    const rawEmail = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
    if (!rawEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(rawEmail) || rawEmail.length > 120) {
      return jsonResponse(400, { error: "Enter a valid email address." });
    }

    const ipRateKey = `pw_rec_ip:${await sha256Hex(`${getClientIpPrefix(req)}:${rawEmail}`)}`;
    const rate = await checkRateLimit(admin, ipRateKey, 5, 3600);
    if (!rate.allowed) {
      return jsonResponse(429, {
        error: "Too many password recovery requests. Please wait a moment and try again.",
        retry_after_seconds: rate.retryAfterSeconds,
      });
    }

    const { data: rows } = await admin.rpc("sec_lookup_user_for_recovery", { p_email: rawEmail });
    const match = Array.isArray(rows) ? rows[0] : rows;
    if (!match || !match.user_id) {
      // Anti-enumeration response: indistinguishable timing/body
      return jsonResponse(200, {
        requested: true,
        expires_in_seconds: OTP_EXPIRY_SECONDS,
        cooldown_seconds: OTP_COOLDOWN_SECONDS,
      });
    }

    const dispatchResult = await issueAndDispatchEmailOtp({
      admin,
      userId: match.user_id,
      userEmail: match.email ?? rawEmail,
      userMetadata: match.user_metadata ?? {},
      purpose: "PASSWORD_RESET",
      otpLockedUntilHint: match.recovery_locked_until ?? null,
    });
    if (!dispatchResult.ok) {
      return jsonResponse(dispatchResult.status, dispatchResult.body);
    }

    scheduleBackground(
      logActivity(
        admin,
        match.user_id,
        "PASSWORD_RECOVERY_REQUESTED",
        `Password recovery 6-digit code sent via ${dispatchResult.delivery.provider} to ${rawEmail}.`,
      ),
    );

    return jsonResponse(200, {
      requested: true,
      expires_in_seconds: OTP_EXPIRY_SECONDS,
      cooldown_seconds: OTP_COOLDOWN_SECONDS,
      delivery_provider: dispatchResult.delivery.provider,
    });
  }

  if (action === "complete_password_recovery") {
    const rawEmail = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
    const otpInput = typeof body.otp === "string" ? body.otp.trim() : "";
    const newPassword = typeof body.new_password === "string" ? body.new_password : "";

    if (!rawEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(rawEmail) || rawEmail.length > 120) {
      return jsonResponse(400, { error: "Enter a valid email address." });
    }
    if (!/^\d{6}$/.test(otpInput)) {
      return jsonResponse(400, { error: "Enter the 6-digit password recovery code from your email." });
    }
    if (newPassword.length < 8 || newPassword.length > 128) {
      return jsonResponse(400, { error: "New password must be between 8 and 128 characters." });
    }

    const attemptRateKey = `pw_rec_verify:${await sha256Hex(`${getClientIpPrefix(req)}:${rawEmail}`)}`;
    const rate = await checkRateLimit(admin, attemptRateKey, 10, 900);
    if (!rate.allowed) {
      return jsonResponse(429, {
        error: "Too many password recovery attempts. Please wait a few minutes.",
        retry_after_seconds: rate.retryAfterSeconds,
      });
    }

    const { data: rows } = await admin.rpc("sec_lookup_user_for_recovery", { p_email: rawEmail });
    const match = Array.isArray(rows) ? rows[0] : rows;
    if (!match || !match.user_id) {
      return jsonResponse(400, { error: "Invalid or expired password recovery code." });
    }

    const targetUserId: string = match.user_id;
    const secState = await ensureSecurityState(admin, targetUserId);
    if (secState.recovery_locked_until && new Date(secState.recovery_locked_until).getTime() > Date.now()) {
      const secs = Math.ceil((new Date(secState.recovery_locked_until).getTime() - Date.now()) / 1000);
      return jsonResponse(429, {
        error: `Password recovery temporarily locked due to repeated incorrect codes. Try again in ${Math.ceil(secs / 60)} minute(s).`,
        retry_after_seconds: secs,
      });
    }

    const { data: challenge } = await admin
      .from("email_otp_challenges")
      .select("*")
      .eq("user_id", targetUserId)
      .eq("purpose", "PASSWORD_RESET")
      .is("consumed_at", null)
      .order("created_at", { ascending: false })
      .limit(1)
      .maybeSingle();

    if (!challenge) {
      return jsonResponse(400, { error: "No active password recovery code found. Request a new code." });
    }
    if (new Date(challenge.expires_at).getTime() <= Date.now()) {
      await admin
        .from("email_otp_challenges")
        .update({ consumed_at: new Date().toISOString() })
        .eq("id", challenge.id);
      return jsonResponse(400, { error: "That recovery code has expired. Request a new code." });
    }

    const candidateHash = await computeOtpHash(targetUserId, otpInput, "PASSWORD_RESET");
    const matches = timingSafeEqualHex(candidateHash, challenge.otp_hash);

    if (!matches) {
      const nextAttempts = (challenge.attempts ?? 0) + 1;
      const totalFailed = (secState.failed_recovery_attempts ?? 0) + 1;
      const exhaustedChallenge = nextAttempts >= (challenge.max_attempts ?? OTP_MAX_ATTEMPTS);
      const triggerLock = totalFailed >= OTP_MAX_ATTEMPTS;
      const lockedUntil = triggerLock
        ? new Date(Date.now() + LOCKOUT_MINUTES * 60 * 1000).toISOString()
        : null;

      await admin
        .from("email_otp_challenges")
        .update({
          attempts: nextAttempts,
          consumed_at: exhaustedChallenge ? new Date().toISOString() : null,
        })
        .eq("id", challenge.id);

      await admin
        .from("user_security_state")
        .update({
          failed_recovery_attempts: totalFailed,
          recovery_locked_until: lockedUntil,
          updated_at: new Date().toISOString(),
        })
        .eq("user_id", targetUserId);

      await logActivity(
        admin,
        targetUserId,
        triggerLock ? "LOCKOUT_TRIGGERED" : "PASSWORD_RECOVERY_FAILED",
        triggerLock
          ? "Password recovery temporarily locked after repeated incorrect codes."
          : `Incorrect password recovery code entered (${nextAttempts}/${challenge.max_attempts}).`,
        "",
        null,
        triggerLock,
      );

      const remaining = Math.max(0, (challenge.max_attempts ?? OTP_MAX_ATTEMPTS) - nextAttempts);
      return jsonResponse(triggerLock ? 429 : 400, {
        error: triggerLock
          ? `Too many incorrect attempts. Locked for ${LOCKOUT_MINUTES} minutes.`
          : exhaustedChallenge
            ? "Maximum attempts reached for this code. Request a new recovery code."
            : `Incorrect recovery code. ${remaining} attempt(s) remaining.`,
        remaining_attempts: remaining,
      });
    }

    // Consume recovery OTP immediately before updating credentials
    const nowIso = new Date().toISOString();
    await admin
      .from("email_otp_challenges")
      .update({ consumed_at: nowIso })
      .eq("id", challenge.id);

    const { error: pwdErr } = await admin.auth.admin.updateUserById(targetUserId, {
      password: newPassword,
    });
    if (pwdErr) {
      console.error("complete_password_recovery updateUserById error:", pwdErr);
      return jsonResponse(400, { error: pwdErr.message || "Unable to update password." });
    }

    // Revoke all active MorBil device sessions so lost/compromised sessions cannot remain logged in
    await admin
      .from("user_sessions")
      .update({
        revoked_at: nowIso,
        revoke_reason: "PASSWORD_RESET",
      })
      .eq("user_id", targetUserId)
      .is("revoked_at", null);

    await admin
      .from("user_security_state")
      .update({
        failed_recovery_attempts: 0,
        recovery_locked_until: null,
        updated_at: nowIso,
      })
      .eq("user_id", targetUserId);

    await logActivity(
      admin,
      targetUserId,
      "PASSWORD_RESET_COMPLETED",
      "Password reset via 6-digit recovery code. All active device sessions signed out.",
    );

    return jsonResponse(200, {
      reset: true,
      sessions_revoked: true,
    });
  }

  const authHeader = req.headers.get("authorization") ?? "";
  const jwt = authHeader.toLowerCase().startsWith("bearer ") ? authHeader.slice(7).trim() : "";

  let authUser: { id: string; email?: string; user_metadata?: Record<string, unknown> } | null = null;
  if (jwt) {
    const { data, error } = await admin.auth.getUser(jwt);
    if (!error && data.user) {
      authUser = data.user;
    }
  }

  // Unauthenticated OTP actions are strictly limited to freshly created, unverified accounts
  if (!authUser && (action === "send_email_otp" || action === "verify_email_otp")) {
    const targetEmail = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
    if (!targetEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(targetEmail)) {
      return jsonResponse(400, { error: "Valid email address is required." });
    }
    const { data: rows } = await admin.rpc("sec_lookup_unverified_user", { p_email: targetEmail });
    const match = Array.isArray(rows) ? rows[0] : rows;
    if (!match || !match.user_id) {
      if (action === "send_email_otp") {
        // Generic response prevents account enumeration
        return jsonResponse(200, {
          sent: true,
          expires_in_seconds: OTP_EXPIRY_SECONDS,
          cooldown_seconds: OTP_COOLDOWN_SECONDS,
        });
      }
      return jsonResponse(400, { error: "Invalid or expired verification code." });
    }
    authUser = {
      id: match.user_id,
      email: match.email,
      user_metadata: match.user_metadata ?? {},
    };
  }

  if (!authUser) {
    return jsonResponse(401, { error: "Authentication required." });
  }

  const userId = authUser.id;
  const userEmail = (authUser.email ?? "").trim();

  if (action === "send_email_otp") {
    try {
      const dispatchResult = await issueAndDispatchEmailOtp({
        admin,
        userId,
        userEmail,
        userMetadata: authUser.user_metadata ?? {},
      });
      if (!dispatchResult.ok) {
        return jsonResponse(dispatchResult.status, dispatchResult.body);
      }

      scheduleBackground(
        logActivity(
          admin,
          userId,
          "EMAIL_OTP_SENT",
          `Sent 6-digit verification code via ${dispatchResult.delivery.provider} to ${userEmail}.`,
        ),
      );

      return jsonResponse(200, {
        sent: true,
        expires_in_seconds: OTP_EXPIRY_SECONDS,
        cooldown_seconds: OTP_COOLDOWN_SECONDS,
        delivery_provider: dispatchResult.delivery.provider,
      });
    } catch (err) {
      console.error("send_email_otp error:", err);
      return jsonResponse(500, { error: "Internal security service error. Please try again." });
    }
  }

  const state = await ensureSecurityState(admin, userId);

  try {
    switch (action) {
      case "get_security_status": {
        const session = await resolveSessionByHeader(admin, req, userId);
        const sessionRevoked = session ? session.revoked_at !== null : false;
        const sessionVerified = Boolean(session && session.twofa_verified && !sessionRevoked);

        if (session && !sessionRevoked) {
          await admin
            .from("user_sessions")
            .update({ last_active_at: new Date().toISOString() })
            .eq("id", session.id);
        }

        return jsonResponse(200, {
          email: userEmail,
          email_verified: Boolean(state.email_verified),
          totp_enrolled: Boolean(state.totp_enrolled),
          recovery_codes_remaining: state.recovery_codes_remaining ?? 0,
          session_id: session?.id ?? null,
          session_twofa_verified: sessionVerified,
          session_revoked: sessionRevoked,
          suspicious_alert_active: Boolean(state.suspicious_alert_active),
          suspicious_alert_message: state.suspicious_alert_message ?? null,
          otp_locked_until: state.otp_locked_until ?? null,
          twofa_locked_until: state.twofa_locked_until ?? null,
        });
      }

      case "register_login_session": {
        const deviceId = typeof body.device_id === "string" ? body.device_id.trim().slice(0, 128) : "";
        const deviceName = typeof body.device_name === "string" ? body.device_name.trim().slice(0, 120) : "Android Device";
        const osVersion = typeof body.os_version === "string" ? body.os_version.trim().slice(0, 40) : "";
        const appVersion = typeof body.app_version === "string" ? body.app_version.trim().slice(0, 40) : "";

        if (deviceId.length < 8) {
          return jsonResponse(400, { error: "Invalid device identifier." });
        }

        const ipPrefix = getClientIpPrefix(req);
        const { data: priorSessions } = await admin
          .from("user_sessions")
          .select("id, device_id, created_at")
          .eq("user_id", userId)
          .order("created_at", { ascending: false })
          .limit(20);

        const knownDevice = (priorSessions ?? []).some((s) => s.device_id === deviceId);
        const recentTwoHoursCutoff = Date.now() - 2 * 60 * 60 * 1000;
        const recentDistinctDevices = new Set(
          (priorSessions ?? [])
            .filter((s) => new Date(s.created_at).getTime() > recentTwoHoursCutoff)
            .map((s) => s.device_id),
        );

        const suspiciousNewDevice = Boolean(state.totp_enrolled) && !knownDevice;
        const suspiciousVelocity = !knownDevice && recentDistinctDevices.size >= 2;
        const suspicious = suspiciousNewDevice || suspiciousVelocity;

        const suspiciousMessage = suspiciousVelocity
          ? `Multiple new devices signed into your account from ${deviceName} (${ipPrefix}). Review active devices.`
          : suspiciousNewDevice
            ? `New sign-in detected on ${deviceName} (${ipPrefix}). Verify with 2FA and confirm this device is yours.`
            : null;

        const rawSessionToken = generateRandomToken(32);
        const sessionTokenHash = await sha256Hex(rawSessionToken);

        const { data: createdSession, error: sessErr } = await admin
          .from("user_sessions")
          .insert({
            user_id: userId,
            device_id: deviceId,
            device_name: deviceName,
            platform: "Android",
            os_version: osVersion,
            app_version: appVersion,
            ip_prefix: ipPrefix,
            session_token_hash: sessionTokenHash,
            twofa_verified: false,
            suspicious,
          })
          .select("id")
          .single();

        if (sessErr) throw sessErr;

        if (suspicious && suspiciousMessage) {
          await admin
            .from("user_security_state")
            .update({
              suspicious_alert_active: true,
              suspicious_alert_message: suspiciousMessage,
              updated_at: new Date().toISOString(),
            })
            .eq("user_id", userId);
        }

        await logActivity(
          admin,
          userId,
          suspicious ? "SUSPICIOUS_ACTIVITY" : "PASSWORD_LOGIN",
          suspiciousMessage ?? `Password verified on ${deviceName} (awaiting 2FA).`,
          deviceName,
          createdSession.id,
          suspicious,
        );

        return jsonResponse(200, {
          session_id: createdSession.id,
          session_token: rawSessionToken,
          email_verified: Boolean(state.email_verified),
          totp_enrolled: Boolean(state.totp_enrolled),
          session_twofa_verified: false,
          suspicious_alert_active: suspicious || Boolean(state.suspicious_alert_active),
          suspicious_alert_message: suspiciousMessage ?? state.suspicious_alert_message ?? null,
        });
      }

      case "send_email_otp":
        return jsonResponse(500, { error: "Unreachable send_email_otp branch." });

      case "verify_email_otp": {
        const otpInput = typeof body.otp === "string" ? body.otp.trim() : "";
        if (!/^\d{6}$/.test(otpInput)) {
          return jsonResponse(400, { error: "Enter the 6-digit verification code from your email." });
        }
        if (state.otp_locked_until && new Date(state.otp_locked_until).getTime() > Date.now()) {
          const secs = Math.ceil((new Date(state.otp_locked_until).getTime() - Date.now()) / 1000);
          return jsonResponse(429, {
            error: `Verification temporarily locked due to too many attempts. Try again in ${Math.ceil(secs / 60)} minute(s).`,
            retry_after_seconds: secs,
          });
        }

        const { data: challenge } = await admin
          .from("email_otp_challenges")
          .select("*")
          .eq("user_id", userId)
          .eq("purpose", "EMAIL_VERIFY")
          .is("consumed_at", null)
          .order("created_at", { ascending: false })
          .limit(1)
          .maybeSingle();

        if (!challenge) {
          return jsonResponse(400, { error: "No active verification code found. Request a new code." });
        }
        if (new Date(challenge.expires_at).getTime() <= Date.now()) {
          await admin
            .from("email_otp_challenges")
            .update({ consumed_at: new Date().toISOString() })
            .eq("id", challenge.id);
          return jsonResponse(400, { error: "That code has expired. Tap Resend Code for a new one." });
        }

        const candidateHash = await computeOtpHash(userId, otpInput, "EMAIL_VERIFY");
        const matches = timingSafeEqualHex(candidateHash, challenge.otp_hash);

        if (!matches) {
          const nextAttempts = (challenge.attempts ?? 0) + 1;
          const totalFailed = (state.failed_otp_attempts ?? 0) + 1;
          const exhaustedChallenge = nextAttempts >= (challenge.max_attempts ?? OTP_MAX_ATTEMPTS);
          const triggerLockout = totalFailed >= OTP_MAX_ATTEMPTS;
          const lockedUntil = triggerLockout
            ? new Date(Date.now() + LOCKOUT_MINUTES * 60 * 1000).toISOString()
            : null;

          await admin
            .from("email_otp_challenges")
            .update({
              attempts: nextAttempts,
              consumed_at: exhaustedChallenge ? new Date().toISOString() : null,
            })
            .eq("id", challenge.id);

          await admin
            .from("user_security_state")
            .update({
              failed_otp_attempts: totalFailed,
              otp_locked_until: lockedUntil,
              updated_at: new Date().toISOString(),
            })
            .eq("user_id", userId);

          await logActivity(
            admin,
            userId,
            triggerLockout ? "LOCKOUT_TRIGGERED" : "EMAIL_OTP_FAILED",
            triggerLockout
              ? "Email OTP verification temporarily locked after repeated incorrect codes."
              : `Incorrect email verification code entered (${nextAttempts}/${challenge.max_attempts}).`,
            "",
            null,
            triggerLockout,
          );

          const remaining = Math.max(0, (challenge.max_attempts ?? OTP_MAX_ATTEMPTS) - nextAttempts);
          return jsonResponse(triggerLockout ? 429 : 400, {
            error: triggerLockout
              ? `Too many incorrect attempts. Locked for ${LOCKOUT_MINUTES} minutes.`
              : exhaustedChallenge
                ? "Maximum attempts reached for this code. Request a new verification code."
                : `Incorrect verification code. ${remaining} attempt(s) remaining.`,
            remaining_attempts: remaining,
          });
        }

        // Consume immediately for replay protection
        await admin
          .from("email_otp_challenges")
          .update({ consumed_at: new Date().toISOString() })
          .eq("id", challenge.id);

        await admin.auth.admin.updateUserById(userId, { email_confirm: true });

        await admin
          .from("user_security_state")
          .update({
            email_verified: true,
            email_verified_at: new Date().toISOString(),
            failed_otp_attempts: 0,
            otp_locked_until: null,
            updated_at: new Date().toISOString(),
          })
          .eq("user_id", userId);

        await ensureInitialProfileFromMetadata(
          admin,
          userId,
          userEmail,
          authUser.user_metadata ?? {},
        );

        await logActivity(admin, userId, "EMAIL_VERIFIED", `Email address ${userEmail} verified via 6-digit OTP.`);

        return jsonResponse(200, { verified: true });
      }

      case "totp_enroll_start": {
        if (!state.email_verified) {
          return jsonResponse(403, { error: "Verify your email address before setting up 2FA." });
        }
        if (state.totp_enrolled) {
          return jsonResponse(409, { error: "Two-factor authentication is already active on this account." });
        }

        const rawSecret = new Uint8Array(20);
        crypto.getRandomValues(rawSecret);
        const base32Secret = encodeBase32(rawSecret);
        const encryptedPending = await encryptSecret(base32Secret);

        await admin.from("user_totp_secrets").upsert({
          user_id: userId,
          pending_encrypted_secret: encryptedPending,
          updated_at: new Date().toISOString(),
        });

        const accountLabel = encodeURIComponent(userEmail || userId);
        const otpauthUri =
          `otpauth://totp/MorBil:${accountLabel}?secret=${base32Secret}&issuer=MorBil&algorithm=SHA1&digits=6&period=30`;

        return jsonResponse(200, {
          otpauth_uri: otpauthUri,
          manual_secret: base32Secret,
          issuer: "MorBil",
          account: userEmail,
        });
      }

      case "totp_enroll_confirm": {
        if (!state.email_verified) {
          return jsonResponse(403, { error: "Verify your email before activating 2FA." });
        }
        if (state.totp_enrolled) {
          return jsonResponse(409, { error: "Two-factor authentication is already enabled." });
        }
        if (state.twofa_locked_until && new Date(state.twofa_locked_until).getTime() > Date.now()) {
          return jsonResponse(429, { error: "2FA attempts temporarily locked. Try again later." });
        }

        const code = typeof body.code === "string" ? body.code.trim() : "";
        const deviceId = typeof body.device_id === "string" ? body.device_id.trim().slice(0, 128) : "morbil-android";
        const deviceName = typeof body.device_name === "string" ? body.device_name.trim().slice(0, 120) : "Android Device";
        const osVersion = typeof body.os_version === "string" ? body.os_version.trim().slice(0, 40) : "";
        const appVersion = typeof body.app_version === "string" ? body.app_version.trim().slice(0, 40) : "";

        const { data: totpRow } = await admin
          .from("user_totp_secrets")
          .select("pending_encrypted_secret")
          .eq("user_id", userId)
          .maybeSingle();

        if (!totpRow?.pending_encrypted_secret) {
          return jsonResponse(400, { error: "2FA setup has not been started. Generate a new QR code." });
        }

        const base32Secret = await decryptSecret(totpRow.pending_encrypted_secret);
        const check = await verifyTotpWithReplayGuard(base32Secret, code, 0);
        if (!check.valid) {
          return jsonResponse(400, { error: "Invalid 6-digit authenticator code. Check your device clock and try again." });
        }

        await admin.from("user_totp_secrets").upsert({
          user_id: userId,
          encrypted_secret: totpRow.pending_encrypted_secret,
          pending_encrypted_secret: null,
          last_used_time_step: check.matchedStep,
          updated_at: new Date().toISOString(),
        });

        const recoveryCodes = generateRecoveryCodes(10);
        await admin.from("user_recovery_codes").delete().eq("user_id", userId);
        const recoveryRows = await Promise.all(
          recoveryCodes.map(async (rc) => ({
            user_id: userId,
            code_hash: await sha256Hex(`${userId}:${normalizeRecoveryCode(rc)}:${OTP_PEPPER}`),
          })),
        );
        await admin.from("user_recovery_codes").insert(recoveryRows);

        await admin
          .from("user_security_state")
          .update({
            totp_enrolled: true,
            totp_enrolled_at: new Date().toISOString(),
            recovery_codes_generated_at: new Date().toISOString(),
            recovery_codes_remaining: recoveryCodes.length,
            failed_2fa_attempts: 0,
            twofa_locked_until: null,
            updated_at: new Date().toISOString(),
          })
          .eq("user_id", userId);

        let existingSession = await resolveSessionByHeader(admin, req, userId);
        let returnedToken: string | null = null;
        if (existingSession && existingSession.revoked_at === null) {
          await admin
            .from("user_sessions")
            .update({
              twofa_verified: true,
              twofa_verified_at: new Date().toISOString(),
              last_active_at: new Date().toISOString(),
            })
            .eq("id", existingSession.id);
        } else {
          returnedToken = generateRandomToken(32);
          const { data: created } = await admin
            .from("user_sessions")
            .insert({
              user_id: userId,
              device_id: deviceId,
              device_name: deviceName,
              platform: "Android",
              os_version: osVersion,
              app_version: appVersion,
              ip_prefix: getClientIpPrefix(req),
              session_token_hash: await sha256Hex(returnedToken),
              twofa_verified: true,
              twofa_verified_at: new Date().toISOString(),
            })
            .select("*")
            .single();
          existingSession = created;
        }

        await logActivity(
          admin,
          userId,
          "TOTP_ENROLLED",
          `Authenticator 2FA enabled and recovery codes issued on ${deviceName}.`,
          deviceName,
          existingSession?.id ?? null,
        );

        return jsonResponse(200, {
          enrolled: true,
          recovery_codes: recoveryCodes,
          session_id: existingSession?.id ?? null,
          session_token: returnedToken,
        });
      }

      case "verify_totp_login": {
        if (!state.email_verified || !state.totp_enrolled) {
          return jsonResponse(403, { error: "Complete email verification and 2FA setup first." });
        }
        if (state.twofa_locked_until && new Date(state.twofa_locked_until).getTime() > Date.now()) {
          const secs = Math.ceil((new Date(state.twofa_locked_until).getTime() - Date.now()) / 1000);
          return jsonResponse(429, {
            error: `Too many failed 2FA attempts. Locked for ${Math.ceil(secs / 60)} minute(s).`,
            retry_after_seconds: secs,
          });
        }

        const rate = await checkRateLimit(admin, `totp_verify:${userId}`, 15, 900);
        if (!rate.allowed) {
          return jsonResponse(429, {
            error: "Too many verification attempts. Please wait a few minutes.",
            retry_after_seconds: rate.retryAfterSeconds,
          });
        }

        const session = await resolveSessionByHeader(admin, req, userId);
        if (!session || session.revoked_at !== null) {
          return jsonResponse(401, { error: "Device session expired or revoked. Please log in again." });
        }

        const code = typeof body.code === "string" ? body.code.trim() : "";
        const { data: totpRow } = await admin
          .from("user_totp_secrets")
          .select("encrypted_secret, last_used_time_step")
          .eq("user_id", userId)
          .maybeSingle();

        if (!totpRow?.encrypted_secret) {
          return jsonResponse(400, { error: "Authenticator secret is missing on server." });
        }

        const base32Secret = await decryptSecret(totpRow.encrypted_secret);
        const check = await verifyTotpWithReplayGuard(
          base32Secret,
          code,
          Number(totpRow.last_used_time_step ?? 0),
        );

        if (!check.valid) {
          const nextFailed = (state.failed_2fa_attempts ?? 0) + 1;
          const triggerLock = nextFailed >= TWOFA_MAX_ATTEMPTS;
          const lockedUntil = triggerLock
            ? new Date(Date.now() + LOCKOUT_MINUTES * 60 * 1000).toISOString()
            : null;

          await admin
            .from("user_security_state")
            .update({
              failed_2fa_attempts: nextFailed,
              twofa_locked_until: lockedUntil,
              suspicious_alert_active: triggerLock ? true : state.suspicious_alert_active,
              suspicious_alert_message: triggerLock
                ? `Repeated failed 2FA attempts detected on ${session.device_name}.`
                : state.suspicious_alert_message,
              updated_at: new Date().toISOString(),
            })
            .eq("user_id", userId);

          await logActivity(
            admin,
            userId,
            triggerLock ? "LOCKOUT_TRIGGERED" : "TWOFA_FAILED",
            triggerLock
              ? `Account 2FA verification locked for ${LOCKOUT_MINUTES}m after ${nextFailed} failed tries.`
              : `Invalid authenticator code on ${session.device_name}.`,
            session.device_name,
            session.id,
            triggerLock,
          );

          const remaining = Math.max(0, TWOFA_MAX_ATTEMPTS - nextFailed);
          return jsonResponse(triggerLock ? 429 : 400, {
            error: triggerLock
              ? `Too many failed 2FA attempts. Locked for ${LOCKOUT_MINUTES} minutes.`
              : `Invalid or already-used 6-digit code. ${remaining} attempt(s) remaining before temporary lock.`,
            remaining_attempts: remaining,
          });
        }

        await admin
          .from("user_totp_secrets")
          .update({ last_used_time_step: check.matchedStep, updated_at: new Date().toISOString() })
          .eq("user_id", userId);

        await admin
          .from("user_security_state")
          .update({
            failed_2fa_attempts: 0,
            twofa_locked_until: null,
            updated_at: new Date().toISOString(),
          })
          .eq("user_id", userId);

        await admin
          .from("user_sessions")
          .update({
            twofa_verified: true,
            twofa_verified_at: new Date().toISOString(),
            last_active_at: new Date().toISOString(),
          })
          .eq("id", session.id);

        await ensureInitialProfileFromMetadata(
          admin,
          userId,
          userEmail,
          authUser.user_metadata ?? {},
        );

        await logActivity(
          admin,
          userId,
          "TWOFA_VERIFIED",
          `2FA verified with authenticator app on ${session.device_name}.`,
          session.device_name,
          session.id,
        );

        return jsonResponse(200, { verified: true, session_id: session.id });
      }

      case "verify_recovery_code": {
        if (!state.email_verified || !state.totp_enrolled) {
          return jsonResponse(403, { error: "2FA is not enrolled on this account." });
        }
        if (state.twofa_locked_until && new Date(state.twofa_locked_until).getTime() > Date.now()) {
          return jsonResponse(429, { error: "2FA attempts temporarily locked. Try again later." });
        }

        const session = await resolveSessionByHeader(admin, req, userId);
        if (!session || session.revoked_at !== null) {
          return jsonResponse(401, { error: "Device session expired or revoked. Please log in again." });
        }

        const rawCode = typeof body.recovery_code === "string" ? normalizeRecoveryCode(body.recovery_code) : "";
        if (rawCode.length < 8) {
          return jsonResponse(400, { error: "Enter your 8-character recovery code." });
        }

        const candidateHash = await sha256Hex(`${userId}:${rawCode}:${OTP_PEPPER}`);
        const { data: unusedCodes } = await admin
          .from("user_recovery_codes")
          .select("id, code_hash")
          .eq("user_id", userId)
          .is("used_at", null);

        const matched = (unusedCodes ?? []).find((row) => timingSafeEqualHex(row.code_hash, candidateHash));
        if (!matched) {
          const nextFailed = (state.failed_2fa_attempts ?? 0) + 1;
          const triggerLock = nextFailed >= TWOFA_MAX_ATTEMPTS;
          await admin
            .from("user_security_state")
            .update({
              failed_2fa_attempts: nextFailed,
              twofa_locked_until: triggerLock
                ? new Date(Date.now() + LOCKOUT_MINUTES * 60 * 1000).toISOString()
                : null,
              updated_at: new Date().toISOString(),
            })
            .eq("user_id", userId);

          await logActivity(
            admin,
            userId,
            "TWOFA_FAILED",
            `Invalid recovery code entered on ${session.device_name}.`,
            session.device_name,
            session.id,
            triggerLock,
          );
          return jsonResponse(triggerLock ? 429 : 400, { error: "Invalid or already-used recovery code." });
        }

        await admin
          .from("user_recovery_codes")
          .update({ used_at: new Date().toISOString() })
          .eq("id", matched.id);

        const remainingCount = Math.max(0, (unusedCodes?.length ?? 1) - 1);
        await admin
          .from("user_security_state")
          .update({
            recovery_codes_remaining: remainingCount,
            failed_2fa_attempts: 0,
            twofa_locked_until: null,
            updated_at: new Date().toISOString(),
          })
          .eq("user_id", userId);

        await admin
          .from("user_sessions")
          .update({
            twofa_verified: true,
            twofa_verified_at: new Date().toISOString(),
            last_active_at: new Date().toISOString(),
          })
          .eq("id", session.id);

        await logActivity(
          admin,
          userId,
          "RECOVERY_CODE_USED",
          `Signed in with a one-time recovery code on ${session.device_name} (${remainingCount} left).`,
          session.device_name,
          session.id,
          true,
        );

        return jsonResponse(200, {
          verified: true,
          recovery_codes_remaining: remainingCount,
          session_id: session.id,
        });
      }

      case "regenerate_recovery_codes": {
        const session = await resolveSessionByHeader(admin, req, userId);
        if (!session || !session.twofa_verified || session.revoked_at !== null) {
          return jsonResponse(401, { error: "Verified 2FA session required." });
        }
        const totpCode = typeof body.code === "string" ? body.code.trim() : "";
        const { data: totpRow } = await admin
          .from("user_totp_secrets")
          .select("encrypted_secret, last_used_time_step")
          .eq("user_id", userId)
          .maybeSingle();

        if (!totpRow?.encrypted_secret) {
          return jsonResponse(400, { error: "2FA authenticator is not configured." });
        }

        const base32Secret = await decryptSecret(totpRow.encrypted_secret);
        const check = await verifyTotpWithReplayGuard(
          base32Secret,
          totpCode,
          Number(totpRow.last_used_time_step ?? 0),
        );
        if (!check.valid) {
          return jsonResponse(400, { error: "Enter a valid 6-digit authenticator code to regenerate recovery codes." });
        }

        await admin
          .from("user_totp_secrets")
          .update({ last_used_time_step: check.matchedStep, updated_at: new Date().toISOString() })
          .eq("user_id", userId);

        const freshCodes = generateRecoveryCodes(10);
        await admin.from("user_recovery_codes").delete().eq("user_id", userId);
        const rows = await Promise.all(
          freshCodes.map(async (rc) => ({
            user_id: userId,
            code_hash: await sha256Hex(`${userId}:${normalizeRecoveryCode(rc)}:${OTP_PEPPER}`),
          })),
        );
        await admin.from("user_recovery_codes").insert(rows);

        await admin
          .from("user_security_state")
          .update({
            recovery_codes_generated_at: new Date().toISOString(),
            recovery_codes_remaining: freshCodes.length,
            updated_at: new Date().toISOString(),
          })
          .eq("user_id", userId);

        await logActivity(
          admin,
          userId,
          "RECOVERY_CODES_REGENERATED",
          `Generated 10 new single-use recovery codes on ${session.device_name}.`,
          session.device_name,
          session.id,
        );

        return jsonResponse(200, { recovery_codes: freshCodes });
      }

      case "list_security_details": {
        const session = await resolveSessionByHeader(admin, req, userId);
        if (!session || !session.twofa_verified || session.revoked_at !== null) {
          return jsonResponse(401, { error: "Verified 2FA session required." });
        }

        const { data: sessions } = await admin
          .from("user_sessions")
          .select("id, device_id, device_name, platform, os_version, app_version, ip_prefix, twofa_verified, suspicious, created_at, last_active_at, revoked_at, revoke_reason")
          .eq("user_id", userId)
          .order("last_active_at", { ascending: false })
          .limit(20);

        const { data: activities } = await admin
          .from("login_activity")
          .select("id, event_type, device_name, summary, suspicious, created_at")
          .eq("user_id", userId)
          .order("created_at", { ascending: false })
          .limit(30);

        return jsonResponse(200, {
          current_session_id: session.id,
          email: userEmail,
          email_verified: Boolean(state.email_verified),
          totp_enrolled: Boolean(state.totp_enrolled),
          recovery_codes_remaining: state.recovery_codes_remaining ?? 0,
          suspicious_alert_active: Boolean(state.suspicious_alert_active),
          suspicious_alert_message: state.suspicious_alert_message ?? null,
          sessions: (sessions ?? []).map((s) => ({ ...s, is_current: s.id === session.id })),
          activities: activities ?? [],
        });
      }

      case "revoke_session": {
        const session = await resolveSessionByHeader(admin, req, userId);
        if (!session || !session.twofa_verified || session.revoked_at !== null) {
          return jsonResponse(401, { error: "Verified 2FA session required." });
        }

        const targetId = typeof body.target_session_id === "string" ? body.target_session_id.trim() : "";
        if (!targetId) return jsonResponse(400, { error: "Missing target_session_id." });

        const { data: target } = await admin
          .from("user_sessions")
          .select("id, device_name")
          .eq("id", targetId)
          .eq("user_id", userId)
          .maybeSingle();

        if (!target) return jsonResponse(404, { error: "Device session not found." });

        await admin
          .from("user_sessions")
          .update({ revoked_at: new Date().toISOString(), revoke_reason: "USER_REVOKED_DEVICE" })
          .eq("id", target.id)
          .eq("user_id", userId);

        await logActivity(
          admin,
          userId,
          "SESSION_REVOKED",
          `Signed out device session: ${target.device_name}.`,
          target.device_name,
          session.id,
        );

        return jsonResponse(200, { revoked_current: target.id === session.id });
      }

      case "revoke_all_sessions": {
        const session = await resolveSessionByHeader(admin, req, userId);
        if (!session || !session.twofa_verified || session.revoked_at !== null) {
          return jsonResponse(401, { error: "Verified 2FA session required." });
        }
        const includeCurrent = Boolean(body.include_current);
        const nowIso = new Date().toISOString();

        let query = admin
          .from("user_sessions")
          .update({
            revoked_at: nowIso,
            revoke_reason: includeCurrent ? "USER_LOGGED_OUT_ALL" : "USER_LOGGED_OUT_OTHER_DEVICES",
          })
          .eq("user_id", userId)
          .is("revoked_at", null);

        if (!includeCurrent) {
          query = query.neq("id", session.id);
        }
        await query;

        if (includeCurrent) {
          try {
            await admin.auth.admin.signOut(jwt, "global");
          } catch {
            // Device session revocation already enforces server-side termination
          }
        }

        await logActivity(
          admin,
          userId,
          "ALL_SESSIONS_REVOKED",
          includeCurrent
            ? `Logged out from ALL devices from ${session.device_name}.`
            : `Signed out all other devices from ${session.device_name}.`,
          session.device_name,
          session.id,
        );

        return jsonResponse(200, { revoked_all: true, signed_out_current: includeCurrent });
      }

      case "dismiss_suspicious_alert": {
        const session = await resolveSessionByHeader(admin, req, userId);
        if (!session || !session.twofa_verified || session.revoked_at !== null) {
          return jsonResponse(401, { error: "Verified 2FA session required." });
        }
        await admin
          .from("user_security_state")
          .update({
            suspicious_alert_active: false,
            suspicious_alert_message: null,
            updated_at: new Date().toISOString(),
          })
          .eq("user_id", userId);
        return jsonResponse(200, { cleared: true });
      }

      default:
        return jsonResponse(400, { error: `Unknown security action: ${action}` });
    }
  } catch (err) {
    console.error("morbil-security error:", err);
    return jsonResponse(500, { error: "Internal security service error. Please try again." });
  }
});
