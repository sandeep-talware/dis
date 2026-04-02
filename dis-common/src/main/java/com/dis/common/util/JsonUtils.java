package com.dis.common.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
//import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

//import java.util.ArrayList;
import java.util.Collections;
//import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thread-safe JSON utility methods built on a shared, pre-configured
 * Jackson {@link ObjectMapper}.
 *
 * <p>
 * All methods are {@code static}; this class is not instantiable.
 *
 * <p>
 * Capabilities:
 * <ul>
 * <li>Serialise / deserialise any object to/from JSON strings.</li>
 * <li>Parse a JSON column value (string, object, or array) into a Java
 * object.</li>
 * <li>Flatten nested JSON objects into dotted-key maps for tabular
 * display.</li>
 * <li>Validate whether a string is well-formed JSON.</li>
 * <li>Extract values from nested JSON using dot-notation path expressions.</li>
 * </ul>
 *
 * @since 1.0.0
 */
public final class JsonUtils {

    // ── Shared ObjectMapper ─────────────────────────────────────────────────

    /**
     * Application-wide shared {@link ObjectMapper}.
     * Configured once at class load; safe for concurrent use.
     */
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

    private JsonUtils() {
        /* utility class — no instances */ }

    // ── Serialisation ───────────────────────────────────────────────────────

    /**
     * Serialises any object to a compact JSON string.
     *
     * @param obj the object to serialise; {@code null} produces {@code "null"}
     * @return JSON string representation
     * @throws IllegalArgumentException if serialisation fails
     */
    public static String toJson(Object obj) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot serialise object to JSON: " + e.getMessage(), e);
        }
    }

    /**
     * Serialises an object to a pretty-printed (indented) JSON string.
     * Useful for debug logging.
     *
     * @param obj the object to serialise
     * @return indented JSON string
     * @throws IllegalArgumentException if serialisation fails
     */
    public static String toPrettyJson(Object obj) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot serialise object to JSON: " + e.getMessage(), e);
        }
    }

    // ── Deserialisation ─────────────────────────────────────────────────────

    /**
     * Deserialises a JSON string into an instance of the given type.
     *
     * @param json the JSON string to parse
     * @param type target class
     * @param <T>  target type
     * @return deserialised object
     * @throws IllegalArgumentException if the JSON is malformed or type mismatch
     *                                  occurs
     */
    public static <T> T fromJson(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("JSON string must not be null or blank");
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(
                    "Cannot deserialise JSON to " + type.getSimpleName() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Deserialises a JSON string into a generic type (e.g.
     * {@code List<Map<String,Object>>}).
     * Use this overload when the target type involves generics.
     *
     * <p>
     * Example:
     * 
     * <pre>{@code
     * List<Map<String, Object>> rows = JsonUtils.fromJson(json,
     *         new TypeReference<List<Map<String, Object>>>() {
     *         });
     * }</pre>
     *
     * @param json    the JSON string to parse
     * @param typeRef Jackson type reference describing the generic target type
     * @param <T>     target type
     * @return deserialised object
     * @throws IllegalArgumentException if the JSON is malformed or type mismatch
     *                                  occurs
     */
    public static <T> T fromJson(String json, TypeReference<T> typeRef) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("JSON string must not be null or blank");
        }
        try {
            return MAPPER.readValue(json, typeRef);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot deserialise JSON: " + e.getMessage(), e);
        }
    }

    // ── JSON Column Parsing ─────────────────────────────────────────────────

    /**
     * Parses a database column value that may contain JSON.
     *
     * <p>
     * Many databases store semi-structured data as a JSON string in a
     * {@code VARCHAR} or {@code TEXT} column. This method handles three cases:
     * <ol>
     * <li>The value is already a {@code Map} or {@code List} — returned as-is.</li>
     * <li>The value is a {@code String} containing valid JSON — parsed and
     * returned.</li>
     * <li>The value is anything else — returned as a single-entry map
     * {@code {value: <original>}}.</li>
     * </ol>
     *
     * @param columnValue raw column value from a JDBC result set
     * @return parsed object (Map, List, or wrapper map)
     */
    public static Object parseJsonColumn(Object columnValue) {
        if (columnValue == null)
            return null;
        if (columnValue instanceof Map || columnValue instanceof List)
            return columnValue;
        if (columnValue instanceof String s && isValidJson(s)) {
            try {
                return MAPPER.readValue(s, Object.class);
            } catch (JsonProcessingException e) {
                // Fallthrough to default
            }
        }
        return Map.of("value", columnValue);
    }

    // ── JSON Flattening ─────────────────────────────────────────────────────

    /**
     * Flattens a nested JSON object into a single-level map using
     * dot-notation keys.
     *
     * <p>
     * Example:
     * 
     * <pre>
     * Input:  {"user": {"name": "Alice", "address": {"city": "NYC"}}}
     * Output: {"user.name": "Alice", "user.address.city": "NYC"}
     * </pre>
     *
     * <p>
     * Array values are preserved as their JSON string representation
     * rather than being further expanded, to keep keys stable.
     *
     * @param json JSON string to flatten
     * @return flat map of dotted-key → scalar-value pairs
     * @throws IllegalArgumentException if the JSON is malformed or is not an object
     */
    public static Map<String, Object> flattenNestedJson(String json) {
        if (json == null || json.isBlank())
            return Collections.emptyMap();
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isObject()) {
                throw new IllegalArgumentException(
                        "flattenNestedJson requires a JSON object root, got: " + root.getNodeType());
            }
            Map<String, Object> result = new LinkedHashMap<>();
            flattenNode("", root, result);
            return result;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot parse JSON for flattening: " + e.getMessage(), e);
        }
    }

    /**
     * Recursive helper for {@link #flattenNestedJson}.
     */
    private static void flattenNode(String prefix, JsonNode node, Map<String, Object> result) {
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String key = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
                flattenNode(key, entry.getValue(), result);
            }
        } else if (node.isArray()) {
            // Store arrays as their JSON string — avoids index-based keys
            result.put(prefix, node.toString());
        } else if (node.isNull()) {
            result.put(prefix, null);
        } else if (node.isBoolean()) {
            result.put(prefix, node.booleanValue());
        } else if (node.isIntegralNumber()) {
            result.put(prefix, node.longValue());
        } else if (node.isFloatingPointNumber()) {
            result.put(prefix, node.doubleValue());
        } else {
            result.put(prefix, node.textValue());
        }
    }

    // ── Validation ──────────────────────────────────────────────────────────

    /**
     * Returns {@code true} if the provided string is syntactically valid JSON.
     *
     * <p>
     * Both JSON objects ({@code {...}}) and arrays ({@code [...]}) are accepted.
     * Plain JSON scalars ({@code "hello"}, {@code 42}, {@code true}) also return
     * {@code true} since they are valid JSON values per RFC 8259.
     *
     * @param json string to validate; {@code null} or blank returns {@code false}
     * @return {@code true} if the string is valid JSON
     */
    public static boolean isValidJson(String json) {
        if (json == null || json.isBlank())
            return false;
        try {
            MAPPER.readTree(json);
            return true;
        } catch (JsonProcessingException e) {
            return false;
        }
    }

    // ── Path Extraction ─────────────────────────────────────────────────────

    /**
     * Extracts values from a JSON string using dot-notation path expressions.
     *
     * <p>
     * Each path in {@code paths} is evaluated against the parsed JSON object.
     * Path segments are separated by {@code "."}. Array index access is not
     * supported — use {@link #flattenNestedJson} for array-heavy payloads.
     *
     * <p>
     * Example:
     * 
     * <pre>{@code
     * String json = "{\"user\":{\"name\":\"Alice\",\"age\":30}}";
     * Map<String, Object> vals = JsonUtils.extractJsonPaths(json, "user.name", "user.age");
     * // Result: {"user.name": "Alice", "user.age": 30}
     * }</pre>
     *
     * @param json  JSON string to query
     * @param paths one or more dot-notation path expressions
     * @return map of path → extracted value; missing paths map to {@code null}
     * @throws IllegalArgumentException if the JSON is malformed
     */
    public static Map<String, Object> extractJsonPaths(String json, String... paths) {
        if (json == null || json.isBlank() || paths == null || paths.length == 0) {
            return Collections.emptyMap();
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot parse JSON: " + e.getMessage(), e);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (String path : paths) {
            result.put(path, extractPath(root, path));
        }
        return result;
    }

    /**
     * Traverses a {@link JsonNode} tree using a dot-separated path string.
     *
     * @param node root node
     * @param path dot-separated field path
     * @return Java value at the path, or {@code null} if any segment is missing
     */
    private static Object extractPath(JsonNode node, String path) {
        if (path == null || path.isBlank())
            return null;
        String[] segments = path.split("\\.");
        JsonNode current = node;
        for (String segment : segments) {
            if (current == null || current.isMissingNode() || current.isNull())
                return null;
            current = current.get(segment);
        }
        if (current == null || current.isMissingNode() || current.isNull())
            return null;
        if (current.isBoolean())
            return current.booleanValue();
        if (current.isIntegralNumber())
            return current.longValue();
        if (current.isFloatingPointNumber())
            return current.doubleValue();
        if (current.isTextual())
            return current.textValue();
        return current.toString(); // object / array — return as JSON string
    }

    // ── Conversion Helpers ──────────────────────────────────────────────────

    /**
     * Converts any object to a {@code Map<String, Object>} representation
     * by round-tripping through JSON. Useful for converting records/DTOs
     * to plain maps for dynamic processing.
     *
     * @param obj the object to convert
     * @return map representation of the object
     */
    public static Map<String, Object> toMap(Object obj) {
        if (obj == null)
            return Collections.emptyMap();
        return MAPPER.convertValue(obj, new TypeReference<Map<String, Object>>() {
        });
    }

    /**
     * Returns the shared {@link ObjectMapper} for advanced use cases.
     * <em>Do not reconfigure the returned instance</em> — it is shared
     * across all callers and threads.
     *
     * @return the shared, thread-safe {@code ObjectMapper}
     */
    public static ObjectMapper getMapper() {
        return MAPPER;
    }
}
