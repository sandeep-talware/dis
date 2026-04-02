package com.dis.tools.registry;

import com.dis.tools.api.Tool;
import com.dis.tools.model.ToolSummary;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central registry for all DIS tools — both built-in Spring beans and
 * external plugin tools loaded via {@link ServiceLoader}.
 *
 * <h2>Registration lifecycle</h2>
 * <ol>
 *   <li>Spring injects all {@code @Component}-annotated {@link Tool} beans
 *       into the {@code builtInTools} constructor list.</li>
 *   <li>{@link #init()} registers all built-in tools and then scans
 *       {@link ServiceLoader} for any additional plugin tools from
 *       external JARs on the classpath.</li>
 *   <li>At runtime, tools may also be dynamically registered via
 *       {@link #registerTool(Tool)}.</li>
 * </ol>
 *
 * <h2>Plugin loading</h2>
 * <p>External tools must implement {@link Tool} and register themselves in
 * {@code META-INF/services/com.dis.tools.api.Tool} within their JAR.
 * If the JAR is absent the ServiceLoader call is a no-op — it does not
 * throw or disrupt the application startup.
 *
 * <h2>Thread safety</h2>
 * <p>The registry is backed by a {@link ConcurrentHashMap} for lock-free reads.
 * Writes ({@link #registerTool}, {@link #unregisterTool}) are synchronised to
 * prevent race conditions during dynamic registration.
 *
 * @since 1.0.0
 */
@Service
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    /** All built-in tools auto-injected by Spring. */
    private final List<Tool> builtInTools;

    /**
     * Primary registry: tool name → tool instance.
     * Populated at startup; supports runtime additions.
     */
    private final ConcurrentHashMap<String, Tool> registry = new ConcurrentHashMap<>();

    /**
     * Tracks which tool names are built-in vs. plugin-loaded.
     * Used by {@link ToolSummary#isBuiltIn()}.
     */
    private final Set<String> builtInNames = ConcurrentHashMap.newKeySet();

    // ── Constructor ────────────────────────────────────────────────────────

    /**
     * Creates the registry with all Spring-discovered {@link Tool} beans.
     *
     * @param builtInTools Spring-injected list of all {@code @Component} tools
     */
    public ToolRegistry(List<Tool> builtInTools) {
        this.builtInTools = builtInTools != null ? builtInTools : Collections.emptyList();
    }

    // ── Lifecycle ──────────────────────────────────────────────────────────

    /**
     * Registers all built-in tools, then scans for plugin tools via
     * {@link ServiceLoader}.
     *
     * <p>Called automatically after Spring dependency injection completes.
     * Duplicate tool names are logged as warnings; the first registration wins.
     */
    @PostConstruct
    public void init() {
        // 1. Register all Spring-managed built-in tools
        for (Tool tool : builtInTools) {
            registerInternal(tool, true);
        }
        log.info("Registered {} built-in tool(s): {}", builtInNames.size(), builtInNames);

        // 2. Discover and register plugin tools from external JARs
        int pluginCount = 0;
        try {
            ServiceLoader<Tool> pluginLoader = ServiceLoader.load(Tool.class,
                Thread.currentThread().getContextClassLoader());
            for (Tool plugin : pluginLoader) {
                if (builtInNames.contains(plugin.getName())) {
                    log.warn("Plugin tool '{}' shadows a built-in — skipping.", plugin.getName());
                    continue;
                }
                registerInternal(plugin, false);
                pluginCount++;
                log.info("Loaded plugin tool: '{}'", plugin.getName());
            }
        } catch (Exception e) {
            // ServiceLoader failures must not crash startup
            log.warn("Error loading plugin tools via ServiceLoader: {}", e.getMessage());
        }

        log.info("ToolRegistry initialised — {} built-in + {} plugin tool(s).",
            builtInNames.size(), pluginCount);
    }

    // ── Public API ─────────────────────────────────────────────────────────

    /**
     * Dynamically registers a tool at runtime.
     *
     * <p>If a tool with the same name is already registered, this method
     * throws rather than silently overwriting — to prevent accidental shadowing.
     *
     * @param tool the tool to register; must not be {@code null}
     * @throws IllegalArgumentException if a tool with the same name is already registered
     */
    public synchronized void registerTool(Tool tool) {
        Objects.requireNonNull(tool, "tool must not be null");
        if (registry.containsKey(tool.getName())) {
            throw new IllegalArgumentException(
                "A tool named '" + tool.getName() + "' is already registered. " +
                "Call unregisterTool() first to replace it.");
        }
        registerInternal(tool, false);
        log.info("Dynamically registered tool: '{}'", tool.getName());
    }

    /**
     * Removes a tool from the registry by name.
     *
     * <p>Built-in tools can be unregistered if absolutely necessary (e.g. in tests),
     * but doing so in production is discouraged.
     *
     * @param name the tool name to remove
     * @return {@code true} if the tool was found and removed; {@code false} if not found
     */
    public synchronized boolean unregisterTool(String name) {
        if (name == null || name.isBlank()) return false;
        Tool removed = registry.remove(name);
        if (removed != null) {
            builtInNames.remove(name);
            log.info("Unregistered tool: '{}'", name);
            return true;
        }
        return false;
    }

    /**
     * Looks up a tool by its exact name.
     *
     * @param name the tool name (case-sensitive)
     * @return {@link Optional} containing the tool, or empty if not found
     */
    public Optional<Tool> getTool(String name) {
        if (name == null || name.isBlank()) return Optional.empty();
        // Try exact match first, then canHandle scan for aliases
        Tool exact = registry.get(name);
        if (exact != null) return Optional.of(exact);
        return registry.values().stream()
            .filter(t -> t.canHandle(name))
            .findFirst();
    }

    /**
     * Returns summaries of all registered tools, sorted by name.
     *
     * @return unmodifiable sorted list of {@link ToolSummary} records
     */
    public List<ToolSummary> listTools() {
        return registry.values().stream()
            .sorted(Comparator.comparing(Tool::getName))
            .map(t -> ToolSummary.from(t, builtInNames.contains(t.getName())))
            .toList();
    }

    /**
     * Returns the total number of registered tools.
     *
     * @return tool count
     */
    public int size() { return registry.size(); }

    /**
     * Returns {@code true} if the registry contains a tool with the given name.
     *
     * @param name tool name
     * @return {@code true} if registered
     */
    public boolean contains(String name) {
        return name != null && registry.containsKey(name);
    }

    /**
     * Returns a prompt-ready string listing all tool names and descriptions.
     * Injected into the Gemini system prompt by the AI engine.
     *
     * @return multi-line string of {@code name: description} entries
     */
    public String toPromptContext() {
        StringBuilder sb = new StringBuilder("Available tools:\n");
        registry.values().stream()
            .sorted(Comparator.comparing(Tool::getName))
            .forEach(t -> {
                sb.append("  - ").append(t.getName()).append(": ")
                  .append(t.getDescription()).append("\n");
                sb.append("    Example: ").append(t.getParameterSchema().exampleJson()).append("\n");
            });
        return sb.toString();
    }

    // ── Private ────────────────────────────────────────────────────────────

    private void registerInternal(Tool tool, boolean isBuiltIn) {
        if (registry.putIfAbsent(tool.getName(), tool) != null) {
            log.warn("Duplicate tool name '{}' — keeping existing registration.", tool.getName());
            return;
        }
        if (isBuiltIn) builtInNames.add(tool.getName());
    }
}
