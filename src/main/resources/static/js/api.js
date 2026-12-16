/**
 * Smart Krishi Sahayak - Centralized API Service
 */
const Api = (() => {
  const ALLOWED_BACKEND_HOSTS = new Set([
    'localhost',
    '127.0.0.1',
    'smart-krishi-sahayak-86ks.vercel.app',
    'smart-krishi-backend.onrender.com'
  ]);

  function isSafeApiOrigin(candidateUrl) {
    if (!candidateUrl) return false;
    try {
      const parsed = new URL(candidateUrl, window.location.origin);
      if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return false;
      const host = parsed.hostname.toLowerCase();
      if (host === window.location.hostname.toLowerCase()) return true;
      if (parsed.protocol === 'https:' && host.endsWith('.vercel.app')) return true;
      return ALLOWED_BACKEND_HOSTS.has(host);
    } catch (e) {
      return false;
    }
  }

  function getBaseUrl() {
    if (typeof window !== 'undefined' && window.location) {
      try {
        const urlParams = new URLSearchParams(window.location.search);
        const queryApiUrl = urlParams.get('apiUrl') || urlParams.get('api_url');
        if (queryApiUrl) {
          const sanitized = queryApiUrl.trim().replace(/\/+$/, '');
          if (isSafeApiOrigin(sanitized)) {
            localStorage.setItem('sks_api_base_url', sanitized);
            return sanitized;
          } else {
            localStorage.removeItem('sks_api_base_url');
          }
        }
      } catch (e) {
        // Ignore query parsing error
      }

      try {
        const stored = localStorage.getItem('sks_api_base_url');
        if (stored && stored.trim() !== '') {
          const sanitized = stored.trim().replace(/\/+$/, '');
          if (isSafeApiOrigin(sanitized)) {
            return sanitized;
          } else {
            localStorage.removeItem('sks_api_base_url');
          }
        }
      } catch (e) {
        // Ignore storage error
      }

      if (typeof window.APP_CONFIG !== 'undefined' &&
          typeof window.APP_CONFIG.API_BASE_URL === 'string' &&
          window.APP_CONFIG.API_BASE_URL.trim() !== '') {
        const configUrl = window.APP_CONFIG.API_BASE_URL.trim().replace(/\/+$/, '');
        if (isSafeApiOrigin(configUrl)) {
          return configUrl;
        }
      }

      const hostname = window.location.hostname;
      const port = window.location.port;
      if ((hostname === 'localhost' || hostname === '127.0.0.1') && port && port !== '8080') {
        return 'http://localhost:8080';
      }
    }

    return '';
  }

  function formatUrl(endpoint) {
    if (!endpoint) return getBaseUrl();
    if (endpoint.startsWith('http://') || endpoint.startsWith('https://')) {
      return endpoint;
    }
    const base = getBaseUrl();
    const cleanEndpoint = endpoint.startsWith('/') ? endpoint : `/${endpoint}`;
    return base ? `${base}${cleanEndpoint}` : cleanEndpoint;
  }

  function handleUnauthorizedRedirect() {
    const currentPath = window.location.pathname || '';
    const isPublicPage = currentPath.endsWith('login.html') ||
        currentPath.endsWith('register.html') ||
        currentPath.endsWith('logout.html') ||
        currentPath.endsWith('index.html') ||
        currentPath.endsWith('about.html') ||
        currentPath.endsWith('crop-info.html') ||
        currentPath.endsWith('crop-disease-advisory.html') ||
        currentPath.endsWith('equipment-irrigation.html') ||
        currentPath.endsWith('forgot-password.html') ||
        currentPath.endsWith('admin-register.html') ||
        currentPath === '/' || currentPath === '';
    if (!isPublicPage) {
      window.location.replace('/login.html?expired=true');
    }
  }

  async function resolveAuthToken() {
    if (typeof Auth === 'undefined') return null;
    if (typeof Auth.getAccessToken === 'function') {
      return await Auth.getAccessToken();
    }
    return Auth.getToken();
  }

  async function request(endpoint, method = 'GET', data = null, requiresAuth = true, hasRetriedRefresh = false) {
    const url = formatUrl(endpoint);
    const headers = {
      'Content-Type': 'application/json',
      'Accept': 'application/json'
    };

    if (requiresAuth) {
      const token = await resolveAuthToken();
      if (token) {
        headers['Authorization'] = `Bearer ${token}`;
      }
    }

    const config = { method, headers };
    if (data && (method === 'POST' || method === 'PUT' || method === 'PATCH')) {
      config.body = JSON.stringify(data);
    }

    let controller = null;
    let timeoutId = null;
    if (typeof AbortController !== 'undefined') {
      controller = new AbortController();
      config.signal = controller.signal;
      timeoutId = setTimeout(() => controller.abort(), 35000);
    }

    try {
      const response = await fetch(url, config);
      if (timeoutId) clearTimeout(timeoutId);

      const isJson = response.headers.get('content-type')?.includes('application/json');
      const responseData = isJson ? await response.json() : null;

      if (!response.ok) {
        if (response.status === 401 && requiresAuth) {
          if (!hasRetriedRefresh && typeof Auth !== 'undefined' && typeof Auth.refreshSession === 'function') {
            const refreshedToken = await Auth.refreshSession();
            if (refreshedToken) {
              return await request(endpoint, method, data, requiresAuth, true);
            }
          }
          if (typeof Auth !== 'undefined') {
            if (typeof Auth.signOutSupabase === 'function') {
              await Auth.signOutSupabase();
            } else {
              Auth.clearAuth();
            }
          }
          handleUnauthorizedRedirect();
        }

        const errorMessage = responseData?.message ||
          (response.status === 404
            ? `HTTP Error 404: Endpoint not found at ${url}. Please verify your backend API base URL configuration.`
            : `HTTP Error ${response.status}`);
        const error = new Error(errorMessage);
        error.status = response.status;
        error.responseData = responseData;
        throw error;
      }

      return responseData;
    } catch (error) {
      if (timeoutId) clearTimeout(timeoutId);
      if (error.name === 'AbortError') {
        const timeoutError = new Error('The request timed out. The server might be waking up or experiencing high latency. Please retry in a moment.');
        timeoutError.status = 408;
        throw timeoutError;
      }
      if (!error.status) {
        error.message = error.message || 'Unable to connect to the server. Please check your connection.';
      }
      throw error;
    }
  }

  async function upload(endpoint, formData, requiresAuth = true, hasRetriedRefresh = false) {
    const url = formatUrl(endpoint);
    const headers = {
      'Accept': 'application/json'
    };

    if (requiresAuth) {
      const token = await resolveAuthToken();
      if (token) {
        headers['Authorization'] = `Bearer ${token}`;
      }
    }

    try {
      const response = await fetch(url, {
        method: 'POST',
        headers,
        body: formData
      });
      const isJson = response.headers.get('content-type')?.includes('application/json');
      const responseData = isJson ? await response.json() : null;

      if (!response.ok) {
        if (response.status === 401 && requiresAuth) {
          if (!hasRetriedRefresh && typeof Auth !== 'undefined' && typeof Auth.refreshSession === 'function') {
            const refreshedToken = await Auth.refreshSession();
            if (refreshedToken) {
              return await upload(endpoint, formData, requiresAuth, true);
            }
          }
          if (typeof Auth !== 'undefined') {
            if (typeof Auth.signOutSupabase === 'function') {
              await Auth.signOutSupabase();
            } else {
              Auth.clearAuth();
            }
          }
          handleUnauthorizedRedirect();
        }
        const errorMessage = responseData?.message ||
          (response.status === 404
            ? `HTTP Error 404: Endpoint not found at ${url}. Please verify your backend API base URL configuration.`
            : `HTTP Error ${response.status}`);
        const error = new Error(errorMessage);
        error.status = response.status;
        error.responseData = responseData;
        throw error;
      }
      return responseData;
    } catch (error) {
      if (!error.status) {
        error.message = error.message || 'Unable to connect to the server.';
      }
      throw error;
    }
  }

  return {
    getBaseUrl,
    setBaseUrl: (url) => {
      if (url && typeof url === 'string') {
        localStorage.setItem('sks_api_base_url', url.trim().replace(/\/+$/, ''));
      } else {
        localStorage.removeItem('sks_api_base_url');
      }
    },
    formatUrl,
    get: (endpoint, requiresAuth = true) => request(endpoint, 'GET', null, requiresAuth),
    post: (endpoint, data, requiresAuth = false) => request(endpoint, 'POST', data, requiresAuth),
    put: (endpoint, data, requiresAuth = true) => request(endpoint, 'PUT', data, requiresAuth),
    patch: (endpoint, data, requiresAuth = true) => request(endpoint, 'PATCH', data, requiresAuth),
    delete: (endpoint, requiresAuth = true) => request(endpoint, 'DELETE', null, requiresAuth),
    upload: (endpoint, formData, requiresAuth = true) => upload(endpoint, formData, requiresAuth)
  };
})();
