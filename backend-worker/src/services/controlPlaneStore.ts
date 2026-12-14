import { WorkerAppEnv } from '../config/env.js';
import {
  AccessTier,
  AccountType,
  AdminUserQueryFilters,
  AuditLogRecord,
  CountryQueryFilters,
  CountryRecord,
  DecodedFirebaseUser,
  PaginatedResult,
  ServerQueryFilters,
  ServerStatus,
  SubscriptionPlan,
  SubscriptionProvider,
  SubscriptionRecord,
  SubscriptionStatus,
  UserDeviceRecord,
  UserProfileRecord,
  VpnServerRecord,
} from '../types/controlPlane.js';
import { FirebaseJwtVerifier, FirebaseTokenError } from './firebaseJwt.js';
import {
  FirestoreRestClient,
  FirestoreRestError,
  generateFirestoreAutoId,
} from './firestoreRest.js';
import { GoogleServiceAccountAuth } from './googleAuth.js';

export class ControlPlaneHttpError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

export type AdminDocStatus = 'active' | 'revoked' | 'none';

export interface ControlPlaneStore {
  readonly isConfigured: boolean;
  verifyIdToken(idToken: string): Promise<DecodedFirebaseUser>;
  isAdminUser(uid: string): Promise<boolean>;
  getAdminDocStatus(uid: string): Promise<AdminDocStatus>;

  syncSession(user: DecodedFirebaseUser, requestedUsername?: string): Promise<{
    profile: UserProfileRecord;
    subscription: SubscriptionRecord;
    upgradedFromGuest: boolean;
  }>;
  getUserProfile(uid: string): Promise<UserProfileRecord | null>;
  updateUserProfile(
    uid: string,
    patch: { username?: string; photoURL?: string | null },
  ): Promise<UserProfileRecord>;
  getSubscription(uid: string): Promise<SubscriptionRecord | null>;

  listDevices(uid: string): Promise<UserDeviceRecord[]>;
  registerDevice(
    uid: string,
    input: { deviceId: string; deviceName: string; platform: 'android' | 'ios' | 'web' | 'desktop' },
  ): Promise<UserDeviceRecord>;
  deleteDevice(uid: string, deviceId: string): Promise<void>;

  listCountries(filters: CountryQueryFilters): Promise<PaginatedResult<CountryRecord>>;
  listServers(filters: ServerQueryFilters): Promise<PaginatedResult<VpnServerRecord>>;
  getServer(serverId: string, includeNonHealthy: boolean): Promise<VpnServerRecord | null>;
  verifyWireGuardServerOperational(serverId: string): Promise<boolean>;

  adminGetOverview(): Promise<{
    totalUsers: number;
    guestUsers: number;
    registeredUsers: number;
    enabledCountries: number;
    totalCountries: number;
    healthyServers: number;
    totalServers: number;
  }>;
  adminListUsers(filters: AdminUserQueryFilters): Promise<PaginatedResult<UserProfileRecord>>;
  adminGetUserDetail(uid: string): Promise<{
    profile: UserProfileRecord;
    subscription: SubscriptionRecord | null;
    devices: UserDeviceRecord[];
  } | null>;
  adminUpdateSubscription(
    uid: string,
    patch: {
      plan: SubscriptionPlan;
      status: SubscriptionStatus;
      provider: SubscriptionProvider;
      expiryDate?: string | null;
    },
    actorUid: string,
  ): Promise<SubscriptionRecord>;
  adminUpsertCountry(
    countryId: string,
    input: Omit<CountryRecord, 'countryId'>,
    actorUid: string,
  ): Promise<CountryRecord>;
  adminCreateServer(
    input: Omit<VpnServerRecord, 'createdAt' | 'updatedAt'>,
    actorUid: string,
  ): Promise<VpnServerRecord>;
  adminUpdateServer(
    serverId: string,
    patch: Partial<Pick<VpnServerRecord, 'status' | 'accessTier' | 'city' | 'publicEndpoint'>>,
    actorUid: string,
  ): Promise<VpnServerRecord>;
  adminListAuditLogs(page: number, limit: number): Promise<PaginatedResult<AuditLogRecord>>;
}

export function maxDevicesForTier(accountType: AccountType): number {
  switch (accountType) {
    case 'guest':
      return 1;
    case 'free':
      return 2;
    case 'premium':
      return 5;
  }
}

export function paginateArray<T>(items: T[], page: number, limit: number): PaginatedResult<T> {
  const safeLimit = Math.max(1, Math.min(100, limit));
  const total = items.length;
  const totalPages = Math.max(1, Math.ceil(total / safeLimit));
  const safePage = Math.max(1, Math.min(page, totalPages));
  const start = (safePage - 1) * safeLimit;
  return {
    items: items.slice(start, start + safeLimit),
    pagination: {
      page: safePage,
      limit: safeLimit,
      total,
      totalPages,
    },
  };
}

function tsToIso(value: unknown): string {
  if (typeof value === 'string' && value.length > 0) {
    return value;
  }
  if (value instanceof Date) {
    return value.toISOString();
  }
  return new Date(0).toISOString();
}

export function deriveDefaultUsername(user: DecodedFirebaseUser, requested?: string): string {
  const trimmed = requested?.trim();
  if (trimmed && trimmed.length >= 2 && trimmed.length <= 40) {
    return trimmed;
  }
  if (user.name && user.name.trim().length >= 2) {
    return user.name.trim().slice(0, 40);
  }
  if (user.email) {
    const prefix = user.email.split('@')[0]?.trim();
    if (prefix && prefix.length >= 2) {
      return prefix.slice(0, 40);
    }
  }
  if (user.isAnonymous) {
    return `Guest-${user.uid.slice(0, 6)}`;
  }
  return `User-${user.uid.slice(0, 6)}`;
}

export class RestControlPlaneStore implements ControlPlaneStore {
  readonly isConfigured = true;

  constructor(
    private readonly jwtVerifier: FirebaseJwtVerifier,
    private readonly db: FirestoreRestClient,
  ) {}

  async verifyIdToken(idToken: string): Promise<DecodedFirebaseUser> {
    try {
      return await this.jwtVerifier.verifyIdToken(idToken);
    } catch (err) {
      if (err instanceof FirebaseTokenError) {
        throw new ControlPlaneHttpError(401, err.code, err.message);
      }
      throw new ControlPlaneHttpError(401, 'TOKEN_INVALID', 'Invalid Firebase ID token.');
    }
  }

  async getAdminDocStatus(uid: string): Promise<AdminDocStatus> {
    const doc = await this.db.getDocument(`admins/${uid}`);
    if (!doc) return 'none';
    return doc.data.active === true ? 'active' : 'revoked';
  }

  async isAdminUser(uid: string): Promise<boolean> {
    return (await this.getAdminDocStatus(uid)) === 'active';
  }

  private async appendAuditLog(
    actorUid: string,
    action: string,
    targetPath: string,
    metadata?: Record<string, string | boolean | number | null>,
  ): Promise<void> {
    const logId = generateFirestoreAutoId();
    await this.db.commitWrite({
      docPath: `audit_logs/${logId}`,
      fields: {
        actorUid,
        action,
        targetPath,
        ...(metadata ? { metadata } : {}),
      },
      serverTimestampFields: ['createdAt'],
      mustNotExist: true,
    });
  }

  async syncSession(user: DecodedFirebaseUser, requestedUsername?: string) {
    const userPath = `users/${user.uid}`;
    const subPath = `subscriptions/${user.uid}`;

    const [userSnap, subSnap] = await Promise.all([
      this.db.getDocument(userPath),
      this.db.getDocument(subPath),
    ]);

    const existingData = userSnap?.data;
    const prevAccountType = (existingData?.accountType as AccountType | undefined) ?? null;

    let accountType: AccountType;
    let upgradedFromGuest = false;

    if (user.isAnonymous) {
      accountType = 'guest';
    } else if (prevAccountType === 'premium') {
      accountType = 'premium';
    } else {
      accountType = 'free';
      if (prevAccountType === 'guest') {
        upgradedFromGuest = true;
      }
    }

    const username =
      typeof existingData?.username === 'string' && !user.isAnonymous && prevAccountType !== 'guest'
        ? existingData.username
        : deriveDefaultUsername(user, requestedUsername);

    const payload: Record<string, unknown> = {
      uid: user.uid,
      username,
      accountType,
      emailVerified: user.emailVerified,
    };
    if (user.email) payload.email = user.email;
    if (user.picture) payload.photoURL = user.picture;

    if (!userSnap) {
      await this.db.commitWrite({
        docPath: userPath,
        fields: payload,
        serverTimestampFields: ['createdAt', 'updatedAt'],
      });
    } else {
      await this.db.commitWrite({
        docPath: userPath,
        fields: payload,
        updateMaskPaths: Object.keys(payload),
        serverTimestampFields: ['updatedAt'],
      });
    }

    const defaultPlan: SubscriptionPlan =
      accountType === 'guest' ? 'GUEST' : accountType === 'premium' ? 'PREMIUM' : 'FREE';

    if (!subSnap || upgradedFromGuest) {
      await this.db.commitWrite({
        docPath: subPath,
        fields: {
          plan: defaultPlan,
          status: 'ACTIVE',
          provider: accountType === 'guest' ? 'NONE' : 'SYSTEM_FREE',
        },
        serverTimestampFields: ['updatedAt'],
      });
    }

    if (upgradedFromGuest) {
      await this.appendAuditLog(user.uid, 'GUEST_ACCOUNT_UPGRADED', userPath, {
        newAccountType: accountType,
        provider: user.signInProvider,
      });
    }

    const [freshUser, freshSub] = await Promise.all([
      this.db.getDocument(userPath),
      this.db.getDocument(subPath),
    ]);
    if (!freshUser || !freshSub) {
      throw new ControlPlaneHttpError(500, 'INTERNAL_ERROR', 'Failed to persist session state.');
    }
    return {
      profile: this.mapUser(freshUser.id, freshUser.data),
      subscription: this.mapSubscription(freshSub.id, freshSub.data),
      upgradedFromGuest,
    };
  }

  async getUserProfile(uid: string): Promise<UserProfileRecord | null> {
    const snap = await this.db.getDocument(`users/${uid}`);
    if (!snap) return null;
    return this.mapUser(snap.id, snap.data);
  }

  async updateUserProfile(
    uid: string,
    patch: { username?: string; photoURL?: string | null },
  ): Promise<UserProfileRecord> {
    const userPath = `users/${uid}`;
    const snap = await this.db.getDocument(userPath);
    if (!snap) {
      throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'User profile not found.');
    }

    const fields: Record<string, unknown> = {};
    const updateMaskPaths: string[] = [];

    if (patch.username !== undefined) {
      fields.username = patch.username.trim();
      updateMaskPaths.push('username');
    }
    if (patch.photoURL !== undefined) {
      updateMaskPaths.push('photoURL');
      if (patch.photoURL !== null) {
        fields.photoURL = patch.photoURL;
      }
    }

    await this.db.commitWrite({
      docPath: userPath,
      fields,
      updateMaskPaths,
      serverTimestampFields: ['updatedAt'],
    });

    const updated = await this.db.getDocument(userPath);
    if (!updated) {
      throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'User profile not found.');
    }
    return this.mapUser(updated.id, updated.data);
  }

  async getSubscription(uid: string): Promise<SubscriptionRecord | null> {
    const snap = await this.db.getDocument(`subscriptions/${uid}`);
    if (!snap) return null;
    return this.mapSubscription(snap.id, snap.data);
  }

  async listDevices(uid: string): Promise<UserDeviceRecord[]> {
    const docs = await this.db.runQuery({
      parentDocPath: `users/${uid}`,
      collectionId: 'devices',
    });
    return docs.map((doc) => this.mapDevice(doc.id, doc.data));
  }

  async registerDevice(
    uid: string,
    input: { deviceId: string; deviceName: string; platform: 'android' | 'ios' | 'web' | 'desktop' },
  ): Promise<UserDeviceRecord> {
    const profile = await this.getUserProfile(uid);
    const accountType: AccountType = profile?.accountType ?? 'free';
    const maxAllowed = maxDevicesForTier(accountType);

    const devicePath = `users/${uid}/devices/${input.deviceId}`;
    const existingSnap = await this.db.getDocument(devicePath);

    if (!existingSnap) {
      const existingDevices = await this.db.runQuery({
        parentDocPath: `users/${uid}`,
        collectionId: 'devices',
        selectFields: ['deviceId'],
      });
      if (existingDevices.length >= maxAllowed) {
        throw new ControlPlaneHttpError(
          403,
          'DEVICE_LIMIT_REACHED',
          `Maximum of ${maxAllowed} device(s) allowed for ${accountType.toUpperCase()} tier.`,
        );
      }
      await this.db.commitWrite({
        docPath: devicePath,
        fields: {
          deviceId: input.deviceId,
          deviceName: input.deviceName.trim(),
          platform: input.platform,
          active: true,
        },
        serverTimestampFields: ['registeredAt', 'lastSeenAt'],
      });
    } else {
      const patchFields = {
        deviceName: input.deviceName.trim(),
        active: true,
      };
      await this.db.commitWrite({
        docPath: devicePath,
        fields: patchFields,
        updateMaskPaths: Object.keys(patchFields),
        serverTimestampFields: ['lastSeenAt'],
      });
    }

    const fresh = await this.db.getDocument(devicePath);
    if (!fresh) {
      throw new ControlPlaneHttpError(500, 'INTERNAL_ERROR', 'Failed to persist device record.');
    }
    return this.mapDevice(fresh.id, fresh.data);
  }

  async deleteDevice(uid: string, deviceId: string): Promise<void> {
    const devicePath = `users/${uid}/devices/${deviceId}`;
    const snap = await this.db.getDocument(devicePath);
    if (!snap) {
      throw new ControlPlaneHttpError(404, 'DEVICE_NOT_FOUND', 'Device not found for this account.');
    }
    await this.db.deleteDocument(devicePath);
  }

  async listCountries(filters: CountryQueryFilters): Promise<PaginatedResult<CountryRecord>> {
    const docs = await this.db.runQuery({
      collectionId: 'countries',
      ...(filters.includeDisabled
        ? {}
        : {
            where: {
              field: 'enabled',
              op: 'EQUAL',
              value: true,
            },
          }),
    });

    let list = docs.map((d) => this.mapCountry(d.id, d.data));

    if (filters.continent && filters.continent.toLowerCase() !== 'all') {
      const c = filters.continent.toLowerCase();
      list = list.filter((item) => item.continent.toLowerCase() === c);
    }
    if (filters.search) {
      const q = filters.search.toLowerCase();
      list = list.filter(
        (item) =>
          item.name.toLowerCase().includes(q) ||
          item.code.toLowerCase().includes(q) ||
          item.continent.toLowerCase().includes(q),
      );
    }
    list.sort((a, b) => a.name.localeCompare(b.name));
    return paginateArray(list, filters.page, filters.limit);
  }

  async listServers(filters: ServerQueryFilters): Promise<PaginatedResult<VpnServerRecord>> {
    const [serverDocs, countryDocs] = await Promise.all([
      this.db.runQuery({
        collectionId: 'servers',
        ...(filters.includeNonHealthy
          ? {}
          : {
              where: {
                field: 'status',
                op: 'EQUAL',
                value: 'HEALTHY',
              },
            }),
      }),
      this.db.runQuery({
        collectionId: 'countries',
        selectFields: ['continent'],
      }),
    ]);

    const countryContinentMap = new Map<string, string>();
    for (const c of countryDocs) {
      const continent = c.data.continent;
      if (typeof continent === 'string') {
        countryContinentMap.set(c.id, continent);
      }
    }

    let list = serverDocs.map((d) => this.mapServer(d.id, d.data));
    if (filters.status) {
      list = list.filter((s) => s.status === filters.status);
    }
    if (filters.continent && filters.continent.toLowerCase() !== 'all') {
      const c = filters.continent.toLowerCase();
      list = list.filter(
        (s) => (countryContinentMap.get(s.countryId) ?? '').toLowerCase() === c,
      );
    }
    if (filters.country) {
      const q = filters.country.toLowerCase();
      list = list.filter(
        (s) => s.countryId.toLowerCase() === q || s.countryName.toLowerCase().includes(q),
      );
    }
    if (filters.city) {
      const q = filters.city.toLowerCase();
      list = list.filter((s) => s.city.toLowerCase().includes(q));
    }
    if (filters.protocol) {
      list = list.filter((s) => s.protocol.toLowerCase() === filters.protocol!.toLowerCase());
    }
    if (filters.accessTier) {
      list = list.filter((s) => s.accessTier === filters.accessTier);
    }
    if (filters.search) {
      const q = filters.search.toLowerCase();
      list = list.filter(
        (s) =>
          s.countryName.toLowerCase().includes(q) ||
          s.city.toLowerCase().includes(q) ||
          s.serverId.toLowerCase().includes(q),
      );
    }
    list.sort((a, b) => a.countryName.localeCompare(b.countryName) || a.city.localeCompare(b.city));
    return paginateArray(list, filters.page, filters.limit);
  }

  async getServer(serverId: string, includeNonHealthy: boolean): Promise<VpnServerRecord | null> {
    const snap = await this.db.getDocument(`servers/${serverId}`);
    if (!snap) return null;
    const mapped = this.mapServer(snap.id, snap.data);
    if (!includeNonHealthy && mapped.status !== 'HEALTHY') {
      return null;
    }
    return mapped;
  }

  async verifyWireGuardServerOperational(_serverId: string): Promise<boolean> {
    // Milestone 4 deploys the WireGuard management agent, reachability check, and tunnel probe.
    return false;
  }

  async adminGetOverview() {
    // Project only single status/tier fields to keep CPU and payload minimal within Worker limits
    const [users, countries, servers] = await Promise.all([
      this.db.runQuery({ collectionId: 'users', selectFields: ['accountType'] }),
      this.db.runQuery({ collectionId: 'countries', selectFields: ['enabled'] }),
      this.db.runQuery({ collectionId: 'servers', selectFields: ['status'] }),
    ]);

    const guestUsers = users.filter((u) => u.data.accountType === 'guest').length;
    return {
      totalUsers: users.length,
      guestUsers,
      registeredUsers: users.length - guestUsers,
      enabledCountries: countries.filter((c) => c.data.enabled === true).length,
      totalCountries: countries.length,
      healthyServers: servers.filter((s) => s.data.status === 'HEALTHY').length,
      totalServers: servers.length,
    };
  }

  async adminListUsers(filters: AdminUserQueryFilters): Promise<PaginatedResult<UserProfileRecord>> {
    const docs = await this.db.runQuery({ collectionId: 'users' });
    let list = docs.map((d) => this.mapUser(d.id, d.data));
    if (filters.type === 'guest') {
      list = list.filter((u) => u.accountType === 'guest');
    } else if (filters.type === 'registered') {
      list = list.filter((u) => u.accountType !== 'guest');
    }
    if (filters.search) {
      const q = filters.search.toLowerCase();
      list = list.filter(
        (u) =>
          u.username.toLowerCase().includes(q) ||
          (u.email?.toLowerCase().includes(q) ?? false) ||
          u.uid.toLowerCase().includes(q),
      );
    }
    return paginateArray(list, filters.page, filters.limit);
  }

  async adminGetUserDetail(uid: string) {
    const profile = await this.getUserProfile(uid);
    if (!profile) return null;
    const [subscription, devices] = await Promise.all([
      this.getSubscription(uid),
      this.listDevices(uid),
    ]);
    return { profile, subscription, devices };
  }

  async adminUpdateSubscription(
    uid: string,
    patch: {
      plan: SubscriptionPlan;
      status: SubscriptionStatus;
      provider: SubscriptionProvider;
      expiryDate?: string | null;
    },
    actorUid: string,
  ): Promise<SubscriptionRecord> {
    const userPath = `users/${uid}`;
    const userSnap = await this.db.getDocument(userPath);
    if (!userSnap) {
      throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'Target user does not exist.');
    }

    const subPath = `subscriptions/${uid}`;
    const subPayload: Record<string, unknown> = {
      plan: patch.plan,
      status: patch.status,
      provider: patch.provider,
    };
    if (patch.expiryDate) {
      subPayload.expiryDate = new Date(patch.expiryDate);
    }
    await this.db.commitWrite({
      docPath: subPath,
      fields: subPayload,
      serverTimestampFields: ['updatedAt'],
    });

    const mappedAccountType: AccountType =
      patch.plan === 'PREMIUM' && patch.status === 'ACTIVE'
        ? 'premium'
        : patch.plan === 'GUEST'
          ? 'guest'
          : 'free';

    await this.db.commitWrite({
      docPath: userPath,
      fields: { accountType: mappedAccountType },
      updateMaskPaths: ['accountType'],
      serverTimestampFields: ['updatedAt'],
    });

    await this.appendAuditLog(actorUid, 'ADMIN_UPDATE_SUBSCRIPTION', subPath, {
      plan: patch.plan,
      status: patch.status,
    });

    const fresh = await this.db.getDocument(subPath);
    if (!fresh) {
      throw new ControlPlaneHttpError(500, 'INTERNAL_ERROR', 'Failed to load updated subscription.');
    }
    return this.mapSubscription(fresh.id, fresh.data);
  }

  async adminUpsertCountry(
    countryId: string,
    input: Omit<CountryRecord, 'countryId'>,
    actorUid: string,
  ): Promise<CountryRecord> {
    await this.db.commitWrite({
      docPath: `countries/${countryId}`,
      fields: {
        name: input.name,
        code: input.code,
        continent: input.continent,
        flag: input.flag,
        enabled: input.enabled,
      },
    });
    await this.appendAuditLog(actorUid, 'ADMIN_UPSERT_COUNTRY', `countries/${countryId}`, {
      enabled: input.enabled,
      code: input.code,
    });
    return { countryId, ...input };
  }

  async adminCreateServer(
    input: Omit<VpnServerRecord, 'createdAt' | 'updatedAt'>,
    actorUid: string,
  ): Promise<VpnServerRecord> {
    if (input.status === 'HEALTHY') {
      throw new ControlPlaneHttpError(
        409,
        'WIREGUARD_VERIFICATION_REQUIRED',
        'Unprovisioned servers cannot be marked HEALTHY until Milestone 4 WireGuard reachability and traffic verification pass.',
      );
    }

    const countrySnap = await this.db.getDocument(`countries/${input.countryId}`);
    if (!countrySnap) {
      throw new ControlPlaneHttpError(
        400,
        'COUNTRY_NOT_FOUND',
        `Country '${input.countryId}' must be created before registering a server.`,
      );
    }

    const serverPath = `servers/${input.serverId}`;
    try {
      await this.db.commitWrite({
        docPath: serverPath,
        fields: {
          serverId: input.serverId,
          countryId: input.countryId,
          countryName: input.countryName,
          city: input.city,
          publicEndpoint: input.publicEndpoint,
          protocol: input.protocol,
          status: input.status,
          accessTier: input.accessTier,
        },
        serverTimestampFields: ['createdAt', 'updatedAt'],
        mustNotExist: true,
      });
    } catch (err) {
      if (err instanceof FirestoreRestError && (err.statusCode === 409 || err.grpcStatus === 'ALREADY_EXISTS')) {
        throw new ControlPlaneHttpError(409, 'SERVER_EXISTS', `Server '${input.serverId}' already exists.`);
      }
      throw err;
    }

    await this.appendAuditLog(actorUid, 'ADMIN_REGISTER_SERVER', serverPath, {
      status: input.status,
      accessTier: input.accessTier,
    });

    const fresh = await this.db.getDocument(serverPath);
    if (!fresh) {
      throw new ControlPlaneHttpError(500, 'INTERNAL_ERROR', 'Failed to read registered server.');
    }
    return this.mapServer(fresh.id, fresh.data);
  }

  async adminUpdateServer(
    serverId: string,
    patch: Partial<Pick<VpnServerRecord, 'status' | 'accessTier' | 'city' | 'publicEndpoint'>>,
    actorUid: string,
  ): Promise<VpnServerRecord> {
    if (patch.status === 'HEALTHY') {
      const verified = await this.verifyWireGuardServerOperational(serverId);
      if (!verified) {
        throw new ControlPlaneHttpError(
          409,
          'WIREGUARD_VERIFICATION_REQUIRED',
          'Cannot mark server HEALTHY until Milestone 4 WireGuard service, endpoint reachability, and tunnel traffic verification succeed.',
        );
      }
    }

    const serverPath = `servers/${serverId}`;
    const existing = await this.db.getDocument(serverPath);
    if (!existing) {
      throw new ControlPlaneHttpError(404, 'SERVER_NOT_FOUND', 'Server not found.');
    }

    const patchFields: Record<string, unknown> = {};
    if (patch.status !== undefined) patchFields.status = patch.status;
    if (patch.accessTier !== undefined) patchFields.accessTier = patch.accessTier;
    if (patch.city !== undefined) patchFields.city = patch.city;
    if (patch.publicEndpoint !== undefined) patchFields.publicEndpoint = patch.publicEndpoint;

    await this.db.commitWrite({
      docPath: serverPath,
      fields: patchFields,
      updateMaskPaths: Object.keys(patchFields),
      serverTimestampFields: ['updatedAt'],
    });

    await this.appendAuditLog(actorUid, 'ADMIN_UPDATE_SERVER', serverPath, {
      status: patch.status ?? null,
      accessTier: patch.accessTier ?? null,
    });

    const fresh = await this.db.getDocument(serverPath);
    if (!fresh) {
      throw new ControlPlaneHttpError(404, 'SERVER_NOT_FOUND', 'Server not found.');
    }
    return this.mapServer(fresh.id, fresh.data);
  }

  async adminListAuditLogs(page: number, limit: number): Promise<PaginatedResult<AuditLogRecord>> {
    const docs = await this.db.runQuery({
      collectionId: 'audit_logs',
      orderBy: { field: 'createdAt', direction: 'DESCENDING' },
    });
    const list: AuditLogRecord[] = docs.map((d) => ({
      logId: d.id,
      actorUid: String(d.data.actorUid ?? ''),
      action: String(d.data.action ?? ''),
      targetPath: String(d.data.targetPath ?? ''),
      metadata:
        (d.data.metadata as Record<string, string | boolean | number | null> | undefined) ??
        undefined,
      createdAt: tsToIso(d.data.createdAt),
    }));
    return paginateArray(list, page, limit);
  }

  private mapUser(id: string, data: Record<string, unknown>): UserProfileRecord {
    return {
      uid: String(data.uid ?? id),
      email: typeof data.email === 'string' ? data.email : null,
      username: String(data.username ?? 'User'),
      photoURL: typeof data.photoURL === 'string' ? data.photoURL : null,
      accountType: (data.accountType as AccountType) ?? 'free',
      emailVerified: Boolean(data.emailVerified),
      createdAt: tsToIso(data.createdAt),
      updatedAt: tsToIso(data.updatedAt),
    };
  }

  private mapDevice(id: string, data: Record<string, unknown>): UserDeviceRecord {
    return {
      deviceId: String(data.deviceId ?? id),
      deviceName: String(data.deviceName ?? 'Unknown Device'),
      platform: (data.platform as UserDeviceRecord['platform']) ?? 'android',
      active: Boolean(data.active),
      registeredAt: tsToIso(data.registeredAt),
      lastSeenAt: tsToIso(data.lastSeenAt),
    };
  }

  private mapCountry(id: string, data: Record<string, unknown>): CountryRecord {
    return {
      countryId: id,
      name: String(data.name ?? ''),
      code: String(data.code ?? ''),
      continent: String(data.continent ?? ''),
      flag: String(data.flag ?? ''),
      enabled: Boolean(data.enabled),
    };
  }

  private mapServer(id: string, data: Record<string, unknown>): VpnServerRecord {
    return {
      serverId: String(data.serverId ?? id),
      countryId: String(data.countryId ?? ''),
      countryName: String(data.countryName ?? ''),
      city: String(data.city ?? ''),
      publicEndpoint: String(data.publicEndpoint ?? ''),
      protocol: 'WIREGUARD',
      status: (data.status as ServerStatus) ?? 'OFFLINE',
      accessTier: (data.accessTier as AccessTier) ?? 'FREE',
      createdAt: tsToIso(data.createdAt),
      updatedAt: tsToIso(data.updatedAt),
    };
  }

  private mapSubscription(id: string, data: Record<string, unknown>): SubscriptionRecord {
    return {
      uid: id,
      plan: (data.plan as SubscriptionPlan) ?? 'FREE',
      status: (data.status as SubscriptionStatus) ?? 'ACTIVE',
      expiryDate: data.expiryDate ? tsToIso(data.expiryDate) : null,
      provider: (data.provider as SubscriptionProvider) ?? 'SYSTEM_FREE',
      updatedAt: tsToIso(data.updatedAt),
    };
  }
}

export class UnconfiguredControlPlaneStore implements ControlPlaneStore {
  readonly isConfigured = false;
  private fail(): never {
    throw new ControlPlaneHttpError(
      503,
      'FIREBASE_NOT_CONFIGURED',
      'Firebase credentials are not configured on this Cloudflare Worker.',
    );
  }
  async verifyIdToken(): Promise<DecodedFirebaseUser> { return this.fail(); }
  async isAdminUser(): Promise<boolean> { return false; }
  async getAdminDocStatus(): Promise<AdminDocStatus> { return 'none'; }
  async syncSession() { return this.fail(); }
  async getUserProfile() { return this.fail(); }
  async updateUserProfile() { return this.fail(); }
  async getSubscription() { return this.fail(); }
  async listDevices() { return this.fail(); }
  async registerDevice() { return this.fail(); }
  async deleteDevice() { return this.fail(); }
  async listCountries() { return this.fail(); }
  async listServers() { return this.fail(); }
  async getServer() { return this.fail(); }
  async verifyWireGuardServerOperational() { return false; }
  async adminGetOverview() { return this.fail(); }
  async adminListUsers() { return this.fail(); }
  async adminGetUserDetail() { return this.fail(); }
  async adminUpdateSubscription() { return this.fail(); }
  async adminUpsertCountry() { return this.fail(); }
  async adminCreateServer() { return this.fail(); }
  async adminUpdateServer() { return this.fail(); }
  async adminListAuditLogs() { return this.fail(); }
}

export function createWorkerControlPlane(env: WorkerAppEnv): ControlPlaneStore {
  const emulatorHost = env.FIRESTORE_EMULATOR_HOST;
  if (!env.FIREBASE_PROJECT_ID) {
    return new UnconfiguredControlPlaneStore();
  }
  if (!env.hasServiceAccountCredentials && !emulatorHost) {
    return new UnconfiguredControlPlaneStore();
  }

  try {
    const googleAuth = new GoogleServiceAccountAuth({
      clientEmail: env.FIREBASE_CLIENT_EMAIL,
      privateKeyPem: env.FIREBASE_PRIVATE_KEY,
    });
    const jwtVerifier = new FirebaseJwtVerifier({
      projectId: env.FIREBASE_PROJECT_ID,
      googleAuth,
      checkRevoked: !emulatorHost,
    });
    const db = new FirestoreRestClient({
      projectId: env.FIREBASE_PROJECT_ID,
      databaseId: env.FIRESTORE_DATABASE_ID,
      googleAuth,
      emulatorHost: emulatorHost || undefined,
    });
    return new RestControlPlaneStore(jwtVerifier, db);
  } catch {
    return new UnconfiguredControlPlaneStore();
  }
}
