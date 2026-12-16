package com.smartkrishisahayak.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PostgresMigrationConfigTest {

    @Test
    @DisplayName("PostgreSQL JDBC driver is present and legacy MySQL driver is removed from classpath")
    void testPostgresDriverPresentAndMysqlRemoved() {
        assertDoesNotThrow(() -> Class.forName("org.postgresql.Driver"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.mysql.cj.jdbc.Driver"));
    }

    @Test
    @DisplayName("Runtime YAML configurations target Supabase PostgreSQL without MySQL or destructive ddl-auto")
    void testApplicationYamlConfigsUsePostgresOnly() throws Exception {
        for (String file : List.of(
                "src/main/resources/application.yml",
                "src/main/resources/application-prod.yml",
                "src/main/resources/application-local.yml")) {
            String content = Files.readString(Path.of(file));
            assertTrue(content.contains("org.postgresql.Driver"), file + " must use PostgreSQL driver");
            assertTrue(content.contains("PostgreSQLDialect"), file + " must use PostgreSQLDialect");
            assertFalse(content.toLowerCase().contains("mysql"), file + " must not contain MySQL references");
            assertFalse(content.contains("create-drop"), file + " must not configure create-drop");
        }
    }

    @Test
    @DisplayName("Supabase SQL migration is non-destructive and enables RLS on all 10 tables")
    void testSupabaseMigrationSafetyAndRls() throws Exception {
        String sql = Files.readString(Path.of("supabase/migrations/20261201_001_schema_sync_and_rls.sql"));
        String executableSql = sql.lines()
                .map(String::trim)
                .filter(line -> !line.startsWith("--"))
                .reduce("", (a, b) -> a + "\n" + b)
                .toUpperCase();

        assertFalse(executableSql.contains("DROP TABLE"));
        assertFalse(executableSql.contains("DROP DATABASE"));
        assertFalse(executableSql.contains("TRUNCATE TABLE"));
        assertFalse(executableSql.contains("TRUNCATE PUBLIC."));

        // Verify no redundant CREATE INDEX duplicates UNIQUE constraints
        assertFalse(executableSql.contains("CREATE UNIQUE INDEX IF NOT EXISTS UK_USERS_MOBILE_NUMBER"));
        assertFalse(executableSql.contains("CREATE INDEX IF NOT EXISTS IDX_USERS_MOBILE"));
        assertFalse(executableSql.contains("CREATE INDEX IF NOT EXISTS IDX_USERS_EMAIL"));
        assertFalse(executableSql.contains("CREATE UNIQUE INDEX IF NOT EXISTS UK_FARMER_PROFILES_USER_ID"));
        assertFalse(executableSql.contains("CREATE UNIQUE INDEX IF NOT EXISTS IDX_PWD_RESET_TOKEN"));

        // Verify non-duplicate performance indexes & strict authenticated/anon revoke
        assertTrue(executableSql.contains("CREATE INDEX IF NOT EXISTS IDX_PWD_RESET_USER_ID"));
        assertTrue(executableSql.contains("CREATE INDEX IF NOT EXISTS IDX_CHAT_SESSIONS_USER"));
        assertTrue(executableSql.contains("CREATE INDEX IF NOT EXISTS IDX_DISEASE_DETECTIONS_USER_ID"));
        assertTrue(executableSql.contains("REVOKE ALL ON TABLE PUBLIC.%I FROM AUTHENTICATED"));
        assertTrue(executableSql.contains("USING (IS_PUBLISHED = TRUE)"));

        // Verify pg_index catalog checks use indnkeyatts=1, indkey[0], valid/ready/non-partial/non-expression B-tree
        assertFalse(executableSql.contains("ARRAY_LENGTH(IDX.INDKEY"));
        assertTrue(executableSql.contains("IDX.INDNKEYATTS = 1"));
        assertTrue(executableSql.contains("IDX.INDKEY[0] = ATT.ATTNUM"));
        assertTrue(executableSql.contains("IDX.INDISVALID = TRUE"));
        assertTrue(executableSql.contains("IDX.INDISREADY = TRUE"));
        assertTrue(executableSql.contains("IDX.INDPRED IS NULL"));
        assertTrue(executableSql.contains("IDX.INDEXPRS IS NULL"));
        assertTrue(executableSql.contains("AM.AMNAME = 'BTREE'"));

        for (String table : List.of(
                "users", "farmer_profiles", "crops", "verified_agriculture_content",
                "chat_sessions", "chat_messages", "user_login_activities",
                "password_reset_tokens", "user_reports", "disease_detections")) {
            assertTrue(sql.contains("ALTER TABLE public." + table + " ENABLE ROW LEVEL SECURITY"),
                    "Missing RLS enable for table " + table);
        }
    }

    @Test
    @DisplayName("Supabase Auth user mapping migration is non-destructive and pom.xml uses OAuth2 Resource Server")
    void testSupabaseAuthMappingMigrationAndPomDependencies() throws Exception {
        String authMigrationSql = Files.readString(Path.of("supabase/migrations/20261216_001_supabase_auth_user_mapping.sql"));
        String executableSql = authMigrationSql.lines()
                .map(String::trim)
                .filter(line -> !line.startsWith("--"))
                .reduce("", (a, b) -> a + "\n" + b)
                .toUpperCase();

        assertFalse(executableSql.contains("DROP TABLE"));
        assertFalse(executableSql.contains("DROP DATABASE"));
        assertFalse(executableSql.contains("DROP COLUMN"));
        assertFalse(executableSql.contains("TRUNCATE"));
        assertTrue(executableSql.contains("ADD COLUMN IF NOT EXISTS SUPABASE_AUTH_USER_ID UUID"));
        assertTrue(executableSql.contains("REFERENCES AUTH.USERS(ID)"));
        assertTrue(executableSql.contains("ALTER COLUMN PASSWORD_HASH DROP NOT NULL"));

        assertTrue(Files.exists(Path.of("supabase/migrations/20261216_002_verify_supabase_auth_mapping.sql")));

        String pom = Files.readString(Path.of("pom.xml"));
        assertTrue(pom.contains("spring-boot-starter-oauth2-resource-server"));
        assertFalse(pom.contains("io.jsonwebtoken"));
    }
}
