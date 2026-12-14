import { getApps, initializeApp, App } from 'firebase-admin/app';
import { getAuth, Auth } from 'firebase-admin/auth';
import { FieldValue, Firestore, getFirestore, Timestamp } from 'firebase-admin/firestore';
import { AppEnv } from '../config/env.js';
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

export class ControlPlaneHttpError extends Error {
  constructor(
    public readonly statusCode: number,
    public readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

export interface ControlPlaneStore {
  readonly isConfigured: boolean;
  verifyIdToken(idToken: string): Promise<DecodedFirebaseUser>;
  isAdminUser(uid: string): Promise<boolean>;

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
  if (value instanceof Timestamp) {
    return value.toDate().toISOString();
  }
  if (value && typeof value === 'object' && 'toDate' in value && typeof (value as { toDate: () => Date }).toDate === 'function') {
    return (value as { toDate: () => Date }).toDate().toISOString();
  }
  if (typeof value === 'string') {
    return value;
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

class FirebaseControlPlaneStore implements ControlPlaneStore {
  readonly isConfigured = true;
  private readonly auth: Auth;
  private readonly db: Firestore;

  constructor(app: App, databaseId: string) {
    this.auth = getAuth(app);
    this.db = databaseId.length > 0 ? getFirestore(app, databaseId) : getFirestore(app);
  }

  async verifyIdToken(idToken: string): Promise<DecodedFirebaseUser> {
    try {
      const decoded = await this.auth.verifyIdToken(idToken, true);
      const signInProvider = decoded.firebase?.sign_in_provider ?? 'unknown';
      const isAnonymous = signInProvider === 'anonymous';
      return {
        uid: decoded.uid,
        email: decoded.email ?? null,
        emailVerified: Boolean(decoded.email_verified),
        name: typeof decoded.name === 'string' ? decoded.name : null,
        picture: typeof decoded.picture === 'string' ? decoded.picture : null,
        signInProvider,
        isAnonymous,
        isAdminClaim: decoded.admin === true,
      };
    } catch (err) {
      const code = (err as { code?: string }).code ?? '';
      if (code === 'auth/id-token-expired') {
        throw new ControlPlaneHttpError(401, 'TOKEN_EXPIRED', 'Firebase ID token has expired.');
      }
      if (code === 'auth/id-token-revoked') {
        throw new ControlPlaneHttpError(401, 'TOKEN_REVOKED', 'Firebase ID token was revoked.');
      }
      throw new ControlPlaneHttpError(401, 'TOKEN_INVALID', 'Invalid Firebase ID token.');
    }
  }

  async isAdminUser(uid: string): Promise<boolean> {
    const snap = await this.db.collection('admins').doc(uid).get();
    if (!snap.exists) return false;
    return snap.data()?.active === true;
  }

  private async appendAuditLog(
    actorUid: string,
    action: string,
    targetPath: string,
    metadata?: Record<string, string | boolean | number | null>,
  ): Promise<void> {
    const ref = this.db.collection('audit_logs').doc();
    await ref.set({
      actorUid,
      action,
      targetPath,
      ...(metadata ? { metadata } : {}),
      createdAt: FieldValue.serverTimestamp(),
    });
  }

  async syncSession(user: DecodedFirebaseUser, requestedUsername?: string) {
    const userRef = this.db.collection('users').doc(user.uid);
    const subRef = this.db.collection('subscriptions').doc(user.uid);

    const [userSnap, subSnap] = await Promise.all([userRef.get(), subRef.get()]);
    const existingData = userSnap.exists ? userSnap.data() : undefined;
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
      (typeof existingData?.username === 'string' && !user.isAnonymous && prevAccountType !== 'guest'
        ? existingData.username
        : deriveDefaultUsername(user, requestedUsername));

    const payload: Record<string, unknown> = {
      uid: user.uid,
      username,
      accountType,
      emailVerified: user.emailVerified,
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (user.email) payload.email = user.email;
    if (user.picture) payload.photoURL = user.picture;
    if (!userSnap.exists) {
      payload.createdAt = FieldValue.serverTimestamp();
      await userRef.set(payload);
    } else {
      await userRef.update(payload);
    }

    const defaultPlan: SubscriptionPlan =
      accountType === 'guest' ? 'GUEST' : accountType === 'premium' ? 'PREMIUM' : 'FREE';

    if (!subSnap.exists || upgradedFromGuest) {
      await subRef.set({
        plan: defaultPlan,
        status: 'ACTIVE',
        provider: accountType === 'guest' ? 'NONE' : 'SYSTEM_FREE',
        updatedAt: FieldValue.serverTimestamp(),
      });
    }

    if (upgradedFromGuest) {
      await this.appendAuditLog(user.uid, 'GUEST_ACCOUNT_UPGRADED', `users/${user.uid}`, {
        newAccountType: accountType,
        provider: user.signInProvider,
      });
    }

    const [freshUser, freshSub] = await Promise.all([userRef.get(), subRef.get()]);
    const profile = this.mapUser(freshUser.id, freshUser.data()!);
    const subscription = this.mapSubscription(freshSub.id, freshSub.data()!);
    return { profile, subscription, upgradedFromGuest };
  }

  async getUserProfile(uid: string): Promise<UserProfileRecord | null> {
    const snap = await this.db.collection('users').doc(uid).get();
    if (!snap.exists) return null;
    return this.mapUser(snap.id, snap.data()!);
  }

  async updateUserProfile(
    uid: string,
    patch: { username?: string; photoURL?: string | null },
  ): Promise<UserProfileRecord> {
    const ref = this.db.collection('users').doc(uid);
    const snap = await ref.get();
    if (!snap.exists) {
      throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'User profile not found.');
    }
    const updatePayload: Record<string, unknown> = {
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (patch.username !== undefined) updatePayload.username = patch.username.trim();
    if (patch.photoURL !== undefined) {
      updatePayload.photoURL = patch.photoURL === null ? FieldValue.delete() : patch.photoURL;
    }
    await ref.update(updatePayload);
    const updated = await ref.get();
    return this.mapUser(updated.id, updated.data()!);
  }

  async getSubscription(uid: string): Promise<SubscriptionRecord | null> {
    const snap = await this.db.collection('subscriptions').doc(uid).get();
    if (!snap.exists) return null;
    return this.mapSubscription(snap.id, snap.data()!);
  }

  async listDevices(uid: string): Promise<UserDeviceRecord[]> {
    const snap = await this.db.collection('users').doc(uid).collection('devices').get();
    return snap.docs.map((doc) => this.mapDevice(doc.id, doc.data()));
  }

  async registerDevice(
    uid: string,
    input: { deviceId: string; deviceName: string; platform: 'android' | 'ios' | 'web' | 'desktop' },
  ): Promise<UserDeviceRecord> {
    const profile = await this.getUserProfile(uid);
    const accountType: AccountType = profile?.accountType ?? 'free';
    const maxAllowed = maxDevicesForTier(accountType);

    const devicesColl = this.db.collection('users').doc(uid).collection('devices');
    const existingSnap = await devicesColl.doc(input.deviceId).get();
    if (!existingSnap.exists) {
      const allDevices = await devicesColl.get();
      if (allDevices.size >= maxAllowed) {
        throw new ControlPlaneHttpError(
          403,
          'DEVICE_LIMIT_REACHED',
          `Maximum of ${maxAllowed} device(s) allowed for ${accountType.toUpperCase()} tier.`,
        );
      }
      await devicesColl.doc(input.deviceId).set({
        deviceId: input.deviceId,
        deviceName: input.deviceName.trim(),
        platform: input.platform,
        active: true,
        registeredAt: FieldValue.serverTimestamp(),
        lastSeenAt: FieldValue.serverTimestamp(),
      });
    } else {
      await devicesColl.doc(input.deviceId).update({
        deviceName: input.deviceName.trim(),
        active: true,
        lastSeenAt: FieldValue.serverTimestamp(),
      });
    }
    const fresh = await devicesColl.doc(input.deviceId).get();
    return this.mapDevice(fresh.id, fresh.data()!);
  }

  async deleteDevice(uid: string, deviceId: string): Promise<void> {
    const ref = this.db.collection('users').doc(uid).collection('devices').doc(deviceId);
    const snap = await ref.get();
    if (!snap.exists) {
      throw new ControlPlaneHttpError(404, 'DEVICE_NOT_FOUND', 'Device not found for this account.');
    }
    await ref.delete();
  }

  async listCountries(filters: CountryQueryFilters): Promise<PaginatedResult<CountryRecord>> {
    const query = filters.includeDisabled
      ? this.db.collection('countries')
      : this.db.collection('countries').where('enabled', '==', true);
    const snap = await query.get();
    let list = snap.docs.map((d) => this.mapCountry(d.id, d.data()));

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
    const baseQuery = filters.includeNonHealthy
      ? this.db.collection('servers')
      : this.db.collection('servers').where('status', '==', 'HEALTHY');
    const [serversSnap, countriesSnap] = await Promise.all([
      baseQuery.get(),
      this.db.collection('countries').get(),
    ]);
    const countryContinentMap = new Map<string, string>();
    for (const c of countriesSnap.docs) {
      const continent = c.data().continent;
      if (typeof continent === 'string') countryContinentMap.set(c.id, continent);
    }

    let list = serversSnap.docs.map((d) => this.mapServer(d.id, d.data()));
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
    const snap = await this.db.collection('servers').doc(serverId).get();
    if (!snap.exists) return null;
    const mapped = this.mapServer(snap.id, snap.data()!);
    if (!includeNonHealthy && mapped.status !== 'HEALTHY') {
      return null;
    }
    return mapped;
  }

  async adminGetOverview() {
    const [usersSnap, countriesSnap, serversSnap] = await Promise.all([
      this.db.collection('users').get(),
      this.db.collection('countries').get(),
      this.db.collection('servers').get(),
    ]);
    const users = usersSnap.docs.map((d) => d.data());
    const guestUsers = users.filter((u) => u.accountType === 'guest').length;
    const countries = countriesSnap.docs.map((d) => d.data());
    const servers = serversSnap.docs.map((d) => d.data());
    return {
      totalUsers: users.length,
      guestUsers,
      registeredUsers: users.length - guestUsers,
      enabledCountries: countries.filter((c) => c.enabled === true).length,
      totalCountries: countries.length,
      healthyServers: servers.filter((s) => s.status === 'HEALTHY').length,
      totalServers: servers.length,
    };
  }

  async adminListUsers(filters: AdminUserQueryFilters): Promise<PaginatedResult<UserProfileRecord>> {
    const snap = await this.db.collection('users').get();
    let list = snap.docs.map((d) => this.mapUser(d.id, d.data()));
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
    const userRef = this.db.collection('users').doc(uid);
    const userSnap = await userRef.get();
    if (!userSnap.exists) {
      throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'Target user does not exist.');
    }

    const subRef = this.db.collection('subscriptions').doc(uid);
    const payload: Record<string, unknown> = {
      plan: patch.plan,
      status: patch.status,
      provider: patch.provider,
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (patch.expiryDate) {
      payload.expiryDate = Timestamp.fromDate(new Date(patch.expiryDate));
    }
    await subRef.set(payload);

    const mappedAccountType: AccountType =
      patch.plan === 'PREMIUM' && patch.status === 'ACTIVE'
        ? 'premium'
        : patch.plan === 'GUEST'
          ? 'guest'
          : 'free';
    await userRef.update({
      accountType: mappedAccountType,
      updatedAt: FieldValue.serverTimestamp(),
    });
    await this.appendAuditLog(actorUid, 'ADMIN_UPDATE_SUBSCRIPTION', `subscriptions/${uid}`, {
      plan: patch.plan,
      status: patch.status,
    });
    const fresh = await subRef.get();
    return this.mapSubscription(fresh.id, fresh.data()!);
  }

  async adminUpsertCountry(
    countryId: string,
    input: Omit<CountryRecord, 'countryId'>,
    actorUid: string,
  ): Promise<CountryRecord> {
    const ref = this.db.collection('countries').doc(countryId);
    await ref.set(input);
    await this.appendAuditLog(actorUid, 'ADMIN_UPSERT_COUNTRY', `countries/${countryId}`, {
      enabled: input.enabled,
      code: input.code,
    });
    return { countryId, ...input };
  }

  async verifyWireGuardServerOperational(_serverId: string): Promise<boolean> {
    // Milestone 4 deploys the WireGuard management agent, reachability check, and tunnel probe.
    return false;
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
    const countrySnap = await this.db.collection('countries').doc(input.countryId).get();
    if (!countrySnap.exists) {
      throw new ControlPlaneHttpError(
        400,
        'COUNTRY_NOT_FOUND',
        `Country '${input.countryId}' must be created before registering a server.`,
      );
    }
    const ref = this.db.collection('servers').doc(input.serverId);
    const existing = await ref.get();
    if (existing.exists) {
      throw new ControlPlaneHttpError(409, 'SERVER_EXISTS', `Server '${input.serverId}' already exists.`);
    }
    await ref.set({
      ...input,
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    await this.appendAuditLog(actorUid, 'ADMIN_REGISTER_SERVER', `servers/${input.serverId}`, {
      status: input.status,
      accessTier: input.accessTier,
    });
    const fresh = await ref.get();
    return this.mapServer(fresh.id, fresh.data()!);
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
    const ref = this.db.collection('servers').doc(serverId);
    const existing = await ref.get();
    if (!existing.exists) {
      throw new ControlPlaneHttpError(404, 'SERVER_NOT_FOUND', 'Server not found.');
    }
    await ref.update({
      ...patch,
      updatedAt: FieldValue.serverTimestamp(),
    });
    await this.appendAuditLog(actorUid, 'ADMIN_UPDATE_SERVER', `servers/${serverId}`, {
      status: patch.status ?? null,
      accessTier: patch.accessTier ?? null,
    });
    const fresh = await ref.get();
    return this.mapServer(fresh.id, fresh.data()!);
  }

  async adminListAuditLogs(page: number, limit: number): Promise<PaginatedResult<AuditLogRecord>> {
    const snap = await this.db.collection('audit_logs').orderBy('createdAt', 'desc').get();
    const list: AuditLogRecord[] = snap.docs.map((d) => {
      const data = d.data();
      return {
        logId: d.id,
        actorUid: String(data.actorUid ?? ''),
        action: String(data.action ?? ''),
        targetPath: String(data.targetPath ?? ''),
        metadata: (data.metadata as Record<string, string | boolean | number | null> | undefined) ?? undefined,
        createdAt: tsToIso(data.createdAt),
      };
    });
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
      'Firebase Admin SDK credentials are not configured on this backend server.',
    );
  }
  async verifyIdToken(): Promise<DecodedFirebaseUser> { return this.fail(); }
  async isAdminUser(): Promise<boolean> { return false; }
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

export function createFirebaseControlPlane(env: AppEnv): ControlPlaneStore {
  if (!env.FIREBASE_PROJECT_ID) {
    return new UnconfiguredControlPlaneStore();
  }
  const hasAdc = Boolean(process.env.GOOGLE_APPLICATION_CREDENTIALS || process.env.K_SERVICE || process.env.GOOGLE_CLOUD_PROJECT);
  if (!hasAdc && env.NODE_ENV === 'test') {
    return new UnconfiguredControlPlaneStore();
  }
  try {
    const app =
      getApps()[0] ??
      initializeApp({
        projectId: env.FIREBASE_PROJECT_ID,
      });
    return new FirebaseControlPlaneStore(app, env.FIRESTORE_DATABASE_ID);
  } catch {
    return new UnconfiguredControlPlaneStore();
  }
}
