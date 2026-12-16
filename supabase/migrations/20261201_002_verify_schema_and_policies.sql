-- =============================================================================
-- Smart Krishi Sahayak - Non-Destructive Schema & RLS Verification Script
-- Run this read-only verification in Supabase SQL Editor after executing
-- 20261201_001_schema_sync_and_rls.sql.
-- =============================================================================

-- 1. Verify all 10 tables exist and Row Level Security (RLS) is enabled
SELECT
    n.nspname AS schema_name,
    c.relname AS table_name,
    c.relrowsecurity AS rls_enabled,
    c.relforcerowsecurity AS force_rls
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND c.relkind = 'r'
  AND c.relname IN (
      'users',
      'farmer_profiles',
      'crops',
      'verified_agriculture_content',
      'chat_sessions',
      'chat_messages',
      'user_login_activities',
      'password_reset_tokens',
      'user_reports',
      'disease_detections'
  )
ORDER BY c.relname;

-- 2. Inspect column types to confirm compatibility with Hibernate 6 entities
SELECT
    table_name,
    column_name,
    data_type,
    udt_name,
    is_nullable,
    character_maximum_length
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name IN (
      'users',
      'farmer_profiles',
      'crops',
      'verified_agriculture_content',
      'chat_sessions',
      'chat_messages',
      'user_login_activities',
      'password_reset_tokens',
      'user_reports',
      'disease_detections'
  )
ORDER BY table_name, ordinal_position;

-- 3. Inspect active RLS policies across all application tables
SELECT
    schemaname,
    tablename,
    policyname,
    permissive,
    roles,
    cmd
FROM pg_policies
WHERE schemaname = 'public'
ORDER BY tablename, policyname;
