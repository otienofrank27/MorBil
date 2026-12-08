import assert from "node:assert/strict";
import test from "node:test";
import {
  buildBrandedOtpEmail,
  MORBIL_OTP_EMAIL_SUBJECT,
  validateMorBilSenderIdentity,
} from "./emailTemplate.ts";
import {
  dispatchOtpEmailWithFailover,
  resolveConfiguredProviders,
  type EmailProviderConfig,
} from "./emailDelivery.ts";

function baseConfig(overrides: Partial<EmailProviderConfig> = {}): EmailProviderConfig {
  return {
    preferredProvider: "auto",
    fromEmail: "no-reply@mail.morbil.com",
    verifiedDomain: "mail.morbil.com",
    replyTo: "support@mail.morbil.com",
    allowSandboxSender: false,
    resendApiKey: "",
    brevoApiKey: "",
    sendgridApiKey: "",
    postmarkServerToken: "",
    mailgunApiKey: "",
    mailgunDomain: "",
    ...overrides,
  };
}

test("branded OTP email contains 6-digit code and zero verification links", () => {
  const email = buildBrandedOtpEmail({
    recipientName: "Marvin <Admin>",
    otpCode: "482910",
    expiryMinutes: 10,
    expiresAtIso: "2026-12-08T10:15:00.000Z",
  });

  assert.equal(email.subject, MORBIL_OTP_EMAIL_SUBJECT);
  assert.ok(email.html.includes("482910"));
  assert.ok(email.text.includes("482910"));
  assert.ok(email.html.includes("Hello Marvin &lt;Admin&gt;,"));
  assert.ok(email.text.includes("The MorBil Security Team"));
  assert.equal(/<a\s/i.test(email.html), false);
  assert.equal(/href=/i.test(email.html), false);
  assert.equal(/https?:\/\                             
});

test("sender validation enforces verified MorBil domain and blocks webmail/injection", () => {
  const valid = validateMorBilSenderIdentity("no-reply@mail.morbil.com", "mail.morbil.com");
  assert.equal(valid.fromHeader, "MorBil <no-reply@mail.morbil.com>");

  assert.throws(() => validateMorBilSenderIdentity("user@gmail.com"), /SENDER_DOMAIN_UNVERIFIED/);
  assert.throws(() => validateMorBilSenderIdentity("auth@supabase.co"), /SENDER_DOMAIN_UNVERIFIED/);
  assert.throws(() => validateMorBilSenderIdentity("no-reply@other.com", "mail.morbil.com"), /SENDER_DOMAIN_MISMATCH/);
  assert.throws(() => validateMorBilSenderIdentity("bad\r\n@mail.morbil.com"), /SENDER_IDENTITY_INVALID/);
});

test("dispatchOtpEmailWithFailover retries transient 503 and fails over to backup provider", async () => {
  const originalFetch = globalThis.fetch;
  const calledUrls: string[] = [];

  globalThis.fetch = async (input: string | URL | Request) => {
    const url = typeof input === "string" ? input : input instanceof URL ? input.toString() : input.url;
    calledUrls.push(url);
    if (url.includes("api.resend.com")) {
      return new Response(JSON.stringify({ message: "upstream unavailable" }), { status: 503 });
    }
    if (url.includes("api.brevo.com")) {
      return new Response(JSON.stringify({ messageId: "<brevo-msg-123>" }), { status: 201 });
    }
    return new Response("unexpected", { status: 500 });
  };

  try {
    const cfg = baseConfig({
      resendApiKey: "re_test_key",
      brevoApiKey: "xkeysib_test_key",
    });
    assert.deepEqual(resolveConfiguredProviders(cfg), ["resend", "brevo"]);

    const content = buildBrandedOtpEmail({
      recipientName: "Marvin",
      otpCode: "194028",
      expiryMinutes: 10,
      expiresAtIso: "2026-12-08T10:15:00.000Z",
    });

    const result = await dispatchOtpEmailWithFailover({
      cfg,
      recipientEmail: "marvin@example.com",
      content,
    });

    assert.equal(result.provider, "brevo");
    assert.equal(result.messageId, "<brevo-msg-123>");
    assert.equal(calledUrls.filter((u) => u.includes("api.resend.com")).length, 2);
    assert.equal(calledUrls.filter((u) => u.includes("api.brevo.com")).length, 1);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
