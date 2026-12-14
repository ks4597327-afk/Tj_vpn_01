import { z } from 'zod';

export interface WorkerRateLimitBinding {
  limit(options: { key: string }): Promise<{ success: boolean }>;
}

export interface WorkerBindings {
  NODE_ENV?: string;
  CORS_ALLOWED_ORIGINS?: string;
  FIREBASE_PROJECT_ID?: string;
  FIRESTORE_DATABASE_ID?: string;
  RATE_LIMIT_MAX_PER_MIN?: string | number;
  FIREBASE_CLIENT_EMAIL?: string;
  FIREBASE_PRIVATE_KEY?: string;
  WG_AGENT_URL?: string;
  WG_AGENT_MTLS_TOKEN?: string;
  FIRESTORE_EMULATOR_HOST?: string;
  RATE_LIMITER?: WorkerRateLimitBinding;
}

const WorkerEnvSchema = z.object({
  NODE_ENV: z.enum(['development', 'test', 'production']).default('production'),
  CORS_ALLOWED_ORIGINS: z.string().default('http://localhost:5173'),
  FIREBASE_PROJECT_ID: z.string().trim().default(''),
  FIRESTORE_DATABASE_ID: z.string().trim().default(''),
  RATE_LIMIT_MAX_PER_MIN: z.coerce.number().int().min(1).max(5000).default(120),
  FIREBASE_CLIENT_EMAIL: z.string().trim().default(''),
  FIREBASE_PRIVATE_KEY: z.string().default(''),
  FIRESTORE_EMULATOR_HOST: z.string().trim().default(''),
});

export type WorkerAppEnv = z.infer<typeof WorkerEnvSchema> & {
  allowedOrigins: string[];
  hasServiceAccountCredentials: boolean;
};

function stripOptionalQuotes(value: string): string {
  const trimmed = value.trim();
  if (
    (trimmed.startsWith('"') && trimmed.endsWith('"')) ||
    (trimmed.startsWith("'") && trimmed.endsWith("'"))
  ) {
    return trimmed.slice(1, -1).trim();
  }
  return trimmed;
}

export function parseWorkerEnv(bindings: WorkerBindings): WorkerAppEnv {
  const parsed = WorkerEnvSchema.parse({
    NODE_ENV: bindings.NODE_ENV,
    CORS_ALLOWED_ORIGINS: bindings.CORS_ALLOWED_ORIGINS,
    FIREBASE_PROJECT_ID: bindings.FIREBASE_PROJECT_ID,
    FIRESTORE_DATABASE_ID: bindings.FIRESTORE_DATABASE_ID,
    RATE_LIMIT_MAX_PER_MIN: bindings.RATE_LIMIT_MAX_PER_MIN,
    FIREBASE_CLIENT_EMAIL: bindings.FIREBASE_CLIENT_EMAIL,
    FIREBASE_PRIVATE_KEY: bindings.FIREBASE_PRIVATE_KEY,
    FIRESTORE_EMULATOR_HOST: bindings.FIRESTORE_EMULATOR_HOST,
  });

  const cleanClientEmail = stripOptionalQuotes(parsed.FIREBASE_CLIENT_EMAIL);
  const cleanPrivateKey = stripOptionalQuotes(parsed.FIREBASE_PRIVATE_KEY);

  const allowedOrigins = parsed.CORS_ALLOWED_ORIGINS.split(',')
    .map((origin) => origin.trim())
    .filter((origin) => origin.length > 0);

  const hasValidPemMarkers =
    cleanPrivateKey.includes('-----BEGIN PRIVATE KEY-----') &&
    cleanPrivateKey.includes('-----END PRIVATE KEY-----');

  const hasServiceAccountCredentials =
    parsed.FIREBASE_PROJECT_ID.length > 0 &&
    cleanClientEmail.includes('@') &&
    hasValidPemMarkers;

  return {
    ...parsed,
    FIREBASE_CLIENT_EMAIL: cleanClientEmail,
    FIREBASE_PRIVATE_KEY: cleanPrivateKey,
    allowedOrigins,
    hasServiceAccountCredentials,
  };
}
