import {
  AdminDocStatus,
  ControlPlaneHttpError,
  ControlPlaneStore,
  deriveDefaultUsername,
  maxDevicesForTier,
  paginateArray,
} from '../services/controlPlaneStore.js';
import {
  AccountType,
  AdminUserQueryFilters,
  AuditLogRecord,
  CountryQueryFilters,
  CountryRecord,
  DecodedFirebaseUser,
  PaginatedResult,
  ServerQueryFilters,
  SubscriptionPlan,
  SubscriptionProvider,
  SubscriptionRecord,
  SubscriptionStatus,
  UserDeviceRecord,
  UserProfileRecord,
  VpnServerRecord,
} from '../types/controlPlane.js';

/**
 * Deterministic test double injected exclusively by automated Worker unit tests.
 * Never loaded in production runtime.
 */
export class InMemoryControlPlaneStore implements ControlPlaneStore {
  readonly isConfigured = true;
  private readonly tokens = new Map<string, DecodedFirebaseUser | 'EXPIRED' | 'REVOKED'>();
  readonly adminDocs = new Map<string, boolean>();
  readonly users = new Map<string, UserProfileRecord>();
  readonly devices = new Map<string, Map<string, UserDeviceRecord>>();
  readonly countries = new Map<string, CountryRecord>();
  readonly servers = new Map<string, VpnServerRecord>();
  readonly verifiedWireGuardServers = new Set<string>();
  readonly subscriptions = new Map<string, SubscriptionRecord>();
  readonly auditLogs: AuditLogRecord[] = [];

  registerToken(token: string, user: DecodedFirebaseUser | 'EXPIRED' | 'REVOKED') {
    this.tokens.set(token, user);
  }

  async verifyIdToken(idToken: string): Promise<DecodedFirebaseUser> {
    const entry = this.tokens.get(idToken);
    if (!entry) {
      throw new ControlPlaneHttpError(401, 'TOKEN_INVALID', 'Invalid Firebase ID token.');
    }
    if (entry === 'EXPIRED') {
      throw new ControlPlaneHttpError(401, 'TOKEN_EXPIRED', 'Firebase ID token has expired.');
    }
    if (entry === 'REVOKED') {
      throw new ControlPlaneHttpError(401, 'TOKEN_REVOKED', 'Firebase ID token was revoked.');
    }
    return entry;
  }

  async getAdminDocStatus(uid: string): Promise<AdminDocStatus> {
    if (!this.adminDocs.has(uid)) return 'none';
    return this.adminDocs.get(uid) === true ? 'active' : 'revoked';
  }

  async isAdminUser(uid: string): Promise<boolean> {
    return (await this.getAdminDocStatus(uid)) === 'active';
  }

  async syncSession(user: DecodedFirebaseUser, requestedUsername?: string) {
    const now = new Date().toISOString();
    const prev = this.users.get(user.uid);
    let accountType: AccountType;
    let upgradedFromGuest = false;
    if (user.isAnonymous) {
      accountType = 'guest';
    } else if (prev?.accountType === 'premium') {
      accountType = 'premium';
    } else {
      accountType = 'free';
      if (prev?.accountType === 'guest') upgradedFromGuest = true;
    }

    const profile: UserProfileRecord = {
      uid: user.uid,
      email: user.email,
      username:
        prev && !user.isAnonymous && prev.accountType !== 'guest'
          ? prev.username
          : deriveDefaultUsername(user, requestedUsername),
      photoURL: user.picture ?? prev?.photoURL ?? null,
      accountType,
      emailVerified: user.emailVerified,
      createdAt: prev?.createdAt ?? now,
      updatedAt: now,
    };
    this.users.set(user.uid, profile);

    const existingSub = this.subscriptions.get(user.uid);
    const subscription: SubscriptionRecord =
      !existingSub || upgradedFromGuest
        ? {
            uid: user.uid,
            plan: accountType === 'guest' ? 'GUEST' : accountType === 'premium' ? 'PREMIUM' : 'FREE',
            status: 'ACTIVE',
            expiryDate: null,
            provider: accountType === 'guest' ? 'NONE' : 'SYSTEM_FREE',
            updatedAt: now,
          }
        : existingSub;
    this.subscriptions.set(user.uid, subscription);

    if (upgradedFromGuest) {
      this.auditLogs.unshift({
        logId: `log_${this.auditLogs.length + 1}`,
        actorUid: user.uid,
        action: 'GUEST_ACCOUNT_UPGRADED',
        targetPath: `users/${user.uid}`,
        createdAt: now,
      });
    }

    return { profile, subscription, upgradedFromGuest };
  }

  async getUserProfile(uid: string): Promise<UserProfileRecord | null> {
    return this.users.get(uid) ?? null;
  }

  async updateUserProfile(
    uid: string,
    patch: { username?: string; photoURL?: string | null },
  ): Promise<UserProfileRecord> {
    const existing = this.users.get(uid);
    if (!existing) throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'User profile not found.');
    const updated: UserProfileRecord = {
      ...existing,
      username: patch.username !== undefined ? patch.username.trim() : existing.username,
      photoURL: patch.photoURL !== undefined ? patch.photoURL : existing.photoURL,
      updatedAt: new Date().toISOString(),
    };
    this.users.set(uid, updated);
    return updated;
  }

  async getSubscription(uid: string): Promise<SubscriptionRecord | null> {
    return this.subscriptions.get(uid) ?? null;
  }

  async listDevices(uid: string): Promise<UserDeviceRecord[]> {
    return Array.from(this.devices.get(uid)?.values() ?? []);
  }

  async registerDevice(
    uid: string,
    input: { deviceId: string; deviceName: string; platform: 'android' | 'ios' | 'web' | 'desktop' },
  ): Promise<UserDeviceRecord> {
    const profile = this.users.get(uid);
    const tier: AccountType = profile?.accountType ?? 'free';
    const maxAllowed = maxDevicesForTier(tier);
    const bucket = this.devices.get(uid) ?? new Map<string, UserDeviceRecord>();
    this.devices.set(uid, bucket);

    const existing = bucket.get(input.deviceId);
    if (!existing && bucket.size >= maxAllowed) {
      throw new ControlPlaneHttpError(
        403,
        'DEVICE_LIMIT_REACHED',
        `Maximum of ${maxAllowed} device(s) allowed for ${tier.toUpperCase()} tier.`,
      );
    }
    const now = new Date().toISOString();
    const record: UserDeviceRecord = {
      deviceId: input.deviceId,
      deviceName: input.deviceName.trim(),
      platform: input.platform,
      active: true,
      registeredAt: existing?.registeredAt ?? now,
      lastSeenAt: now,
    };
    bucket.set(input.deviceId, record);
    return record;
  }

  async deleteDevice(uid: string, deviceId: string): Promise<void> {
    const bucket = this.devices.get(uid);
    if (!bucket || !bucket.has(deviceId)) {
      throw new ControlPlaneHttpError(404, 'DEVICE_NOT_FOUND', 'Device not found for this account.');
    }
    bucket.delete(deviceId);
  }

  async listCountries(filters: CountryQueryFilters): Promise<PaginatedResult<CountryRecord>> {
    let list = Array.from(this.countries.values());
    if (!filters.includeDisabled) list = list.filter((c) => c.enabled);
    if (filters.continent && filters.continent.toLowerCase() !== 'all') {
      list = list.filter((c) => c.continent.toLowerCase() === filters.continent!.toLowerCase());
    }
    if (filters.search) {
      const q = filters.search.toLowerCase();
      list = list.filter((c) => c.name.toLowerCase().includes(q) || c.code.toLowerCase().includes(q));
    }
    list.sort((a, b) => a.name.localeCompare(b.name));
    return paginateArray(list, filters.page, filters.limit);
  }

  async listServers(filters: ServerQueryFilters): Promise<PaginatedResult<VpnServerRecord>> {
    let list = Array.from(this.servers.values());
    if (!filters.includeNonHealthy) list = list.filter((s) => s.status === 'HEALTHY');
    if (filters.status) list = list.filter((s) => s.status === filters.status);
    if (filters.continent && filters.continent.toLowerCase() !== 'all') {
      list = list.filter((s) => {
        const c = this.countries.get(s.countryId);
        return (c?.continent ?? '').toLowerCase() === filters.continent!.toLowerCase();
      });
    }
    if (filters.country) {
      const q = filters.country.toLowerCase();
      list = list.filter((s) => s.countryId.toLowerCase() === q || s.countryName.toLowerCase().includes(q));
    }
    if (filters.city) {
      const q = filters.city.toLowerCase();
      list = list.filter((s) => s.city.toLowerCase().includes(q));
    }
    if (filters.protocol) {
      list = list.filter((s) => s.protocol.toLowerCase() === filters.protocol!.toLowerCase());
    }
    if (filters.accessTier) list = list.filter((s) => s.accessTier === filters.accessTier);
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
    const s = this.servers.get(serverId) ?? null;
    if (!s) return null;
    if (!includeNonHealthy && s.status !== 'HEALTHY') return null;
    return s;
  }

  async verifyWireGuardServerOperational(serverId: string): Promise<boolean> {
    return this.verifiedWireGuardServers.has(serverId);
  }

  async adminGetOverview() {
    const users = Array.from(this.users.values());
    const guestUsers = users.filter((u) => u.accountType === 'guest').length;
    const countries = Array.from(this.countries.values());
    const servers = Array.from(this.servers.values());
    return {
      totalUsers: users.length,
      guestUsers,
      registeredUsers: users.length - guestUsers,
      enabledCountries: countries.filter((c) => c.enabled).length,
      totalCountries: countries.length,
      healthyServers: servers.filter((s) => s.status === 'HEALTHY').length,
      totalServers: servers.length,
    };
  }

  async adminListUsers(filters: AdminUserQueryFilters): Promise<PaginatedResult<UserProfileRecord>> {
    let list = Array.from(this.users.values());
    if (filters.type === 'guest') list = list.filter((u) => u.accountType === 'guest');
    if (filters.type === 'registered') list = list.filter((u) => u.accountType !== 'guest');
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
    const profile = this.users.get(uid);
    if (!profile) return null;
    return {
      profile,
      subscription: this.subscriptions.get(uid) ?? null,
      devices: await this.listDevices(uid),
    };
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
    const user = this.users.get(uid);
    if (!user) throw new ControlPlaneHttpError(404, 'USER_NOT_FOUND', 'Target user does not exist.');
    const now = new Date().toISOString();
    const sub: SubscriptionRecord = {
      uid,
      plan: patch.plan,
      status: patch.status,
      expiryDate: patch.expiryDate ?? null,
      provider: patch.provider,
      updatedAt: now,
    };
    this.subscriptions.set(uid, sub);
    this.users.set(uid, {
      ...user,
      accountType:
        patch.plan === 'PREMIUM' && patch.status === 'ACTIVE'
          ? 'premium'
          : patch.plan === 'GUEST'
            ? 'guest'
            : 'free',
      updatedAt: now,
    });
    this.auditLogs.unshift({
      logId: `log_${this.auditLogs.length + 1}`,
      actorUid,
      action: 'ADMIN_UPDATE_SUBSCRIPTION',
      targetPath: `subscriptions/${uid}`,
      createdAt: now,
    });
    return sub;
  }

  async adminUpsertCountry(
    countryId: string,
    input: Omit<CountryRecord, 'countryId'>,
    actorUid: string,
  ): Promise<CountryRecord> {
    const rec: CountryRecord = { countryId, ...input };
    this.countries.set(countryId, rec);
    this.auditLogs.unshift({
      logId: `log_${this.auditLogs.length + 1}`,
      actorUid,
      action: 'ADMIN_UPSERT_COUNTRY',
      targetPath: `countries/${countryId}`,
      createdAt: new Date().toISOString(),
    });
    return rec;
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
    if (!this.countries.has(input.countryId)) {
      throw new ControlPlaneHttpError(
        400,
        'COUNTRY_NOT_FOUND',
        `Country '${input.countryId}' must be created before registering a server.`,
      );
    }
    if (this.servers.has(input.serverId)) {
      throw new ControlPlaneHttpError(409, 'SERVER_EXISTS', `Server '${input.serverId}' already exists.`);
    }
    const now = new Date().toISOString();
    const rec: VpnServerRecord = { ...input, createdAt: now, updatedAt: now };
    this.servers.set(input.serverId, rec);
    this.auditLogs.unshift({
      logId: `log_${this.auditLogs.length + 1}`,
      actorUid,
      action: 'ADMIN_REGISTER_SERVER',
      targetPath: `servers/${input.serverId}`,
      createdAt: now,
    });
    return rec;
  }

  async adminUpdateServer(
    serverId: string,
    patch: Partial<Pick<VpnServerRecord, 'status' | 'accessTier' | 'city' | 'publicEndpoint'>>,
    actorUid: string,
  ): Promise<VpnServerRecord> {
    if (patch.status === 'HEALTHY' && !(await this.verifyWireGuardServerOperational(serverId))) {
      throw new ControlPlaneHttpError(
        409,
        'WIREGUARD_VERIFICATION_REQUIRED',
        'Cannot mark server HEALTHY until Milestone 4 WireGuard service, endpoint reachability, and tunnel traffic verification succeed.',
      );
    }
    const existing = this.servers.get(serverId);
    if (!existing) throw new ControlPlaneHttpError(404, 'SERVER_NOT_FOUND', 'Server not found.');
    const now = new Date().toISOString();
    const updated: VpnServerRecord = { ...existing, ...patch, updatedAt: now };
    this.servers.set(serverId, updated);
    this.auditLogs.unshift({
      logId: `log_${this.auditLogs.length + 1}`,
      actorUid,
      action: 'ADMIN_UPDATE_SERVER',
      targetPath: `servers/${serverId}`,
      createdAt: now,
    });
    return updated;
  }

  async adminListAuditLogs(page: number, limit: number): Promise<PaginatedResult<AuditLogRecord>> {
    return paginateArray(this.auditLogs, page, limit);
  }
}
