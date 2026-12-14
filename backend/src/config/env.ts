import dotenv from 'dotenv';
import { z } from 'zod';

dotenv.config();

const EnvSchema = z.object({
  PORT: z.coerce.number().int().min(1).max(65535).default(8080),
  NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
  CORS_ALLOWED_ORIGINS: z.string().default('http://localhost:5173'),
  FIREBASE_PROJECT_ID: z.string().optional().default(''),
  FIRESTORE_DATABASE_ID: z.string().optional().default(''),
  RATE_LIMIT_MAX_PER_MIN: z.coerce.number().int().min(1).max(5000).default(120),
});

export type AppEnv = z.infer<typeof EnvSchema> & {
  allowedOrigins: string[];
};

export function loadEnv(): AppEnv {
  const parsed = EnvSchema.parse(process.env);
  const allowedOrigins = parsed.CORS_ALLOWED_ORIGINS.split(',')
    .map((origin) => origin.trim())
    .filter((origin) => origin.length > 0);

  return {
    ...parsed,
    allowedOrigins,
  };
}
