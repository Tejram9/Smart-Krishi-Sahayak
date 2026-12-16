/**
 * Smart Krishi Sahayak - Centralized Supabase Authentication Module
 * Uses official @supabase/supabase-js SDK for identity, session persistence,
 * automatic token refresh, password recovery, and backend account synchronization.
 */
const Auth = (() => {
  const TOKEN_KEY = 'sks_jwt_token';
  const USER_KEY = 'sks_user_info';
  const PENDING_PROFILE_KEY = 'sks_pending_profile_sync';

  let configPromise = null;
  let clientPromise = null;
  let cachedConfig = null;
  let cachedClient = null;
  let cachedSession = null;
  const authListeners = new Set();

  function resolveBaseApiUrl() {
    if (typeof Api !== 'undefined' && typeof Api.formatUrl === 'function') {
      return Api.formatUrl('/api/v1/auth/config');
    }
    const hostname = typeof window !== 'undefined' ? window.location.hostname : '';
    const port = typeof window !== 'undefined' ? window.location.port : '';
    if ((hostname === 'localhost' || hostname === '127.0.0.1') && port && port !== '8080') {
      return 'http://localhost:8080/api/v1/auth/config';
    }
    return '/api/v1/auth/config';
  }

  async function loadConfig() {
    if (cachedConfig && cachedConfig.supabaseUrl && cachedConfig.supabasePublishableKey) {
      return cachedConfig;
    }
    if (configPromise) {
      return configPromise;
    }

    configPromise = (async () => {
      const appCfg = (typeof window !== 'undefined' && window.APP_CONFIG) ? window.APP_CONFIG : {};
      let supabaseUrl = (appCfg.SUPABASE_URL || '').trim();
      let publishableKey = (appCfg.SUPABASE_PUBLISHABLE_KEY || appCfg.SUPABASE_ANON_KEY || '').trim();
      let phoneAuthEnabled = Boolean(appCfg.SUPABASE_PHONE_AUTH_ENABLED);

      if (!supabaseUrl || !publishableKey) {
        try {
          const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
          const timeoutId = controller ? setTimeout(() => controller.abort(), 35000) : null;
          const res = await fetch(resolveBaseApiUrl(), {
            method: 'GET',
            headers: { 'Accept': 'application/json' },
            signal: controller ? controller.signal : undefined
          }).finally(() => {
            if (timeoutId) clearTimeout(timeoutId);
          });
          if (res.ok) {
            const payload = await res.json();
            const data = payload?.data || payload;
            if (data) {
              supabaseUrl = supabaseUrl || (data.supabaseUrl || '').trim();
              publishableKey = publishableKey || (data.supabasePublishableKey || '').trim();
              phoneAuthEnabled = Boolean(data.phoneAuthEnabled);
            }
          }
        } catch (err) {
          console.warn('Unable to load public Supabase auth configuration:', err);
        }
      }

      cachedConfig = {
        supabaseUrl,
        supabasePublishableKey: publishableKey,
        phoneAuthEnabled
      };
      return cachedConfig;
    })();

    try {
      return await configPromise;
    } finally {
      configPromise = null;
    }
  }

  function applySessionCache(session) {
    cachedSession = session || null;
    if (session && session.access_token) {
      try {
        localStorage.setItem(TOKEN_KEY, session.access_token);
      } catch (e) {
        // Ignore storage errors
      }
    } else {
      try {
        localStorage.removeItem(TOKEN_KEY);
      } catch (e) {
        // Ignore storage errors
      }
    }
  }

  async function getClient() {
    if (cachedClient) {
      return cachedClient;
    }
    if (clientPromise) {
      return clientPromise;
    }

    clientPromise = (async () => {
      const cfg = await loadConfig();
      if (!cfg.supabaseUrl || !cfg.supabasePublishableKey) {
        throw new Error('Supabase Auth is not configured. Please set SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY on the server.');
      }
      if (typeof window === 'undefined' || !window.supabase || typeof window.supabase.createClient !== 'function') {
        throw new Error('Supabase JS SDK failed to load.');
      }

      const client = window.supabase.createClient(cfg.supabaseUrl, cfg.supabasePublishableKey, {
        auth: {
          persistSession: true,
          autoRefreshToken: true,
          detectSessionInUrl: true,
          storageKey: 'sks_supabase_auth'
        }
      });

      const { data } = await client.auth.getSession();
      applySessionCache(data?.session || null);

      client.auth.onAuthStateChange((event, session) => {
        applySessionCache(session);
        if (event === 'SIGNED_OUT') {
          try {
            localStorage.removeItem(USER_KEY);
          } catch (e) {
            // Ignore
          }
        }
        authListeners.forEach((cb) => {
          try {
            cb(event, session);
          } catch (err) {
            console.error('Auth listener error:', err);
          }
        });
      });

      cachedClient = client;
      return cachedClient;
    })();

    try {
      return await clientPromise;
    } catch (err) {
      clientPromise = null;
      throw err;
    }
  }

  function onAuthStateChange(callback) {
    if (typeof callback === 'function') {
      authListeners.add(callback);
    }
    return () => authListeners.delete(callback);
  }

  function setAuth(userProfileData, accessTokenOverride = null) {
    if (accessTokenOverride) {
      try {
        localStorage.setItem(TOKEN_KEY, accessTokenOverride);
      } catch (e) {
        // Ignore
      }
    }
    if (userProfileData) {
      localStorage.setItem(USER_KEY, JSON.stringify({
        userId: userProfileData.userId,
        supabaseAuthUserId: userProfileData.supabaseAuthUserId,
        fullName: userProfileData.fullName,
        mobileNumber: userProfileData.mobileNumber,
        email: userProfileData.email,
        preferredLanguage: userProfileData.preferredLanguage,
        role: userProfileData.role
      }));
    }
  }

  function clearAuth() {
    cachedSession = null;
    try {
      localStorage.removeItem(TOKEN_KEY);
      localStorage.removeItem(USER_KEY);
      localStorage.removeItem('sks_supabase_auth');
      // Also clear any default Supabase SDK storage keys (sb-<ref>-auth-token)
      const keysToRemove = [];
      for (let i = 0; i < localStorage.length; i++) {
        const k = localStorage.key(i);
        if (k && k.startsWith('sb-') && k.endsWith('-auth-token')) {
          keysToRemove.push(k);
        }
      }
      keysToRemove.forEach((k) => localStorage.removeItem(k));
    } catch (e) {
      // Ignore storage errors
    }
  }

  function updateCurrentUser(updates) {
    const user = getCurrentUser();
    if (!user) return;
    Object.assign(user, updates);
    localStorage.setItem(USER_KEY, JSON.stringify(user));
  }

  function getToken() {
    if (cachedSession && cachedSession.access_token) {
      return cachedSession.access_token;
    }
    try {
      return localStorage.getItem(TOKEN_KEY);
    } catch (e) {
      return null;
    }
  }

  async function getAccessToken() {
    try {
      const client = await getClient();
      const { data, error } = await client.auth.getSession();
      if (error) {
        return null;
      }
      let session = data?.session || null;
      if (session && session.expires_at && (session.expires_at * 1000) < (Date.now() + 30000)) {
        const refreshed = await refreshSession();
        if (refreshed) {
          return refreshed;
        }
      }
      applySessionCache(session);
      return session?.access_token || null;
    } catch (err) {
      return getToken();
    }
  }

  async function refreshSession() {
    try {
      const client = await getClient();
      const { data, error } = await client.auth.refreshSession();
      if (error || !data?.session) {
        return null;
      }
      applySessionCache(data.session);
      return data.session.access_token;
    } catch (err) {
      return null;
    }
  }

  function getCurrentUser() {
    try {
      const raw = localStorage.getItem(USER_KEY);
      return raw ? JSON.parse(raw) : null;
    } catch (e) {
      return null;
    }
  }

  function getRole() {
    const user = getCurrentUser();
    return user ? user.role : null;
  }

  function isAuthenticated() {
    return !!getToken();
  }

  function savePendingProfile(email, profilePayload) {
    if (!email || !profilePayload) return;
    try {
      localStorage.setItem(PENDING_PROFILE_KEY, JSON.stringify({
        email: email.trim().toLowerCase(),
        payload: profilePayload
      }));
    } catch (e) {
      // Ignore storage errors
    }
  }

  function consumePendingProfile(email) {
    try {
      const raw = localStorage.getItem(PENDING_PROFILE_KEY);
      if (!raw) return null;
      const parsed = JSON.parse(raw);
      if (!parsed || !parsed.email || (email && parsed.email !== email.trim().toLowerCase())) {
        return null;
      }
      localStorage.removeItem(PENDING_PROFILE_KEY);
      return parsed.payload || null;
    } catch (e) {
      return null;
    }
  }

  async function syncAccountWithBackend(profilePayload = {}, recordLogin = false, accessTokenExplicit = null) {
    const token = accessTokenExplicit || await getAccessToken();
    if (!token) {
      throw new Error('Missing verified Supabase session token.');
    }

    const url = typeof Api !== 'undefined' ? Api.formatUrl('/api/v1/auth/sync') : '/api/v1/auth/sync';
    const body = Object.assign({}, profilePayload || {}, { recordLogin: Boolean(recordLogin) });

    const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
    const timeoutId = controller ? setTimeout(() => controller.abort(), 35000) : null;

    const response = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Accept': 'application/json',
        'Authorization': `Bearer ${token}`
      },
      body: JSON.stringify(body),
      signal: controller ? controller.signal : undefined
    }).finally(() => {
      if (timeoutId) clearTimeout(timeoutId);
    });

    const isJson = response.headers.get('content-type')?.includes('application/json');
    const payload = isJson ? await response.json() : null;

    if (!response.ok || !payload?.success || !payload?.data) {
      throw new Error(payload?.message || `Account synchronization failed (HTTP ${response.status}).`);
    }

    setAuth(payload.data, token);
    return payload.data;
  }

  async function signUpFarmer(formData) {
    const client = await getClient();
    const email = (formData.email || '').trim().toLowerCase();
    const password = formData.password;

    const { data, error } = await client.auth.signUp({
      email,
      password,
      options: {
        emailRedirectTo: `${window.location.origin}/login.html?verified=true`,
        data: {
          full_name: formData.fullName,
          preferred_language: formData.preferredLanguage || 'MR'
        }
      }
    });

    if (error) {
      throw new Error(error.message || 'Registration failed.');
    }

    const syncPayload = {
      fullName: formData.fullName,
      mobileNumber: formData.mobileNumber,
      preferredLanguage: formData.preferredLanguage || 'MR',
      state: formData.state || 'Maharashtra',
      district: formData.district,
      taluka: formData.taluka,
      village: formData.village,
      landSizeAcres: formData.landSizeAcres,
      primaryCrops: formData.primaryCrops,
      soilType: formData.soilType
    };

    if (data?.session?.access_token) {
      applySessionCache(data.session);
      const profile = await syncAccountWithBackend(syncPayload, true, data.session.access_token);
      return {
        needsEmailVerification: false,
        session: data.session,
        profile
      };
    }

    savePendingProfile(email, syncPayload);
    return {
      needsEmailVerification: true,
      user: data?.user || null,
      profile: null
    };
  }

  async function signInWithPassword({ identifier, password, expectedRole }) {
    const client = await getClient();
    const cfg = await loadConfig();
    const cleanId = (identifier || '').trim();

    let credentials;
    if (cleanId.includes('@')) {
      credentials = { email: cleanId.toLowerCase(), password };
    } else if (/^(\+91)?[0-9]{10}$/.test(cleanId.replace(/\s+/g, ''))) {
      if (!cfg.phoneAuthEnabled) {
        throw new Error(
          'Phone/SMS authentication requires enabling the Phone provider and an external SMS provider (such as Twilio) in Supabase Dashboard. Please log in with your registered email address.'
        );
      }
      const digits = cleanId.replace(/\D/g, '');
      const e164 = digits.length === 10 ? `+91${digits}` : `+${digits}`;
      credentials = { phone: e164, password };
    } else {
      credentials = { email: cleanId, password };
    }

    const { data, error } = await client.auth.signInWithPassword(credentials);
    if (error || !data?.session?.access_token) {
      throw new Error(error?.message || 'Invalid email or password.');
    }

    applySessionCache(data.session);

    const pending = consumePendingProfile(data.user?.email || cleanId);
    let profile;
    try {
      profile = await syncAccountWithBackend(pending || {}, true, data.session.access_token);
    } catch (syncErr) {
      await client.auth.signOut().catch(() => {});
      clearAuth();
      throw syncErr;
    }

    if (expectedRole) {
      const normalizedExpected = expectedRole.startsWith('ROLE_') ? expectedRole : `ROLE_${expectedRole}`;
      if (normalizedExpected === 'ROLE_ADMIN' && profile.role !== 'ROLE_ADMIN') {
        await client.auth.signOut().catch(() => {});
        clearAuth();
        throw new Error('Access denied: This account is registered as a Farmer. Please select Farmer Portal.');
      }
      if (normalizedExpected === 'ROLE_FARMER' && profile.role !== 'ROLE_FARMER') {
        await client.auth.signOut().catch(() => {});
        clearAuth();
        throw new Error('Access denied: This account is an Administrator. Please select Admin Portal.');
      }
    }

    return { session: data.session, profile };
  }

  async function sendPasswordResetEmail(email) {
    const client = await getClient();
    const cleanEmail = (email || '').trim().toLowerCase();
    const { error } = await client.auth.resetPasswordForEmail(cleanEmail, {
      redirectTo: `${window.location.origin}/forgot-password.html`
    });
    if (error) {
      throw new Error(error.message || 'Unable to send password reset email.');
    }
  }

  async function updatePassword(newPassword) {
    const client = await getClient();
    const { data, error } = await client.auth.updateUser({ password: newPassword });
    if (error) {
      throw new Error(error.message || 'Unable to update password.');
    }
    return data;
  }

  async function ensureSession() {
    try {
      const client = await getClient();
      const { data, error } = await client.auth.getSession();
      if (error || !data?.session?.access_token) {
        clearAuth();
        return null;
      }

      let session = data.session;
      if (session.expires_at && (session.expires_at * 1000) < (Date.now() + 30000)) {
        const refreshed = await refreshSession();
        if (!refreshed) {
          await client.auth.signOut().catch(() => {});
          clearAuth();
          return null;
        }
        const latest = await client.auth.getSession();
        session = latest?.data?.session || session;
      }

      applySessionCache(session);

      const current = getCurrentUser();
      if (!current || !getRole() || (session.user?.id && current.supabaseAuthUserId !== session.user.id)) {
        const pending = consumePendingProfile(session.user?.email);
        await syncAccountWithBackend(pending || {}, false, session.access_token);
      }

      return session;
    } catch (err) {
      clearAuth();
      return null;
    }
  }

  async function requireAuthenticatedSession() {
    const session = await ensureSession();
    if (!session) {
      const redirect = encodeURIComponent(window.location.pathname + window.location.search);
      window.location.href = `/login.html?redirect=${redirect}`;
      return false;
    }
    return true;
  }

  async function requireRoleSession(requiredRole) {
    if (!(await requireAuthenticatedSession())) {
      return false;
    }
    const currentRole = getRole();
    if (currentRole !== requiredRole) {
      if (currentRole === 'ROLE_FARMER') {
        window.location.href = '/farmer-dashboard.html?access_denied=true';
      } else {
        window.location.href = '/admin-dashboard.html?access_denied=true';
      }
      return false;
    }
    return true;
  }

  async function signOutSupabase() {
    try {
      const client = await getClient();
      const { error } = await client.auth.signOut({ scope: 'local' });
      if (error) {
        console.warn('Supabase local sign-out notice:', error.message);
      }
    } catch (e) {
      // Ignore client sign-out error
    } finally {
      clearAuth();
    }
  }

  async function logout(skipLogoutPage = false) {
    const user = getCurrentUser();
    if (user) {
      try {
        sessionStorage.setItem('sks_last_logged_out_user', JSON.stringify({
          fullName: user.fullName || 'Farmer Brother / किसान भाई',
          role: user.role || 'ROLE_FARMER',
          timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
        }));
      } catch (e) {
        // Ignore storage errors
      }
    }

    const token = await getAccessToken();

    // Clear client tokens immediately before network calls so no stale session can bounce
    clearAuth();

    // Record logout in backend audit logs while captured token is still valid
    if (token) {
      try {
        const logoutUrl = typeof Api !== 'undefined' ? Api.formatUrl('/api/v1/auth/logout') : '/api/v1/auth/logout';
        const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
        const timeoutId = controller ? setTimeout(() => controller.abort(), 1500) : null;

        await fetch(logoutUrl, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'Accept': 'application/json',
            'Authorization': `Bearer ${token}`
          },
          body: JSON.stringify({}),
          signal: controller ? controller.signal : undefined
        }).finally(() => {
          if (timeoutId) clearTimeout(timeoutId);
        }).catch(() => {});
      } catch (e) {
        // Ignore audit network failures during logout
      }
    }

    await signOutSupabase();

    if (skipLogoutPage) {
      window.location.href = '/login.html?logout=true';
    } else {
      window.location.href = '/logout.html';
    }
  }

  function redirectByRole(roleOverride) {
    const role = roleOverride || getRole();
    if (role === 'ROLE_ADMIN') {
      window.location.href = '/admin-dashboard.html';
    } else {
      window.location.href = '/farmer-dashboard.html';
    }
  }

  function requireAuthentication() {
    if (!isAuthenticated()) {
      window.location.href = '/login.html';
      return false;
    }
    return true;
  }

  function requireRole(requiredRole) {
    if (!requireAuthentication()) return false;
    const currentRole = getRole();
    if (currentRole !== requiredRole) {
      if (currentRole === 'ROLE_FARMER') {
        window.location.href = '/farmer-dashboard.html?access_denied=true';
      } else {
        window.location.href = '/admin-dashboard.html?access_denied=true';
      }
      return false;
    }
    return true;
  }

  return {
    loadConfig,
    getClient,
    onAuthStateChange,
    setAuth,
    clearAuth,
    updateCurrentUser,
    getToken,
    getAccessToken,
    refreshSession,
    getCurrentUser,
    getRole,
    isAuthenticated,
    syncAccountWithBackend,
    signUpFarmer,
    signInWithPassword,
    sendPasswordResetEmail,
    updatePassword,
    ensureSession,
    requireAuthenticatedSession,
    requireRoleSession,
    signOutSupabase,
    logout,
    redirectByRole,
    requireAuthentication,
    requireRole
  };
})();
