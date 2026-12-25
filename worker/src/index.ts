/**
 * RootEase — Cloudflare Worker для расшифровки токенов Google Play Integrity API.
 *
 * Принимает зашифрованный JWE-токен от Android-клиента RootEase, обменивает JWT
 * сервисного аккаунта Google Cloud на OAuth2 access_token, вызывает
 * `playintegrity.googleapis.com/v1/{package}/decodeIntegrityToken` и возвращает
 * нормализованный вердикт (BASIC / DEVICE / STRONG) без утечки секретов в APK.
 */

export interface Env {
  GOOGLE_CLOUD_PROJECT_NUMBER: string;
  GOOGLE_SA_CLIENT_EMAIL: string;
  GOOGLE_SA_PRIVATE_KEY: string;
  WORKER_API_KEY?: string;
}

interface DecodeRequestBody {
  token: string;
  packageName?: string;
}

interface PlayIntegrityPayload {
  requestDetails?: {
    requestPackageName?: string;
    timestampMillis?: string;
  };
  appIntegrity?: {
    appRecognitionVerdict?: string;
    packageName?: string;
    versionCode?: string;
  };
  deviceIntegrity?: {
    deviceRecognitionVerdict?: string[];
    recentDeviceActivity?: {
      deviceActivityLevel?: string;
    };
  };
  accountDetails?: {
    appLicensingVerdict?: string;
  };
  environmentDetails?: {
    playProtectVerdict?: string;
  };
}

// Простой in-memory rate limiter на isolate (для продакшена можно подключить KV / Durable Objects)
const rateLimitMap = new Map<string, { count: number; resetAt: number }>();
const RATE_LIMIT_MAX = 20; // максимум 20 проверок в минуту с одного IP
const RATE_LIMIT_WINDOW_MS = 60_000;

let cachedAccessToken: { token: string; expiresAt: number } | null = null;

const PLAY_INTEGRITY_SCOPE = "https://www.googleapis.com/auth/playintegrity";
const DEFAULT_PACKAGE_NAME = "io.rootease";

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const corsHeaders = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, X-RootEase-Key",
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse(
        { status: "ok", service: "rootease-integrity-worker" },
        200,
        corsHeaders
      );
    }

    if (request.method !== "POST" || url.pathname !== "/v1/play-integrity/decode") {
      return jsonResponse({ error: "Not found" }, 404, corsHeaders);
    }

    if (env.WORKER_API_KEY) {
      const providedKey = request.headers.get("X-RootEase-Key");
      if (providedKey !== env.WORKER_API_KEY) {
        return jsonResponse({ error: "Unauthorized" }, 401, corsHeaders);
      }
    }

    const clientIp = request.headers.get("CF-Connecting-IP") ?? "unknown";
    if (isRateLimited(clientIp)) {
      return jsonResponse(
        { error: "Too many requests. Please wait a minute before retrying." },
        429,
        corsHeaders
      );
    }

    let body: DecodeRequestBody;
    try {
      body = await request.json<DecodeRequestBody>();
    } catch {
      return jsonResponse({ error: "Invalid JSON payload" }, 400, corsHeaders);
    }

    if (!body.token || typeof body.token !== "string" || body.token.length < 20) {
      return jsonResponse({ error: "Missing or invalid integrity token" }, 400, corsHeaders);
    }

    try {
      const accessToken = await getGoogleAccessToken(env);
      const packageName = body.packageName || DEFAULT_PACKAGE_NAME;
      const endpoint = `https://playintegrity.googleapis.com/v1/${encodeURIComponent(
        packageName
      )}:decodeIntegrityToken`;

      const googleResponse = await fetch(endpoint, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ integrity_token: body.token }),
      });

      if (!googleResponse.ok) {
        const errText = await googleResponse.text();
        return jsonResponse(
          {
            error: "Google Play Integrity API error",
            status: googleResponse.status,
            details: errText.slice(0, 400),
          },
          502,
          corsHeaders
        );
      }

      const decoded = await googleResponse.json<{ tokenPayloadExternal?: PlayIntegrityPayload }>();
      const payload = decoded.tokenPayloadExternal;

      if (!payload) {
        return jsonResponse({ error: "Empty tokenPayloadExternal from Google" }, 502, corsHeaders);
      }

      const verdicts = payload.deviceIntegrity?.deviceRecognitionVerdict ?? [];
      const appVerdict = payload.appIntegrity?.appRecognitionVerdict ?? "UNKNOWN";
      const licensing = payload.accountDetails?.appLicensingVerdict ?? "UNKNOWN";

      return jsonResponse(
        {
          checkedAt: new Date().toISOString(),
          packageName: payload.requestDetails?.requestPackageName ?? packageName,
          verdicts: {
            basic: verdicts.includes("MEETS_BASIC_INTEGRITY"),
            device: verdicts.includes("MEETS_DEVICE_INTEGRITY"),
            strong: verdicts.includes("MEETS_STRONG_INTEGRITY"),
            virtual: verdicts.includes("MEETS_VIRTUAL_INTEGRITY"),
            raw: verdicts,
          },
          appRecognition: appVerdict,
          appLicensing: licensing,
          recentDeviceActivity:
            payload.deviceIntegrity?.recentDeviceActivity?.deviceActivityLevel ?? "UNKNOWN",
          playProtect: payload.environmentDetails?.playProtectVerdict ?? "UNKNOWN",
        },
        200,
        corsHeaders
      );
    } catch (err) {
      const message = err instanceof Error ? err.message : "Unexpected error";
      return jsonResponse({ error: message }, 500, corsHeaders);
    }
  },
};

function isRateLimited(ip: string): boolean {
  const now = Date.now();
  const entry = rateLimitMap.get(ip);
  if (!entry || now > entry.resetAt) {
    rateLimitMap.set(ip, { count: 1, resetAt: now + RATE_LIMIT_WINDOW_MS });
    return false;
  }
  entry.count += 1;
  return entry.count > RATE_LIMIT_MAX;
}

async function getGoogleAccessToken(env: Env): Promise<string> {
  if (cachedAccessToken && Date.now() < cachedAccessToken.expiresAt - 60_000) {
    return cachedAccessToken.token;
  }

  const nowSec = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claimSet = base64UrlEncode(
    JSON.stringify({
      iss: env.GOOGLE_SA_CLIENT_EMAIL,
      scope: PLAY_INTEGRITY_SCOPE,
      aud: "https://oauth2.googleapis.com/token",
      iat: nowSec,
      exp: nowSec + 3600,
    })
  );

  const unsignedJwt = `${header}.${claimSet}`;
  const signature = await signRs256(unsignedJwt, env.GOOGLE_SA_PRIVATE_KEY);
  const assertion = `${unsignedJwt}.${signature}`;

  const tokenResponse = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });

  if (!tokenResponse.ok) {
    const errText = await tokenResponse.text();
    throw new Error(`OAuth2 token exchange failed (${tokenResponse.status}): ${errText.slice(0, 200)}`);
  }

  const data = await tokenResponse.json<{ access_token: string; expires_in: number }>();
  cachedAccessToken = {
    token: data.access_token,
    expiresAt: Date.now() + data.expires_in * 1000,
  };
  return data.access_token;
}

async function signRs256(data: string, pemPrivateKey: string): Promise<string> {
  const pemContents = pemPrivateKey
    .replace(/\\n/g, "\n")
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s+/g, "");

  const binaryDer = Uint8Array.from(atob(pemContents), (c) => c.charCodeAt(0));

  const cryptoKey = await crypto.subtle.importKey(
    "pkcs8",
    binaryDer,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );

  const signatureBuffer = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    new TextEncoder().encode(data)
  );

  return base64UrlEncodeBytes(new Uint8Array(signatureBuffer));
}

function base64UrlEncode(input: string): string {
  return base64UrlEncodeBytes(new TextEncoder().encode(input));
}

function base64UrlEncodeBytes(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function jsonResponse(data: unknown, status: number, extraHeaders: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(data, null, 2), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...extraHeaders,
    },
  });
}
