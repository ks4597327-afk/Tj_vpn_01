import { createRemoteJWKSet, errors as joseErrors, jwtVerify } from 'jose';
import type { JWTVerifyGetKey } from 'jose';
import { DecodedFirebaseUser } from '../types/controlPlane.js';
import { GoogleServiceAccountAuth } from './googleAuth.js';

const FIREBASE_JWKS_URL = new URL(
  'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com',
);

const IDENTITY_TOOLKIT_BASE = 'https://identitytoolkit.googleapis.com/v1';

let defaultRemoteJwks: JWTVerifyGetKey | null = null;

function getDefaultFirebaseJwks(): JWTVerifyGetKey {
  if (!defaultRemoteJwks) {
    defaultRemoteJwks = createRemoteJWKSet(FIREBASE_JWKS_URL);
  }
  return defaultRemoteJwks;
}

export class FirebaseTokenError extends Error {
  constructor(
    public readonly code: 'TOKEN_EXPIRED' | 'TOKEN_REVOKED' | 'TOKEN_INVALID',
    message: string,
  ) {
    super(message);
  }
}

export interface FirebaseJwtVerifierOptions {
  projectId: string;
  googleAuth: GoogleServiceAccountAuth;
  jwks?: JWTVerifyGetKey;
  fetchImpl?: typeof fetch;
  checkRevoked?: boolean;
}

interface AccountsLookupResponse {
  users?: Array<{
    localId?: string;
    disabled?: boolean;
    validSince?: string;
    email?: string;
    emailVerified?: boolean;
  }>;
}

export class FirebaseJwtVerifier {
  private readonly jwks: JWTVerifyGetKey;
  private readonly customFetch?: typeof fetch;
  private readonly checkRevoked: boolean;

  constructor(private readonly options: FirebaseJwtVerifierOptions) {
    this.jwks = options.jwks ?? getDefaultFirebaseJwks();
    this.customFetch = options.fetchImpl;
    this.checkRevoked = options.checkRevoked ?? true;
  }

  private callFetch(input: RequestInfo | URL, init?: RequestInit): Promise<Response> {
    return this.customFetch ? this.customFetch(input, init) : fetch(input, init);
  }

  async verifyIdToken(idToken: string): Promise<DecodedFirebaseUser> {
    if (!idToken || idToken.length > 8192) {
      throw new FirebaseTokenError('TOKEN_INVALID', 'Invalid Firebase ID token.');
    }

    const issuer = `https://securetoken.google.com/${this.options.projectId}`;
    let payload: Record<string, unknown>;

    try {
      const verified = await jwtVerify(idToken, this.jwks, {
        algorithms: ['RS256'],
        issuer,
        audience: this.options.projectId,
        clockTolerance: 5,
      });
      payload = verified.payload as Record<string, unknown>;
    } catch (err) {
      if (err instanceof joseErrors.JWTExpired) {
        throw new FirebaseTokenError('TOKEN_EXPIRED', 'Firebase ID token has expired.');
      }
      throw new FirebaseTokenError('TOKEN_INVALID', 'Invalid Firebase ID token.');
    }

    const uid = typeof payload.sub === 'string' ? payload.sub : '';
    if (!uid || uid.length > 128) {
      throw new FirebaseTokenError('TOKEN_INVALID', 'Firebase ID token missing valid subject.');
    }

    const nowSec = Math.floor(Date.now() / 1000);
    const authTime = typeof payload.auth_time === 'number' ? payload.auth_time : undefined;
    if (authTime === undefined || authTime > nowSec + 300) {
      throw new FirebaseTokenError('TOKEN_INVALID', 'Firebase ID token has invalid auth_time.');
    }

    if (this.checkRevoked) {
      await this.assertNotRevokedOrDisabled(uid, authTime);
    }

    const firebaseClaim =
      payload.firebase && typeof payload.firebase === 'object'
        ? (payload.firebase as Record<string, unknown>)
        : {};
    const signInProvider =
      typeof firebaseClaim.sign_in_provider === 'string'
        ? firebaseClaim.sign_in_provider
        : 'unknown';
    const isAnonymous = signInProvider === 'anonymous';

    return {
      uid,
      email: typeof payload.email === 'string' ? payload.email : null,
      emailVerified: Boolean(payload.email_verified),
      name: typeof payload.name === 'string' ? payload.name : null,
      picture: typeof payload.picture === 'string' ? payload.picture : null,
      signInProvider,
      isAnonymous,
      isAdminClaim: payload.admin === true,
    };
  }

  private async assertNotRevokedOrDisabled(uid: string, authTimeSec: number): Promise<void> {
    const accessToken = await this.options.googleAuth.getAccessToken();
    const url = `${IDENTITY_TOOLKIT_BASE}/projects/${encodeURIComponent(this.options.projectId)}/accounts:lookup`;

    const response = await this.callFetch(url, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ localId: [uid] }),
    });

    if (!response.ok) {
      throw new FirebaseTokenError('TOKEN_INVALID', 'Unable to validate Firebase session state.');
    }

    const data = (await response.json()) as AccountsLookupResponse;
    const userRecord = data.users?.[0];
    if (!userRecord || userRecord.localId !== uid) {
      throw new FirebaseTokenError('TOKEN_INVALID', 'Firebase user record not found.');
    }

    if (userRecord.disabled === true) {
      throw new FirebaseTokenError('TOKEN_REVOKED', 'Firebase ID token was revoked.');
    }

    if (userRecord.validSince) {
      const validSinceSec = Number(userRecord.validSince);
      if (Number.isFinite(validSinceSec) && authTimeSec < validSinceSec) {
        throw new FirebaseTokenError('TOKEN_REVOKED', 'Firebase ID token was revoked.');
      }
    }
  }
}
