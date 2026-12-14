import { NextFunction, Request, Response } from 'express';
import { ControlPlaneHttpError, ControlPlaneStore } from '../services/controlPlaneStore.js';
import { DecodedFirebaseUser } from '../types/controlPlane.js';

export interface AuthenticatedRequest extends Request {
  authUser?: DecodedFirebaseUser;
}

export function requireAuth(store: ControlPlaneStore) {
  return async (req: AuthenticatedRequest, _res: Response, next: NextFunction) => {
    try {
      const header = req.headers.authorization;
      if (!header || !header.startsWith('Bearer ')) {
        throw new ControlPlaneHttpError(401, 'UNAUTHORIZED', 'Missing Bearer authorization token.');
      }
      const token = header.slice('Bearer '.length).trim();
      if (!token) {
        throw new ControlPlaneHttpError(401, 'UNAUTHORIZED', 'Empty Bearer authorization token.');
      }
      req.authUser = await store.verifyIdToken(token);
      next();
    } catch (err) {
      next(err);
    }
  };
}

export function requireAdmin(store: ControlPlaneStore) {
  return async (req: AuthenticatedRequest, _res: Response, next: NextFunction) => {
    try {
      const user = req.authUser;
      if (!user) {
        throw new ControlPlaneHttpError(401, 'UNAUTHORIZED', 'Authentication required.');
      }
      if (user.isAnonymous) {
        throw new ControlPlaneHttpError(403, 'ADMIN_REQUIRED', 'Guest users cannot access admin APIs.');
      }
      if (user.email && !user.emailVerified) {
        throw new ControlPlaneHttpError(403, 'EMAIL_NOT_VERIFIED', 'Verified email required for admin access.');
      }
      const hasDocAdmin = await store.isAdminUser(user.uid);
      if (!user.isAdminClaim && !hasDocAdmin) {
        throw new ControlPlaneHttpError(403, 'ADMIN_REQUIRED', 'Verified administrator claim required.');
      }
      next();
    } catch (err) {
      next(err);
    }
  };
}
