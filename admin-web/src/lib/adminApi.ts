export interface ApiErrorShape {
  error: string;
  message: string;
}

export interface AdminOverview {
  totalUsers: number;
  guestUsers: number;
  registeredUsers: number;
  enabledCountries: number;
  totalCountries: number;
  healthyServers: number;
  totalServers: number;
}

export interface AdminUserRecord {
  uid: string;
  email: string | null;
  username: string;
  photoURL: string | null;
  accountType: 'guest' | 'free' | 'premium';
  emailVerified: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AdminCountryRecord {
  countryId: string;
  name: string;
  code: string;
  continent: string;
  flag: string;
  enabled: boolean;
}

export interface AdminServerRecord {
  serverId: string;
  countryId: string;
  countryName: string;
  city: string;
  publicEndpoint: string;
  protocol: 'WIREGUARD';
  status: 'HEALTHY' | 'DEGRADED' | 'OFFLINE' | 'MAINTENANCE';
  accessTier: 'FREE' | 'PREMIUM';
  createdAt: string;
  updatedAt: string;
}

export interface AuditLogEntry {
  logId: string;
  actorUid: string;
  action: string;
  targetPath: string;
  createdAt: string;
}

export interface PaginatedResponse<T> {
  ok: true;
  items: T[];
  pagination: {
    page: number;
    limit: number;
    total: number;
    totalPages: number;
  };
}

export class AdminApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

export class AdminApiClient {
  constructor(
    private readonly baseUrl: string,
    private readonly getToken: () => Promise<string>,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  private async request<T>(path: string, init: RequestInit = {}): Promise<T> {
    const token = await this.getToken();
    const headers = new Headers(init.headers);
    headers.set('Authorization', `Bearer ${token}`);
    if (init.body && !headers.has('Content-Type')) {
      headers.set('Content-Type', 'application/json');
    }
    const cleanBase = this.baseUrl.replace(/\/+$/, '');
    const res = await this.fetchImpl(`${cleanBase}${path}`, { ...init, headers });
    const text = await res.text();
    let payload: Record<string, unknown> = {};
    try {
      payload = text ? (JSON.parse(text) as Record<string, unknown>) : {};
    } catch {
      payload = {};
    }
    if (!res.ok) {
      throw new AdminApiError(
        res.status,
        String(payload.error ?? 'HTTP_ERROR'),
        String(payload.message ?? `Request failed with status ${res.status}`),
      );
    }
    return payload as T;
  }

  async getOverview(): Promise<AdminOverview> {
    const data = await this.request<{ ok: true; overview: AdminOverview }>('/api/v1/admin/overview');
    return data.overview;
  }

  async listUsers(type: 'all' | 'guest' | 'registered', search = '', page = 1) {
    const params = new URLSearchParams({ type, page: String(page), limit: '25' });
    if (search.trim()) params.set('search', search.trim());
    return this.request<PaginatedResponse<AdminUserRecord>>(`/api/v1/admin/users?${params.toString()}`);
  }

  async getUserDetail(uid: string) {
    return this.request<{
      ok: true;
      profile: AdminUserRecord;
      subscription: { plan: string; status: string; provider: string } | null;
      devices: Array<{ deviceId: string; deviceName: string; platform: string; active: boolean }>;
    }>(`/api/v1/admin/users/${encodeURIComponent(uid)}`);
  }

  async updateSubscription(uid: string, plan: 'GUEST' | 'FREE' | 'PREMIUM', status: 'ACTIVE' | 'INACTIVE') {
    return this.request<{ ok: true }>(`/api/v1/admin/users/${encodeURIComponent(uid)}/subscription`, {
      method: 'PATCH',
      body: JSON.stringify({ plan, status, provider: 'ADMIN_GRANT' }),
    });
  }

  async listCountries(page = 1) {
    return this.request<PaginatedResponse<AdminCountryRecord>>(
      `/api/v1/admin/countries?page=${page}&limit=50`,
    );
  }

  async createCountry(input: AdminCountryRecord) {
    return this.request<{ ok: true; country: AdminCountryRecord }>('/api/v1/admin/countries', {
      method: 'POST',
      body: JSON.stringify(input),
    });
  }

  async toggleCountry(countryId: string, enabled: boolean) {
    return this.request<{ ok: true; country: AdminCountryRecord }>(
      `/api/v1/admin/countries/${encodeURIComponent(countryId)}`,
      {
        method: 'PATCH',
        body: JSON.stringify({ enabled }),
      },
    );
  }

  async listServers(page = 1) {
    return this.request<PaginatedResponse<AdminServerRecord>>(
      `/api/v1/admin/servers?page=${page}&limit=50`,
    );
  }

  async createServer(input: {
    serverId: string;
    countryId: string;
    countryName: string;
    city: string;
    publicEndpoint: string;
    accessTier: 'FREE' | 'PREMIUM';
    status: 'OFFLINE' | 'MAINTENANCE';
  }) {
    return this.request<{ ok: true; server: AdminServerRecord }>('/api/v1/admin/servers', {
      method: 'POST',
      body: JSON.stringify({ ...input, protocol: 'WIREGUARD' }),
    });
  }

  async updateServer(
    serverId: string,
    patch: Partial<Pick<AdminServerRecord, 'status' | 'accessTier'>>,
  ) {
    return this.request<{ ok: true; server: AdminServerRecord }>(
      `/api/v1/admin/servers/${encodeURIComponent(serverId)}`,
      {
        method: 'PATCH',
        body: JSON.stringify(patch),
      },
    );
  }

  async listAuditLogs(page = 1) {
    return this.request<PaginatedResponse<AuditLogEntry>>(
      `/api/v1/admin/audit-logs?page=${page}&limit=30`,
    );
  }
}
