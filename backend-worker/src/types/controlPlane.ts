export type AccountType = 'guest' | 'free' | 'premium';
export type ServerStatus = 'HEALTHY' | 'DEGRADED' | 'OFFLINE' | 'MAINTENANCE';
export type AccessTier = 'FREE' | 'PREMIUM';
export type SubscriptionPlan = 'GUEST' | 'FREE' | 'PREMIUM';
export type SubscriptionStatus = 'ACTIVE' | 'INACTIVE' | 'EXPIRED' | 'PENDING';
export type SubscriptionProvider = 'NONE' | 'SYSTEM_FREE' | 'GOOGLE_PLAY' | 'ADMIN_GRANT';

export interface DecodedFirebaseUser {
  uid: string;
  email: string | null;
  emailVerified: boolean;
  name: string | null;
  picture: string | null;
  signInProvider: string;
  isAnonymous: boolean;
  isAdminClaim: boolean;
}

export interface UserProfileRecord {
  uid: string;
  email: string | null;
  username: string;
  photoURL: string | null;
  accountType: AccountType;
  emailVerified: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface UserDeviceRecord {
  deviceId: string;
  deviceName: string;
  platform: 'android' | 'ios' | 'web' | 'desktop';
  active: boolean;
  registeredAt: string;
  lastSeenAt: string;
}

export interface CountryRecord {
  countryId: string;
  name: string;
  code: string;
  continent: string;
  flag: string;
  enabled: boolean;
}

export interface VpnServerRecord {
  serverId: string;
  countryId: string;
  countryName: string;
  city: string;
  publicEndpoint: string;
  protocol: 'WIREGUARD';
  status: ServerStatus;
  accessTier: AccessTier;
  createdAt: string;
  updatedAt: string;
}

export interface SubscriptionRecord {
  uid: string;
  plan: SubscriptionPlan;
  status: SubscriptionStatus;
  expiryDate: string | null;
  provider: SubscriptionProvider;
  updatedAt: string;
}

export interface AuditLogRecord {
  logId: string;
  actorUid: string;
  action: string;
  targetPath: string;
  metadata?: Record<string, string | boolean | number | null>;
  createdAt: string;
}

export interface PaginationMeta {
  page: number;
  limit: number;
  total: number;
  totalPages: number;
}

export interface PaginatedResult<T> {
  items: T[];
  pagination: PaginationMeta;
}

export interface ServerQueryFilters {
  search?: string;
  continent?: string;
  country?: string;
  city?: string;
  protocol?: string;
  accessTier?: AccessTier;
  status?: ServerStatus;
  includeNonHealthy: boolean;
  page: number;
  limit: number;
}

export interface CountryQueryFilters {
  search?: string;
  continent?: string;
  includeDisabled: boolean;
  page: number;
  limit: number;
}

export interface AdminUserQueryFilters {
  type: 'all' | 'guest' | 'registered';
  search?: string;
  page: number;
  limit: number;
}
