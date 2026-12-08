                                                            
                                                                                                         

import {
  type BrandedOtpEmailContent,
  MORBIL_SENDER_DISPLAY_NAME,
  type ValidatedSenderIdentity,
  validateMorBilSenderIdentity,
  validateOptionalReplyTo,
} from "./emailTemplate.ts";

export type EmailProviderName = "resend" | "brevo" | "sendgrid" | "postmark" | "mailgun";

export interface EmailProviderConfig {
  preferredProvider: string;
  fromEmail: string;
  verifiedDomain: string;
  replyTo: string;
  allowSandboxSender: boolean;
  resendApiKey: string;
  brevoApiKey: string;
  sendgridApiKey: string;
  postmarkServerToken: string;
  mailgunApiKey: string;
  mailgunDomain: string;
}

export interface EmailDeliveryResult {
  provider: EmailProviderName;
  messageId: string | null;
  attempts: number;
  latencyMs: number;
}

const REQUEST_TIMEOUT_MS = 6_000;
const RETRYABLE_HTTP_STATUS = new Set([408, 425, 429, 500, 502, 503, 504]);

function delayMs(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function isRetryableStatus(status: number): boolean {
  return RETRYABLE_HTTP_STATUS.has(status);
}

export function resolveConfiguredProviders(cfg: EmailProviderConfig): EmailProviderName[] {
  const available: EmailProviderName[] = [];
  if (cfg.resendApiKey.trim()) available.push("resend");
  if (cfg.brevoApiKey.trim()) available.push("brevo");
  if (cfg.sendgridApiKey.trim()) available.push("sendgrid");
  if (cfg.postmarkServerToken.trim()) available.push("postmark");
  if (cfg.mailgunApiKey.trim() && cfg.mailgunDomain.trim()) available.push("mailgun");

  const preferred = cfg.preferredProvider.trim().toLowerCase() as EmailProviderName;
  if (preferred && available.includes(preferred)) {
    return [preferred, ...available.filter((p) => p !== preferred)];
  }
  return available;
}

async function fetchWithTimeout(
  url: string,
  init: RequestInit,
  timeoutMs = REQUEST_TIMEOUT_MS,
): Promise<Response> {
  return await fetch(url, {
    ...init,
    signal: AbortSignal.timeout(timeoutMs),
  });
}

async function sendViaResend(
  apiKey: string,
  sender: ValidatedSenderIdentity,
  replyTo: string | undefined,
  recipientEmail: string,
  content: BrandedOtpEmailContent,
): Promise<Response> {
  const payload: Record<string, unknown> = {
    from: sender.fromHeader,
    to: [recipientEmail],
    subject: content.subject,
    text: content.text,
    html: content.html,
    headers: {
      "X-Entity-Ref-ID": crypto.randomUUID(),
    },
  };
  if (replyTo) payload.reply_to = replyTo;

  return await fetchWithTimeout("https://api.resend.com/emails", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(payload),
  });
}

async function sendViaBrevo(
  apiKey: string,
  sender: ValidatedSenderIdentity,
  replyTo: string | undefined,
  recipientEmail: string,
  content: BrandedOtpEmailContent,
): Promise<Response> {
  const payload: Record<string, unknown> = {
    sender: {
      name: MORBIL_SENDER_DISPLAY_NAME,
      email: sender.emailAddress,
    },
    to: [
      {
        email: recipientEmail,
        name: content.recipientName,
      },
    ],
    subject: content.subject,
    htmlContent: content.html,
    textContent: content.text,
    headers: {
      "X-Entity-Ref-ID": crypto.randomUUID(),
    },
  };
  if (replyTo) {
    const emailMatch = replyTo.match(/<([^<>]+)>/);
    payload.replyTo = {
      name: MORBIL_SENDER_DISPLAY_NAME,
      email: emailMatch ? emailMatch[1] : replyTo,
    };
  }

  return await fetchWithTimeout("https://api.brevo.com/v3/smtp/email", {
    method: "POST",
    headers: {
      "api-key": apiKey,
      Accept: "application/json",
      "Content-Type": "application/json",
    },
    body: JSON.stringify(payload),
  });
}

async function sendViaSendGrid(
  apiKey: string,
  sender: ValidatedSenderIdentity,
  replyTo: string | undefined,
  recipientEmail: string,
  content: BrandedOtpEmailContent,
): Promise<Response> {
  const payload: Record<string, unknown> = {
    personalizations: [
      {
        to: [{ email: recipientEmail, name: content.recipientName }],
      },
    ],
    from: {
      email: sender.emailAddress,
      name: MORBIL_SENDER_DISPLAY_NAME,
    },
    subject: content.subject,
    content: [
      { type: "text/plain", value: content.text },
      { type: "text/html", value: content.html },
    ],
  };
  if (replyTo) {
    const emailMatch = replyTo.match(/<([^<>]+)>/);
    payload.reply_to = {
      email: emailMatch ? emailMatch[1] : replyTo,
      name: MORBIL_SENDER_DISPLAY_NAME,
    };
  }

  return await fetchWithTimeout("https://api.sendgrid.com/v3/mail/send", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(payload),
  });
}

async function sendViaPostmark(
  serverToken: string,
  sender: ValidatedSenderIdentity,
  replyTo: string | undefined,
  recipientEmail: string,
  content: BrandedOtpEmailContent,
): Promise<Response> {
  const payload: Record<string, unknown> = {
    From: sender.fromHeader,
    To: recipientEmail,
    Subject: content.subject,
    TextBody: content.text,
    HtmlBody: content.html,
    MessageStream: "outbound",
  };
  if (replyTo) {
    const emailMatch = replyTo.match(/<([^<>]+)>/);
    payload.ReplyTo = emailMatch ? emailMatch[1] : replyTo;
  }

  return await fetchWithTimeout("https://api.postmarkapp.com/email", {
    method: "POST",
    headers: {
      "X-Postmark-Server-Token": serverToken,
      Accept: "application/json",
      "Content-Type": "application/json",
    },
    body: JSON.stringify(payload),
  });
}

async function sendViaMailgun(
  apiKey: string,
  domain: string,
  sender: ValidatedSenderIdentity,
  replyTo: string | undefined,
  recipientEmail: string,
  content: BrandedOtpEmailContent,
): Promise<Response> {
  const form = new URLSearchParams();
  form.set("from", sender.fromHeader);
  form.set("to", recipientEmail);
  form.set("subject", content.subject);
  form.set("text", content.text);
  form.set("html", content.html);
  if (replyTo) {
    form.set("h:Reply-To", replyTo);
  }

  const basicAuth = btoa(`api:${apiKey}`);
  return await fetchWithTimeout(`https://api.mailgun.net/v3/${encodeURIComponent(domain)}/messages`, {
    method: "POST",
    headers: {
      Authorization: `Basic ${basicAuth}`,
      "Content-Type": "application/x-www-form-urlencoded",
    },
    body: form.toString(),
  });
}

async function dispatchOnce(
  provider: EmailProviderName,
  cfg: EmailProviderConfig,
  sender: ValidatedSenderIdentity,
  replyTo: string | undefined,
  recipientEmail: string,
  content: BrandedOtpEmailContent,
): Promise<Response> {
  switch (provider) {
    case "resend":
      return await sendViaResend(cfg.resendApiKey.trim(), sender, replyTo, recipientEmail, content);
    case "brevo":
      return await sendViaBrevo(cfg.brevoApiKey.trim(), sender, replyTo, recipientEmail, content);
    case "sendgrid":
      return await sendViaSendGrid(cfg.sendgridApiKey.trim(), sender, replyTo, recipientEmail, content);
    case "postmark":
      return await sendViaPostmark(cfg.postmarkServerToken.trim(), sender, replyTo, recipientEmail, content);
    case "mailgun":
      return await sendViaMailgun(
        cfg.mailgunApiKey.trim(),
        cfg.mailgunDomain.trim(),
        sender,
        replyTo,
        recipientEmail,
        content,
      );
  }
}

function extractMessageId(provider: EmailProviderName, rawBody: string, headers: Headers): string | null {
  try {
    const obj = JSON.parse(rawBody || "{}") as Record<string, unknown>;
    if (provider === "resend" && typeof obj.id === "string") return obj.id;
    if (provider === "brevo" && typeof obj.messageId === "string") return obj.messageId;
    if (provider === "postmark" && typeof obj.MessageID === "string") return obj.MessageID;
    if (provider === "mailgun" && typeof obj.id === "string") return obj.id;
  } catch {
                                                            
  }
  return headers.get("x-message-id") ?? headers.get("x-request-id") ?? null;
}

export async function dispatchOtpEmailWithFailover(params: {
  cfg: EmailProviderConfig;
  recipientEmail: string;
  content: BrandedOtpEmailContent;
}): Promise<EmailDeliveryResult> {
  const { cfg, recipientEmail, content } = params;
  const providers = resolveConfiguredProviders(cfg);
  if (providers.length === 0) {
    throw new Error("EMAIL_DELIVERY_NOT_CONFIGURED");
  }

  const sender = validateMorBilSenderIdentity(
    cfg.fromEmail,
    cfg.verifiedDomain,
    cfg.allowSandboxSender,
  );
  const replyTo = validateOptionalReplyTo(cfg.replyTo, sender.domain);

  const startedAt = Date.now();
  let totalAttempts = 0;
  let lastErrorCode = "EMAIL_DELIVERY_FAILED";

  for (const provider of providers) {
    for (let attempt = 1; attempt <= 2; attempt++) {
      totalAttempts += 1;
      try {
        const resp = await dispatchOnce(provider, cfg, sender, replyTo, recipientEmail, content);
        const rawBody = await resp.text();

        if (resp.ok) {
          return {
            provider,
            messageId: extractMessageId(provider, rawBody, resp.headers),
            attempts: totalAttempts,
            latencyMs: Date.now() - startedAt,
          };
        }

        console.error(
          `[${provider}] email delivery error (attempt ${attempt}, status ${resp.status}):`,
          rawBody.slice(0, 500),
        );

        const lowerBody = rawBody.toLowerCase();
        if (resp.status === 401) {
          lastErrorCode = "EMAIL_PROVIDER_AUTH_FAILED";
          break;                                               
        }
        if (resp.status === 403 && (lowerBody.includes("domain") || lowerBody.includes("sender"))) {
          lastErrorCode = "SENDER_DOMAIN_UNVERIFIED_AT_PROVIDER";
          break;                                                         
        }

        if (isRetryableStatus(resp.status) && attempt < 2) {
          lastErrorCode = resp.status === 429 ? "EMAIL_PROVIDER_RATE_LIMITED" : "EMAIL_DELIVERY_FAILED";
          await delayMs(250 * attempt);
          continue;
        }

        lastErrorCode = resp.status === 429 ? "EMAIL_PROVIDER_RATE_LIMITED" : "EMAIL_DELIVERY_FAILED";
        break;
      } catch (err) {
        const isTimeout = err instanceof DOMException && err.name === "TimeoutError";
        console.error(
          `[${provider}] email delivery exception (attempt ${attempt}):`,
          isTimeout ? "Timeout after 6000ms" : err,
        );
        lastErrorCode = isTimeout ? "EMAIL_DELIVERY_TIMEOUT" : "EMAIL_DELIVERY_FAILED";
        if (attempt < 2) {
          await delayMs(250 * attempt);
          continue;
        }
      }
    }
  }

  throw new Error(lastErrorCode);
}
