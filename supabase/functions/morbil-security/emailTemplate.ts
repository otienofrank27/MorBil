                                                                                  
                                                                                                           

export const MORBIL_SENDER_DISPLAY_NAME = "MorBil";
export const MORBIL_OTP_EMAIL_SUBJECT = "MorBil – Email Verification Code";
export const MORBIL_PASSWORD_RESET_EMAIL_SUBJECT = "MorBil – Password Recovery Code";
export const MORBIL_EMAIL_SIGNATURE = "The MorBil Security Team";

const BLOCKED_SENDER_DOMAINS = new Set([
  "gmail.com",
  "googlemail.com",
  "yahoo.com",
  "yahoo.co.uk",
  "outlook.com",
  "hotmail.com",
  "live.com",
  "msn.com",
  "icloud.com",
  "me.com",
  "aol.com",
  "proton.me",
  "protonmail.com",
  "resend.dev",
  "onresend.com",
  "supabase.co",
  "supabase.io",
  "supabase.com",
  "google.com",
  "aistudio.google.com",
  "example.com",
  "example.org",
  "example.net",
  "yourdomain.com",
  "domain.com",
  "test.com",
  "localhost",
]);

const EMAIL_PATTERN = /^[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+$/;

export interface ValidatedSenderIdentity {
  emailAddress: string;
  domain: string;
  fromHeader: string;
}

export function validateMorBilSenderIdentity(
  rawFrom: string,
  expectedDomain?: string,
  allowSandboxSender = false,
): ValidatedSenderIdentity {
  if (/[\r\n\0]/.test(rawFrom)) {
    throw new Error("SENDER_IDENTITY_INVALID");
  }
  const cleaned = rawFrom.trim();
  if (!cleaned) {
    throw new Error("SENDER_IDENTITY_NOT_CONFIGURED");
  }

  let candidateEmail = cleaned;
  const angleMatch = cleaned.match(/<([^<>]+)>/);
  if (angleMatch) {
    candidateEmail = angleMatch[1].trim();
  }

  if (!EMAIL_PATTERN.test(candidateEmail) || candidateEmail.length > 254) {
    throw new Error("SENDER_IDENTITY_INVALID");
  }

  const atIndex = candidateEmail.lastIndexOf("@");
  const domain = candidateEmail.slice(atIndex + 1).toLowerCase();

  const isResendSandbox = allowSandboxSender && candidateEmail.toLowerCase() === "onboarding@resend.dev";
  if (!isResendSandbox && BLOCKED_SENDER_DOMAINS.has(domain)) {
    throw new Error("SENDER_DOMAIN_UNVERIFIED");
  }

  const normalizedExpected = expectedDomain?.trim().toLowerCase() ?? "";
  if (normalizedExpected && domain !== normalizedExpected) {
    throw new Error("SENDER_DOMAIN_MISMATCH");
  }

  return {
    emailAddress: candidateEmail,
    domain,
    fromHeader: `${MORBIL_SENDER_DISPLAY_NAME} <${candidateEmail}>`,
  };
}

export function validateOptionalReplyTo(
  rawReplyTo: string | undefined,
  senderDomain: string,
): string | undefined {
  const raw = rawReplyTo ?? "";
  if (/[\r\n\0]/.test(raw)) return undefined;
  const cleaned = raw.trim();
  if (!cleaned) return undefined;
  const match = cleaned.match(/<([^<>]+)>/);
  const address = match ? match[1].trim() : cleaned;
  if (!EMAIL_PATTERN.test(address)) return undefined;
  const domain = address.slice(address.lastIndexOf("@") + 1).toLowerCase();
  if (domain !== senderDomain.toLowerCase()) {
    return undefined;
  }
  return `${MORBIL_SENDER_DISPLAY_NAME} <${address}>`;
}

export function sanitizeRecipientName(rawName: string | null | undefined): string {
  const cleaned = (rawName ?? "")
    .replace(/[\r\n\t\0]/g, " ")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 60);
  return cleaned.length > 0 ? cleaned : "MorBil Member";
}

export function escapeHtml(input: string): string {
  return input
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;")
    .replace(/`/g, "&#96;");
}

export function resolveOptionalLogoUrl(rawUrl: string | undefined): string | null {
  const candidate = (rawUrl ?? "").trim();
  if (!candidate) return null;
  try {
    const parsed = new URL(candidate);
    if (parsed.protocol === "https:") {
      return parsed.toString();
    }
  } catch {
    // Fall back to lightweight inline HTML monogram badge
  }
  return null;
}

export function formatUtcExpirationLabel(expiresAtIso: string): string {
  const date = new Date(expiresAtIso);
  if (Number.isNaN(date.getTime())) {
    return "10 minutes from dispatch";
  }
  const hours = date.getUTCHours().toString().padStart(2, "0");
  const mins = date.getUTCMinutes().toString().padStart(2, "0");
  const months = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
  const month = months[date.getUTCMonth()] ?? "";
  const day = date.getUTCDate().toString().padStart(2, "0");
  return `${hours}:${mins} UTC on ${month} ${day}`;
}

export type OtpEmailPurpose = "EMAIL_VERIFY" | "PASSWORD_RESET";

export interface BrandedOtpEmailContent {
  subject: string;
  recipientName: string;
  text: string;
  html: string;
}

export function buildBrandedOtpEmail(params: {
  recipientName?: string | null;
  otpCode: string;
  expiryMinutes: number;
  expiresAtIso: string;
  logoUrl?: string;
  purpose?: OtpEmailPurpose;
}): BrandedOtpEmailContent {
  const purpose: OtpEmailPurpose = params.purpose === "PASSWORD_RESET" ? "PASSWORD_RESET" : "EMAIL_VERIFY";
  const subject = purpose === "PASSWORD_RESET" ? MORBIL_PASSWORD_RESET_EMAIL_SUBJECT : MORBIL_OTP_EMAIL_SUBJECT;
  const safeName = sanitizeRecipientName(params.recipientName);
  const escapedName = escapeHtml(safeName);
  const cleanOtp = params.otpCode.trim();
  const escapedOtp = escapeHtml(cleanOtp);
  const expiryMinutes = Math.max(1, Math.round(params.expiryMinutes));
  const expiresUtcLabel = formatUtcExpirationLabel(params.expiresAtIso);
  const escapedExpiresUtc = escapeHtml(expiresUtcLabel);
  const hostedLogoUrl = resolveOptionalLogoUrl(params.logoUrl);

  const logoCellHtml = hostedLogoUrl
    ? `<img src="${escapeHtml(hostedLogoUrl)}" width="42" height="42" alt="MorBil" style="display:block; width:42px; height:42px; border-radius:10px; border:0;" />`
    : `<div style="width:40px; height:40px; border-radius:10px; background-color:#0F172B; border:2px solid #1D293D; text-align:center; line-height:40px; font-weight:800; font-size:20px; color:#20C4FF;">M</div>`;

  const plainIntro = purpose === "PASSWORD_RESET"
    ? "You requested a password recovery code for your MorBil account."
    : "You are verifying your email address to activate your MorBil account.";
  const plainAction = purpose === "PASSWORD_RESET"
    ? "Enter this 6-digit password recovery code in the MorBil app along with your new password:"
    : "Enter this 6-digit verification code in the MorBil app:";
  const plainIgnore = purpose === "PASSWORD_RESET"
    ? "If you did not request a password reset, no changes have been made—ignore this email and review your active sessions in MorBil."
    : "If you did not initiate this MorBil account verification, please ignore this email or review your account security immediately.";

  const preheaderText = purpose === "PASSWORD_RESET"
    ? `Your MorBil password recovery code is ${escapedOtp}. Expires in ${expiryMinutes} minutes. Never share this code.`
    : `Your MorBil verification code is ${escapedOtp}. Expires in ${expiryMinutes} minutes. Never share this code.`;

  const htmlLead = purpose === "PASSWORD_RESET"
    ? `We received a request to reset the password for your <strong style="color:#F8FAFF;">MorBil</strong> account. Enter the six-digit recovery code below in the MorBil app to set a new password. All existing device sessions will be signed out once updated.`
    : `You are verifying your email address to finish securing your <strong style="color:#F8FAFF;">MorBil</strong> account. Enter the six-digit verification code below in the MorBil app to confirm your email and proceed to two-factor authentication setup.`;

  const codeBoxLabel = purpose === "PASSWORD_RESET" ? "Password Recovery Code" : "Email Verification Code";
  const footerLine = purpose === "PASSWORD_RESET"
    ? "This automated security message was sent exclusively to your registered email address for your MorBil password recovery request."
    : "This automated security message was sent exclusively to your registered email address for your MorBil account verification.";

  const text = [
    `Hello ${safeName},`,
    "",
    plainIntro,
    plainAction,
    "",
    `    ${cleanOtp}`,
    "",
    `Expiration time: This code is valid for ${expiryMinutes} minutes (expires at ${expiresUtcLabel}).`,
    "",
    "Security Warning: Do not share this verification code with anyone, including anyone claiming to represent MorBil. Our team will never ask you for your verification code or password.",
    "",
    plainIgnore,
    "",
    MORBIL_EMAIL_SIGNATURE,
  ].join("\n");

  const html = `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <meta name="color-scheme" content="dark" />
  <meta name="supported-color-schemes" content="dark" />
  <title>${escapeHtml(subject)}</title>
</head>
<body style="margin:0; padding:0; background-color:#070B14; color:#F8FAFF; font-family:-apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;">
  <div style="display:none; max-height:0; overflow:hidden; opacity:0; mso-hide:all;">
    ${preheaderText}
  </div>
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="background-color:#070B14; width:100%;">
    <tr>
      <td align="center" style="padding:32px 16px;">
        <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="max-width:560px; background-color:#0D1422; border:1px solid #1E3250; border-radius:20px; overflow:hidden;">
          <tr>
            <td style="height:4px; background:linear-gradient(90deg, #078BFF 0%, #20C4FF 100%); background-color:#078BFF; font-size:0; line-height:0;">&nbsp;</td>
          </tr>
          <tr>
            <td style="padding:28px 32px 18px 32px; border-bottom:1px solid #1A2942;">
              <table role="presentation" cellspacing="0" cellpadding="0" border="0">
                <tr>
                  <td style="vertical-align:middle; padding-right:12px;">
                    ${logoCellHtml}
                  </td>
                  <td style="vertical-align:middle;">
                    <span style="font-size:22px; font-weight:700; letter-spacing:0.3px; color:#F8FAFF; line-height:1.1;">MorBil</span>
                  </td>
                </tr>
              </table>
            </td>
          </tr>
          <tr>
            <td style="padding:28px 32px 24px 32px;">
              <h1 style="margin:0 0 14px 0; font-size:22px; font-weight:700; line-height:1.3; color:#F8FAFF;">
                Hello ${escapedName},
              </h1>
              <p style="margin:0 0 22px 0; font-size:15px; line-height:1.6; color:#9BAAC0;">
                ${htmlLead}
              </p>

              <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="background-color:#111B2B; border:1px solid #1E3B63; border-radius:16px; margin:0 0 22px 0;">
                <tr>
                  <td align="center" style="padding:24px 20px;">
                    <div style="font-size:11px; font-weight:600; letter-spacing:1.6px; text-transform:uppercase; color:#9BAAC0; margin:0 0 10px 0;">
                      ${codeBoxLabel}
                    </div>
                    <div style="display:inline-block; background-color:#172438; border:1px solid #078BFF; border-radius:12px; padding:14px 26px; font-family:'SFMono-Regular', Consolas, 'Liberation Mono', Menlo, monospace; font-size:34px; font-weight:700; letter-spacing:8px; color:#20C4FF; line-height:1.2;">
                      ${escapedOtp}
                    </div>
                    <div style="margin:14px 0 0 0; font-size:13px; color:#9BAAC0;">
                      Expires in <strong style="color:#F8FAFF;">${expiryMinutes} minutes</strong> (${escapedExpiresUtc})
                    </div>
                  </td>
                </tr>
              </table>

              <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="background-color:#111B2B; border:1px solid #233858; border-left:3px solid #078BFF; border-radius:12px; margin:0 0 24px 0;">
                <tr>
                  <td style="padding:14px 16px;">
                    <div style="font-size:13px; font-weight:700; color:#F8FAFF; margin:0 0 4px 0;">
                      Security Warning
                    </div>
                    <div style="font-size:13px; line-height:1.55; color:#9BAAC0;">
                      Do not share this verification code with anyone. <strong style="color:#F8FAFF;">MorBil</strong> will never call, message, or ask you to read this code aloud. If you did not request this verification, you can safely ignore this message.
                    </div>
                  </td>
                </tr>
              </table>

              <p style="margin:0; font-size:14px; line-height:1.6; color:#9BAAC0;">
                Sincerely,<br />
                <strong style="color:#F8FAFF;">${MORBIL_EMAIL_SIGNATURE}</strong>
              </p>
            </td>
          </tr>
          <tr>
            <td style="padding:18px 32px 22px 32px; background-color:#0A101C; border-top:1px solid #1A2942;">
              <p style="margin:0; font-size:12px; line-height:1.5; color:#9BAAC0;">
                ${footerLine}
              </p>
            </td>
          </tr>
        </table>
      </td>
    </tr>
  </table>
</body>
</html>`;

  return {
    subject,
    recipientName: safeName,
    text,
    html,
  };
}
