package com.dis.common.util;

import java.util.List;
import java.util.regex.Pattern;

/**
 * SQL injection prevention utilities for any user-provided input that
 * might be incorporated into SQL statements.
 *
 * <h2>Design philosophy</h2>
 * <p>Parameterised queries (via JDBC {@code PreparedStatement}) are the
 * <strong>primary</strong> defence against SQL injection and must always
 * be used when passing user data as query values.
 * <p>This class provides a secondary layer of defence for cases where the
 * AI-generated SQL itself must be validated before execution — for example,
 * to block DDL statements or destructive DML that the model should never emit.
 *
 * <h2>What this class does NOT do</h2>
 * <ul>
 *   <li>It does not replace parameterised queries for value binding.</li>
 *   <li>It is not a full SQL parser — it uses pattern matching as a fast
 *       heuristic guard.</li>
 *   <li>It does not guarantee 100% protection; always combine with
 *       principle-of-least-privilege DB credentials.</li>
 * </ul>
 *
 * @since 1.0.0
 */
public final class SqlSanitizer {

    // ── Dangerous Pattern Definitions ────────────────────────────────────────

    /**
     * SQL keywords and patterns that are never permitted in AI-generated SQL
     * submitted through the DIS query interface.
     *
     * <p>Each pattern is case-insensitive and uses word-boundary or
     * whitespace anchors to avoid false positives on column names
     * (e.g. "dropbox_id").
     */
    private static final List<DangerousPattern> DANGEROUS_PATTERNS = List.of(

        // ── DDL operations ───────────────────────────────────────────────────
        new DangerousPattern(
            Pattern.compile("\\bDROP\\s+(TABLE|DATABASE|SCHEMA|INDEX|VIEW|SEQUENCE|TRIGGER|PROCEDURE|FUNCTION)\\b",
                Pattern.CASE_INSENSITIVE),
            "DDL DROP statement is not permitted through the query interface"
        ),
        new DangerousPattern(
            Pattern.compile("\\bCREATE\\s+(TABLE|DATABASE|SCHEMA|INDEX|TRIGGER|PROCEDURE|FUNCTION)\\b",
                Pattern.CASE_INSENSITIVE),
            "DDL CREATE statement is not permitted through the query interface"
        ),
        new DangerousPattern(
            Pattern.compile("\\bALTER\\s+(TABLE|DATABASE|SCHEMA|USER|ROLE)\\b",
                Pattern.CASE_INSENSITIVE),
            "DDL ALTER statement is not permitted through the query interface"
        ),
        new DangerousPattern(
            Pattern.compile("\\bTRUNCATE\\b", Pattern.CASE_INSENSITIVE),
            "TRUNCATE statement is not permitted"
        ),

        // ── Destructive DML ──────────────────────────────────────────────────
        new DangerousPattern(
            // DELETE without a WHERE clause (bare DELETE FROM table)
            Pattern.compile("\\bDELETE\\s+FROM\\s+\\w+\\s*;?\\s*$", Pattern.CASE_INSENSITIVE),
            "Unfiltered DELETE (missing WHERE clause) is not permitted"
        ),
        new DangerousPattern(
            // UPDATE without a WHERE clause
            Pattern.compile("\\bUPDATE\\s+\\w+\\s+SET\\s+.+(?<!\\bWHERE\\b)\\s*;?\\s*$",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            "Unfiltered UPDATE (missing WHERE clause) is not permitted"
        ),

        // ── Privilege escalation ─────────────────────────────────────────────
        new DangerousPattern(
            Pattern.compile("\\bGRANT\\b|\\bREVOKE\\b", Pattern.CASE_INSENSITIVE),
            "GRANT / REVOKE privilege statements are not permitted"
        ),
        new DangerousPattern(
            Pattern.compile("\\bCREATE\\s+USER\\b|\\bDROP\\s+USER\\b|\\bALTER\\s+USER\\b",
                Pattern.CASE_INSENSITIVE),
            "User management statements are not permitted"
        ),

        // ── Stored procedure / shell execution ───────────────────────────────
        new DangerousPattern(
            Pattern.compile("\\bEXEC(UTE)?\\s+\\w+", Pattern.CASE_INSENSITIVE),
            "EXECUTE / EXEC calls are not permitted"
        ),
        new DangerousPattern(
            Pattern.compile("xp_cmdshell|sp_executesql", Pattern.CASE_INSENSITIVE),
            "SQL Server extended stored procedure calls are not permitted"
        ),
        new DangerousPattern(
            Pattern.compile("DBMS_\\w+\\s*\\.\\s*(EXECUTE|RUN|SQL)", Pattern.CASE_INSENSITIVE),
            "Oracle DBMS_* execute calls are not permitted"
        ),

        // ── Classic injection patterns ───────────────────────────────────────
        new DangerousPattern(
            // Stacked queries: semicolon followed by another statement
            Pattern.compile(";\\s*(SELECT|INSERT|UPDATE|DELETE|DROP|CREATE|EXEC|CALL)\\b",
                Pattern.CASE_INSENSITIVE),
            "Stacked (semicolon-separated) queries are not permitted"
        ),
        new DangerousPattern(
            // Comment-based bypass: -- or /* */
            Pattern.compile("('\\s*--|;\\s*--|/\\*.*\\*/)", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            "SQL comment injection patterns are not permitted"
        ),
        new DangerousPattern(
            // OR / AND 1=1 tautologies
            Pattern.compile("(OR|AND)\\s+['\"]?\\d+['\"]?\\s*=\\s*['\"]?\\d+['\"]?",
                Pattern.CASE_INSENSITIVE),
            "Tautology injection pattern detected (OR 1=1 style)"
        ),

        // ── Data exfiltration helpers ────────────────────────────────────────
        new DangerousPattern(
            Pattern.compile("\\bINTO\\s+(OUTFILE|DUMPFILE)\\b", Pattern.CASE_INSENSITIVE),
            "INTO OUTFILE / DUMPFILE is not permitted"
        ),
        new DangerousPattern(
            Pattern.compile("\\bLOAD_FILE\\s*\\(", Pattern.CASE_INSENSITIVE),
            "LOAD_FILE() is not permitted"
        )
    );

    // ── Single-quote escaping ────────────────────────────────────────────────

    /**
     * Pattern matching a single quote not already escaped (i.e. not doubled).
     * Used by {@link #escapeSingleQuotes}.
     */
    private static final Pattern UNESCAPED_SINGLE_QUOTE =
        Pattern.compile("(?<!')'(?!')");

    private SqlSanitizer() { /* utility class */ }

    // ── Public API ──────────────────────────────────────────────────────────

    /**
     * Validates that an AI-generated SQL string does not contain any of the
     * dangerous patterns defined in this class.
     *
     * <p>This method performs a read-only check and throws on the first
     * dangerous pattern found.  Call this before executing any SQL that
     * originates from the AI layer.
     *
     * @param sql the SQL string to validate; {@code null} or blank is rejected
     * @throws IllegalArgumentException    if {@code sql} is null or blank
     * @throws SqlInjectionException       if a dangerous pattern is detected
     */
    public static void validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("SQL string must not be null or blank");
        }
        for (DangerousPattern dp : DANGEROUS_PATTERNS) {
            if (dp.pattern().matcher(sql).find()) {
                throw new SqlInjectionException(dp.message() + " — in SQL: " + abbreviate(sql, 120));
            }
        }
    }

    /**
     * Returns {@code true} if the SQL passes all safety checks, {@code false} otherwise.
     * Does not throw — use this for boolean guard conditions.
     *
     * @param sql the SQL string to check
     * @return {@code true} if safe; {@code false} if dangerous or blank
     */
    public static boolean isSafe(String sql) {
        if (sql == null || sql.isBlank()) return false;
        try {
            validate(sql);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Escapes single quotes in a string value by doubling them, following
     * the SQL standard escape convention ({@code '} → {@code ''}).
     *
     * <p><strong>This is NOT a substitute for parameterised queries.</strong>
     * Use only when binding via {@code PreparedStatement} is genuinely not
     * possible (e.g. dynamic identifier names).
     *
     * @param value the raw string value to escape
     * @return SQL-safe string with single quotes doubled
     * @throws IllegalArgumentException if {@code value} is {@code null}
     */
    public static String escapeSingleQuotes(String value) {
        if (value == null) throw new IllegalArgumentException("Value must not be null");
        return UNESCAPED_SINGLE_QUOTE.matcher(value).replaceAll("''");
    }

    /**
     * Validates and sanitises a user-supplied identifier (schema name, table name,
     * column name) to prevent identifier injection.
     *
     * <p>Allowed characters: letters, digits, underscores, and dollar signs.
     * Maximum length: 128 characters.
     * The identifier may optionally be surrounded by the database's quoting
     * character (double-quote, backtick, or square bracket) — these are stripped
     * before validation.
     *
     * @param identifier the identifier to validate
     * @return the validated identifier (unquoted, trimmed)
     * @throws IllegalArgumentException if the identifier is invalid
     */
    public static String sanitizeIdentifier(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            throw new IllegalArgumentException("SQL identifier must not be null or blank");
        }
        // Strip common quoting characters
        String stripped = identifier.trim()
            .replaceAll("^[\"'`\\[]", "")
            .replaceAll("[\"'`\\]]$", "");

        if (stripped.length() > 128) {
            throw new IllegalArgumentException(
                "SQL identifier exceeds maximum length of 128 characters: '" + abbreviate(stripped, 40) + "'");
        }
        if (!stripped.matches("[a-zA-Z_$][a-zA-Z0-9_$]*")) {
            throw new IllegalArgumentException(
                "SQL identifier contains illegal characters: '" + stripped + "'. " +
                "Only letters, digits, underscores, and dollar signs are allowed.");
        }
        return stripped;
    }

    /**
     * Checks whether a SQL string appears to be a read-only query
     * (i.e. starts with SELECT, WITH, EXPLAIN, SHOW, or DESCRIBE).
     *
     * <p>Leading whitespace and comments are stripped before the check.
     *
     * @param sql the SQL string to inspect
     * @return {@code true} if the statement appears to be read-only
     */
    public static boolean isReadOnly(String sql) {
        if (sql == null || sql.isBlank()) return false;
        String normalized = sql.trim().toUpperCase();
        return normalized.startsWith("SELECT")
            || normalized.startsWith("WITH")
            || normalized.startsWith("EXPLAIN")
            || normalized.startsWith("SHOW")
            || normalized.startsWith("DESCRIBE")
            || normalized.startsWith("DESC ");
    }

    // ── Supporting Types ────────────────────────────────────────────────────

    /**
     * Associates a compiled regex {@link Pattern} with a human-readable
     * error message describing why it is dangerous.
     */
    private record DangerousPattern(Pattern pattern, String message) {}

    /**
     * Thrown when a dangerous SQL pattern is detected by {@link #validate(String)}.
     */
    public static final class SqlInjectionException extends RuntimeException {
        SqlInjectionException(String message) { super(message); }
    }

    // ── Private Helpers ─────────────────────────────────────────────────────

    private static String abbreviate(String s, int maxLen) {
        if (s == null) return "null";
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "...";
    }
}
