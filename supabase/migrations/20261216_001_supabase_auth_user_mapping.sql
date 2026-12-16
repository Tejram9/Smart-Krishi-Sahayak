-- =============================================================================
-- Smart Krishi Sahayak - Non-Destructive Supabase Auth User Mapping Migration
-- Purpose:
--   1. Associate Supabase Auth identities (auth.users.id UUID) with existing
--      application records in public.users via supabase_auth_user_id UUID.
--   2. Preserve internal BIGINT primary key (public.users.id) and ALL existing
--      foreign-key relationships across farmer_profiles, chat_sessions,
--      user_login_activities, password_reset_tokens, user_reports,
--      disease_detections, and verified_agriculture_content.
--   3. Safely deprecate local password storage by making password_hash nullable
--      (and mobile_number nullable for email-first Supabase signups) without
--      dropping columns, tables, or existing records.
--   4. Safely link pre-existing users to auth.users only on verified email match.
--   5. Preserve RLS locks on all private tables.
--
-- SAFETY GUARANTEES:
-- - Zero DROP TABLE, DROP DATABASE, DROP COLUMN, or TRUNCATE statements.
-- - Fully idempotent: safe to re-run multiple times in Supabase SQL Editor.
-- =============================================================================

BEGIN;

-- -----------------------------------------------------------------------------
-- 1. Add supabase_auth_user_id column safely if missing
-- -----------------------------------------------------------------------------
ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS supabase_auth_user_id UUID;

DO $$
DECLARE
    v_current_udt text;
BEGIN
    SELECT c.udt_name
      INTO v_current_udt
      FROM information_schema.columns c
     WHERE c.table_schema = 'public'
       AND c.table_name = 'users'
       AND c.column_name = 'supabase_auth_user_id';

    IF v_current_udt IS NOT NULL AND v_current_udt <> 'uuid' THEN
        ALTER TABLE public.users
            ALTER COLUMN supabase_auth_user_id TYPE UUID USING supabase_auth_user_id::uuid;
    END IF;
END;
$$;

-- -----------------------------------------------------------------------------
-- 2. Ensure unique constraint on public.users(supabase_auth_user_id) without
--    creating duplicate indexes
-- -----------------------------------------------------------------------------
DO $$
DECLARE
    v_has_unique boolean;
BEGIN
    SELECT EXISTS (
        SELECT 1
          FROM pg_class tbl
          JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
          JOIN pg_index idx ON idx.indrelid = tbl.oid
          JOIN pg_class ic ON ic.oid = idx.indexrelid
          JOIN pg_am am ON am.oid = ic.relam
          JOIN pg_attribute att ON att.attrelid = tbl.oid AND idx.indkey[0] = att.attnum
         WHERE ns.nspname = 'public'
           AND tbl.relname = 'users'
           AND idx.indisunique = true
           AND idx.indisvalid = true
           AND idx.indisready = true
           AND idx.indnkeyatts = 1
           AND idx.indpred IS NULL
           AND idx.indexprs IS NULL
           AND am.amname = 'btree'
           AND NOT att.attisdropped
           AND att.attname = 'supabase_auth_user_id'
    ) INTO v_has_unique;

    IF NOT v_has_unique THEN
        ALTER TABLE public.users
            ADD CONSTRAINT uk_users_supabase_auth_user_id UNIQUE (supabase_auth_user_id);
    END IF;
END;
$$;

-- -----------------------------------------------------------------------------
-- 3. Add foreign key public.users(supabase_auth_user_id) -> auth.users(id)
--    ON DELETE CASCADE if auth.users exists and FK is not already present
-- -----------------------------------------------------------------------------
DO $$
DECLARE
    v_auth_users_exists boolean;
    v_fk_exists boolean;
BEGIN
    SELECT EXISTS (
        SELECT 1
          FROM pg_class c
          JOIN pg_namespace n ON n.oid = c.relnamespace
         WHERE n.nspname = 'auth'
           AND c.relname = 'users'
           AND c.relkind IN ('r', 'p')
    ) INTO v_auth_users_exists;

    IF v_auth_users_exists THEN
        SELECT EXISTS (
            SELECT 1
              FROM pg_constraint con
              JOIN pg_class tbl ON tbl.oid = con.conrelid
              JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
              JOIN pg_attribute att ON att.attrelid = tbl.oid AND att.attnum = con.conkey[1]
              JOIN pg_class ref_tbl ON ref_tbl.oid = con.confrelid
              JOIN pg_namespace ref_ns ON ref_ns.oid = ref_tbl.relnamespace
             WHERE con.contype = 'f'
               AND ns.nspname = 'public'
               AND tbl.relname = 'users'
               AND array_length(con.conkey, 1) = 1
               AND att.attname = 'supabase_auth_user_id'
               AND ref_ns.nspname = 'auth'
               AND ref_tbl.relname = 'users'
        ) INTO v_fk_exists;

        IF NOT v_fk_exists THEN
            ALTER TABLE public.users
                ADD CONSTRAINT fk_users_supabase_auth_user
                FOREIGN KEY (supabase_auth_user_id)
                REFERENCES auth.users(id)
                ON DELETE CASCADE;
        END IF;
    END IF;
END;
$$;

-- -----------------------------------------------------------------------------
-- 4. Safely relax legacy NOT NULL constraints on password_hash & mobile_number
--    (Supabase Auth now manages credentials; legacy columns remain intact.)
-- -----------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM information_schema.columns
         WHERE table_schema = 'public'
           AND table_name = 'users'
           AND column_name = 'password_hash'
           AND is_nullable = 'NO'
    ) THEN
        ALTER TABLE public.users ALTER COLUMN password_hash DROP NOT NULL;
    END IF;

    IF EXISTS (
        SELECT 1
          FROM information_schema.columns
         WHERE table_schema = 'public'
           AND table_name = 'users'
           AND column_name = 'mobile_number'
           AND is_nullable = 'NO'
    ) THEN
        ALTER TABLE public.users ALTER COLUMN mobile_number DROP NOT NULL;
    END IF;
END;
$$;

COMMENT ON COLUMN public.users.password_hash IS
    'DEPRECATED: Credentials are managed by Supabase Auth (auth.users). Do not write new password hashes here.';

COMMENT ON COLUMN public.users.supabase_auth_user_id IS
    'Foreign key referencing auth.users(id) for Supabase Auth identity synchronization.';

-- -----------------------------------------------------------------------------
-- 5. Safe idempotent backfill: link existing public.users rows to auth.users
--    ONLY on verified email match where neither row is already linked elsewhere
-- -----------------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM pg_class c
          JOIN pg_namespace n ON n.oid = c.relnamespace
         WHERE n.nspname = 'auth'
           AND c.relname = 'users'
           AND c.relkind IN ('r', 'p')
    ) THEN
        UPDATE public.users u
           SET supabase_auth_user_id = au.id,
               updated_at = CURRENT_TIMESTAMP
          FROM auth.users au
         WHERE u.supabase_auth_user_id IS NULL
           AND u.email IS NOT NULL
           AND au.email IS NOT NULL
           AND au.email_confirmed_at IS NOT NULL
           AND lower(u.email) = lower(au.email)
           AND NOT EXISTS (
               SELECT 1
                 FROM public.users existing
                WHERE existing.supabase_auth_user_id = au.id
           );
    END IF;
END;
$$;

-- -----------------------------------------------------------------------------
-- 6. Re-verify Row Level Security remains active & private tables remain locked
-- -----------------------------------------------------------------------------
ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;

DO $$
BEGIN
    REVOKE ALL ON TABLE public.users FROM PUBLIC;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL ON TABLE public.users FROM anon;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON TABLE public.users FROM authenticated;
    END IF;
END;
$$;

DROP POLICY IF EXISTS users_deny_public_clients ON public.users;
CREATE POLICY users_deny_public_clients
    ON public.users
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

COMMIT;
