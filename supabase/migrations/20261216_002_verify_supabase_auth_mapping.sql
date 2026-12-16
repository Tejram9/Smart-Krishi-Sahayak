-- =============================================================================
-- Smart Krishi Sahayak - Read-Only Verification Script for Supabase Auth Mapping
-- Run this read-only verification in Supabase SQL Editor AFTER running:
--   1. supabase/migrations/20261201_001_schema_sync_and_rls.sql
--   2. supabase/migrations/20261216_001_supabase_auth_user_mapping.sql
-- =============================================================================

-- 1. Verify public.users columns related to Supabase Auth mapping & legacy nullability
SELECT
    column_name,
    data_type,
    udt_name,
    is_nullable,
    character_maximum_length
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name = 'users'
  AND column_name IN ('id', 'supabase_auth_user_id', 'full_name', 'mobile_number', 'email', 'password_hash', 'role', 'enabled')
ORDER BY ordinal_position;

-- 2. Verify single-column UNIQUE index & foreign key on public.users(supabase_auth_user_id)
SELECT
    con.conname AS constraint_name,
    con.contype AS constraint_type,
    att.attname AS column_name,
    ref_ns.nspname AS referenced_schema,
    ref_tbl.relname AS referenced_table,
    con.confdeltype AS on_delete_action
FROM pg_constraint con
JOIN pg_class tbl ON tbl.oid = con.conrelid
JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
JOIN pg_attribute att ON att.attrelid = tbl.oid AND att.attnum = ANY(con.conkey)
LEFT JOIN pg_class ref_tbl ON ref_tbl.oid = con.confrelid
LEFT JOIN pg_namespace ref_ns ON ref_ns.oid = ref_tbl.relnamespace
WHERE ns.nspname = 'public'
  AND tbl.relname = 'users'
ORDER BY con.contype, con.conname;

-- 3. Verify no duplicate single-column indexes exist on public.users or password_reset_tokens or farmer_profiles
SELECT
    tbl.relname AS table_name,
    att.attname AS indexed_column,
    COUNT(*) AS single_col_index_count,
    ARRAY_AGG(ic.relname ORDER BY ic.relname) AS index_names
FROM pg_class tbl
JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
JOIN pg_index idx ON idx.indrelid = tbl.oid
JOIN pg_class ic ON ic.oid = idx.indexrelid
JOIN pg_attribute att ON att.attrelid = tbl.oid AND idx.indkey[0] = att.attnum
WHERE ns.nspname = 'public'
  AND tbl.relname IN ('users', 'farmer_profiles', 'password_reset_tokens')
  AND idx.indnkeyatts = 1
  AND idx.indpred IS NULL
  AND idx.indexprs IS NULL
GROUP BY tbl.relname, att.attname
ORDER BY tbl.relname, att.attname;

-- 4. Verify all 10 tables exist and have Row Level Security (RLS) enabled
SELECT
    c.relname AS table_name,
    c.relrowsecurity AS rls_enabled,
    c.relforcerowsecurity AS force_rls
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public'
  AND c.relkind = 'r'
  AND c.relname IN (
      'users', 'farmer_profiles', 'crops', 'verified_agriculture_content',
      'chat_sessions', 'chat_messages', 'user_login_activities',
      'password_reset_tokens', 'user_reports', 'disease_detections'
  )
ORDER BY c.relname;

-- 5. Verify all existing foreign keys referencing public.users(id) remain intact
SELECT
    tbl.relname AS child_table,
    con.conname AS fk_name,
    att.attname AS child_column,
    con.confdeltype AS on_delete_action
FROM pg_constraint con
JOIN pg_class tbl ON tbl.oid = con.conrelid
JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
JOIN pg_class ref_tbl ON ref_tbl.oid = con.confrelid
JOIN pg_namespace ref_ns ON ref_ns.oid = ref_tbl.relnamespace
JOIN pg_attribute att ON att.attrelid = tbl.oid AND att.attnum = ANY(con.conkey)
WHERE con.contype = 'f'
  AND ns.nspname = 'public'
  AND ref_ns.nspname = 'public'
  AND ref_tbl.relname = 'users'
ORDER BY tbl.relname, con.conname;

-- 6. Verify RLS policies & effective client-role privileges (public read strictly on published crops/content)
SELECT
    tablename,
    policyname,
    permissive,
    roles,
    cmd,
    qual
FROM pg_policies
WHERE schemaname = 'public'
ORDER BY tablename, policyname;

SELECT
    table_name,
    grantee,
    privilege_type
FROM information_schema.role_table_grants
WHERE table_schema = 'public'
  AND grantee IN ('anon', 'authenticated')
ORDER BY table_name, grantee, privilege_type;
