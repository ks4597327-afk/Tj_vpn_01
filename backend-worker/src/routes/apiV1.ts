import { Hono, Context } from 'hono';
import { z } from 'zod';
import { requireAdmin, requireAuth, WorkerAppVariables } from '../middleware/auth.js';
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

async function readJsonBody(c: Context, allowEmptyObject = false): Promise<unknown> {
  const raw = await c.req.text();
  if (raw.trim().length === 0) {
    if (allowEmptyObject) return {};
    throw new ControlPlaneHttpError(400, 'BAD_REQUEST', 'Malformed JSON request body.');
  }
  try {
    return JSON.parse(raw);
  } catch {
    throw new ControlPlaneHttpError(400, 'BAD_REQUEST', 'Malformed JSON request body.');
  }
}

export function createApiV1Routes(store: ControlPlaneStore): Hono<{ Variables: WorkerAppVariables }> {
  const router = new Hono<{ Variables: WorkerAppVariables }>();
  const authGuard = requireAuth(store);
  const adminGuard = requireAdmin(store);

  // --- Auth & Session ---
  router.post('/auth/session', authGuard, async (c) => {
    const rawBody = await readJsonBody(c, true);
    const body = parseWithSchema(SessionSyncBodySchema, rawBody);
    const result = await store.syncSession(c.get('authUser')!, body.username);
    return c.json({ ok: true, ...result }, 200);
  });

  // --- User Self Profile ---
  router.get('/users/me', authGuard, async (c) => {
    const authUser = c.get('authUser')!;
    let profile = await store.getUserProfile(authUser.uid);
    let subscription = await store.getSubscription(authUser.uid);
    if (!profile) {
      const synced = await store.syncSession(authUser);
      profile = synced.profile;
      subscription = synced.subscription;
    }
    const devices = await store.listDevices(authUser.uid);
    return c.json(
      {
        ok: true,
        profile,
        subscription,
        deviceCount: devices.length,
      },
      200,
    );
  });

  router.patch('/users/me', authGuard, async (c) => {
    const rawBody = await readJsonBody(c);
    const patch = parseWithSchema(UpdateMeBodySchema, rawBody);
    const profile = await store.updateUserProfile(c.get('authUser')!.uid, patch);
    return c.json({ ok: true, profile }, 200);
  });

  // --- Public / Authenticated Server & Country Catalogue ---
  router.get('/countries', async (c) => {
    const query = parseWithSchema(CountriesQuerySchema, c.req.query());
    const result = await store.listCountries({
      search: query.search,
      continent: query.continent,
      includeDisabled: false,
      page: query.page,
      limit: query.limit,
    });
    return c.json(
      {
        ok: true,
        ...result,
        emptyReason:
          result.items.length === 0
            ? 'No verified enabled countries have been registered yet.'
            : null,
      },
      200,
    );
  });

  router.get('/servers', async (c) => {
    const query = parseWithSchema(ServersQuerySchema, c.req.query());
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
    return c.json(
      {
        ok: true,
        ...result,
        emptyReason:
          result.items.length === 0
            ? 'No verified live WireGuard servers are registered yet (Milestone 4).'
            : null,
      },
      200,
    );
  });

  router.get('/servers/:serverId', async (c) => {
    const serverId = parseWithSchema(SafeIdSchema, c.req.param('serverId'));
    const server = await store.getServer(serverId, false);
    if (!server) {
      throw new ControlPlaneHttpError(404, 'SERVER_NOT_FOUND', 'Verified healthy server not found.');
    }
    return c.json({ ok: true, server }, 200);
  });

  // --- User Device Management ---
  router.get('/devices', authGuard, async (c) => {
    const devices = await store.listDevices(c.get('authUser')!.uid);
    return c.json({ ok: true, items: devices }, 200);
  });

  router.post('/devices', authGuard, async (c) => {
    const rawBody = await readJsonBody(c);
    const body = parseWithSchema(RegisterDeviceBodySchema, rawBody);
    const device = await store.registerDevice(c.get('authUser')!.uid, body);
    return c.json({ ok: true, device }, 201);
  });

  router.delete('/devices/:deviceId', authGuard, async (c) => {
    const deviceId = parseWithSchema(SafeIdSchema, c.req.param('deviceId'));
    await store.deleteDevice(c.get('authUser')!.uid, deviceId);
    return c.json({ ok: true, deletedDeviceId: deviceId }, 200);
  });

  // --- Administrator Control Plane (Strict Firebase Token + Verified Admin RBAC) ---
  router.get('/admin/overview', authGuard, adminGuard, async (c) => {
    const overview = await store.adminGetOverview();
    return c.json({ ok: true, overview }, 200);
  });

  router.get('/admin/users', authGuard, adminGuard, async (c) => {
    const query = parseWithSchema(AdminUsersQuerySchema, c.req.query());
    const result = await store.adminListUsers(query);
    return c.json({ ok: true, ...result }, 200);
  });

  router.get('/admin/users/:uid', authGuard, adminGuard, async (c) => {
    const uid = parseWithSchema(SafeIdSchema, c.req.param('uid'));
    const detail = await store.adminGetUserDetail(uid);
    if (!detail) {
      throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'User not found.');
    }
    return c.json({ ok: true, ...detail }, 200);
  });

  router.patch('/admin/users/:uid/subscription', authGuard, adminGuard, async (c) => {
    const uid = parseWithSchema(SafeIdSchema, c.req.param('uid'));
    const rawBody = await readJsonBody(c);
    const patch = parseWithSchema(AdminSubscriptionPatchSchema, rawBody);
    const subscription = await store.adminUpdateSubscription(uid, patch, c.get('authUser')!.uid);
    return c.json({ ok: true, subscription }, 200);
  });

  router.get('/admin/countries', authGuard, adminGuard, async (c) => {
    const query = parseWithSchema(CountriesQuerySchema, c.req.query());
    const result = await store.listCountries({
      search: query.search,
      continent: query.continent,
      includeDisabled: true,
      page: query.page,
      limit: query.limit,
    });
    return c.json({ ok: true, ...result }, 200);
  });

  router.post('/admin/countries', authGuard, adminGuard, async (c) => {
    const rawBody = await readJsonBody(c);
    const body = parseWithSchema(AdminCountrySchema, rawBody);
    const country = await store.adminUpsertCountry(
      body.countryId,
      {
        name: body.name,
        code: body.code,
        continent: body.continent,
        flag: body.flag,
        enabled: body.enabled,
      },
      c.get('authUser')!.uid,
    );
    return c.json({ ok: true, country }, 201);
  });

  router.patch('/admin/countries/:countryId', authGuard, adminGuard, async (c) => {
    const countryId = parseWithSchema(SafeIdSchema, c.req.param('countryId'));
    const rawBody = await readJsonBody(c);
    const patch = parseWithSchema(AdminCountryPatchSchema, rawBody);
    const existingPage = await store.listCountries({
      includeDisabled: true,
      page: 1,
      limit: 100,
    });
    const existing = existingPage.items.find((item) => item.countryId === countryId);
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
      c.get('authUser')!.uid,
    );
    return c.json({ ok: true, country: updated }, 200);
  });

  router.get('/admin/servers', authGuard, adminGuard, async (c) => {
    const query = parseWithSchema(ServersQuerySchema, c.req.query());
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
    return c.json({ ok: true, ...result }, 200);
  });

  router.post('/admin/servers', authGuard, adminGuard, async (c) => {
    const rawBody = await readJsonBody(c);
    const body = parseWithSchema(AdminCreateServerSchema, rawBody);
    const server = await store.adminCreateServer(body, c.get('authUser')!.uid);
    return c.json({ ok: true, server }, 201);
  });

  router.patch('/admin/servers/:serverId', authGuard, adminGuard, async (c) => {
    const serverId = parseWithSchema(SafeIdSchema, c.req.param('serverId'));
    const rawBody = await readJsonBody(c);
    const patch = parseWithSchema(AdminPatchServerSchema, rawBody);
    const server = await store.adminUpdateServer(serverId, patch, c.get('authUser')!.uid);
    return c.json({ ok: true, server }, 200);
  });

  router.get('/admin/audit-logs', authGuard, adminGuard, async (c) => {
    const query = parseWithSchema(PaginationQuerySchema, c.req.query());
    const result = await store.adminListAuditLogs(query.page, query.limit);
    return c.json({ ok: true, ...result }, 200);
  });

  return router;
}
