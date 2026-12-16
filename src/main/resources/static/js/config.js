/**
 * Smart Krishi Sahayak - Application Frontend Configuration
 *
 * Centralizes backend API and Supabase public client configuration.
 * NEVER place database passwords, service-role keys, or JWT secrets here.
 *
 * Configuration resolution order for Supabase Auth:
 * 1. Explicit values set below in window.APP_CONFIG (SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY)
 * 2. Runtime public config fetched from backend GET /api/v1/auth/config
 *    (populated from SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY / SUPABASE_ANON_KEY env vars)
 */
window.APP_CONFIG = {
  // Backend API base URL: empty string uses same-origin relative URLs (Spring Boot / Vercel)
  API_BASE_URL: '',

  // Public Supabase project URL & publishable/anon key (safe for browser clients only)
  SUPABASE_URL: '',
  SUPABASE_PUBLISHABLE_KEY: '',
  SUPABASE_ANON_KEY: ''
};
