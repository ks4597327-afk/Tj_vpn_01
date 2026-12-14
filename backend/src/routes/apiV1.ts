import { Router, Request, Response } from 'express';
import { z } from 'zod';
import { AuthenticatedRequest, requireAdmin, requireAuth } from '../middleware/auth.js';
import { ControlPlaneHttpError, ControlPlaneStore } from '../services/controlPlaneStore.js';

const SafeIdSchema = z
  .string()
  .min(1)
  .max(128)
  .regex(/^[a-zA-Z0-9_-]+$/, 'Invalid identifier format.');

const SafePhotoUrlSchema = z
  .string()
  .max(500)
  .refine(
    (val) => {
      const lower = val.trim().toLowerCase();
      return (
        lower.startsWith('https://') ||
        lower.startsWith('http://') ||
        lower.startsWith('content://')
      );
    },
    { message: 'photoURL must use https://, http://, or Android content:// scheme.' },
  );

const SessionSyncBodySchema = z
  .object({
    username: z.string().trim().min(2).max(40).optional(),
  })
  .strict();

const UpdateMeBodySchema = z
  .object({
    username: z.string().trim().min(2).max(40).optional(),
    photoURL: SafePhotoUrlSchema.nullable().optional(),
  })
  .strict()
  .refine((data) => data.username !== undefined || data.photoURL !== undefined, {
    message: 'At least one permitted field (username or photoURL) must be provided.',
  });

const RegisterDeviceBodySchema = z
  .object({
    deviceId: SafeIdSchema,
    deviceName: z.string().trim().min(1).max(100),
    platform: z.enum(['android', 'ios', 'web', 'desktop']).default('android'),
  })
  .strict();

const PaginationQuerySchema = z.object({
  page: z.coerce.number().int().min(1).max(1000).default(1),
  limit: z.coerce.number().int().min(1).max(100).default(20),
});

const CountriesQuerySchema = PaginationQuerySchema.extend({
  search: z.string().trim().max(80).optional(),
  continent: z.string().trim().max(40).optional(),
});

const ServersQuerySchema = PaginationQuerySchema.extend({
  search: z.string().trim().max(80).optional(),
  continent: z.string().trim().max(40).optional(),
  country: z.string().trim().max(80).optional(),
  city: z.string().trim().max(80).optional(),
  protocol: z.enum(['WIREGUARD']).optional(),
  category: z.enum(['ALL', 'FREE', 'PREMIUM']).optional(),
  accessTier: z.enum(['FREE', 'PREMIUM']).optional(),
  status: z.enum(['HEALTHY', 'DEGRADED', 'OFFLINE', 'MAINTENANCE']).optional(),
});

const AdminUsersQuerySchema = PaginationQuerySchema.extend({
  type: z.enum(['all', 'guest', 'registered']).default('all'),
  search: z.string().trim().max(80).optional(),
});

const AdminSubscriptionPatchSchema = z
  .object({
    plan: z.enum(['GUEST', 'FREE', 'PREMIUM']),
    status: z.enum(['ACTIVE', 'INACTIVE', 'EXPIRED', 'PENDING']),
    provider: z.enum(['NONE', 'SYSTEM_FREE', 'GOOGLE_PLAY', 'ADMIN_GRANT']).default('ADMIN_GRANT'),
    expiryDate: z.string().datetime().nullable().optional(),
  })
  .strict();

const AdminCountrySchema = z
  .object({
    countryId: SafeIdSchema,
    name: z.string().trim().min(2).max(80),
    code: z.string().trim().min(2).max(8).toUpperCase(),
    continent: z.string().trim().min(2).max(40),
    flag: z.string().trim().min(1).max(16),
    enabled: z.boolean().default(true),
  })
  .strict();

const AdminCountryPatchSchema = z
  .object({
    name: z.string().trim().min(2).max(80).optional(),
    code: z.string().trim().min(2).max(8).toUpperCase().optional(),
    continent: z.string().trim().min(2).max(40).optional(),
    flag: z.string().trim().min(1).max(16).optional(),
    enabled: z.boolean().optional(),
  })
  .strict();

const AdminCreateServerSchema = z
  .object({
    serverId: SafeIdSchema,
    countryId: SafeIdSchema,
    countryName: z.string().trim().min(2).max(80),
    city: z.string().trim().min(1).max(80),
    publicEndpoint: z.string().trim().min(3).max(120),
    protocol: z.enum(['WIREGUARD']).default('WIREGUARD'),
    status: z.enum(['HEALTHY', 'DEGRADED', 'OFFLINE', 'MAINTENANCE']).default('OFFLINE'),
    accessTier: z.enum(['FREE', 'PREMIUM']).default('FREE'),
  })
  .strict();

const AdminPatchServerSchema = z
  .object({
    status: z.enum(['HEALTHY', 'DEGRADED', 'OFFLINE', 'MAINTENANCE']).optional(),
    accessTier: z.enum(['FREE', 'PREMIUM']).optional(),
    city: z.string().trim().min(1).max(80).optional(),
    publicEndpoint: z.string().trim().min(3).max(120).optional(),
  })
  .strict();

function parseWithSchema<T>(schema: z.ZodType<T>, input: unknown): T {
  const result = schema.safeParse(input);
  if (!result.success) {
    const firstIssue = result.error.issues[0];
    throw new ControlPlaneHttpError(
      400,
      'VALIDATION_ERROR',
      firstIssue ? `${firstIssue.path.join('.') || 'input'}: ${firstIssue.message}` : 'Invalid request input.',
    );
  }
  return result.data;
}

export function createApiV1Router(store: ControlPlaneStore): Router {
  const router = Router();
  const authGuard = requireAuth(store);
  const adminGuard = requireAdmin(store);

  // --- Auth & Session ---
  router.post('/auth/session', authGuard, async (req: AuthenticatedRequest, res: Response, next) => {
    try {
      const body = parseWithSchema(SessionSyncBodySchema, req.body ?? {});
      const result = await store.syncSession(req.authUser!, body.username);
      res.status(200).json({
        ok: true,
        ...result,
      });
    } catch (err) {
      next(err);
    }
  });

  // --- User Self Profile ---
  router.get('/users/me', authGuard, async (req: AuthenticatedRequest, res: Response, next) => {
    try {
      const uid = req.authUser!.uid;
      let profile = await store.getUserProfile(uid);
      let subscription = await store.getSubscription(uid);
      if (!profile) {
        const synced = await store.syncSession(req.authUser!);
        profile = synced.profile;
        subscription = synced.subscription;
      }
      const devices = await store.listDevices(uid);
      res.status(200).json({
        ok: true,
        profile,
        subscription,
        deviceCount: devices.length,
      });
    } catch (err) {
      next(err);
    }
  });

  router.patch('/users/me', authGuard, async (req: AuthenticatedRequest, res: Response, next) => {
    try {
      const patch = parseWithSchema(UpdateMeBodySchema, req.body);
      const profile = await store.updateUserProfile(req.authUser!.uid, patch);
      res.status(200).json({
        ok: true,
        profile,
      });
    } catch (err) {
      next(err);
    }
  });

  // --- Public / Authenticated Server & Country Catalogue ---
  router.get('/countries', async (req: Request, res: Response, next) => {
    try {
      const query = parseWithSchema(CountriesQuerySchema, req.query);
      const result = await store.listCountries({
        search: query.search,
        continent: query.continent,
        includeDisabled: false,
        page: query.page,
        limit: query.limit,
      });
      res.status(200).json({
        ok: true,
        ...result,
        emptyReason:
          result.items.length === 0
            ? 'No verified enabled countries have been registered yet.'
            : null,
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/servers', async (req: Request, res: Response, next) => {
    try {
      const query = parseWithSchema(ServersQuerySchema, req.query);
      const effectiveTier =
        query.accessTier ??
        (query.category && query.category !== 'ALL' ? query.category : undefined);

      const result = await store.listServers({
        search: query.search,
        continent: query.continent,
        country: query.country,
        city: query.city,
        protocol: query.protocol,
        accessTier: effectiveTier,
        includeNonHealthy: false,
        page: query.page,
        limit: query.limit,
      });
      res.status(200).json({
        ok: true,
        ...result,
        emptyReason:
          result.items.length === 0
            ? 'No verified live WireGuard servers are registered yet (Milestone 4).'
            : null,
      });
    } catch (err) {
      next(err);
    }
  });

  router.get('/servers/:serverId', async (req: Request, res: Response, next) => {
    try {
      const serverId = parseWithSchema(SafeIdSchema, req.params.serverId);
      const server = await store.getServer(serverId, false);
      if (!server) {
        throw new ControlPlaneHttpError(404, 'SERVER_NOT_FOUND', 'Verified healthy server not found.');
      }
      res.status(200).json({ ok: true, server });
    } catch (err) {
      next(err);
    }
  });

  // --- User Device Management ---
  router.get('/devices', authGuard, async (req: AuthenticatedRequest, res: Response, next) => {
    try {
      const devices = await store.listDevices(req.authUser!.uid);
      res.status(200).json({ ok: true, items: devices });
    } catch (err) {
      next(err);
    }
  });

  router.post('/devices', authGuard, async (req: AuthenticatedRequest, res: Response, next) => {
    try {
      const body = parseWithSchema(RegisterDeviceBodySchema, req.body);
      const device = await store.registerDevice(req.authUser!.uid, body);
      res.status(201).json({ ok: true, device });
    } catch (err) {
      next(err);
    }
  });

  router.delete(
    '/devices/:deviceId',
    authGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const deviceId = parseWithSchema(SafeIdSchema, req.params.deviceId);
        await store.deleteDevice(req.authUser!.uid, deviceId);
        res.status(200).json({ ok: true, deletedDeviceId: deviceId });
      } catch (err) {
        next(err);
      }
    },
  );

  // --- Administrator Control Plane (Strict Firebase Token + Verified Admin RBAC) ---
  router.get(
    '/admin/overview',
    authGuard,
    adminGuard,
    async (_req: AuthenticatedRequest, res: Response, next) => {
      try {
        const overview = await store.adminGetOverview();
        res.status(200).json({ ok: true, overview });
      } catch (err) {
        next(err);
      }
    },
  );

  router.get(
    '/admin/users',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const query = parseWithSchema(AdminUsersQuerySchema, req.query);
        const result = await store.adminListUsers(query);
        res.status(200).json({ ok: true, ...result });
      } catch (err) {
        next(err);
      }
    },
  );

  router.get(
    '/admin/users/:uid',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const uid = parseWithSchema(SafeIdSchema, req.params.uid);
        const detail = await store.adminGetUserDetail(uid);
        if (!detail) {
          throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'User not found.');
        }
        res.status(200).json({ ok: true, ...detail });
      } catch (err) {
        next(err);
      }
    },
  );

  router.patch(
    '/admin/users/:uid/subscription',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const uid = parseWithSchema(SafeIdSchema, req.params.uid);
        const patch = parseWithSchema(AdminSubscriptionPatchSchema, req.body);
        const subscription = await store.adminUpdateSubscription(uid, patch, req.authUser!.uid);
        res.status(200).json({ ok: true, subscription });
      } catch (err) {
        next(err);
      }
    },
  );

  router.get(
    '/admin/countries',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const query = parseWithSchema(CountriesQuerySchema, req.query);
        const result = await store.listCountries({
          search: query.search,
          continent: query.continent,
          includeDisabled: true,
          page: query.page,
          limit: query.limit,
        });
        res.status(200).json({ ok: true, ...result });
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/admin/countries',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const body = parseWithSchema(AdminCountrySchema, req.body);
        const country = await store.adminUpsertCountry(
          body.countryId,
          {
            name: body.name,
            code: body.code,
            continent: body.continent,
            flag: body.flag,
            enabled: body.enabled,
          },
          req.authUser!.uid,
        );
        res.status(201).json({ ok: true, country });
      } catch (err) {
        next(err);
      }
    },
  );

  router.patch(
    '/admin/countries/:countryId',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const countryId = parseWithSchema(SafeIdSchema, req.params.countryId);
        const patch = parseWithSchema(AdminCountryPatchSchema, req.body);
        const existingPage = await store.listCountries({
          includeDisabled: true,
          page: 1,
          limit: 100,
        });
        const existing = existingPage.items.find((c) => c.countryId === countryId);
        if (!existing) {
          throw new ControlPlaneHttpError(404, 'COUNTRY_NOT_FOUND', 'Country not found.');
        }
        const updated = await store.adminUpsertCountry(
          countryId,
          {
            name: patch.name ?? existing.name,
            code: patch.code ?? existing.code,
            continent: patch.continent ?? existing.continent,
            flag: patch.flag ?? existing.flag,
            enabled: patch.enabled ?? existing.enabled,
          },
          req.authUser!.uid,
        );
        res.status(200).json({ ok: true, country: updated });
      } catch (err) {
        next(err);
      }
    },
  );

  router.get(
    '/admin/servers',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const query = parseWithSchema(ServersQuerySchema, req.query);
        const result = await store.listServers({
          search: query.search,
          continent: query.continent,
          country: query.country,
          city: query.city,
          protocol: query.protocol,
          accessTier: query.accessTier,
          status: query.status,
          includeNonHealthy: true,
          page: query.page,
          limit: query.limit,
        });
        res.status(200).json({ ok: true, ...result });
      } catch (err) {
        next(err);
      }
    },
  );

  router.post(
    '/admin/servers',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const body = parseWithSchema(AdminCreateServerSchema, req.body);
        const server = await store.adminCreateServer(body, req.authUser!.uid);
        res.status(201).json({ ok: true, server });
      } catch (err) {
        next(err);
      }
    },
  );

  router.patch(
    '/admin/servers/:serverId',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const serverId = parseWithSchema(SafeIdSchema, req.params.serverId);
        const patch = parseWithSchema(AdminPatchServerSchema, req.body);
        const server = await store.adminUpdateServer(serverId, patch, req.authUser!.uid);
        res.status(200).json({ ok: true, server });
      } catch (err) {
        next(err);
      }
    },
  );

  router.get(
    '/admin/audit-logs',
    authGuard,
    adminGuard,
    async (req: AuthenticatedRequest, res: Response, next) => {
      try {
        const query = parseWithSchema(PaginationQuerySchema, req.query);
        const result = await store.adminListAuditLogs(query.page, query.limit);
        res.status(200).json({ ok: true, ...result });
      } catch (err) {
        next(err);
      }
    },
  );

  return router;
}
