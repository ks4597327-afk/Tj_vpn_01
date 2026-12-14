import cors from 'cors';
import express, { NextFunction, Request, Response } from 'express';
import rateLimit from 'express-rate-limit';
import helmet from 'helmet';
import { AppEnv } from './config/env.js';
import { createApiV1Router } from './routes/apiV1.js';
import {
  ControlPlaneHttpError,
  ControlPlaneStore,
  createFirebaseControlPlane,
} from './services/controlPlaneStore.js';

export function createApp(env: AppEnv, injectedStore?: ControlPlaneStore) {
  const app = express();
  const store = injectedStore ?? createFirebaseControlPlane(env);

  app.disable('x-powered-by');
  app.set('trust proxy', 1);

  app.use(helmet());
  app.use(express.json({ limit: '64kb' }));

  app.use(
    cors({
      origin(origin, callback) {
        if (!origin || env.allowedOrigins.includes(origin)) {
          callback(null, true);
          return;
        }
        callback(new ControlPlaneHttpError(403, 'CORS_FORBIDDEN', 'Origin not allowed by CORS policy.'));
      },
      credentials: true,
    }),
  );

  app.use(
    rateLimit({
      windowMs: 60 * 1000,
      max: env.RATE_LIMIT_MAX_PER_MIN,
      standardHeaders: true,
      legacyHeaders: false,
    }),
  );

  app.get('/healthz', (_req: Request, res: Response) => {
    res.status(200).json({
      service: 'tj-vpn-backend',
      status: store.isConfigured ? 'ready' : 'awaiting_firebase_credentials',
      milestone: 3,
      firebaseConfigured: env.FIREBASE_PROJECT_ID.length > 0 && store.isConfigured,
      firestoreDatabaseConfigured: env.FIRESTORE_DATABASE_ID.length > 0,
      timestamp: new Date().toISOString(),
    });
  });

  app.use('/api/v1', createApiV1Router(store));

  app.use((_req: Request, res: Response) => {
    res.status(404).json({
      error: 'NOT_FOUND',
      message: 'Requested endpoint does not exist.',
    });
  });

  app.use((err: Error & { statusCode?: number; code?: string }, _req: Request, res: Response, _next: NextFunction) => {
    if (err instanceof ControlPlaneHttpError) {
      res.status(err.statusCode).json({
        error: err.code,
        message: err.message,
      });
      return;
    }
    const status = err.statusCode && err.statusCode >= 400 && err.statusCode < 600 ? err.statusCode : 500;
    res.status(status).json({
      error: status === 403 ? 'CORS_FORBIDDEN' : status === 400 ? 'BAD_REQUEST' : 'INTERNAL_ERROR',
      message:
        status === 403
          ? 'Origin not allowed by CORS policy.'
          : status === 400
            ? 'Malformed JSON request body.'
            : 'Unexpected server error.',
    });
  });

  return app;
}
