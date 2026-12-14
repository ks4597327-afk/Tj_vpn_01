import { Hono } from 'hono';
import { bodyLimit } from 'hono/body-limit';
import { secureHeaders } from 'hono/secure-headers';
import { parseWorkerEnv, WorkerAppEnv, WorkerBindings, WorkerRateLimitBinding } from './config/env.js';
import { WorkerAppVariables } from './middleware/auth.js';
import { createApiV1Routes } from './routes/apiV1.js';
import {
  ControlPlaneHttpError,
  ControlPlaneStore,
  createWorkerControlPlane,
} from './services/controlPlaneStore.js';

export interface CreateWorkerAppOptions {
  env: WorkerAppEnv;
  store?: ControlPlaneStore;
  rateLimiter?: WorkerRateLimitBinding;
}

export function createWorkerApp(options: CreateWorkerAppOptions): Hono<{ Variables: WorkerAppVariables }> {
  const { env } = options;
  const store = options.store ?? createWorkerControlPlane(env);
  const app = new Hono<{ Variables: WorkerAppVariables }>();

  app.use('*', secureHeaders());

  app.use(
    '*',
    bodyLimit({
      maxSize: 64 * 1024,
      onError: (c) =>
        c.json(
          {
            error: 'PAYLOAD_TOO_LARGE',
            message: 'Request body exceeds the 64KB limit.',
          },
          413,
        ),
    }),
  );

  // Explicit CORS origin allowlist matching Express control-plane behavior
  app.use('*', async (c, next) => {
    const origin = c.req.header('origin');
    if (origin) {
      if (!env.allowedOrigins.includes(origin)) {
        return c.json(
          {
            error: 'CORS_FORBIDDEN',
            message: 'Origin not allowed by CORS policy.',
          },
          403,
        );
      }
      c.header('Access-Control-Allow-Origin', origin);
      c.header('Access-Control-Allow-Credentials', 'true');
      c.header('Vary', 'Origin');
      c.header('Access-Control-Allow-Methods', 'GET,POST,PATCH,DELETE,OPTIONS');
      c.header('Access-Control-Allow-Headers', 'Authorization,Content-Type');
      if (c.req.method === 'OPTIONS') {
        return c.body(null, 204);
      }
    }
    await next();
  });

  // Edge Rate Limiting via Cloudflare [[ratelimits]] binding (never isolate-local Maps in production)
  app.use('*', async (c, next) => {
    c.header('RateLimit-Limit', String(env.RATE_LIMIT_MAX_PER_MIN));
    if (options.rateLimiter) {
      const clientKey =
        c.req.header('cf-connecting-ip') ??
        c.req.header('x-forwarded-for')?.split(',')[0]?.trim() ??
        'anonymous-client';
      const { success } = await options.rateLimiter.limit({ key: clientKey });
      if (!success) {
        c.header('Retry-After', '60');
        return c.json(
          {
            error: 'RATE_LIMITED',
            message: 'Too many requests. Please slow down.',
          },
          429,
        );
      }
    }
    await next();
  });

  app.get('/healthz', (c) => {
    return c.json(
      {
        service: 'tj-vpn-backend',
        runtime: 'cloudflare-workers',
        status: store.isConfigured ? 'ready' : 'awaiting_firebase_credentials',
        milestone: 3,
        firebaseConfigured: env.FIREBASE_PROJECT_ID.length > 0 && store.isConfigured,
        firestoreDatabaseConfigured: env.FIRESTORE_DATABASE_ID.length > 0,
        timestamp: new Date().toISOString(),
      },
      200,
    );
  });

  app.route('/api/v1', createApiV1Routes(store));

  app.notFound((c) => {
    return c.json(
      {
        error: 'NOT_FOUND',
        message: 'Requested endpoint does not exist.',
      },
      404,
    );
  });

  app.onError((err, c) => {
    if (err instanceof ControlPlaneHttpError) {
      return c.json(
        {
          error: err.code,
          message: err.message,
        },
        err.statusCode as 400 | 401 | 403 | 404 | 409 | 500 | 503,
      );
    }
    return c.json(
      {
        error: 'INTERNAL_ERROR',
        message: 'Unexpected server error.',
      },
      500,
    );
  });

  return app;
}

export function handleWorkerRequest(request: Request, bindings: WorkerBindings): Promise<Response> | Response {
  let env: WorkerAppEnv;
  try {
    env = parseWorkerEnv(bindings);
  } catch {
    return new Response(
      JSON.stringify({
        error: 'CONFIGURATION_ERROR',
        message: 'Worker environment configuration is invalid.',
      }),
      {
        status: 500,
        headers: { 'Content-Type': 'application/json' },
      },
    );
  }

  const app = createWorkerApp({
    env,
    rateLimiter: bindings.RATE_LIMITER,
  });
  return app.fetch(request, bindings);
}
