import { SignJWT } from 'jose';

const GOOGLE_OAUTH_TOKEN_URL = 'https://oauth2.googleapis.com/token';
const DEFAULT_SCOPES = [
  'https://www.googleapis.com/auth/cloud-platform',
  'https://www.googleapis.com/auth/datastore',
  'https://www.googleapis.com/auth/identitytoolkit',
].join(' ');

export type GoogleAuthErrorStage =
  | 'private_key_parse'
  | 'crypto_import'
  | 'oauth_http'
  | 'oauth_response';

export class GoogleAuthError extends Error {
  constructor(
    public readonly stage: GoogleAuthErrorStage,
    message: string,
    public readonly statusCode?: number,
    public readonly oauthCode?: string,
  ) {
    super(message);
    this.name = 'GoogleAuthError';
  }
}

interface CachedPrivateKey {
  fingerprint: string;
  key: CryptoKey;
}

interface CachedAccessToken {
  fingerprint: string;
  accessToken: string;
  expiresAtMs: number;
}

let cachedKey: CachedPrivateKey | null = null;
let cachedToken: CachedAccessToken | null = null;
let inFlightToken: { fingerprint: string; promise: Promise<string> } | null = null;

export function normalizePemPrivateKey(rawPem: string): string {
  return rawPem
    .replace(/\\\\r\\\\n|\\\\n|\\\\r/g, '\n')
    .replace(/\\r\\n|\\n|\\r/g, '\n')
    .trim();
}

function pemToPkcs8Bytes(pem: string): ArrayBuffer {
  const normalized = normalizePemPrivateKey(pem);
  const match = normalized.match(
    /-----BEGIN PRIVATE KEY-----([\s\S]+?)-----END PRIVATE KEY-----/,
  );
  if (!match) {
    throw new GoogleAuthError(
      'private_key_parse',
      'FIREBASE_PRIVATE_KEY is missing valid PKCS#8 PEM BEGIN/END markers.',
    );
  }
  const base64Body = match[1].replace(/\s+/g, '');
  let binary: string;
  try {
    binary = atob(base64Body);
  } catch {
    throw new GoogleAuthError(
      'private_key_parse',
      'FIREBASE_PRIVATE_KEY base64 body could not be decoded.',
    );
  }
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function computeFingerprint(clientEmail: string, privateKeyPem: string): Promise<string> {
  const data = new TextEncoder().encode(`${clientEmail}:${privateKeyPem.length}:${privateKeyPem.slice(-32)}`);
  const hash = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(hash))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

async function getSigningKey(clientEmail: string, privateKeyPem: string): Promise<{ key: CryptoKey; fingerprint: string }> {
  const fingerprint = await computeFingerprint(clientEmail, privateKeyPem);
  if (cachedKey && cachedKey.fingerprint === fingerprint) {
    return { key: cachedKey.key, fingerprint };
  }
  const pkcs8 = pemToPkcs8Bytes(privateKeyPem);
  let key: CryptoKey;
  try {
    key = await crypto.subtle.importKey(
      'pkcs8',
      pkcs8,
      {
        name: 'RSASSA-PKCS1-v1_5',
        hash: 'SHA-256',
      },
      false,
      ['sign'],
    );
  } catch (err) {
    const errName = err instanceof Error ? err.name : 'CryptoError';
    throw new GoogleAuthError(
      'crypto_import',
      `Failed to import PKCS#8 private key (${errName}).`,
    );
  }
  cachedKey = { fingerprint, key };
  return { key, fingerprint };
}

export interface GoogleServiceAccountConfig {
  clientEmail: string;
  privateKeyPem: string;
  fetchImpl?: typeof fetch;
  scopes?: string;
}

export class GoogleServiceAccountAuth {
  private readonly customFetch?: typeof fetch;
  private readonly scopes: string;

  constructor(private readonly config: GoogleServiceAccountConfig) {
    this.customFetch = config.fetchImpl;
    this.scopes = config.scopes ?? DEFAULT_SCOPES;
  }

  private callFetch(input: RequestInfo | URL, init?: RequestInit): Promise<Response> {
    return this.customFetch ? this.customFetch(input, init) : fetch(input, init);
  }

  async getAccessToken(): Promise<string> {
    const { key, fingerprint } = await getSigningKey(
      this.config.clientEmail,
      this.config.privateKeyPem,
    );

    const nowMs = Date.now();
    // Refresh 5 minutes before expiry to stay safely within OAuth2 token validity
    if (cachedToken && cachedToken.fingerprint === fingerprint && cachedToken.expiresAtMs - 300_000 > nowMs) {
      return cachedToken.accessToken;
    }

    if (inFlightToken && inFlightToken.fingerprint === fingerprint) {
      return inFlightToken.promise;
    }

    const tokenPromise = this.exchangeJwtForToken(key, fingerprint, nowMs);
    inFlightToken = { fingerprint, promise: tokenPromise };
    try {
      return await tokenPromise;
    } finally {
      if (inFlightToken?.promise === tokenPromise) {
        inFlightToken = null;
      }
    }
  }

  private async exchangeJwtForToken(
    key: CryptoKey,
    fingerprint: string,
    nowMs: number,
  ): Promise<string> {
    const nowSec = Math.floor(nowMs / 1000);
    const assertion = await new SignJWT({
      scope: this.scopes,
    })
      .setProtectedHeader({ alg: 'RS256', typ: 'JWT' })
      .setIssuer(this.config.clientEmail)
      .setSubject(this.config.clientEmail)
      .setAudience(GOOGLE_OAUTH_TOKEN_URL)
      .setIssuedAt(nowSec)
      .setExpirationTime(nowSec + 3600)
      .sign(key);

    const body = new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion,
    });

    const response = await this.callFetch(GOOGLE_OAUTH_TOKEN_URL, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
      },
      body: body.toString(),
    });

    if (!response.ok) {
      let oauthError: string | undefined;
      let oauthDescription: string | undefined;
      try {
        const errJson = (await response.json()) as {
          error?: unknown;
          error_description?: unknown;
        };
        if (typeof errJson.error === 'string') oauthError = errJson.error;
        if (typeof errJson.error_description === 'string') oauthDescription = errJson.error_description;
      } catch {
        // Ignore unparseable OAuth error response
      }
      const detail = [oauthError, oauthDescription].filter(Boolean).join(': ');
      throw new GoogleAuthError(
        'oauth_http',
        detail
          ? `Google OAuth2 token exchange failed (${response.status}): ${detail}`
          : `Google OAuth2 token exchange failed with status ${response.status}.`,
        response.status,
        oauthError,
      );
    }

    const payload = (await response.json()) as {
      access_token?: string;
      expires_in?: number;
    };

    if (!payload.access_token) {
      throw new GoogleAuthError(
        'oauth_response',
        'Google OAuth2 response did not contain access_token.',
      );
    }

    const expiresInSec = typeof payload.expires_in === 'number' ? payload.expires_in : 3600;
    cachedToken = {
      fingerprint,
      accessToken: payload.access_token,
      expiresAtMs: nowMs + expiresInSec * 1000,
    };
    return cachedToken.accessToken;
  }
}

export function resetGoogleAuthCacheForTests(): void {
  cachedKey = null;
  cachedToken = null;
  inFlightToken = null;
}
