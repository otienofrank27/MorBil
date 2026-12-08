import test from "node:test";
import assert from "node:assert/strict";
import {
  buildBrandedOtpEmail,
  MORBIL_EMAIL_SIGNATURE,
  MORBIL_OTP_EMAIL_SUBJECT,
  MORBIL_PASSWORD_RESET_EMAIL_SUBJECT,
  validateMorBilSenderIdentity,
  validateOptionalReplyTo,
} from "./emailTemplate.ts";

test("enforces MorBil sender display name and rejects unverified or third-party domains", () => {
  const bare = validateMorBilSenderIdentity("no-reply@mail.morbil.com");
  assert.equal(bare.fromHeader, "MorBil <no-reply@mail.morbil.com>");
  assert.equal(bare.domain, "mail.morbil.com");

  const overridesDisplayName = validateMorBilSenderIdentity("Supabase Auth <verify@morbil.africa>");
  assert.equal(overridesDisplayName.fromHeader, "MorBil <verify@morbil.africa>");

  const strict = validateMorBilSenderIdentity("security@morbil.africa", "morbil.africa");
  assert.equal(strict.fromHeader, "MorBil <security@morbil.africa>");

  assert.throws(() => validateMorBilSenderIdentity(""), /SENDER_IDENTITY_NOT_CONFIGURED/);
  assert.throws(() => validateMorBilSenderIdentity("user@gmail.com"), /SENDER_DOMAIN_UNVERIFIED/);
  assert.throws(() => validateMorBilSenderIdentity("auth@supabase.co"), /SENDER_DOMAIN_UNVERIFIED/);
  assert.throws(() => validateMorBilSenderIdentity("onboarding@resend.dev"), /SENDER_DOMAIN_UNVERIFIED/);
  assert.throws(() => validateMorBilSenderIdentity("security@yourdomain.com"), /SENDER_DOMAIN_UNVERIFIED/);
  assert.throws(
    () => validateMorBilSenderIdentity("security@otherdomain.com", "morbil.africa"),
    /SENDER_DOMAIN_MISMATCH/,
  );
  assert.throws(
    () => validateMorBilSenderIdentity("bad\r\n@morbil.africa"),
    /SENDER_IDENTITY_INVALID/,
  );
});

test("validates optional reply-to stays on MorBil verified domain", () => {
  assert.equal(
    validateOptionalReplyTo("support@mail.morbil.com", "mail.morbil.com"),
    "MorBil <support@mail.morbil.com>",
  );
  assert.equal(validateOptionalReplyTo("spoof@gmail.com", "mail.morbil.com"), undefined);
});

test("renders branded MorBil OTP email with greeting, prominent code, expiry, warning, signature, and HTML escaping", () => {
  const result = buildBrandedOtpEmail({
    recipientName: "Amara <script>alert(1)</script> Okafor",
    otpCode: "482910",
    expiryMinutes: 10,
    expiresAtIso: "2026-12-08T08:36:00.000Z",
  });

  assert.equal(result.subject, MORBIL_OTP_EMAIL_SUBJECT);

                              
  assert.ok(result.text.includes("Hello Amara <script>alert(1)</script> Okafor,"));
  assert.ok(!result.html.includes("<script>alert(1)</script>"));
  assert.ok(result.html.includes("Hello Amara &lt;script&gt;alert(1)&lt;/script&gt; Okafor,"));

                                                                                                
  assert.ok(result.html.includes("482910"));
  assert.ok(result.text.includes("482910"));
  assert.ok(result.html.includes("10 minutes"));
  assert.ok(result.html.includes("08:36 UTC on Dec 08"));
  assert.ok(result.html.includes("Security Warning"));
  assert.ok(result.html.includes("Do not share this verification code with anyone"));
  assert.ok(result.html.includes(MORBIL_EMAIL_SIGNATURE));
  assert.ok(result.text.includes(MORBIL_EMAIL_SIGNATURE));
  assert.ok(result.html.includes("#070B14"));
  assert.ok(result.html.includes("#078BFF"));
  assert.ok(result.html.includes("#20C4FF"));
  assert.ok(!result.html.includes("Supabase"));
  assert.ok(!result.html.includes("AI Studio"));
  assert.equal(/<a\s/i.test(result.html), false);
});

test("blocks non-https logo URLs and renders hosted HTTPS logo when configured", () => {
  const blockedJs = buildBrandedOtpEmail({
    recipientName: "Wanjiku",
    otpCode: "112233",
    expiryMinutes: 10,
    expiresAtIso: "2026-12-08T09:00:00.000Z",
    logoUrl: "javascript:alert(1)",
  });
  assert.equal(blockedJs.html.includes("javascript:alert(1)"), false);
  assert.ok(blockedJs.html.includes(">M</div>"));

  const validHttps = buildBrandedOtpEmail({
    recipientName: "Wanjiku",
    otpCode: "112233",
    expiryMinutes: 10,
    expiresAtIso: "2026-12-08T09:00:00.000Z",
    logoUrl: "https://cdn.morbil.com/assets/logo.png",
  });
  assert.ok(validHttps.html.includes('src="https://cdn.morbil.com/assets/logo.png"'));
});

test("renders branded MorBil password recovery OTP email with zero links", () => {
  const recovery = buildBrandedOtpEmail({
    recipientName: "Marvin",
    otpCode: "904112",
    expiryMinutes: 10,
    expiresAtIso: "2026-12-08T10:30:00.000Z",
    purpose: "PASSWORD_RESET",
  });

  assert.equal(recovery.subject, MORBIL_PASSWORD_RESET_EMAIL_SUBJECT);
  assert.ok(recovery.html.includes("Password Recovery Code"));
  assert.ok(recovery.html.includes("904112"));
  assert.ok(recovery.text.includes("904112"));
  assert.ok(recovery.text.includes("password recovery"));
  assert.equal(/<a\s/i.test(recovery.html), false);
  assert.equal(/https?:\/\                                
});
