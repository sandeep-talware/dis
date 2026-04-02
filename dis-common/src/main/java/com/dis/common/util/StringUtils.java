package com.dis.common.util;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Lightweight string utility methods — no external dependencies.
 *
 * <p>All methods are {@code static}; this class is not instantiable.
 * These helpers supplement {@link String} and {@link java.util.Objects}
 * for the specific needs of the DIS platform (SQL formatting, identifier
 * normalisation, safe truncation, etc.).
 *
 * @since 1.0.0
 */
public final class StringUtils {

    /** Pattern matching one or more whitespace characters. */
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** Pattern matching characters illegal in SQL identifiers. */
    private static final Pattern ILLEGAL_IDENTIFIER_CHARS = Pattern.compile("[^a-zA-Z0-9_$]");

    private StringUtils() { /* utility class — no instances */ }

    // ── Null / blank checks ─────────────────────────────────────────────────

    /**
     * Returns {@code true} if {@code s} is {@code null}, empty, or contains
     * only whitespace characters.
     *
     * @param s string to test
     * @return {@code true} if blank
     */
    public static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * Returns {@code true} if {@code s} is non-null and contains at least
     * one non-whitespace character.
     *
     * @param s string to test
     * @return {@code true} if not blank
     */
    public static boolean isNotBlank(String s) {
        return !isBlank(s);
    }

    /**
     * Returns {@code s} if it is non-blank, otherwise returns {@code fallback}.
     *
     * @param s        string to test
     * @param fallback value to return when {@code s} is blank
     * @return {@code s} or {@code fallback}
     */
    public static String defaultIfBlank(String s, String fallback) {
        return isBlank(s) ? fallback : s;
    }

    // ── Truncation ──────────────────────────────────────────────────────────

    /**
     * Truncates {@code s} to at most {@code maxLen} characters.
     * If truncated, appends {@code "…"} (ellipsis) so the total length
     * never exceeds {@code maxLen}.
     *
     * @param s      string to truncate; {@code null} returns {@code null}
     * @param maxLen maximum allowed length (must be >= 1)
     * @return truncated string, or the original if shorter than {@code maxLen}
     * @throws IllegalArgumentException if {@code maxLen < 1}
     */
    public static String truncate(String s, int maxLen) {
        if (maxLen < 1) throw new IllegalArgumentException("maxLen must be >= 1");
        if (s == null || s.length() <= maxLen) return s;
        return s.substring(0, maxLen - 1) + "…";
    }

    /**
     * Truncates {@code s} to at most {@code maxLen} characters using a custom
     * suffix instead of the ellipsis character.
     *
     * @param s      string to truncate
     * @param maxLen maximum length including the suffix
     * @param suffix string to append when truncated (e.g. {@code "..."})
     * @return truncated string
     */
    public static String truncate(String s, int maxLen, String suffix) {
        if (maxLen < 1) throw new IllegalArgumentException("maxLen must be >= 1");
        if (s == null || s.length() <= maxLen) return s;
        String suf = defaultIfBlank(suffix, "");
        int cutAt = Math.max(0, maxLen - suf.length());
        return s.substring(0, cutAt) + suf;
    }

    // ── Normalisation ────────────────────────────────────────────────────────

    /**
     * Collapses all internal whitespace runs to a single space and trims
     * leading/trailing whitespace.
     *
     * <p>Example: {@code "  hello   world  "} → {@code "hello world"}
     *
     * @param s string to normalise; {@code null} returns {@code null}
     * @return normalised string
     */
    public static String normaliseWhitespace(String s) {
        if (s == null) return null;
        return WHITESPACE.matcher(s.trim()).replaceAll(" ");
    }

    /**
     * Converts a camelCase or PascalCase identifier to SNAKE_CASE.
     *
     * <p>Examples:
     * <pre>
     *   "myColumnName" → "MY_COLUMN_NAME"
     *   "QueryResult"  → "QUERY_RESULT"
     * </pre>
     *
     * @param camel camelCase string; {@code null} returns {@code null}
     * @return UPPER_SNAKE_CASE equivalent
     */
    public static String toSnakeCase(String camel) {
        if (camel == null) return null;
        return camel
            .replaceAll("([a-z])([A-Z])", "$1_$2")
            .replaceAll("([A-Z]+)([A-Z][a-z])", "$1_$2")
            .toUpperCase();
    }

    /**
     * Converts SNAKE_CASE to camelCase.
     *
     * <p>Example: {@code "my_column_name"} → {@code "myColumnName"}
     *
     * @param snake SNAKE_CASE string; {@code null} returns {@code null}
     * @return camelCase equivalent
     */
    public static String toCamelCase(String snake) {
        if (snake == null) return null;
        String[] parts = snake.toLowerCase().split("_");
        StringBuilder sb = new StringBuilder(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            if (!parts[i].isEmpty()) {
                sb.append(Character.toUpperCase(parts[i].charAt(0)))
                  .append(parts[i].substring(1));
            }
        }
        return sb.toString();
    }

    // ── SQL / identifier helpers ─────────────────────────────────────────────

    /**
     * Wraps a SQL identifier in double quotes for safe use in dynamic SQL.
     * Already-quoted identifiers are not double-wrapped.
     *
     * <p>Example: {@code "my table"} → {@code "\"my table\""}
     *
     * @param identifier raw identifier; must not be null or blank
     * @return double-quoted identifier
     */
    public static String quoteIdentifier(String identifier) {
        if (isBlank(identifier)) throw new IllegalArgumentException("Identifier must not be blank");
        String stripped = identifier.trim()
            .replaceAll("^\"", "").replaceAll("\"$", "");
        return "\"" + stripped.replace("\"", "\"\"") + "\"";
    }

    /**
     * Joins a list of SQL identifiers into a comma-separated string,
     * each wrapped in double quotes.
     *
     * <p>Example: {@code ["id", "name", "created at"]} → {@code "\"id\", \"name\", \"created at\""}
     *
     * @param identifiers list of column/table names
     * @return quoted, comma-joined string
     */
    public static String quoteAndJoin(List<String> identifiers) {
        if (identifiers == null || identifiers.isEmpty()) return "";
        return identifiers.stream()
            .map(StringUtils::quoteIdentifier)
            .collect(Collectors.joining(", "));
    }

    /**
     * Builds a comma-separated {@code ?} placeholder string for use in
     * JDBC {@code PreparedStatement} IN-clause binding.
     *
     * <p>Example: {@code placeholders(3)} → {@code "?, ?, ?"}
     *
     * @param count number of placeholders; must be >= 1
     * @return placeholder string
     */
    public static String placeholders(int count) {
        if (count < 1) throw new IllegalArgumentException("count must be >= 1, got: " + count);
        return "?, ".repeat(count).stripTrailing().replaceAll(",$", "");
    }

    // ── Text analysis ────────────────────────────────────────────────────────

    /**
     * Returns {@code true} if {@code s} contains {@code substring} using
     * a case-insensitive comparison.
     *
     * @param s         string to search; {@code null} returns {@code false}
     * @param substring substring to find
     * @return {@code true} if found
     */
    public static boolean containsIgnoreCase(String s, String substring) {
        if (s == null || substring == null) return false;
        return s.toLowerCase().contains(substring.toLowerCase());
    }

    /**
     * Counts the number of non-overlapping occurrences of {@code target}
     * within {@code s}.
     *
     * @param s      string to search
     * @param target substring to count
     * @return occurrence count; 0 if either argument is null/blank
     */
    public static int countOccurrences(String s, String target) {
        if (isBlank(s) || isBlank(target)) return 0;
        int count = 0;
        int idx   = 0;
        while ((idx = s.indexOf(target, idx)) != -1) {
            count++;
            idx += target.length();
        }
        return count;
    }

    /**
     * Masks the middle portion of a sensitive string for safe logging.
     * The first and last {@code visibleChars} characters are kept; the rest
     * are replaced with {@code "*"}.
     *
     * <p>Example: {@code mask("password123", 2)} → {@code "pa*******23"}
     *
     * @param s            string to mask; {@code null} returns {@code "null"}
     * @param visibleChars number of chars to keep at each end (must be >= 0)
     * @return masked string
     */
    public static String mask(String s, int visibleChars) {
        if (s == null) return "null";
        if (visibleChars < 0) throw new IllegalArgumentException("visibleChars must be >= 0");
        if (s.length() <= visibleChars * 2) return "*".repeat(s.length());
        return s.substring(0, visibleChars)
            + "*".repeat(s.length() - visibleChars * 2)
            + s.substring(s.length() - visibleChars);
    }

    /**
     * Splits a comma-separated string into a trimmed list of non-blank tokens.
     *
     * <p>Example: {@code "  foo , bar ,, baz  "} → {@code ["foo", "bar", "baz"]}
     *
     * @param csv comma-separated value string
     * @return ordered list of trimmed tokens; empty list if input is blank
     */
    public static List<String> splitCsv(String csv) {
        if (isBlank(csv)) return List.of();
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(t -> !t.isEmpty())
            .collect(Collectors.toList());
    }
}
