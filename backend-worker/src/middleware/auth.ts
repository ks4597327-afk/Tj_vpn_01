import { MiddlewareHandler } from 'hono';
import { ControlPlaneHttpError, ControlPlaneStore } from '../services/controlPlaneStore.js';
import { DecodedFirebaseUser } from '../types/controlPlane.js';

export interface WorkerAppVariables {
  authUser?: DecodedFirebaseUser;
}

export function requireAuth(store: ControlPlaneStore): MiddlewareHandler<{ Variables: WorkerAppVariables }> {
  return async (c, next) => {
    const header = c.req.header('authorization');
    if (!header || !header.startsWith('Bearer ')) {
      throw new ControlPlaneHttpError(401, 'UNAUTHORIZED', 'Missing Bearer authorization token.');
    }
    const token = header.slice('Bearer '.length).trim();
    if (!token) {
      throw new ControlPlaneHttpError(401, 'UNAUTHORIZED', 'Empty Bearer authorization token.');
    }
    const authUser = await store.verifyIdToken(token);
    c.set('authUser', authUser);
    await next();
  };
}

export function requireAdmin(store: ControlPlaneStore): MiddlewareHandler<{ Variables: WorkerAppVariables }> {
  return async (c, next) => {
    const user = c.get('authUser');
    if (!user) {
      throw new ControlPlaneHttpError(401, 'UNAUTHORIZED', 'Authentication required.');
    }
    if (user.isAnonymous) {
      throw new ControlPlaneHttpError(403, 'ADMIN_REQUIRED', 'Guest users cannot access admin APIs.');
    }
    if (user.email && !user.emailVerified) {
      throw new ControlPlaneHttpError(403, 'EMAIL_NOT_VERIFIED', 'Verified email required for admin access.');
    }
    const adminDocStatus = await store.getAdminDocStatus(user.uid);
    if (adminDocStatus === 'revoked') {
      throw new ControlPlaneHttpError(403, 'ADMIN_REQUIRED', 'Administrator privileges have been deactivated.');
    }
    if (!user.isAdminClaim && adminDocStatus !== 'active') {
      throw new ControlPlaneHttpError(403, 'ADMIN_REQUIRED', 'Verified administrator claim required.');
    }
    await next();
  };
}
