-- =============================================================================
-- Smart Krishi Sahayak - Safe Idempotent Supabase PostgreSQL Migration & RLS
-- Target Tables (9 existing + disease_detections):
--   1. users
--   2. farmer_profiles
--   3. crops
--   4. verified_agriculture_content
--   5. chat_sessions
--   6. chat_messages
--   7. user_login_activities
--   8. password_reset_tokens
--   9. user_reports
--  10. disease_detections
--
-- SAFETY GUARANTEES:
-- - Zero DROP TABLE, DROP DATABASE, or TRUNCATE statements.
-- - Safe CREATE TABLE IF NOT EXISTS & ALTER TABLE ... ADD COLUMN IF NOT EXISTS.
-- - Idempotent column type alignment for Hibernate 6 validate mode.
-- - No redundant indexes duplicating UNIQUE constraints on:
--     users.mobile_number, users.email, farmer_profiles.user_id, password_reset_tokens.token
-- - Synchronizes PostgreSQL identity/serial sequences after any seeded data.
-- - Enables Row Level Security (RLS) across all 10 tables and restricts public
--   Supabase PostgREST access strictly to published crop & advisory content.
-- =============================================================================

BEGIN;

-- -----------------------------------------------------------------------------
-- Helper 1: Safely convert mismatched column types for Hibernate 6 validation
-- Guarantees:
--   - Skips if table/column is absent or already uses the expected PostgreSQL UDT
--     (except safely widening narrower VARCHAR(M) -> VARCHAR(N) where M < N).
--   - Refuses silent VARCHAR(N) string truncation (raises EXCEPTION with max length).
--   - Refuses silent NUMERIC(p,s) rounding or numeric overflow (raises EXCEPTION).
--   - Refuses silent TIMESTAMPTZ -> TIMESTAMP timezone-offset discard unless
--     explicitly approved via: SET LOCAL app.allow_timestamptz_to_timestamp = 'true';
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public._sks_align_column_type(
    p_table text,
    p_column text,
    p_expected_udt text,
    p_target_sql_type text
) RETURNS void
LANGUAGE plpgsql
AS $$
DECLARE
    v_current_udt text;
    v_current_max_len integer;
    v_target_varchar_len integer;
    v_target_num_precision integer;
    v_target_num_scale integer;
    v_match text[];
    v_exceeding_max_len integer;
    v_overflow_count bigint;
    v_rounding_count bigint;
BEGIN
    SELECT c.udt_name, c.character_maximum_length
      INTO v_current_udt, v_current_max_len
      FROM information_schema.columns c
     WHERE c.table_schema = 'public'
       AND c.table_name = p_table
       AND c.column_name = p_column;

    IF v_current_udt IS NULL THEN
        RETURN;
    END IF;

    IF p_target_sql_type ~* '^VARCHAR\((\d+)\)$' THEN
        v_match := regexp_match(p_target_sql_type, '^VARCHAR\((\d+)\)$', 'i');
        v_target_varchar_len := v_match[1]::integer;

        -- If already varchar with sufficient (or wider) length, preserve as-is
        IF v_current_udt = 'varchar' AND (v_current_max_len IS NULL OR v_current_max_len >= v_target_varchar_len) THEN
            RETURN;
        END IF;

        -- Prevent silent PostgreSQL VARCHAR(N) truncation on narrowing/text/enum casts
        EXECUTE format(
            'SELECT max(char_length(%I::text)) FROM public.%I WHERE %I IS NOT NULL AND char_length(%I::text) > $1',
            p_column, p_table, p_column, p_column
        ) INTO v_exceeding_max_len USING v_target_varchar_len;

        IF v_exceeding_max_len IS NOT NULL THEN
            RAISE EXCEPTION 'Preflight failed for %.%: cannot convert from % to % without silently truncating existing values (max char_length = %).',
                p_table, p_column, v_current_udt, p_target_sql_type, v_exceeding_max_len;
        END IF;

        EXECUTE format(
            'ALTER TABLE public.%I ALTER COLUMN %I TYPE %s USING %I::%s',
            p_table, p_column, p_target_sql_type, p_column, p_target_sql_type
        );
        RETURN;
    END IF;

    IF v_current_udt = p_expected_udt THEN
        RETURN;
    END IF;

    -- Require explicit operator approval before discarding TIMESTAMPTZ offset metadata
    IF v_current_udt = 'timestamptz' AND p_expected_udt = 'timestamp' THEN
        IF COALESCE(current_setting('app.allow_timestamptz_to_timestamp', true), 'false') <> 'true' THEN
            RAISE EXCEPTION 'Preflight approval required for %.%: converting TIMESTAMPTZ to TIMESTAMP discards timezone offset metadata (session TimeZone = %). Review timestamps and run SET LOCAL app.allow_timestamptz_to_timestamp = ''true''; inside this transaction only if approved.',
                p_table, p_column, current_setting('TimeZone');
        END IF;

        EXECUTE format(
            'ALTER TABLE public.%I ALTER COLUMN %I TYPE TIMESTAMP USING (%I AT TIME ZONE ''UTC'')::TIMESTAMP',
            p_table, p_column, p_column
        );
        RETURN;
    END IF;

    IF p_target_sql_type ~* '^NUMERIC\((\d+)\s*,\s*(\d+)\)$' THEN
        v_match := regexp_match(p_target_sql_type, '^NUMERIC\((\d+)\s*,\s*(\d+)\)$', 'i');
        v_target_num_precision := v_match[1]::integer;
        v_target_num_scale := v_match[2]::integer;

        -- Guard against overflow (e.g. abs(val) >= 10^(p-s))
        EXECUTE format(
            'SELECT count(*) FROM public.%I WHERE %I IS NOT NULL AND abs((%I)::numeric) >= power(10::numeric, $1)',
            p_table, p_column, p_column
        ) INTO v_overflow_count USING (v_target_num_precision - v_target_num_scale);

        IF v_overflow_count > 0 THEN
            RAISE EXCEPTION 'Preflight failed for %.%: % row(s) would overflow %.',
                p_table, p_column, v_overflow_count, p_target_sql_type;
        END IF;

        -- Guard against silent fractional rounding
        EXECUTE format(
            'SELECT count(*) FROM public.%I WHERE %I IS NOT NULL AND (%I)::numeric <> round((%I)::numeric, $1)',
            p_table, p_column, p_column, p_column
        ) INTO v_rounding_count USING v_target_num_scale;

        IF v_rounding_count > 0 THEN
            RAISE EXCEPTION 'Preflight failed for %.%: % row(s) have more than % decimal places and would be silently rounded by %.',
                p_table, p_column, v_rounding_count, v_target_num_scale, p_target_sql_type;
        END IF;
    END IF;

    EXECUTE format(
        'ALTER TABLE public.%I ALTER COLUMN %I TYPE %s USING %I::%s',
        p_table, p_column, p_target_sql_type, p_column, p_target_sql_type
    );
END;
$$;

-- -----------------------------------------------------------------------------
-- Helper 2: Ensure single UNIQUE constraint without creating duplicate indexes
-- Checks pg_index to verify if the column already has a valid, ready,
-- non-partial, non-expression single-column unique B-tree index.
-- Performs a duplicate-value preflight check before adding the constraint.
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public._sks_ensure_unique_column(
    p_table text,
    p_column text,
    p_constraint_name text
) RETURNS void
LANGUAGE plpgsql
AS $$
DECLARE
    v_has_unique boolean;
    v_constraint_name_exists boolean;
    v_duplicate_groups bigint;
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
           AND tbl.relname = p_table
           AND idx.indisunique = true
           AND idx.indisvalid = true
           AND idx.indisready = true
           AND idx.indnkeyatts = 1
           AND idx.indpred IS NULL
           AND idx.indexprs IS NULL
           AND am.amname = 'btree'
           AND NOT att.attisdropped
           AND att.attname = p_column
    ) INTO v_has_unique;

    IF v_has_unique THEN
        RETURN;
    END IF;

    SELECT EXISTS (
        SELECT 1
          FROM pg_constraint con
          JOIN pg_namespace ns ON ns.oid = con.connamespace
         WHERE ns.nspname = 'public'
           AND con.conname = p_constraint_name
    ) INTO v_constraint_name_exists;

    IF v_constraint_name_exists THEN
        RAISE EXCEPTION 'Preflight failed: constraint name "%" already exists in schema public while % (%) lacks a valid unique B-tree index.',
            p_constraint_name, p_table, p_column;
    END IF;

    -- Preflight check for duplicate non-null values (NULLs remain distinct in PostgreSQL UNIQUE)
    EXECUTE format(
        'SELECT count(*) FROM (SELECT 1 FROM public.%I WHERE %I IS NOT NULL GROUP BY %I HAVING count(*) > 1) dup',
        p_table, p_column, p_column
    ) INTO v_duplicate_groups;

    IF v_duplicate_groups > 0 THEN
        RAISE EXCEPTION 'Preflight failed for %.%: found % duplicate non-null value group(s) preventing UNIQUE constraint %.',
            p_table, p_column, v_duplicate_groups, p_constraint_name;
    END IF;

    EXECUTE format(
        'ALTER TABLE public.%I ADD CONSTRAINT %I UNIQUE (%I)',
        p_table, p_constraint_name, p_column
    );
END;
$$;

-- -----------------------------------------------------------------------------
-- Helper 3: Safely remove a redundant non-constraint B-tree index ONLY when:
--   1. The index actually belongs to public.<p_table> and indexes ONLY (<p_column>)
--      (single-column, non-partial, non-expression, non-INCLUDE B-tree index),
--   2. It does not back any pg_constraint, and
--   3. Another valid, ready, non-partial, non-expression single-column unique
--      B-tree index already covers the same (public.<p_table>, <p_column>).
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION public._sks_drop_redundant_index(
    p_table text,
    p_column text,
    p_redundant_index text
) RETURNS void
LANGUAGE plpgsql
AS $$
DECLARE
    v_redundant_oid oid;
    v_is_constraint boolean;
    v_has_other_unique boolean;
BEGIN
    SELECT c.oid
      INTO v_redundant_oid
      FROM pg_class c
      JOIN pg_namespace c_ns ON c_ns.oid = c.relnamespace
      JOIN pg_am r_am ON r_am.oid = c.relam
      JOIN pg_index r_idx ON r_idx.indexrelid = c.oid
      JOIN pg_class r_tbl ON r_tbl.oid = r_idx.indrelid
      JOIN pg_namespace r_ns ON r_ns.oid = r_tbl.relnamespace
      JOIN pg_attribute r_att ON r_att.attrelid = r_tbl.oid AND r_idx.indkey[0] = r_att.attnum
     WHERE c_ns.nspname = 'public'
       AND c.relname = p_redundant_index
       AND c.relkind = 'i'
       AND r_am.amname = 'btree'
       AND r_ns.nspname = 'public'
       AND r_tbl.relname = p_table
       AND r_idx.indnkeyatts = 1
       AND r_idx.indnatts = 1
       AND r_idx.indpred IS NULL
       AND r_idx.indexprs IS NULL
       AND NOT r_att.attisdropped
       AND r_att.attname = p_column;

    IF v_redundant_oid IS NULL THEN
        RETURN;
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conindid = v_redundant_oid
    ) INTO v_is_constraint;

    IF v_is_constraint THEN
        RETURN;
    END IF;

    SELECT EXISTS (
        SELECT 1
          FROM pg_class tbl
          JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
          JOIN pg_index idx ON idx.indrelid = tbl.oid
          JOIN pg_class ic ON ic.oid = idx.indexrelid
          JOIN pg_am am ON am.oid = ic.relam
          JOIN pg_attribute att ON att.attrelid = tbl.oid AND idx.indkey[0] = att.attnum
         WHERE ns.nspname = 'public'
           AND tbl.relname = p_table
           AND idx.indisunique = true
           AND idx.indisvalid = true
           AND idx.indisready = true
           AND idx.indnkeyatts = 1
           AND idx.indpred IS NULL
           AND idx.indexprs IS NULL
           AND am.amname = 'btree'
           AND NOT att.attisdropped
           AND att.attname = p_column
           AND idx.indexrelid <> v_redundant_oid
    ) INTO v_has_other_unique;

    IF v_has_other_unique THEN
        EXECUTE format('DROP INDEX IF EXISTS public.%I', p_redundant_index);
    END IF;
END;
$$;

-- =============================================================================
-- 1. USERS
-- Unique constraints on mobile_number & email already create B-tree indexes.
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.users (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    supabase_auth_user_id UUID UNIQUE,
    full_name VARCHAR(100) NOT NULL,
    mobile_number VARCHAR(15) UNIQUE,
    email VARCHAR(100) UNIQUE,
    password_hash VARCHAR(255),
    preferred_language VARCHAR(10) NOT NULL DEFAULT 'MR',
    role VARCHAR(20) NOT NULL DEFAULT 'ROLE_FARMER',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.users ADD COLUMN IF NOT EXISTS supabase_auth_user_id UUID;
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS full_name VARCHAR(100);
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS mobile_number VARCHAR(15);
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS email VARCHAR(100);
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS password_hash VARCHAR(255);
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS preferred_language VARCHAR(10) DEFAULT 'MR';
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS role VARCHAR(20) DEFAULT 'ROLE_FARMER';
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS enabled BOOLEAN DEFAULT TRUE;
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE public.users ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE public.users ALTER COLUMN password_hash DROP NOT NULL;
ALTER TABLE public.users ALTER COLUMN mobile_number DROP NOT NULL;
ALTER TABLE public.users ALTER COLUMN email DROP NOT NULL;

SELECT public._sks_align_column_type('users', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('users', 'supabase_auth_user_id', 'uuid', 'UUID');
SELECT public._sks_align_column_type('users', 'preferred_language', 'varchar', 'VARCHAR(10)');
SELECT public._sks_align_column_type('users', 'role', 'varchar', 'VARCHAR(20)');
SELECT public._sks_align_column_type('users', 'enabled', 'bool', 'BOOLEAN');
SELECT public._sks_align_column_type('users', 'created_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('users', 'updated_at', 'timestamp', 'TIMESTAMP');

SELECT public._sks_ensure_unique_column('users', 'supabase_auth_user_id', 'uk_users_supabase_auth_user_id');
SELECT public._sks_ensure_unique_column('users', 'mobile_number', 'uk_users_mobile_number');
SELECT public._sks_ensure_unique_column('users', 'email', 'uk_users_email');

-- Remove redundant secondary indexes only when covered by a UNIQUE constraint/index
SELECT public._sks_drop_redundant_index('users', 'mobile_number', 'idx_users_mobile');
SELECT public._sks_drop_redundant_index('users', 'email', 'idx_users_email');

-- =============================================================================
-- 2. FARMER_PROFILES
-- Unique constraint on user_id already creates a B-tree index.
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.farmer_profiles (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES public.users(id) ON DELETE CASCADE,
    state VARCHAR(50) NOT NULL DEFAULT 'Maharashtra',
    district VARCHAR(50) NOT NULL,
    taluka VARCHAR(50),
    village VARCHAR(50),
    land_size_acres NUMERIC(5,2),
    primary_crops VARCHAR(255),
    soil_type VARCHAR(50),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS user_id BIGINT;
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS state VARCHAR(50) DEFAULT 'Maharashtra';
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS district VARCHAR(50);
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS taluka VARCHAR(50);
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS village VARCHAR(50);
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS land_size_acres NUMERIC(5,2);
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS primary_crops VARCHAR(255);
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS soil_type VARCHAR(50);
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE public.farmer_profiles ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('farmer_profiles', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('farmer_profiles', 'user_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('farmer_profiles', 'land_size_acres', 'numeric', 'NUMERIC(5,2)');
SELECT public._sks_align_column_type('farmer_profiles', 'created_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('farmer_profiles', 'updated_at', 'timestamp', 'TIMESTAMP');

SELECT public._sks_ensure_unique_column('farmer_profiles', 'user_id', 'uk_farmer_profiles_user_id');

-- =============================================================================
-- 3. CROPS
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.crops (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    name_en VARCHAR(100) NOT NULL,
    name_mr VARCHAR(100) NOT NULL,
    name_hi VARCHAR(100) NOT NULL,
    category VARCHAR(50) NOT NULL,
    suitable_season VARCHAR(50) NOT NULL,
    soil_requirements VARCHAR(150),
    water_requirement VARCHAR(100),
    description TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS name_en VARCHAR(100);
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS name_mr VARCHAR(100);
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS name_hi VARCHAR(100);
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS category VARCHAR(50);
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS suitable_season VARCHAR(50);
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS soil_requirements VARCHAR(150);
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS water_requirement VARCHAR(100);
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE public.crops ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('crops', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('crops', 'description', 'text', 'TEXT');
SELECT public._sks_align_column_type('crops', 'created_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('crops', 'updated_at', 'timestamp', 'TIMESTAMP');

CREATE INDEX IF NOT EXISTS idx_crops_category ON public.crops (category);

-- =============================================================================
-- 4. VERIFIED_AGRICULTURE_CONTENT
-- (Aligns former MySQL MEDIUMTEXT -> PostgreSQL TEXT)
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.verified_agriculture_content (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    crop_id BIGINT REFERENCES public.crops(id) ON DELETE SET NULL,
    author_admin_id BIGINT NOT NULL REFERENCES public.users(id),
    title VARCHAR(200) NOT NULL,
    content_body TEXT NOT NULL,
    category VARCHAR(50) NOT NULL,
    language VARCHAR(10) NOT NULL DEFAULT 'MR',
    is_published BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS crop_id BIGINT;
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS author_admin_id BIGINT;
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS title VARCHAR(200);
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS content_body TEXT;
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS category VARCHAR(50);
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS language VARCHAR(10) DEFAULT 'MR';
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS is_published BOOLEAN DEFAULT TRUE;
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE public.verified_agriculture_content ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('verified_agriculture_content', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('verified_agriculture_content', 'crop_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('verified_agriculture_content', 'author_admin_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('verified_agriculture_content', 'content_body', 'text', 'TEXT');
SELECT public._sks_align_column_type('verified_agriculture_content', 'language', 'varchar', 'VARCHAR(10)');
SELECT public._sks_align_column_type('verified_agriculture_content', 'is_published', 'bool', 'BOOLEAN');
SELECT public._sks_align_column_type('verified_agriculture_content', 'created_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('verified_agriculture_content', 'updated_at', 'timestamp', 'TIMESTAMP');

CREATE INDEX IF NOT EXISTS idx_vac_crop_published ON public.verified_agriculture_content (crop_id, is_published);

-- =============================================================================
-- 5. CHAT_SESSIONS
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.chat_sessions (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    session_title VARCHAR(150) NOT NULL,
    language VARCHAR(10) NOT NULL DEFAULT 'MR',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.chat_sessions ADD COLUMN IF NOT EXISTS user_id BIGINT;
ALTER TABLE public.chat_sessions ADD COLUMN IF NOT EXISTS session_title VARCHAR(150);
ALTER TABLE public.chat_sessions ADD COLUMN IF NOT EXISTS language VARCHAR(10) DEFAULT 'MR';
ALTER TABLE public.chat_sessions ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE public.chat_sessions ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('chat_sessions', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('chat_sessions', 'user_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('chat_sessions', 'language', 'varchar', 'VARCHAR(10)');
SELECT public._sks_align_column_type('chat_sessions', 'created_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('chat_sessions', 'updated_at', 'timestamp', 'TIMESTAMP');

CREATE INDEX IF NOT EXISTS idx_chat_sessions_user ON public.chat_sessions (user_id);

-- =============================================================================
-- 6. CHAT_MESSAGES
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.chat_messages (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    session_id BIGINT NOT NULL REFERENCES public.chat_sessions(id) ON DELETE CASCADE,
    sender VARCHAR(10) NOT NULL,
    message_text TEXT NOT NULL,
    language VARCHAR(10) NOT NULL,
    "timestamp" TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS session_id BIGINT;
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS sender VARCHAR(10);
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS message_text TEXT;
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS language VARCHAR(10);
ALTER TABLE public.chat_messages ADD COLUMN IF NOT EXISTS "timestamp" TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('chat_messages', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('chat_messages', 'session_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('chat_messages', 'sender', 'varchar', 'VARCHAR(10)');
SELECT public._sks_align_column_type('chat_messages', 'message_text', 'text', 'TEXT');
SELECT public._sks_align_column_type('chat_messages', 'language', 'varchar', 'VARCHAR(10)');
SELECT public._sks_align_column_type('chat_messages', 'timestamp', 'timestamp', 'TIMESTAMP');

CREATE INDEX IF NOT EXISTS idx_chat_messages_session ON public.chat_messages (session_id);

-- =============================================================================
-- 7. USER_LOGIN_ACTIVITIES
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.user_login_activities (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL,
    login_time TIMESTAMP NOT NULL,
    logout_time TIMESTAMP,
    session_duration_seconds BIGINT,
    ip_address VARCHAR(50),
    user_agent VARCHAR(300),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS user_id BIGINT;
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS role VARCHAR(20);
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS login_time TIMESTAMP;
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS logout_time TIMESTAMP;
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS session_duration_seconds BIGINT;
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS ip_address VARCHAR(50);
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS user_agent VARCHAR(300);
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS status VARCHAR(20) DEFAULT 'ACTIVE';
ALTER TABLE public.user_login_activities ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('user_login_activities', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('user_login_activities', 'user_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('user_login_activities', 'role', 'varchar', 'VARCHAR(20)');
SELECT public._sks_align_column_type('user_login_activities', 'status', 'varchar', 'VARCHAR(20)');
SELECT public._sks_align_column_type('user_login_activities', 'login_time', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('user_login_activities', 'logout_time', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('user_login_activities', 'session_duration_seconds', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('user_login_activities', 'created_at', 'timestamp', 'TIMESTAMP');

CREATE INDEX IF NOT EXISTS idx_login_act_user_id ON public.user_login_activities (user_id);
CREATE INDEX IF NOT EXISTS idx_login_act_login_time ON public.user_login_activities (login_time);
CREATE INDEX IF NOT EXISTS idx_login_act_role ON public.user_login_activities (role);

-- =============================================================================
-- 8. PASSWORD_RESET_TOKENS
-- Unique constraint on token already creates a B-tree index.
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.password_reset_tokens (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    token VARCHAR(100) NOT NULL UNIQUE,
    expiry_date TIMESTAMP NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    used_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.password_reset_tokens ADD COLUMN IF NOT EXISTS user_id BIGINT;
ALTER TABLE public.password_reset_tokens ADD COLUMN IF NOT EXISTS token VARCHAR(100);
ALTER TABLE public.password_reset_tokens ADD COLUMN IF NOT EXISTS expiry_date TIMESTAMP;
ALTER TABLE public.password_reset_tokens ADD COLUMN IF NOT EXISTS used BOOLEAN DEFAULT FALSE;
ALTER TABLE public.password_reset_tokens ADD COLUMN IF NOT EXISTS used_at TIMESTAMP;
ALTER TABLE public.password_reset_tokens ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('password_reset_tokens', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('password_reset_tokens', 'user_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('password_reset_tokens', 'expiry_date', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('password_reset_tokens', 'used', 'bool', 'BOOLEAN');
SELECT public._sks_align_column_type('password_reset_tokens', 'used_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('password_reset_tokens', 'created_at', 'timestamp', 'TIMESTAMP');

SELECT public._sks_ensure_unique_column('password_reset_tokens', 'token', 'uk_password_reset_tokens_token');

-- Remove redundant duplicate index on token only when covered by another UNIQUE index
SELECT public._sks_drop_redundant_index('password_reset_tokens', 'token', 'idx_pwd_reset_token');

CREATE INDEX IF NOT EXISTS idx_pwd_reset_user_id ON public.password_reset_tokens (user_id);

-- =============================================================================
-- 9. USER_REPORTS
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.user_reports (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    category VARCHAR(40) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    admin_response TEXT,
    resolved_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS user_id BIGINT;
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS category VARCHAR(40);
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS title VARCHAR(200);
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS status VARCHAR(20) DEFAULT 'PENDING';
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS admin_response TEXT;
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS resolved_at TIMESTAMP;
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE public.user_reports ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;

SELECT public._sks_align_column_type('user_reports', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('user_reports', 'user_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('user_reports', 'category', 'varchar', 'VARCHAR(40)');
SELECT public._sks_align_column_type('user_reports', 'status', 'varchar', 'VARCHAR(20)');
SELECT public._sks_align_column_type('user_reports', 'description', 'text', 'TEXT');
SELECT public._sks_align_column_type('user_reports', 'admin_response', 'text', 'TEXT');
SELECT public._sks_align_column_type('user_reports', 'resolved_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('user_reports', 'created_at', 'timestamp', 'TIMESTAMP');
SELECT public._sks_align_column_type('user_reports', 'updated_at', 'timestamp', 'TIMESTAMP');

CREATE INDEX IF NOT EXISTS idx_report_user_id ON public.user_reports (user_id);
CREATE INDEX IF NOT EXISTS idx_report_status ON public.user_reports (status);
CREATE INDEX IF NOT EXISTS idx_report_category ON public.user_reports (category);
CREATE INDEX IF NOT EXISTS idx_report_created_at ON public.user_reports (created_at);

-- =============================================================================
-- 10. DISEASE_DETECTIONS (10th JPA Entity Table - Created Safely If Missing)
-- =============================================================================
CREATE TABLE IF NOT EXISTS public.disease_detections (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    crop_name VARCHAR(100) NOT NULL,
    image_file_name VARCHAR(255) NOT NULL,
    original_file_name VARCHAR(255),
    image_path VARCHAR(255) NOT NULL,
    disease_name VARCHAR(150) NOT NULL,
    pathogen VARCHAR(150),
    confidence DOUBLE PRECISION,
    severity VARCHAR(50) NOT NULL,
    symptoms TEXT,
    organic_remedies TEXT,
    chemical_remedies TEXT,
    preventive_measures TEXT,
    prediction_provider VARCHAR(150),
    advisory_entry_id VARCHAR(100),
    image_analysis_summary TEXT,
    trained_model_active BOOLEAN DEFAULT FALSE,
    detected_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS user_id BIGINT;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS crop_name VARCHAR(100);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS image_file_name VARCHAR(255);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS original_file_name VARCHAR(255);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS image_path VARCHAR(255);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS disease_name VARCHAR(150);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS pathogen VARCHAR(150);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS confidence DOUBLE PRECISION;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS severity VARCHAR(50);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS symptoms TEXT;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS organic_remedies TEXT;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS chemical_remedies TEXT;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS preventive_measures TEXT;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS prediction_provider VARCHAR(150);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS advisory_entry_id VARCHAR(100);
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS image_analysis_summary TEXT;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS trained_model_active BOOLEAN DEFAULT FALSE;
ALTER TABLE public.disease_detections ADD COLUMN IF NOT EXISTS detected_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE public.disease_detections ALTER COLUMN confidence DROP NOT NULL;

SELECT public._sks_align_column_type('disease_detections', 'id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('disease_detections', 'user_id', 'int8', 'BIGINT');
SELECT public._sks_align_column_type('disease_detections', 'confidence', 'float8', 'DOUBLE PRECISION');
SELECT public._sks_align_column_type('disease_detections', 'symptoms', 'text', 'TEXT');
SELECT public._sks_align_column_type('disease_detections', 'organic_remedies', 'text', 'TEXT');
SELECT public._sks_align_column_type('disease_detections', 'chemical_remedies', 'text', 'TEXT');
SELECT public._sks_align_column_type('disease_detections', 'preventive_measures', 'text', 'TEXT');
SELECT public._sks_align_column_type('disease_detections', 'image_analysis_summary', 'text', 'TEXT');
SELECT public._sks_align_column_type('disease_detections', 'trained_model_active', 'bool', 'BOOLEAN');
SELECT public._sks_align_column_type('disease_detections', 'detected_at', 'timestamp', 'TIMESTAMP');

CREATE INDEX IF NOT EXISTS idx_disease_detections_user_id ON public.disease_detections (user_id);
CREATE INDEX IF NOT EXISTS idx_disease_detections_detected_at ON public.disease_detections (detected_at);

-- Cleanup temporary migration helper functions
DROP FUNCTION IF EXISTS public._sks_align_column_type(text, text, text, text);
DROP FUNCTION IF EXISTS public._sks_ensure_unique_column(text, text, text);
DROP FUNCTION IF EXISTS public._sks_drop_redundant_index(text, text, text);

-- =============================================================================
-- Synchronize Identity / Serial Sequences Safely (Monotonic Forward Only)
-- =============================================================================
DO $$
DECLARE
    v_tbl text;
    v_seq text;
    v_max bigint;
    v_last_val bigint;
    v_is_called boolean;
    v_tables text[] := ARRAY[
        'users', 'farmer_profiles', 'crops', 'verified_agriculture_content',
        'chat_sessions', 'chat_messages', 'user_login_activities',
        'password_reset_tokens', 'user_reports', 'disease_detections'
    ];
BEGIN
    FOREACH v_tbl IN ARRAY v_tables LOOP
        v_seq := pg_get_serial_sequence('public.' || v_tbl, 'id');
        IF v_seq IS NOT NULL THEN
            EXECUTE format('SELECT MAX(id) FROM public.%I', v_tbl) INTO v_max;
            EXECUTE format('SELECT last_value, is_called FROM %s', v_seq) INTO v_last_val, v_is_called;

            IF v_max IS NOT NULL AND v_max >= 1 THEN
                IF (v_is_called AND v_last_val < v_max) OR (NOT v_is_called AND v_last_val <= v_max) THEN
                    PERFORM setval(v_seq, v_max, true);
                END IF;
            END IF;
        END IF;
    END LOOP;
END;
$$;

-- =============================================================================
-- ROW LEVEL SECURITY (RLS) & LEAST-PRIVILEGE SUPABASE ACCESS POLICIES
-- Security Architecture:
-- - Spring Boot connects via SSL JDBC using secure backend DB credentials
--   (postgres / table owner / BYPASSRLS backend role), while Spring Security +
--   stateless JWT enforces farmer & admin authorization at the API layer.
-- - For Supabase PostgREST client roles (anon & authenticated), ALL private/PII
--   tables are locked down with REVOKE ALL + restrictive deny policies.
-- - Public read-only access is permitted ONLY for the public crop catalog
--   (public.crops, which contains no PII) and published verified agricultural
--   advisory articles (public.verified_agriculture_content.is_published = TRUE).
-- =============================================================================

-- 1. Enable RLS across all 10 tables
ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.farmer_profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.crops ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.verified_agriculture_content ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.chat_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_login_activities ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.password_reset_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.disease_detections ENABLE ROW LEVEL SECURITY;

-- 2. Lock down table, sequence & default privileges for PUBLIC, anon, authenticated
--    - Explicitly revokes INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER
--      (and MAINTAIN on PostgreSQL 17+) from PUBLIC, anon, and authenticated.
--    - Preserves postgres table ownership, backend JDBC privileges, and Supabase
--      service_role permissions (service_role is unused by app code, kept intact
--      for Supabase platform admin operations).
--    - Narrowly updates pg_default_acl in schema public for accessible creator roles
--      so future tables/sequences do not inherit excessive client privileges.
DO $$
DECLARE
    v_private_tbl text;
    v_has_maintain boolean := current_setting('server_version_num')::int >= 170000;
    v_creator record;
    v_private_tables text[] := ARRAY[
        'users', 'farmer_profiles', 'chat_sessions', 'chat_messages',
        'user_login_activities', 'password_reset_tokens',
        'user_reports', 'disease_detections'
    ];
BEGIN
    FOREACH v_private_tbl IN ARRAY v_private_tables LOOP
        EXECUTE format('REVOKE ALL ON TABLE public.%I FROM PUBLIC', v_private_tbl);
        EXECUTE format('REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.%I FROM PUBLIC', v_private_tbl);
        IF v_has_maintain THEN
            EXECUTE format('REVOKE MAINTAIN ON TABLE public.%I FROM PUBLIC', v_private_tbl);
        END IF;

        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
            EXECUTE format('REVOKE ALL ON TABLE public.%I FROM anon', v_private_tbl);
            EXECUTE format('REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.%I FROM anon', v_private_tbl);
            IF v_has_maintain THEN
                EXECUTE format('REVOKE MAINTAIN ON TABLE public.%I FROM anon', v_private_tbl);
            END IF;
        END IF;

        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
            EXECUTE format('REVOKE ALL ON TABLE public.%I FROM authenticated', v_private_tbl);
            EXECUTE format('REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.%I FROM authenticated', v_private_tbl);
            IF v_has_maintain THEN
                EXECUTE format('REVOKE MAINTAIN ON TABLE public.%I FROM authenticated', v_private_tbl);
            END IF;
        END IF;
    END LOOP;

    -- Restrict public catalog & advisory tables strictly to SELECT for client roles
    REVOKE ALL ON TABLE public.crops FROM PUBLIC;
    REVOKE ALL ON TABLE public.verified_agriculture_content FROM PUBLIC;
    REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.crops FROM PUBLIC;
    REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.verified_agriculture_content FROM PUBLIC;
    IF v_has_maintain THEN
        REVOKE MAINTAIN ON TABLE public.crops FROM PUBLIC;
        REVOKE MAINTAIN ON TABLE public.verified_agriculture_content FROM PUBLIC;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE ALL ON TABLE public.crops FROM anon;
        REVOKE ALL ON TABLE public.verified_agriculture_content FROM anon;
        REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.crops FROM anon;
        REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.verified_agriculture_content FROM anon;
        IF v_has_maintain THEN
            REVOKE MAINTAIN ON TABLE public.crops FROM anon;
            REVOKE MAINTAIN ON TABLE public.verified_agriculture_content FROM anon;
        END IF;
        GRANT SELECT ON TABLE public.crops TO anon;
        GRANT SELECT ON TABLE public.verified_agriculture_content TO anon;
        REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM PUBLIC, anon;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE ALL ON TABLE public.crops FROM authenticated;
        REVOKE ALL ON TABLE public.verified_agriculture_content FROM authenticated;
        REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.crops FROM authenticated;
        REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLE public.verified_agriculture_content FROM authenticated;
        IF v_has_maintain THEN
            REVOKE MAINTAIN ON TABLE public.crops FROM authenticated;
            REVOKE MAINTAIN ON TABLE public.verified_agriculture_content FROM authenticated;
        END IF;
        GRANT SELECT ON TABLE public.crops TO authenticated;
        GRANT SELECT ON TABLE public.verified_agriculture_content TO authenticated;
        REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM PUBLIC, authenticated;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO service_role;
    END IF;

    -- Narrowly harden default privileges in schema public for table-creator roles
    -- accessible to the current executing role so future tables/sequences do not
    -- inherit client INSERT/UPDATE/DELETE/TRUNCATE/REFERENCES/TRIGGER/MAINTAIN grants.
    FOR v_creator IN
        SELECT DISTINCT r.rolname AS role_name, r.oid AS role_oid
          FROM (
              SELECT d.defaclrole AS role_oid
                FROM pg_default_acl d
                JOIN pg_namespace ns ON ns.oid = d.defaclnamespace
               WHERE ns.nspname = 'public'
                 AND d.defaclobjtype IN ('r', 'S')
              UNION
              SELECT oid AS role_oid
                FROM pg_roles
               WHERE rolname IN ('postgres', current_user)
          ) src
          JOIN pg_roles r ON r.oid = src.role_oid
         ORDER BY r.rolname
    LOOP
        IF pg_has_role(current_user, v_creator.role_oid, 'MEMBER') THEN
            EXECUTE format(
                'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE ALL ON TABLES FROM PUBLIC',
                v_creator.role_name
            );
            EXECUTE format(
                'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLES FROM PUBLIC',
                v_creator.role_name
            );
            EXECUTE format(
                'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE ALL ON SEQUENCES FROM PUBLIC',
                v_creator.role_name
            );

            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
                EXECUTE format(
                    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE ALL ON TABLES FROM anon',
                    v_creator.role_name
                );
                EXECUTE format(
                    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLES FROM anon',
                    v_creator.role_name
                );
                EXECUTE format(
                    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE ALL ON SEQUENCES FROM anon',
                    v_creator.role_name
                );
            END IF;

            IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
                EXECUTE format(
                    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE ALL ON TABLES FROM authenticated',
                    v_creator.role_name
                );
                EXECUTE format(
                    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE TRUNCATE, REFERENCES, TRIGGER ON TABLES FROM authenticated',
                    v_creator.role_name
                );
                EXECUTE format(
                    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE ALL ON SEQUENCES FROM authenticated',
                    v_creator.role_name
                );
            END IF;

            IF v_has_maintain THEN
                EXECUTE format(
                    'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE MAINTAIN ON TABLES FROM PUBLIC',
                    v_creator.role_name
                );
                IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
                    EXECUTE format(
                        'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE MAINTAIN ON TABLES FROM anon',
                        v_creator.role_name
                    );
                END IF;
                IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
                    EXECUTE format(
                        'ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA public REVOKE MAINTAIN ON TABLES FROM authenticated',
                        v_creator.role_name
                    );
                END IF;
            END IF;
        ELSE
            RAISE NOTICE 'Skipped ALTER DEFAULT PRIVILEGES FOR ROLE % in schema public (current_user=% lacks role membership).',
                v_creator.role_name, current_user;
        END IF;
    END LOOP;
END;
$$;

-- 3. Public Read-Only RLS Policies (Crop Catalog & Published Advisories Only)
--    public.crops is a non-PII public reference catalog (no is_published column),
--    so SELECT is intentionally allowed for anon & authenticated while all
--    writes remain blocked by REVOKE ALL + RLS default-deny.
DROP POLICY IF EXISTS crops_public_read ON public.crops;
CREATE POLICY crops_public_read
    ON public.crops
    FOR SELECT
    TO anon, authenticated
    USING (true);

DROP POLICY IF EXISTS verified_content_public_read ON public.verified_agriculture_content;
CREATE POLICY verified_content_public_read
    ON public.verified_agriculture_content
    FOR SELECT
    TO anon, authenticated
    USING (is_published = TRUE);

-- Restrictive guard prevents any pre-existing permissive policy on
-- verified_agriculture_content from exposing unpublished rows (is_published <> TRUE)
-- or allowing client writes, while keeping service_role and backend JDBC unaffected.
DROP POLICY IF EXISTS verified_content_require_published ON public.verified_agriculture_content;
CREATE POLICY verified_content_require_published
    ON public.verified_agriculture_content
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (is_published = TRUE)
    WITH CHECK (false);

-- 4. Restrictive Deny-All Policies on Private Tables for Supabase Client Roles
--    (Blocks anon & authenticated PostgREST reads/writes; Spring Boot JDBC backend
--     role and service_role remain unaffected.)
DROP POLICY IF EXISTS users_deny_public_clients ON public.users;
CREATE POLICY users_deny_public_clients
    ON public.users
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

DROP POLICY IF EXISTS farmer_profiles_deny_public_clients ON public.farmer_profiles;
CREATE POLICY farmer_profiles_deny_public_clients
    ON public.farmer_profiles
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

DROP POLICY IF EXISTS chat_sessions_deny_public_clients ON public.chat_sessions;
CREATE POLICY chat_sessions_deny_public_clients
    ON public.chat_sessions
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

DROP POLICY IF EXISTS chat_messages_deny_public_clients ON public.chat_messages;
CREATE POLICY chat_messages_deny_public_clients
    ON public.chat_messages
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

DROP POLICY IF EXISTS login_activities_deny_public_clients ON public.user_login_activities;
CREATE POLICY login_activities_deny_public_clients
    ON public.user_login_activities
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

DROP POLICY IF EXISTS pwd_reset_tokens_deny_public_clients ON public.password_reset_tokens;
CREATE POLICY pwd_reset_tokens_deny_public_clients
    ON public.password_reset_tokens
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

DROP POLICY IF EXISTS user_reports_deny_public_clients ON public.user_reports;
CREATE POLICY user_reports_deny_public_clients
    ON public.user_reports
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

DROP POLICY IF EXISTS disease_detections_deny_public_clients ON public.disease_detections;
CREATE POLICY disease_detections_deny_public_clients
    ON public.disease_detections
    AS RESTRICTIVE
    FOR ALL
    TO anon, authenticated
    USING (false)
    WITH CHECK (false);

-- 5. Explicit Service-Role Policies across all 10 tables
DO $$
DECLARE
    v_tbl text;
    v_tables text[] := ARRAY[
        'users', 'farmer_profiles', 'crops', 'verified_agriculture_content',
        'chat_sessions', 'chat_messages', 'user_login_activities',
        'password_reset_tokens', 'user_reports', 'disease_detections'
    ];
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
        FOREACH v_tbl IN ARRAY v_tables LOOP
            EXECUTE format('DROP POLICY IF EXISTS %I ON public.%I', v_tbl || '_service_role_all', v_tbl);
            EXECUTE format(
                'CREATE POLICY %I ON public.%I FOR ALL TO service_role USING (true) WITH CHECK (true)',
                v_tbl || '_service_role_all', v_tbl
            );
        END LOOP;
    END IF;
END;
$$;

COMMIT;
