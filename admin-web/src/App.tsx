import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { onAuthStateChanged, User } from 'firebase/auth';
import {
  Activity,
  Bell,
  CreditCard,
  FileText,
  Globe,
  HeartPulse,
  LayoutDashboard,
  LogOut,
  MapPin,
  Server,
  Settings,
  ShieldAlert,
  UserCheck,
  Users,
} from 'lucide-react';
import {
  AdminApiClient,
  AdminApiError,
  AdminCountryRecord,
  AdminOverview,
  AdminServerRecord,
  AdminUserRecord,
  AuditLogEntry,
} from './lib/adminApi';
import {
  getAdminAuth,
  getFirebaseWebConfig,
  signInAdminWithEmail,
  signInAdminWithGoogle,
  signOutAdmin,
} from './lib/firebaseClient';

interface AdminSection {
  id: string;
  label: string;
  icon: React.ComponentType<{ size?: number }>;
}

const ADMIN_SECTIONS: AdminSection[] = [
  { id: 'overview', label: 'Overview', icon: LayoutDashboard },
  { id: 'users', label: 'User Management', icon: Users },
  { id: 'guests', label: 'Guest Management', icon: UserCheck },
  { id: 'countries', label: 'Countries', icon: Globe },
  { id: 'cities', label: 'Cities', icon: MapPin },
  { id: 'servers', label: 'VPN Servers', icon: Server },
  { id: 'monitoring', label: 'Server Monitoring', icon: Activity },
  { id: 'health', label: 'Server Health', icon: HeartPulse },
  { id: 'subscriptions', label: 'Subscriptions', icon: CreditCard },
  { id: 'announcements', label: 'Maintenance Notices', icon: Bell },
  { id: 'audit', label: 'Security Audit Logs', icon: FileText },
  { id: 'roles', label: 'Administrator Roles', icon: ShieldAlert },
  { id: 'settings', label: 'Application Settings', icon: Settings },
];

const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined) || 'http://localhost:8080';

export function App() {
  const [user, setUser] = useState<User | null>(null);
  const [authReady, setAuthReady] = useState(false);
  const [adminVerified, setAdminVerified] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);

  const [activeId, setActiveId] = useState<string>('overview');
  const [overview, setOverview] = useState<AdminOverview | null>(null);
  const [users, setUsers] = useState<AdminUserRecord[]>([]);
  const [countries, setCountries] = useState<AdminCountryRecord[]>([]);
  const [servers, setServers] = useState<AdminServerRecord[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>([]);
  const [selectedUserDetail, setSelectedUserDetail] = useState<{
    profile: AdminUserRecord;
    subscription: { plan: string; status: string; provider: string } | null;
    devices: Array<{ deviceId: string; deviceName: string; platform: string; active: boolean }>;
  } | null>(null);
  const [dataMessage, setDataMessage] = useState<string | null>(null);

  // Country & Server creation state
  const [newCountryId, setNewCountryId] = useState('');
  const [newCountryName, setNewCountryName] = useState('');
  const [newCountryCode, setNewCountryCode] = useState('');
  const [newCountryContinent, setNewCountryContinent] = useState('Europe');
  const [newCountryFlag, setNewCountryFlag] = useState('');

  const [newServerId, setNewServerId] = useState('');
  const [newServerCountryId, setNewServerCountryId] = useState('');
  const [newServerCity, setNewServerCity] = useState('');
  const [newServerEndpoint, setNewServerEndpoint] = useState('');
  const [newServerTier, setNewServerTier] = useState<'FREE' | 'PREMIUM'>('FREE');

  const webConfig = useMemo(() => getFirebaseWebConfig(), []);

  useEffect(() => {
    const auth = getAdminAuth();
    if (!auth) {
      setAuthReady(true);
      return;
    }
    const unsub = onAuthStateChanged(auth, (nextUser) => {
      setUser(nextUser);
      setAdminVerified(false);
      setOverview(null);
      setAuthReady(true);
    });
    return () => unsub();
  }, []);

  const apiClient = useMemo(() => {
    if (!user) return null;
    return new AdminApiClient(API_BASE_URL, () => user.getIdToken());
  }, [user]);

  const loadDashboardData = useCallback(async () => {
    if (!apiClient) return;
    setBusy(true);
    setAuthError(null);
    setDataMessage(null);
    try {
      const ov = await apiClient.getOverview();
      setAdminVerified(true);
      setOverview(ov);

      const [usersRes, countriesRes, serversRes, logsRes] = await Promise.all([
        apiClient.listUsers(activeId === 'guests' ? 'guest' : 'all'),
        apiClient.listCountries(),
        apiClient.listServers(),
        apiClient.listAuditLogs(),
      ]);
      setUsers(usersRes.items);
      setCountries(countriesRes.items);
      setServers(serversRes.items);
      setAuditLogs(logsRes.items);
    } catch (err) {
      if (err instanceof AdminApiError) {
        if (err.status === 401 || err.status === 403) {
          setAdminVerified(false);
        }
        setAuthError(`${err.code}: ${err.message}`);
      } else {
        setAuthError(err instanceof Error ? err.message : 'Unable to reach TJ VPN backend API.');
      }
    } finally {
      setBusy(false);
    }
  }, [apiClient, activeId]);

  useEffect(() => {
    if (user && apiClient) {
      void loadDashboardData();
    }
  }, [user, apiClient, loadDashboardData]);

  const handleGoogleSignIn = async () => {
    setBusy(true);
    setAuthError(null);
    try {
      await signInAdminWithGoogle();
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : 'Google Sign-In failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleEmailSignIn = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setAuthError(null);
    try {
      await signInAdminWithEmail(email, password);
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : 'Email Sign-In failed.');
    } finally {
      setBusy(false);
    }
  };

  if (!authReady) {
    return (
      <div className="auth-gate">
        <div className="auth-card">Loading authentication session...</div>
      </div>
    );
  }

  if (!user || !adminVerified) {
    return (
      <div className="auth-gate">
        <div className="auth-card">
          <span className="badge">TOR JANAN • ADMIN RBAC GATE</span>
          <h1 style={{ marginTop: 14, marginBottom: 6 }}>TJ🪾VPN Admin Portal</h1>
          <p style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', lineHeight: 1.5 }}>
            Administrator access requires Firebase Authentication plus a backend-verified{' '}
            <code>admin</code> role. Public admin registration is permanently disabled.
          </p>

          {!webConfig && (
            <div className="alert-box">
              <strong>Firebase Web Config Missing:</strong> Copy <code>admin-web/.env.example</code>{' '}
              to <code>admin-web/.env</code> and provide <code>VITE_FIREBASE_API_KEY</code> from
              Firebase Console before signing in.
            </div>
          )}

          {authError && <div className="alert-box">{authError}</div>}

          {!user ? (
            <>
              <div style={{ marginTop: 18 }}>
                <button
                  type="button"
                  className="btn btn-primary"
                  style={{ width: '100%' }}
                  disabled={busy || !webConfig}
                  onClick={handleGoogleSignIn}
                >
                  Sign in with Google
                </button>
              </div>
              <form onSubmit={handleEmailSignIn} style={{ marginTop: 16, display: 'grid', gap: 10 }}>
                <input
                  className="input"
                  type="email"
                  placeholder="Admin email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  required
                />
                <input
                  className="input"
                  type="password"
                  placeholder="Password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  required
                />
                <button
                  type="submit"
                  className="btn btn-secondary"
                  disabled={busy || !webConfig}
                >
                  Sign in with Email
                </button>
              </form>
            </>
          ) : (
            <div style={{ marginTop: 16, display: 'grid', gap: 10 }}>
              <div style={{ fontSize: '0.88rem', color: 'var(--text-secondary)' }}>
                Signed in as <strong>{user.email ?? user.uid}</strong>. Verifying server admin
                claims...
              </div>
              <button
                type="button"
                className="btn btn-primary"
                disabled={busy}
                onClick={() => void loadDashboardData()}
              >
                Retry Server Admin Check
              </button>
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => void signOutAdmin()}
              >
                Sign Out
              </button>
            </div>
          )}
        </div>
      </div>
    );
  }

  const activeSection = ADMIN_SECTIONS.find((s) => s.id === activeId) ?? ADMIN_SECTIONS[0];

  const handleCreateCountry = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!apiClient) return;
    setDataMessage(null);
    try {
      await apiClient.createCountry({
        countryId: newCountryId.trim().toLowerCase(),
        name: newCountryName.trim(),
        code: newCountryCode.trim().toUpperCase(),
        continent: newCountryContinent.trim(),
        flag: newCountryFlag.trim() || newCountryCode.trim().toUpperCase(),
        enabled: true,
      });
      setNewCountryId('');
      setNewCountryName('');
      setNewCountryCode('');
      setNewCountryFlag('');
      setDataMessage('Country saved to Firestore catalogue and audit log.');
      await loadDashboardData();
    } catch (err) {
      setDataMessage(err instanceof Error ? err.message : 'Failed to create country.');
    }
  };

  const handleCreateServer = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!apiClient) return;
    setDataMessage(null);
    const country = countries.find((c) => c.countryId === newServerCountryId);
    if (!country) {
      setDataMessage('Select an existing country first.');
      return;
    }
    try {
      await apiClient.createServer({
        serverId: newServerId.trim().toLowerCase(),
        countryId: country.countryId,
        countryName: country.name,
        city: newServerCity.trim(),
        publicEndpoint: newServerEndpoint.trim(),
        accessTier: newServerTier,
        status: 'OFFLINE',
      });
      setNewServerId('');
      setNewServerCity('');
      setNewServerEndpoint('');
      setDataMessage('Server registered in OFFLINE state awaiting Milestone 4 health verification.');
      await loadDashboardData();
    } catch (err) {
      setDataMessage(err instanceof Error ? err.message : 'Failed to register server.');
    }
  };

  return (
    <div className="admin-shell">
      <aside className="admin-sidebar" aria-label="Admin sections">
        <div className="admin-brand">
          <h1>TJ🪾VPN Admin</h1>
          <p>TOR JANAN • VERIFIED ADMIN</p>
        </div>
        {ADMIN_SECTIONS.map((section) => {
          const Icon = section.icon;
          return (
            <button
              key={section.id}
              type="button"
              className={`nav-item ${section.id === activeId ? 'active' : ''}`}
              onClick={() => setActiveId(section.id)}
            >
              <Icon size={17} />
              <span>{section.label}</span>
            </button>
          );
        })}
        <button
          type="button"
          className="nav-item"
          style={{ marginTop: 'auto', color: 'var(--coral)' }}
          onClick={() => void signOutAdmin()}
        >
          <LogOut size={17} />
          <span>Sign Out ({user.email ?? user.uid})</span>
        </button>
      </aside>

      <main className="admin-main">
        {dataMessage && <div className="alert-box">{dataMessage}</div>}

        <div className="panel-card">
          <span className="badge">BACKEND RBAC VERIFIED • MILESTONE 3</span>
          <h2 style={{ marginTop: 14, marginBottom: 6 }}>{activeSection.label}</h2>

          {activeId === 'overview' && overview && (
            <div className="stats-grid">
              <div className="stat-tile">
                <div className="stat-value">{overview.totalUsers}</div>
                <div className="stat-label">Total Accounts</div>
              </div>
              <div className="stat-tile">
                <div className="stat-value">{overview.guestUsers}</div>
                <div className="stat-label">Guest Accounts</div>
              </div>
              <div className="stat-tile">
                <div className="stat-value">{overview.enabledCountries} / {overview.totalCountries}</div>
                <div className="stat-label">Enabled Countries</div>
              </div>
              <div className="stat-tile">
                <div className="stat-value">{overview.healthyServers} / {overview.totalServers}</div>
                <div className="stat-label">Operational (HEALTHY) Nodes</div>
              </div>
            </div>
          )}

          {(activeId === 'users' || activeId === 'guests' || activeId === 'subscriptions') && (
            <>
              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Username</th>
                      <th>Email</th>
                      <th>Tier</th>
                      <th>Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {users.length === 0 ? (
                      <tr>
                        <td colSpan={4}>No accounts synced yet.</td>
                      </tr>
                    ) : (
                      users.map((u) => (
                        <tr key={u.uid}>
                          <td>{u.username}</td>
                          <td>{u.email ?? 'Guest (no email)'}</td>
                          <td>
                            <span className="badge">{u.accountType.toUpperCase()}</span>
                          </td>
                          <td style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                            <button
                              type="button"
                              className="btn btn-secondary"
                              onClick={async () => {
                                if (!apiClient) return;
                                const detail = await apiClient.getUserDetail(u.uid);
                                setSelectedUserDetail(detail);
                              }}
                            >
                              Inspect
                            </button>
                            <button
                              type="button"
                              className="btn btn-primary"
                              onClick={async () => {
                                if (!apiClient) return;
                                await apiClient.updateSubscription(
                                  u.uid,
                                  u.accountType === 'premium' ? 'FREE' : 'PREMIUM',
                                  'ACTIVE',
                                );
                                await loadDashboardData();
                              }}
                            >
                              {u.accountType === 'premium' ? 'Set Free' : 'Set Premium'}
                            </button>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
              {selectedUserDetail && (
                <div className="alert-box">
                  <strong>User {selectedUserDetail.profile.uid}:</strong> Plan{' '}
                  {selectedUserDetail.subscription?.plan ?? 'NONE'} • Devices:{' '}
                  {selectedUserDetail.devices.length}
                </div>
              )}
            </>
          )}

          {(activeId === 'countries' || activeId === 'cities') && (
            <>
              <form onSubmit={handleCreateCountry} className="form-grid">
                <input
                  className="input"
                  placeholder="ID (e.g. de)"
                  value={newCountryId}
                  onChange={(e) => setNewCountryId(e.target.value)}
                  required
                />
                <input
                  className="input"
                  placeholder="Country Name"
                  value={newCountryName}
                  onChange={(e) => setNewCountryName(e.target.value)}
                  required
                />
                <input
                  className="input"
                  placeholder="Code (DE)"
                  value={newCountryCode}
                  onChange={(e) => setNewCountryCode(e.target.value)}
                  required
                />
                <input
                  className="input"
                  placeholder="Continent (Europe)"
                  value={newCountryContinent}
                  onChange={(e) => setNewCountryContinent(e.target.value)}
                  required
                />
                <input
                  className="input"
                  placeholder="Flag"
                  value={newCountryFlag}
                  onChange={(e) => setNewCountryFlag(e.target.value)}
                />
                <button type="submit" className="btn btn-primary">
                  Save Country
                </button>
              </form>
              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Country</th>
                      <th>Continent</th>
                      <th>Status</th>
                      <th>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {countries.length === 0 ? (
                      <tr>
                        <td colSpan={4}>No countries registered yet.</td>
                      </tr>
                    ) : (
                      countries.map((c) => (
                        <tr key={c.countryId}>
                          <td>{c.flag} {c.name} ({c.code})</td>
                          <td>{c.continent}</td>
                          <td>{c.enabled ? 'Enabled' : 'Disabled'}</td>
                          <td>
                            <button
                              type="button"
                              className="btn btn-secondary"
                              onClick={async () => {
                                if (!apiClient) return;
                                await apiClient.toggleCountry(c.countryId, !c.enabled);
                                await loadDashboardData();
                              }}
                            >
                              {c.enabled ? 'Disable' : 'Enable'}
                            </button>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </>
          )}

          {activeId === 'servers' && (
            <>
              <div className="alert-box">
                <strong>Milestone 3 Inventory Mode:</strong> Newly registered nodes remain{' '}
                <code>OFFLINE</code> or <code>MAINTENANCE</code>. Promoting a server to{' '}
                <code>HEALTHY</code> is blocked on the backend until Milestone 4 WireGuard service
                reachability, daemon health, and VPN traffic checks are operational.
              </div>
              <form onSubmit={handleCreateServer} className="form-grid">
                <input
                  className="input"
                  placeholder="Server ID (de-fra-01)"
                  value={newServerId}
                  onChange={(e) => setNewServerId(e.target.value)}
                  required
                />
                <select
                  className="input"
                  value={newServerCountryId}
                  onChange={(e) => setNewServerCountryId(e.target.value)}
                  required
                >
                  <option value="">Select Country...</option>
                  {countries.map((c) => (
                    <option key={c.countryId} value={c.countryId}>
                      {c.name}
                    </option>
                  ))}
                </select>
                <input
                  className="input"
                  placeholder="City"
                  value={newServerCity}
                  onChange={(e) => setNewServerCity(e.target.value)}
                  required
                />
                <input
                  className="input"
                  placeholder="Endpoint (host:51820)"
                  value={newServerEndpoint}
                  onChange={(e) => setNewServerEndpoint(e.target.value)}
                  required
                />
                <select
                  className="input"
                  value={newServerTier}
                  onChange={(e) => setNewServerTier(e.target.value as 'FREE' | 'PREMIUM')}
                >
                  <option value="FREE">FREE</option>
                  <option value="PREMIUM">PREMIUM</option>
                </select>
                <button type="submit" className="btn btn-primary">
                  Register Node
                </button>
              </form>
              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Server</th>
                      <th>Location</th>
                      <th>Tier</th>
                      <th>Status</th>
                      <th>Controls</th>
                    </tr>
                  </thead>
                  <tbody>
                    {servers.length === 0 ? (
                      <tr>
                        <td colSpan={5}>No WireGuard nodes registered yet (honest empty state).</td>
                      </tr>
                    ) : (
                      servers.map((s) => (
                        <tr key={s.serverId}>
                          <td>{s.serverId}</td>
                          <td>{s.city}, {s.countryName}</td>
                          <td>{s.accessTier}</td>
                          <td>
                            <span className={`badge ${s.status === 'HEALTHY' ? '' : 'warn'}`}>
                              {s.status}
                            </span>
                          </td>
                          <td style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                            <button
                              type="button"
                              className="btn btn-secondary"
                              onClick={async () => {
                                if (!apiClient) return;
                                await apiClient.updateServer(s.serverId, {
                                  status: s.status === 'OFFLINE' ? 'MAINTENANCE' : 'OFFLINE',
                                });
                                await loadDashboardData();
                              }}
                            >
                              {s.status === 'OFFLINE' ? 'Set Maintenance' : 'Set Offline'}
                            </button>
                            <button
                              type="button"
                              className="btn btn-secondary"
                              onClick={async () => {
                                if (!apiClient) return;
                                await apiClient.updateServer(s.serverId, {
                                  accessTier: s.accessTier === 'FREE' ? 'PREMIUM' : 'FREE',
                                });
                                await loadDashboardData();
                              }}
                            >
                              Toggle Tier
                            </button>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </>
          )}

          {activeId === 'audit' && (
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Timestamp</th>
                    <th>Actor</th>
                    <th>Action</th>
                    <th>Target</th>
                  </tr>
                </thead>
                <tbody>
                  {auditLogs.length === 0 ? (
                    <tr>
                      <td colSpan={4}>No audit entries yet.</td>
                    </tr>
                  ) : (
                    auditLogs.map((log) => (
                      <tr key={log.logId}>
                        <td>{log.createdAt}</td>
                        <td>{log.actorUid}</td>
                        <td>{log.action}</td>
                        <td>{log.targetPath}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          )}

          {(activeId === 'monitoring' ||
            activeId === 'health' ||
            activeId === 'announcements' ||
            activeId === 'roles' ||
            activeId === 'settings') && (
            <p style={{ color: 'var(--text-secondary)', lineHeight: 1.6 }}>
              This admin section is protected behind verified Firebase Admin RBAC. Live VPS server
              telemetry and role/announcement workflows expand in Milestones 4 and 7 without any
              simulated server metrics.
            </p>
          )}
        </div>
      </main>
    </div>
  );
}
