-- =============================================================================
-- Smart Krishi Sahayak - READ-ONLY Pre-Migration Preflight Diagnostics
-- Run this script BEFORE 20261201_001_schema_sync_and_rls.sql in Supabase SQL
-- Editor or psql to detect potential failures without modifying any schema/data.
--
-- Checks Covered (Strictly Read-Only SELECT Statements):
--   1. Table presence, column type drift, TIMESTAMPTZ -> TIMESTAMP conversion
--      detection, column DEFAULT risks, narrower VARCHAR widths, expected NOT NULL
--      constraints currently allowing NULL, and unexpected NOT NULL constraints.
--   2. Existing NULL counts inside mandatory (expected NOT NULL) columns,
--      duplicate non-null values blocking UNIQUE constraints, oversized strings,
--      land_size_acres overflow/rounding risks, and orphaned foreign keys.
--   3. Expected Foreign Keys verified by source column, referenced table,
--      referenced column, and ON DELETE action.
--   4. Identity / serial sequence lag below MAX(id).
--   5. Unique constraints, constraint-name collisions & redundant index targets.
--   6. Effective table privileges (via has_table_privilege) and direct ACL entries
--      for PUBLIC, anon, authenticated, and service_role, plus table ownership,
--      RLS enablement, and conflicting permissive policy detection.
--   7. PostgreSQL default privileges (pg_default_acl) for table/sequence creator roles.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- PART 1: Schema, Column Types, TIMESTAMPTZ Drift, VARCHAR Widths, Defaults &
--         Expected vs. Actual Nullability Audit
-- -----------------------------------------------------------------------------
WITH expected_columns(table_name, column_name, expected_udt, target_sql_type, target_len, allow_null) AS (
    VALUES
        ('users', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('users', 'supabase_auth_user_id', 'uuid', 'UUID', NULL::int, true),
        ('users', 'full_name', 'varchar', 'VARCHAR(100)', 100, false),
        ('users', 'mobile_number', 'varchar', 'VARCHAR(15)', 15, true),
        ('users', 'email', 'varchar', 'VARCHAR(100)', 100, true),
        ('users', 'password_hash', 'varchar', 'VARCHAR(255)', 255, true),
        ('users', 'preferred_language', 'varchar', 'VARCHAR(10)', 10, false),
        ('users', 'role', 'varchar', 'VARCHAR(20)', 20, false),
        ('users', 'enabled', 'bool', 'BOOLEAN', NULL::int, false),
        ('users', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('users', 'updated_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('farmer_profiles', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('farmer_profiles', 'user_id', 'int8', 'BIGINT', NULL::int, false),
        ('farmer_profiles', 'state', 'varchar', 'VARCHAR(50)', 50, false),
        ('farmer_profiles', 'district', 'varchar', 'VARCHAR(50)', 50, false),
        ('farmer_profiles', 'taluka', 'varchar', 'VARCHAR(50)', 50, true),
        ('farmer_profiles', 'village', 'varchar', 'VARCHAR(50)', 50, true),
        ('farmer_profiles', 'land_size_acres', 'numeric', 'NUMERIC(5,2)', NULL::int, true),
        ('farmer_profiles', 'primary_crops', 'varchar', 'VARCHAR(255)', 255, true),
        ('farmer_profiles', 'soil_type', 'varchar', 'VARCHAR(50)', 50, true),
        ('farmer_profiles', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('farmer_profiles', 'updated_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('crops', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('crops', 'name_en', 'varchar', 'VARCHAR(100)', 100, false),
        ('crops', 'name_mr', 'varchar', 'VARCHAR(100)', 100, false),
        ('crops', 'name_hi', 'varchar', 'VARCHAR(100)', 100, false),
        ('crops', 'category', 'varchar', 'VARCHAR(50)', 50, false),
        ('crops', 'suitable_season', 'varchar', 'VARCHAR(50)', 50, false),
        ('crops', 'soil_requirements', 'varchar', 'VARCHAR(150)', 150, true),
        ('crops', 'water_requirement', 'varchar', 'VARCHAR(100)', 100, true),
        ('crops', 'description', 'text', 'TEXT', NULL::int, true),
        ('crops', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('crops', 'updated_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('verified_agriculture_content', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('verified_agriculture_content', 'crop_id', 'int8', 'BIGINT', NULL::int, true),
        ('verified_agriculture_content', 'author_admin_id', 'int8', 'BIGINT', NULL::int, false),
        ('verified_agriculture_content', 'title', 'varchar', 'VARCHAR(200)', 200, false),
        ('verified_agriculture_content', 'content_body', 'text', 'TEXT', NULL::int, false),
        ('verified_agriculture_content', 'category', 'varchar', 'VARCHAR(50)', 50, false),
        ('verified_agriculture_content', 'language', 'varchar', 'VARCHAR(10)', 10, false),
        ('verified_agriculture_content', 'is_published', 'bool', 'BOOLEAN', NULL::int, false),
        ('verified_agriculture_content', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('verified_agriculture_content', 'updated_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('chat_sessions', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('chat_sessions', 'user_id', 'int8', 'BIGINT', NULL::int, false),
        ('chat_sessions', 'session_title', 'varchar', 'VARCHAR(150)', 150, false),
        ('chat_sessions', 'language', 'varchar', 'VARCHAR(10)', 10, false),
        ('chat_sessions', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('chat_sessions', 'updated_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('chat_messages', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('chat_messages', 'session_id', 'int8', 'BIGINT', NULL::int, false),
        ('chat_messages', 'sender', 'varchar', 'VARCHAR(10)', 10, false),
        ('chat_messages', 'message_text', 'text', 'TEXT', NULL::int, false),
        ('chat_messages', 'language', 'varchar', 'VARCHAR(10)', 10, false),
        ('chat_messages', 'timestamp', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('user_login_activities', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('user_login_activities', 'user_id', 'int8', 'BIGINT', NULL::int, false),
        ('user_login_activities', 'role', 'varchar', 'VARCHAR(20)', 20, false),
        ('user_login_activities', 'login_time', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('user_login_activities', 'logout_time', 'timestamp', 'TIMESTAMP', NULL::int, true),
        ('user_login_activities', 'session_duration_seconds', 'int8', 'BIGINT', NULL::int, true),
        ('user_login_activities', 'ip_address', 'varchar', 'VARCHAR(50)', 50, true),
        ('user_login_activities', 'user_agent', 'varchar', 'VARCHAR(300)', 300, true),
        ('user_login_activities', 'status', 'varchar', 'VARCHAR(20)', 20, false),
        ('user_login_activities', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('password_reset_tokens', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('password_reset_tokens', 'user_id', 'int8', 'BIGINT', NULL::int, false),
        ('password_reset_tokens', 'token', 'varchar', 'VARCHAR(100)', 100, false),
        ('password_reset_tokens', 'expiry_date', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('password_reset_tokens', 'used', 'bool', 'BOOLEAN', NULL::int, false),
        ('password_reset_tokens', 'used_at', 'timestamp', 'TIMESTAMP', NULL::int, true),
        ('password_reset_tokens', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('user_reports', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('user_reports', 'user_id', 'int8', 'BIGINT', NULL::int, false),
        ('user_reports', 'category', 'varchar', 'VARCHAR(40)', 40, false),
        ('user_reports', 'title', 'varchar', 'VARCHAR(200)', 200, false),
        ('user_reports', 'description', 'text', 'TEXT', NULL::int, false),
        ('user_reports', 'status', 'varchar', 'VARCHAR(20)', 20, false),
        ('user_reports', 'admin_response', 'text', 'TEXT', NULL::int, true),
        ('user_reports', 'resolved_at', 'timestamp', 'TIMESTAMP', NULL::int, true),
        ('user_reports', 'created_at', 'timestamp', 'TIMESTAMP', NULL::int, false),
        ('user_reports', 'updated_at', 'timestamp', 'TIMESTAMP', NULL::int, false),

        ('disease_detections', 'id', 'int8', 'BIGINT', NULL::int, false),
        ('disease_detections', 'user_id', 'int8', 'BIGINT', NULL::int, false),
        ('disease_detections', 'crop_name', 'varchar', 'VARCHAR(100)', 100, false),
        ('disease_detections', 'image_file_name', 'varchar', 'VARCHAR(255)', 255, false),
        ('disease_detections', 'original_file_name', 'varchar', 'VARCHAR(255)', 255, true),
        ('disease_detections', 'image_path', 'varchar', 'VARCHAR(255)', 255, false),
        ('disease_detections', 'disease_name', 'varchar', 'VARCHAR(150)', 150, false),
        ('disease_detections', 'pathogen', 'varchar', 'VARCHAR(150)', 150, true),
        ('disease_detections', 'confidence', 'float8', 'DOUBLE PRECISION', NULL::int, true),
        ('disease_detections', 'severity', 'varchar', 'VARCHAR(50)', 50, false),
        ('disease_detections', 'symptoms', 'text', 'TEXT', NULL::int, true),
        ('disease_detections', 'organic_remedies', 'text', 'TEXT', NULL::int, true),
        ('disease_detections', 'chemical_remedies', 'text', 'TEXT', NULL::int, true),
        ('disease_detections', 'preventive_measures', 'text', 'TEXT', NULL::int, true),
        ('disease_detections', 'prediction_provider', 'varchar', 'VARCHAR(150)', 150, true),
        ('disease_detections', 'advisory_entry_id', 'varchar', 'VARCHAR(100)', 100, true),
        ('disease_detections', 'image_analysis_summary', 'text', 'TEXT', NULL::int, true),
        ('disease_detections', 'trained_model_active', 'bool', 'BOOLEAN', NULL::int, true),
        ('disease_detections', 'detected_at', 'timestamp', 'TIMESTAMP', NULL::int, false)
)
SELECT
    e.table_name,
    e.column_name,
    CASE
        WHEN t.table_name IS NULL THEN 'TABLE_MISSING (will be created)'
        WHEN c.column_name IS NULL THEN 'COLUMN_MISSING (will be added nullable)'
        WHEN c.udt_name = 'timestamptz' AND e.expected_udt = 'timestamp' THEN 'TIMESTAMPTZ_TO_TIMESTAMP_APPROVAL_REQUIRED (requires explicit app.allow_timestamptz_to_timestamp=true; converts via AT TIME ZONE UTC)'
        WHEN c.udt_name <> e.expected_udt AND c.column_default IS NOT NULL THEN 'TYPE_CONVERSION_WITH_DEFAULT (verify DEFAULT auto-casts cleanly)'
        WHEN c.udt_name <> e.expected_udt THEN 'TYPE_CONVERSION_NEEDED'
        WHEN e.target_len IS NOT NULL AND c.character_maximum_length IS NOT NULL AND c.character_maximum_length < e.target_len THEN 'NARROWER_VARCHAR (will widen safely)'
        WHEN e.allow_null = FALSE AND c.is_nullable = 'YES' THEN 'MANDATORY_COLUMN_CURRENTLY_NULLABLE (check Part 2 NULL count before applying NOT NULL)'
        WHEN e.allow_null = TRUE AND c.is_nullable = 'NO' THEN 'UNEXPECTED_NOT_NULL (migration relaxes safely if targeted)'
        ELSE 'OK'
    END AS preflight_status,
    c.udt_name AS current_udt,
    e.expected_udt,
    c.character_maximum_length AS current_len,
    e.target_len,
    c.is_nullable,
    CASE WHEN e.allow_null THEN 'YES' ELSE 'NO' END AS expected_nullable,
    c.column_default,
    current_setting('TimeZone') AS session_timezone
FROM expected_columns e
LEFT JOIN information_schema.tables t
       ON t.table_schema = 'public'
      AND t.table_name = e.table_name
LEFT JOIN information_schema.columns c
       ON c.table_schema = 'public'
      AND c.table_name = e.table_name
      AND c.column_name = e.column_name
WHERE t.table_name IS NULL
   OR c.column_name IS NULL
   OR c.udt_name <> e.expected_udt
   OR (e.target_len IS NOT NULL AND c.character_maximum_length IS NOT NULL AND c.character_maximum_length < e.target_len)
   OR (e.allow_null = FALSE AND c.is_nullable = 'YES')
   OR (e.allow_null = TRUE AND c.is_nullable = 'NO')
ORDER BY e.table_name, e.column_name;

-- -----------------------------------------------------------------------------
-- PART 2: Read-Only Data Integrity Preflight (Mandatory NULLs, Duplicates,
--         Truncation, Numeric Overflow/Rounding, Orphan Foreign Keys)
-- Uses query_to_xml only on tables/columns that already exist (zero writes).
-- -----------------------------------------------------------------------------
WITH data_checks(check_type, table_name, column_name, severity, description, sql_count_query) AS (
    VALUES
        -- 2A. NULL values inside mandatory (expected NOT NULL) columns
        ('NULL_IN_MANDATORY_COLUMN', 'users', 'id', 'BLOCKER', 'NULL rows in mandatory users.id', 'SELECT count(*) AS cnt FROM public.users WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'users', 'full_name', 'BLOCKER', 'NULL rows in mandatory users.full_name', 'SELECT count(*) AS cnt FROM public.users WHERE full_name IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'users', 'preferred_language', 'BLOCKER', 'NULL rows in mandatory users.preferred_language', 'SELECT count(*) AS cnt FROM public.users WHERE preferred_language IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'users', 'role', 'BLOCKER', 'NULL rows in mandatory users.role', 'SELECT count(*) AS cnt FROM public.users WHERE role IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'users', 'enabled', 'BLOCKER', 'NULL rows in mandatory users.enabled', 'SELECT count(*) AS cnt FROM public.users WHERE enabled IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'users', 'created_at', 'BLOCKER', 'NULL rows in mandatory users.created_at', 'SELECT count(*) AS cnt FROM public.users WHERE created_at IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'users', 'updated_at', 'BLOCKER', 'NULL rows in mandatory users.updated_at', 'SELECT count(*) AS cnt FROM public.users WHERE updated_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'farmer_profiles', 'id', 'BLOCKER', 'NULL rows in mandatory farmer_profiles.id', 'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'farmer_profiles', 'user_id', 'BLOCKER', 'NULL rows in mandatory farmer_profiles.user_id', 'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE user_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'farmer_profiles', 'state', 'BLOCKER', 'NULL rows in mandatory farmer_profiles.state', 'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE state IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'farmer_profiles', 'district', 'BLOCKER', 'NULL rows in mandatory farmer_profiles.district', 'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE district IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'farmer_profiles', 'created_at', 'BLOCKER', 'NULL rows in mandatory farmer_profiles.created_at', 'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE created_at IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'farmer_profiles', 'updated_at', 'BLOCKER', 'NULL rows in mandatory farmer_profiles.updated_at', 'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE updated_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'id', 'BLOCKER', 'NULL rows in mandatory crops.id', 'SELECT count(*) AS cnt FROM public.crops WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'name_en', 'BLOCKER', 'NULL rows in mandatory crops.name_en', 'SELECT count(*) AS cnt FROM public.crops WHERE name_en IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'name_mr', 'BLOCKER', 'NULL rows in mandatory crops.name_mr', 'SELECT count(*) AS cnt FROM public.crops WHERE name_mr IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'name_hi', 'BLOCKER', 'NULL rows in mandatory crops.name_hi', 'SELECT count(*) AS cnt FROM public.crops WHERE name_hi IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'category', 'BLOCKER', 'NULL rows in mandatory crops.category', 'SELECT count(*) AS cnt FROM public.crops WHERE category IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'suitable_season', 'BLOCKER', 'NULL rows in mandatory crops.suitable_season', 'SELECT count(*) AS cnt FROM public.crops WHERE suitable_season IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'created_at', 'BLOCKER', 'NULL rows in mandatory crops.created_at', 'SELECT count(*) AS cnt FROM public.crops WHERE created_at IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'crops', 'updated_at', 'BLOCKER', 'NULL rows in mandatory crops.updated_at', 'SELECT count(*) AS cnt FROM public.crops WHERE updated_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'id', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.id', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'author_admin_id', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.author_admin_id', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE author_admin_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'title', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.title', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE title IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'content_body', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.content_body', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE content_body IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'category', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.category', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE category IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'language', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.language', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE language IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'is_published', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.is_published', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE is_published IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'created_at', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.created_at', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE created_at IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'verified_agriculture_content', 'updated_at', 'BLOCKER', 'NULL rows in mandatory verified_agriculture_content.updated_at', 'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE updated_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'chat_sessions', 'id', 'BLOCKER', 'NULL rows in mandatory chat_sessions.id', 'SELECT count(*) AS cnt FROM public.chat_sessions WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_sessions', 'user_id', 'BLOCKER', 'NULL rows in mandatory chat_sessions.user_id', 'SELECT count(*) AS cnt FROM public.chat_sessions WHERE user_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_sessions', 'session_title', 'BLOCKER', 'NULL rows in mandatory chat_sessions.session_title', 'SELECT count(*) AS cnt FROM public.chat_sessions WHERE session_title IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_sessions', 'language', 'BLOCKER', 'NULL rows in mandatory chat_sessions.language', 'SELECT count(*) AS cnt FROM public.chat_sessions WHERE language IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_sessions', 'created_at', 'BLOCKER', 'NULL rows in mandatory chat_sessions.created_at', 'SELECT count(*) AS cnt FROM public.chat_sessions WHERE created_at IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_sessions', 'updated_at', 'BLOCKER', 'NULL rows in mandatory chat_sessions.updated_at', 'SELECT count(*) AS cnt FROM public.chat_sessions WHERE updated_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'chat_messages', 'id', 'BLOCKER', 'NULL rows in mandatory chat_messages.id', 'SELECT count(*) AS cnt FROM public.chat_messages WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_messages', 'session_id', 'BLOCKER', 'NULL rows in mandatory chat_messages.session_id', 'SELECT count(*) AS cnt FROM public.chat_messages WHERE session_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_messages', 'sender', 'BLOCKER', 'NULL rows in mandatory chat_messages.sender', 'SELECT count(*) AS cnt FROM public.chat_messages WHERE sender IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_messages', 'message_text', 'BLOCKER', 'NULL rows in mandatory chat_messages.message_text', 'SELECT count(*) AS cnt FROM public.chat_messages WHERE message_text IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_messages', 'language', 'BLOCKER', 'NULL rows in mandatory chat_messages.language', 'SELECT count(*) AS cnt FROM public.chat_messages WHERE language IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'chat_messages', 'timestamp', 'BLOCKER', 'NULL rows in mandatory chat_messages.timestamp', 'SELECT count(*) AS cnt FROM public.chat_messages WHERE "timestamp" IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'user_login_activities', 'id', 'BLOCKER', 'NULL rows in mandatory user_login_activities.id', 'SELECT count(*) AS cnt FROM public.user_login_activities WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_login_activities', 'user_id', 'BLOCKER', 'NULL rows in mandatory user_login_activities.user_id', 'SELECT count(*) AS cnt FROM public.user_login_activities WHERE user_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_login_activities', 'role', 'BLOCKER', 'NULL rows in mandatory user_login_activities.role', 'SELECT count(*) AS cnt FROM public.user_login_activities WHERE role IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_login_activities', 'login_time', 'BLOCKER', 'NULL rows in mandatory user_login_activities.login_time', 'SELECT count(*) AS cnt FROM public.user_login_activities WHERE login_time IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_login_activities', 'status', 'BLOCKER', 'NULL rows in mandatory user_login_activities.status', 'SELECT count(*) AS cnt FROM public.user_login_activities WHERE status IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_login_activities', 'created_at', 'BLOCKER', 'NULL rows in mandatory user_login_activities.created_at', 'SELECT count(*) AS cnt FROM public.user_login_activities WHERE created_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'password_reset_tokens', 'id', 'BLOCKER', 'NULL rows in mandatory password_reset_tokens.id', 'SELECT count(*) AS cnt FROM public.password_reset_tokens WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'password_reset_tokens', 'user_id', 'BLOCKER', 'NULL rows in mandatory password_reset_tokens.user_id', 'SELECT count(*) AS cnt FROM public.password_reset_tokens WHERE user_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'password_reset_tokens', 'token', 'BLOCKER', 'NULL rows in mandatory password_reset_tokens.token', 'SELECT count(*) AS cnt FROM public.password_reset_tokens WHERE token IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'password_reset_tokens', 'expiry_date', 'BLOCKER', 'NULL rows in mandatory password_reset_tokens.expiry_date', 'SELECT count(*) AS cnt FROM public.password_reset_tokens WHERE expiry_date IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'password_reset_tokens', 'used', 'BLOCKER', 'NULL rows in mandatory password_reset_tokens.used', 'SELECT count(*) AS cnt FROM public.password_reset_tokens WHERE used IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'password_reset_tokens', 'created_at', 'BLOCKER', 'NULL rows in mandatory password_reset_tokens.created_at', 'SELECT count(*) AS cnt FROM public.password_reset_tokens WHERE created_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'id', 'BLOCKER', 'NULL rows in mandatory user_reports.id', 'SELECT count(*) AS cnt FROM public.user_reports WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'user_id', 'BLOCKER', 'NULL rows in mandatory user_reports.user_id', 'SELECT count(*) AS cnt FROM public.user_reports WHERE user_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'category', 'BLOCKER', 'NULL rows in mandatory user_reports.category', 'SELECT count(*) AS cnt FROM public.user_reports WHERE category IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'title', 'BLOCKER', 'NULL rows in mandatory user_reports.title', 'SELECT count(*) AS cnt FROM public.user_reports WHERE title IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'description', 'BLOCKER', 'NULL rows in mandatory user_reports.description', 'SELECT count(*) AS cnt FROM public.user_reports WHERE description IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'status', 'BLOCKER', 'NULL rows in mandatory user_reports.status', 'SELECT count(*) AS cnt FROM public.user_reports WHERE status IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'created_at', 'BLOCKER', 'NULL rows in mandatory user_reports.created_at', 'SELECT count(*) AS cnt FROM public.user_reports WHERE created_at IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'user_reports', 'updated_at', 'BLOCKER', 'NULL rows in mandatory user_reports.updated_at', 'SELECT count(*) AS cnt FROM public.user_reports WHERE updated_at IS NULL'),

        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'id', 'BLOCKER', 'NULL rows in mandatory disease_detections.id', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'user_id', 'BLOCKER', 'NULL rows in mandatory disease_detections.user_id', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE user_id IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'crop_name', 'BLOCKER', 'NULL rows in mandatory disease_detections.crop_name', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE crop_name IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'image_file_name', 'BLOCKER', 'NULL rows in mandatory disease_detections.image_file_name', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE image_file_name IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'image_path', 'BLOCKER', 'NULL rows in mandatory disease_detections.image_path', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE image_path IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'disease_name', 'BLOCKER', 'NULL rows in mandatory disease_detections.disease_name', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE disease_name IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'severity', 'BLOCKER', 'NULL rows in mandatory disease_detections.severity', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE severity IS NULL'),
        ('NULL_IN_MANDATORY_COLUMN', 'disease_detections', 'detected_at', 'BLOCKER', 'NULL rows in mandatory disease_detections.detected_at', 'SELECT count(*) AS cnt FROM public.disease_detections WHERE detected_at IS NULL'),

        -- 2B. Duplicate checks before UNIQUE constraints
        ('DUPLICATE_UNIQUE', 'users', 'supabase_auth_user_id', 'BLOCKER',
         'Duplicate non-null values in users.supabase_auth_user_id block uk_users_supabase_auth_user_id',
         'SELECT count(*) AS cnt FROM (SELECT 1 FROM public.users WHERE supabase_auth_user_id IS NOT NULL GROUP BY supabase_auth_user_id HAVING count(*) > 1) d'),
        ('DUPLICATE_UNIQUE', 'users', 'mobile_number', 'BLOCKER',
         'Duplicate non-null values in users.mobile_number block uk_users_mobile_number',
         'SELECT count(*) AS cnt FROM (SELECT 1 FROM public.users WHERE mobile_number IS NOT NULL GROUP BY mobile_number HAVING count(*) > 1) d'),
        ('DUPLICATE_UNIQUE', 'users', 'email', 'BLOCKER',
         'Duplicate non-null values in users.email block uk_users_email',
         'SELECT count(*) AS cnt FROM (SELECT 1 FROM public.users WHERE email IS NOT NULL GROUP BY email HAVING count(*) > 1) d'),
        ('DUPLICATE_UNIQUE', 'farmer_profiles', 'user_id', 'BLOCKER',
         'Duplicate user_id rows in farmer_profiles block uk_farmer_profiles_user_id',
         'SELECT count(*) AS cnt FROM (SELECT 1 FROM public.farmer_profiles WHERE user_id IS NOT NULL GROUP BY user_id HAVING count(*) > 1) d'),
        ('DUPLICATE_UNIQUE', 'password_reset_tokens', 'token', 'BLOCKER',
         'Duplicate token rows in password_reset_tokens block uk_password_reset_tokens_token',
         'SELECT count(*) AS cnt FROM (SELECT 1 FROM public.password_reset_tokens WHERE token IS NOT NULL GROUP BY token HAVING count(*) > 1) d'),

        -- 2C. String length > target VARCHAR(N) (silent truncation guard)
        ('VARCHAR_LENGTH_EXCEEDED', 'users', 'preferred_language', 'WARN_OR_BLOCKER',
         'Values longer than 10 chars in users.preferred_language',
         'SELECT count(*) AS cnt FROM public.users WHERE preferred_language IS NOT NULL AND char_length(preferred_language::text) > 10'),
        ('VARCHAR_LENGTH_EXCEEDED', 'users', 'role', 'WARN_OR_BLOCKER',
         'Values longer than 20 chars in users.role',
         'SELECT count(*) AS cnt FROM public.users WHERE role IS NOT NULL AND char_length(role::text) > 20'),
        ('VARCHAR_LENGTH_EXCEEDED', 'verified_agriculture_content', 'language', 'WARN_OR_BLOCKER',
         'Values longer than 10 chars in verified_agriculture_content.language',
         'SELECT count(*) AS cnt FROM public.verified_agriculture_content WHERE language IS NOT NULL AND char_length(language::text) > 10'),
        ('VARCHAR_LENGTH_EXCEEDED', 'chat_sessions', 'language', 'WARN_OR_BLOCKER',
         'Values longer than 10 chars in chat_sessions.language',
         'SELECT count(*) AS cnt FROM public.chat_sessions WHERE language IS NOT NULL AND char_length(language::text) > 10'),
        ('VARCHAR_LENGTH_EXCEEDED', 'chat_messages', 'sender', 'WARN_OR_BLOCKER',
         'Values longer than 10 chars in chat_messages.sender',
         'SELECT count(*) AS cnt FROM public.chat_messages WHERE sender IS NOT NULL AND char_length(sender::text) > 10'),
        ('VARCHAR_LENGTH_EXCEEDED', 'chat_messages', 'language', 'WARN_OR_BLOCKER',
         'Values longer than 10 chars in chat_messages.language',
         'SELECT count(*) AS cnt FROM public.chat_messages WHERE language IS NOT NULL AND char_length(language::text) > 10'),
        ('VARCHAR_LENGTH_EXCEEDED', 'user_login_activities', 'role', 'WARN_OR_BLOCKER',
         'Values longer than 20 chars in user_login_activities.role',
         'SELECT count(*) AS cnt FROM public.user_login_activities WHERE role IS NOT NULL AND char_length(role::text) > 20'),
        ('VARCHAR_LENGTH_EXCEEDED', 'user_login_activities', 'status', 'WARN_OR_BLOCKER',
         'Values longer than 20 chars in user_login_activities.status',
         'SELECT count(*) AS cnt FROM public.user_login_activities WHERE status IS NOT NULL AND char_length(status::text) > 20'),
        ('VARCHAR_LENGTH_EXCEEDED', 'user_reports', 'category', 'WARN_OR_BLOCKER',
         'Values longer than 40 chars in user_reports.category',
         'SELECT count(*) AS cnt FROM public.user_reports WHERE category IS NOT NULL AND char_length(category::text) > 40'),
        ('VARCHAR_LENGTH_EXCEEDED', 'user_reports', 'status', 'WARN_OR_BLOCKER',
         'Values longer than 20 chars in user_reports.status',
         'SELECT count(*) AS cnt FROM public.user_reports WHERE status IS NOT NULL AND char_length(status::text) > 20'),

        -- 2D. Numeric overflow / silent rounding risk on farmer_profiles.land_size_acres
        ('NUMERIC_OVERFLOW_RISK', 'farmer_profiles', 'land_size_acres', 'BLOCKER',
         'Rows with abs(land_size_acres) >= 1000 overflow NUMERIC(5,2)',
         'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE land_size_acres IS NOT NULL AND abs(land_size_acres::numeric) >= 1000'),
        ('NUMERIC_ROUNDING_RISK', 'farmer_profiles', 'land_size_acres', 'WARN',
         'Rows with >2 decimal places in land_size_acres (blocked if non-numeric conversion needed)',
         'SELECT count(*) AS cnt FROM public.farmer_profiles WHERE land_size_acres IS NOT NULL AND land_size_acres::numeric <> round(land_size_acres::numeric, 2)'),

        -- 2E. Orphan Foreign-Key reference checks
        ('ORPHAN_FK', 'farmer_profiles', 'user_id', 'WARN',
         'farmer_profiles.user_id missing from public.users(id)',
         'SELECT count(*) AS cnt FROM public.farmer_profiles fp WHERE fp.user_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.users u WHERE u.id = fp.user_id)'),
        ('ORPHAN_FK', 'verified_agriculture_content', 'crop_id', 'WARN',
         'verified_agriculture_content.crop_id missing from public.crops(id)',
         'SELECT count(*) AS cnt FROM public.verified_agriculture_content vac WHERE vac.crop_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.crops c WHERE c.id = vac.crop_id)'),
        ('ORPHAN_FK', 'verified_agriculture_content', 'author_admin_id', 'WARN',
         'verified_agriculture_content.author_admin_id missing from public.users(id)',
         'SELECT count(*) AS cnt FROM public.verified_agriculture_content vac WHERE vac.author_admin_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.users u WHERE u.id = vac.author_admin_id)'),
        ('ORPHAN_FK', 'chat_sessions', 'user_id', 'WARN',
         'chat_sessions.user_id missing from public.users(id)',
         'SELECT count(*) AS cnt FROM public.chat_sessions cs WHERE cs.user_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.users u WHERE u.id = cs.user_id)'),
        ('ORPHAN_FK', 'chat_messages', 'session_id', 'WARN',
         'chat_messages.session_id missing from public.chat_sessions(id)',
         'SELECT count(*) AS cnt FROM public.chat_messages cm WHERE cm.session_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.chat_sessions cs WHERE cs.id = cm.session_id)'),
        ('ORPHAN_FK', 'user_login_activities', 'user_id', 'WARN',
         'user_login_activities.user_id missing from public.users(id)',
         'SELECT count(*) AS cnt FROM public.user_login_activities la WHERE la.user_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.users u WHERE u.id = la.user_id)'),
        ('ORPHAN_FK', 'password_reset_tokens', 'user_id', 'WARN',
         'password_reset_tokens.user_id missing from public.users(id)',
         'SELECT count(*) AS cnt FROM public.password_reset_tokens prt WHERE prt.user_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.users u WHERE u.id = prt.user_id)'),
        ('ORPHAN_FK', 'user_reports', 'user_id', 'WARN',
         'user_reports.user_id missing from public.users(id)',
         'SELECT count(*) AS cnt FROM public.user_reports ur WHERE ur.user_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.users u WHERE u.id = ur.user_id)'),
        ('ORPHAN_FK', 'disease_detections', 'user_id', 'WARN',
         'disease_detections.user_id missing from public.users(id)',
         'SELECT count(*) AS cnt FROM public.disease_detections dd WHERE dd.user_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM public.users u WHERE u.id = dd.user_id)')
)
SELECT
    dc.check_type,
    dc.table_name,
    dc.column_name,
    dc.severity,
    dc.description,
    (xpath('/row/cnt/text()', query_to_xml(dc.sql_count_query, false, true, '')))[1]::text::bigint AS issue_count
FROM data_checks dc
WHERE EXISTS (
    SELECT 1
      FROM information_schema.columns col
     WHERE col.table_schema = 'public'
       AND col.table_name = dc.table_name
       AND col.column_name = dc.column_name
)
  AND (
    dc.check_type <> 'ORPHAN_FK'
    OR (
      (dc.table_name = 'farmer_profiles' AND to_regclass('public.users') IS NOT NULL)
      OR (dc.table_name = 'verified_agriculture_content' AND dc.column_name = 'crop_id' AND to_regclass('public.crops') IS NOT NULL)
      OR (dc.table_name = 'verified_agriculture_content' AND dc.column_name = 'author_admin_id' AND to_regclass('public.users') IS NOT NULL)
      OR (dc.table_name = 'chat_sessions' AND to_regclass('public.users') IS NOT NULL)
      OR (dc.table_name = 'chat_messages' AND to_regclass('public.chat_sessions') IS NOT NULL)
      OR (dc.table_name IN ('user_login_activities', 'password_reset_tokens', 'user_reports', 'disease_detections') AND to_regclass('public.users') IS NOT NULL)
    )
  )
ORDER BY issue_count DESC, dc.check_type, dc.table_name, dc.column_name;

-- -----------------------------------------------------------------------------
-- PART 3: Expected Foreign Key Verification (Source Column, Referenced Table,
--         Referenced Column & ON DELETE Action)
-- -----------------------------------------------------------------------------
WITH expected_fks(table_name, column_name, ref_table, ref_column, expected_del_code, expected_del_action) AS (
    VALUES
        ('farmer_profiles', 'user_id', 'users', 'id', 'c', 'CASCADE'),
        ('verified_agriculture_content', 'crop_id', 'crops', 'id', 'n', 'SET NULL'),
        ('verified_agriculture_content', 'author_admin_id', 'users', 'id', 'a', 'NO ACTION'),
        ('chat_sessions', 'user_id', 'users', 'id', 'c', 'CASCADE'),
        ('chat_messages', 'session_id', 'chat_sessions', 'id', 'c', 'CASCADE'),
        ('user_login_activities', 'user_id', 'users', 'id', 'c', 'CASCADE'),
        ('password_reset_tokens', 'user_id', 'users', 'id', 'c', 'CASCADE'),
        ('user_reports', 'user_id', 'users', 'id', 'c', 'CASCADE'),
        ('disease_detections', 'user_id', 'users', 'id', 'c', 'CASCADE')
),
actual_fks AS (
    SELECT
        src_tbl.relname AS table_name,
        src_att.attname AS column_name,
        ref_tbl.relname AS ref_table,
        ref_att.attname AS ref_column,
        con.conname AS constraint_name,
        con.confdeltype::text AS actual_del_code,
        CASE con.confdeltype
            WHEN 'a' THEN 'NO ACTION'
            WHEN 'r' THEN 'RESTRICT'
            WHEN 'c' THEN 'CASCADE'
            WHEN 'n' THEN 'SET NULL'
            WHEN 'd' THEN 'SET DEFAULT'
            ELSE con.confdeltype::text
        END AS actual_del_action
    FROM pg_constraint con
    JOIN pg_class src_tbl ON src_tbl.oid = con.conrelid
    JOIN pg_namespace src_ns ON src_ns.oid = src_tbl.relnamespace
    JOIN pg_attribute src_att ON src_att.attrelid = src_tbl.oid AND src_att.attnum = con.conkey[1]
    JOIN pg_class ref_tbl ON ref_tbl.oid = con.confrelid
    JOIN pg_namespace ref_ns ON ref_ns.oid = ref_tbl.relnamespace
    JOIN pg_attribute ref_att ON ref_att.attrelid = ref_tbl.oid AND ref_att.attnum = con.confkey[1]
    WHERE con.contype = 'f'
      AND src_ns.nspname = 'public'
      AND ref_ns.nspname = 'public'
      AND array_length(con.conkey, 1) = 1
      AND array_length(con.confkey, 1) = 1
)
SELECT
    ef.table_name,
    ef.column_name,
    ef.ref_table AS expected_ref_table,
    ef.ref_column AS expected_ref_column,
    ef.expected_del_action,
    af.constraint_name,
    af.actual_del_action,
    CASE
        WHEN to_regclass('public.' || ef.table_name) IS NULL THEN 'TABLE_NOT_CREATED_YET (will be created with FK)'
        WHEN af.constraint_name IS NULL THEN 'MISSING_OR_TARGET_MISMATCH_FK'
        WHEN af.actual_del_code <> ef.expected_del_code THEN 'DELETE_ACTION_MISMATCH'
        ELSE 'OK'
    END AS fk_status
FROM expected_fks ef
LEFT JOIN actual_fks af
       ON af.table_name = ef.table_name
      AND af.column_name = ef.column_name
      AND af.ref_table = ef.ref_table
      AND af.ref_column = ef.ref_column
ORDER BY ef.table_name, ef.column_name;

-- -----------------------------------------------------------------------------
-- PART 4: Identity / Serial Sequence Lag Check
-- -----------------------------------------------------------------------------
WITH seq_targets(table_name) AS (
    VALUES
        ('users'), ('farmer_profiles'), ('crops'), ('verified_agriculture_content'),
        ('chat_sessions'), ('chat_messages'), ('user_login_activities'),
        ('password_reset_tokens'), ('user_reports'), ('disease_detections')
)
SELECT
    st.table_name,
    pg_get_serial_sequence('public.' || st.table_name, 'id') AS sequence_name,
    ps.last_value AS sequence_last_value,
    (xpath('/row/mx/text()', query_to_xml(format('SELECT coalesce(max(id), 0) AS mx FROM public.%I', st.table_name), false, true, '')))[1]::text::bigint AS max_table_id,
    CASE
        WHEN pg_get_serial_sequence('public.' || st.table_name, 'id') IS NULL THEN 'NO_SERIAL_SEQUENCE'
        WHEN ps.last_value IS NULL AND (xpath('/row/mx/text()', query_to_xml(format('SELECT coalesce(max(id), 0) AS mx FROM public.%I', st.table_name), false, true, '')))[1]::text::bigint > 0 THEN 'SEQUENCE_BEHIND_NEEDS_SYNC'
        WHEN ps.last_value < (xpath('/row/mx/text()', query_to_xml(format('SELECT coalesce(max(id), 0) AS mx FROM public.%I', st.table_name), false, true, '')))[1]::text::bigint THEN 'SEQUENCE_BEHIND_NEEDS_SYNC'
        ELSE 'OK'
    END AS sequence_status
FROM seq_targets st
LEFT JOIN pg_class sc
       ON sc.oid = pg_get_serial_sequence('public.' || st.table_name, 'id')::regclass
LEFT JOIN pg_namespace sn
       ON sn.oid = sc.relnamespace
LEFT JOIN pg_sequences ps
       ON ps.schemaname = sn.nspname
      AND ps.sequencename = sc.relname
WHERE to_regclass('public.' || st.table_name) IS NOT NULL
ORDER BY st.table_name;

-- -----------------------------------------------------------------------------
-- PART 5: Unique Constraints & Candidate Redundant Index Verification
-- -----------------------------------------------------------------------------
WITH unique_targets(table_name, column_name, constraint_name) AS (
    VALUES
        ('users', 'supabase_auth_user_id', 'uk_users_supabase_auth_user_id'),
        ('users', 'mobile_number', 'uk_users_mobile_number'),
        ('users', 'email', 'uk_users_email'),
        ('farmer_profiles', 'user_id', 'uk_farmer_profiles_user_id'),
        ('password_reset_tokens', 'token', 'uk_password_reset_tokens_token')
)
SELECT
    ut.table_name,
    ut.column_name,
    ut.constraint_name,
    EXISTS (
        SELECT 1
          FROM pg_class tbl
          JOIN pg_namespace ns ON ns.oid = tbl.relnamespace
          JOIN pg_index idx ON idx.indrelid = tbl.oid
          JOIN pg_class ic ON ic.oid = idx.indexrelid
          JOIN pg_am am ON am.oid = ic.relam
          JOIN pg_attribute att ON att.attrelid = tbl.oid AND idx.indkey[0] = att.attnum
         WHERE ns.nspname = 'public'
           AND tbl.relname = ut.table_name
           AND idx.indisunique = true
           AND idx.indisvalid = true
           AND idx.indisready = true
           AND idx.indnkeyatts = 1
           AND idx.indpred IS NULL
           AND idx.indexprs IS NULL
           AND am.amname = 'btree'
           AND NOT att.attisdropped
           AND att.attname = ut.column_name
    ) AS valid_unique_index_exists,
    EXISTS (
        SELECT 1
          FROM pg_constraint con
          JOIN pg_namespace ns ON ns.oid = con.connamespace
         WHERE ns.nspname = 'public'
           AND con.conname = ut.constraint_name
    ) AS constraint_name_already_exists
FROM unique_targets ut
WHERE to_regclass('public.' || ut.table_name) IS NOT NULL
ORDER BY ut.table_name, ut.column_name;

WITH redundant_targets(table_name, column_name, index_name) AS (
    VALUES
        ('users', 'mobile_number', 'idx_users_mobile'),
        ('users', 'email', 'idx_users_email'),
        ('password_reset_tokens', 'token', 'idx_pwd_reset_token')
)
SELECT
    rt.table_name,
    rt.column_name,
    rt.index_name,
    c.oid IS NOT NULL AS index_exists_in_public,
    COALESCE((r_tbl.relname = rt.table_name AND r_att.attname = rt.column_name AND r_idx.indnkeyatts = 1 AND r_idx.indnatts = 1 AND r_idx.indpred IS NULL AND r_idx.indexprs IS NULL AND r_am.amname = 'btree'), false) AS matches_exact_table_col_btree,
    EXISTS (SELECT 1 FROM pg_constraint con WHERE con.conindid = c.oid) AS backed_by_constraint
FROM redundant_targets rt
LEFT JOIN pg_class c
       ON c.relname = rt.index_name
      AND c.relkind = 'i'
      AND c.relnamespace = (SELECT oid FROM pg_namespace WHERE nspname = 'public')
LEFT JOIN pg_am r_am ON r_am.oid = c.relam
LEFT JOIN pg_index r_idx ON r_idx.indexrelid = c.oid
LEFT JOIN pg_class r_tbl ON r_tbl.oid = r_idx.indrelid
LEFT JOIN pg_attribute r_att ON r_att.attrelid = r_tbl.oid AND r_idx.indkey[0] = r_att.attnum
ORDER BY rt.table_name, rt.index_name;

-- -----------------------------------------------------------------------------
-- PART 6: Effective & Direct Table Privileges (PUBLIC, anon, authenticated,
--         service_role), Table Ownership, RLS & Conflicting Policy Detection
-- -----------------------------------------------------------------------------
WITH app_tables(table_name, table_classification) AS (
    VALUES
        ('users', 'PRIVATE'),
        ('farmer_profiles', 'PRIVATE'),
        ('crops', 'PUBLIC_READ_ONLY'),
        ('verified_agriculture_content', 'PUBLIC_READ_PUBLISHED_ONLY'),
        ('chat_sessions', 'PRIVATE'),
        ('chat_messages', 'PRIVATE'),
        ('user_login_activities', 'PRIVATE'),
        ('password_reset_tokens', 'PRIVATE'),
        ('user_reports', 'PRIVATE'),
        ('disease_detections', 'PRIVATE')
),
acl_rows AS (
    SELECT
        c.oid AS table_oid,
        CASE
            WHEN a.grantee = 0 THEN 'PUBLIC'
            ELSE r.rolname
        END AS grantee_role,
        a.privilege_type
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    CROSS JOIN LATERAL aclexplode(COALESCE(c.relacl, acldefault('r', c.relowner))) a
    LEFT JOIN pg_roles r ON r.oid = a.grantee
    WHERE n.nspname = 'public'
      AND c.relkind = 'r'
      AND c.relname IN (SELECT table_name FROM app_tables)
      AND (a.grantee = 0 OR r.rolname IN ('anon', 'authenticated', 'service_role'))
),
effective_privs AS (
    SELECT
        c.oid AS table_oid,
        tbl_cfg.table_name,
        tbl_cfg.table_classification,
        pg_get_userbyid(c.relowner) AS table_owner,
        c.relrowsecurity AS rls_enabled,
        c.relforcerowsecurity AS force_rls,
        NULLIF(CONCAT_WS(', ',
            CASE WHEN has_table_privilege('public', c.oid, 'SELECT') THEN 'SELECT' END,
            CASE WHEN has_table_privilege('public', c.oid, 'INSERT') THEN 'INSERT' END,
            CASE WHEN has_table_privilege('public', c.oid, 'UPDATE') THEN 'UPDATE' END,
            CASE WHEN has_table_privilege('public', c.oid, 'DELETE') THEN 'DELETE' END,
            CASE WHEN has_table_privilege('public', c.oid, 'TRUNCATE') THEN 'TRUNCATE' END,
            CASE WHEN has_table_privilege('public', c.oid, 'REFERENCES') THEN 'REFERENCES' END,
            CASE WHEN has_table_privilege('public', c.oid, 'TRIGGER') THEN 'TRIGGER' END,
            CASE WHEN current_setting('server_version_num')::int >= 170000 THEN
                CASE WHEN has_table_privilege('public', c.oid, 'MAINTAIN') THEN 'MAINTAIN' END
            END
        ), '') AS effective_public_privileges,
        CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
            NULLIF(CONCAT_WS(', ',
                CASE WHEN has_table_privilege('anon', c.oid, 'SELECT') THEN 'SELECT' END,
                CASE WHEN has_table_privilege('anon', c.oid, 'INSERT') THEN 'INSERT' END,
                CASE WHEN has_table_privilege('anon', c.oid, 'UPDATE') THEN 'UPDATE' END,
                CASE WHEN has_table_privilege('anon', c.oid, 'DELETE') THEN 'DELETE' END,
                CASE WHEN has_table_privilege('anon', c.oid, 'TRUNCATE') THEN 'TRUNCATE' END,
                CASE WHEN has_table_privilege('anon', c.oid, 'REFERENCES') THEN 'REFERENCES' END,
                CASE WHEN has_table_privilege('anon', c.oid, 'TRIGGER') THEN 'TRIGGER' END,
                CASE WHEN current_setting('server_version_num')::int >= 170000 THEN
                    CASE WHEN has_table_privilege('anon', c.oid, 'MAINTAIN') THEN 'MAINTAIN' END
                END
            ), '')
        ELSE 'ROLE_ABSENT' END AS effective_anon_privileges,
        CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
            NULLIF(CONCAT_WS(', ',
                CASE WHEN has_table_privilege('authenticated', c.oid, 'SELECT') THEN 'SELECT' END,
                CASE WHEN has_table_privilege('authenticated', c.oid, 'INSERT') THEN 'INSERT' END,
                CASE WHEN has_table_privilege('authenticated', c.oid, 'UPDATE') THEN 'UPDATE' END,
                CASE WHEN has_table_privilege('authenticated', c.oid, 'DELETE') THEN 'DELETE' END,
                CASE WHEN has_table_privilege('authenticated', c.oid, 'TRUNCATE') THEN 'TRUNCATE' END,
                CASE WHEN has_table_privilege('authenticated', c.oid, 'REFERENCES') THEN 'REFERENCES' END,
                CASE WHEN has_table_privilege('authenticated', c.oid, 'TRIGGER') THEN 'TRIGGER' END,
                CASE WHEN current_setting('server_version_num')::int >= 170000 THEN
                    CASE WHEN has_table_privilege('authenticated', c.oid, 'MAINTAIN') THEN 'MAINTAIN' END
                END
            ), '')
        ELSE 'ROLE_ABSENT' END AS effective_authenticated_privileges,
        CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'service_role') THEN
            NULLIF(CONCAT_WS(', ',
                CASE WHEN has_table_privilege('service_role', c.oid, 'SELECT') THEN 'SELECT' END,
                CASE WHEN has_table_privilege('service_role', c.oid, 'INSERT') THEN 'INSERT' END,
                CASE WHEN has_table_privilege('service_role', c.oid, 'UPDATE') THEN 'UPDATE' END,
                CASE WHEN has_table_privilege('service_role', c.oid, 'DELETE') THEN 'DELETE' END,
                CASE WHEN has_table_privilege('service_role', c.oid, 'TRUNCATE') THEN 'TRUNCATE' END,
                CASE WHEN has_table_privilege('service_role', c.oid, 'REFERENCES') THEN 'REFERENCES' END,
                CASE WHEN has_table_privilege('service_role', c.oid, 'TRIGGER') THEN 'TRIGGER' END,
                CASE WHEN current_setting('server_version_num')::int >= 170000 THEN
                    CASE WHEN has_table_privilege('service_role', c.oid, 'MAINTAIN') THEN 'MAINTAIN' END
                END
            ), '')
        ELSE 'ROLE_ABSENT' END AS effective_service_role_privileges
    FROM app_tables tbl_cfg
    JOIN pg_class c ON c.relname = tbl_cfg.table_name AND c.relkind = 'r'
    JOIN pg_namespace n ON n.oid = c.relnamespace AND n.nspname = 'public'
)
SELECT
    ep.table_name,
    ep.table_owner,
    ep.table_classification,
    ep.rls_enabled,
    ep.force_rls,
    COALESCE(ep.effective_public_privileges, 'NONE') AS effective_public_privileges,
    COALESCE(ep.effective_anon_privileges, 'NONE') AS effective_anon_privileges,
    COALESCE(ep.effective_authenticated_privileges, 'NONE') AS effective_authenticated_privileges,
    COALESCE(ep.effective_service_role_privileges, 'NONE') AS effective_service_role_privileges,
    COALESCE((SELECT string_agg(ar.privilege_type, ', ' ORDER BY ar.privilege_type) FROM acl_rows ar WHERE ar.table_oid = ep.table_oid AND ar.grantee_role = 'anon'), 'NONE') AS direct_acl_anon,
    COALESCE((SELECT string_agg(ar.privilege_type, ', ' ORDER BY ar.privilege_type) FROM acl_rows ar WHERE ar.table_oid = ep.table_oid AND ar.grantee_role = 'authenticated'), 'NONE') AS direct_acl_authenticated,
    CASE
        WHEN NOT ep.rls_enabled THEN 'RLS_DISABLED'
        WHEN ep.effective_public_privileges IS NOT NULL THEN 'EXCESSIVE_PUBLIC_PRIVILEGES'
        WHEN ep.table_classification = 'PRIVATE' AND (
            (ep.effective_anon_privileges IS NOT NULL AND ep.effective_anon_privileges <> 'ROLE_ABSENT')
            OR (ep.effective_authenticated_privileges IS NOT NULL AND ep.effective_authenticated_privileges <> 'ROLE_ABSENT')
        ) THEN 'EXCESSIVE_CLIENT_PRIVILEGES_ON_PRIVATE_TABLE'
        WHEN ep.table_classification IN ('PUBLIC_READ_ONLY', 'PUBLIC_READ_PUBLISHED_ONLY') AND (
            (ep.effective_anon_privileges IS NOT NULL AND ep.effective_anon_privileges NOT IN ('SELECT', 'ROLE_ABSENT'))
            OR (ep.effective_authenticated_privileges IS NOT NULL AND ep.effective_authenticated_privileges NOT IN ('SELECT', 'ROLE_ABSENT'))
        ) THEN 'EXCESSIVE_WRITE_OR_DDL_PRIVILEGES_ON_CATALOG_TABLE'
        ELSE 'OK'
    END AS privilege_audit_status,
    (
        SELECT string_agg(pol.policyname || ' [' || pol.permissive || ' ' || pol.cmd || ' TO ' || array_to_string(pol.roles, ',') || ']', '; ' ORDER BY pol.policyname)
          FROM pg_policies pol
         WHERE pol.schemaname = 'public'
           AND pol.tablename = ep.table_name
           AND (
             (ep.table_classification = 'PRIVATE' AND pol.permissive = 'PERMISSIVE' AND pol.roles && ARRAY['public', 'anon', 'authenticated']::name[])
             OR (ep.table_classification = 'PUBLIC_READ_PUBLISHED_ONLY' AND pol.permissive = 'PERMISSIVE' AND pol.roles && ARRAY['public', 'anon', 'authenticated']::name[] AND (pol.policyname <> 'verified_content_public_read' OR pol.cmd <> 'SELECT' OR COALESCE(pol.qual, '') !~* 'is_published'))
             OR (ep.table_classification = 'PUBLIC_READ_ONLY' AND pol.permissive = 'PERMISSIVE' AND pol.roles && ARRAY['public', 'anon', 'authenticated']::name[] AND (pol.cmd <> 'SELECT' OR pol.policyname <> 'crops_public_read'))
           )
    ) AS conflicting_permissive_policies
FROM effective_privs ep
ORDER BY ep.table_name;

-- -----------------------------------------------------------------------------
-- PART 7: Default Privileges Inspection (pg_default_acl for Creator Roles)
-- Reports default table/sequence grants inherited by future objects in public.
-- -----------------------------------------------------------------------------
SELECT
    pg_get_userbyid(d.defaclrole) AS creator_role,
    COALESCE(ns.nspname, '<all_schemas>') AS schema_name,
    CASE d.defaclobjtype
        WHEN 'r' THEN 'TABLES'
        WHEN 'S' THEN 'SEQUENCES'
        WHEN 'f' THEN 'FUNCTIONS'
        WHEN 'T' THEN 'TYPES'
        ELSE d.defaclobjtype::text
    END AS object_type,
    CASE
        WHEN a.grantee = 0 THEN 'PUBLIC'
        ELSE r.rolname
    END AS grantee_role,
    string_agg(a.privilege_type, ', ' ORDER BY a.privilege_type) AS default_privileges,
    pg_has_role(current_user, d.defaclrole, 'MEMBER') AS current_user_can_alter,
    CASE
        WHEN (a.grantee = 0 OR r.rolname IN ('anon', 'authenticated')) THEN 'EXCESSIVE_DEFAULT_CLIENT_PRIVILEGES'
        ELSE 'OK'
    END AS default_acl_status
FROM pg_default_acl d
LEFT JOIN pg_namespace ns ON ns.oid = d.defaclnamespace
CROSS JOIN LATERAL aclexplode(d.defaclacl) a
LEFT JOIN pg_roles r ON r.oid = a.grantee
WHERE (ns.nspname = 'public' OR d.defaclnamespace = 0)
  AND d.defaclobjtype IN ('r', 'S')
GROUP BY d.defaclrole, ns.nspname, d.defaclobjtype, a.grantee, r.rolname
ORDER BY creator_role, object_type, grantee_role;
