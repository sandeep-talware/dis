package com.dis.config.loader;

import com.dis.common.exception.ConfigurationException;
import com.dis.common.model.ConnectionProfile;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Scans a configured directory for {@code *.yml} and {@code *.yaml} files,
 * parses each file into {@link ConnectionProfile} records, and maintains a
 * thread-safe in-memory index.
 *
 * <h2>Directory layout</h2>
 * <pre>
 * connections/
 *   ├── office-db.yml       ← one or more profiles per file
 *   ├── prod.yml
 *   └── dev-local.yaml
 * </pre>
 *
 * <h2>Hot reload</h2>
 * A background {@link WatchService} thread monitors the profile directory.
 * When a file is created, modified, or deleted, the entire directory index
 * is rebuilt atomically.  Active sessions are unaffected because the index
 * is replaced atomically via a volatile reference — sessions that have
 * already resolved a {@link ConnectionProfile} hold their own reference.
 *
 * <h2>Thread safety</h2>
 * The internal index is a {@link ConcurrentHashMap} of
 * {@code fileName → unmodifiable List<ConnectionProfile>}.  All reads are
 * O(1) and non-blocking.  Reloads swap the entire map atomically so readers
 * never see a partially-updated state.
 *
 * @since 1.0.0
 */
@Component
public class ConnectionProfileLoader {

    private static final Logger log = LoggerFactory.getLogger(ConnectionProfileLoader.class);

    /** Glob patterns matched against filenames in the profiles directory. */
    private static final List<String> YAML_EXTENSIONS = List.of("*.yml", "*.yaml");

    private final YamlConnectionParser parser;
    private final String profilesDir;
    private final String appSecret;
    private final boolean hotReloadEnabled;

    /**
     * Thread-safe index: YAML filename (without directory path) →
     * immutable list of profiles parsed from that file.
     * Replaced atomically on every reload.
     */
    private volatile Map<String, List<ConnectionProfile>> index = new ConcurrentHashMap<>();

    /** Flat reverse-index: profileId → ConnectionProfile (across all files). */
    private volatile Map<String, ConnectionProfile> idIndex = new ConcurrentHashMap<>();

    // ── Watch service state ─────────────────────────────────────────────────
    private WatchService watchService;
    private ExecutorService watchExecutor;
    private final AtomicBoolean watching = new AtomicBoolean(false);

    /**
     * Constructs the loader with all required configuration.
     *
     * @param parser          YAML parser used to deserialise each file
     * @param profilesDir     absolute or relative path to the profiles directory
     * @param appSecret       application secret for password decryption;
     *                        {@code null} disables decryption (dev mode)
     * @param hotReloadEnabled whether to start the directory watch service
     */
    public ConnectionProfileLoader(
        YamlConnectionParser parser,
        String profilesDir,
        String appSecret,
        boolean hotReloadEnabled
    ) {
        this.parser           = Objects.requireNonNull(parser, "parser must not be null");
        this.profilesDir      = Objects.requireNonNull(profilesDir, "profilesDir must not be null");
        this.appSecret        = appSecret;
        this.hotReloadEnabled = hotReloadEnabled;
    }

    // ── Lifecycle ───────────────────────────────────────────────────────────

    /**
     * Performs the initial directory scan and optionally starts the
     * hot-reload watch service.
     *
     * <p>Called automatically by Spring after the bean is fully initialised.
     *
     * @throws ConfigurationException if the profiles directory does not exist
     *                                or cannot be read
     */
    @PostConstruct
    public void init() {
        log.info("Initialising ConnectionProfileLoader from directory: {}", profilesDir);
        reload();
        if (hotReloadEnabled) {
            startWatchService();
        }
    }

    /**
     * Stops the hot-reload watch service and cleans up resources.
     * Called automatically by Spring on application shutdown.
     */
    @PreDestroy
    public void shutdown() {
        watching.set(false);
        if (watchExecutor != null) {
            watchExecutor.shutdownNow();
        }
        if (watchService != null) {
            try {
                watchService.close();
            } catch (IOException e) {
                log.warn("Error closing WatchService: {}", e.getMessage());
            }
        }
        log.info("ConnectionProfileLoader shut down.");
    }

    // ── Public API ──────────────────────────────────────────────────────────

    /**
     * Re-scans the entire profiles directory and atomically replaces the
     * in-memory index with the fresh content.
     *
     * <p>This method is thread-safe and may be called concurrently.
     * The index swap is atomic — no reader will observe a partial update.
     *
     * @throws ConfigurationException if the directory does not exist or
     *                                cannot be read
     */
    public synchronized void reload() {
        Path dir = resolveDirectory();
        log.debug("Reloading profiles from: {}", dir);

        Map<String, List<ConnectionProfile>> newIndex    = new ConcurrentHashMap<>();
        Map<String, ConnectionProfile>       newIdIndex  = new ConcurrentHashMap<>();
        int totalProfiles = 0;

        // ── Collect all *.yml / *.yaml files ──────────────────────────────
        List<Path> yamlFiles = findYamlFiles(dir);

        for (Path file : yamlFiles) {
            String fileName = file.getFileName().toString();
            try {
                List<ConnectionProfile> profiles = parseFile(file);
                newIndex.put(fileName, profiles);
                for (ConnectionProfile p : profiles) {
                    if (newIdIndex.containsKey(p.id())) {
                        log.warn(
                            "Duplicate profile id '{}' — first occurrence kept (source: {})",
                            p.id(), newIdIndex.get(p.id()).sourceFile());
                    } else {
                        newIdIndex.put(p.id(), p);
                        totalProfiles++;
                    }
                }
            } catch (ConfigurationException e) {
                // Log and skip the bad file rather than failing the entire reload
                log.error("Skipping file '{}' due to parse error: {}", fileName, e.getMessage(), e);
            }
        }

        // ── Atomic swap ────────────────────────────────────────────────────
        this.index   = Collections.unmodifiableMap(newIndex);
        this.idIndex = Collections.unmodifiableMap(newIdIndex);

        log.info("Profile index refreshed: {} file(s), {} profile(s) loaded.", yamlFiles.size(), totalProfiles);
    }

    /**
     * Returns an unmodifiable view of all loaded profiles, grouped by
     * source file name.
     *
     * @return map of {@code fileName → profiles}; never {@code null}
     */
    public Map<String, List<ConnectionProfile>> getAllProfiles() {
        return index;
    }

    /**
     * Returns all profiles loaded from a specific YAML file.
     *
     * @param fileName the YAML file name (e.g. {@code "office-db.yml"})
     * @return immutable list of profiles, or an empty list if the file is not indexed
     */
    public List<ConnectionProfile> getProfilesByFile(String fileName) {
        return index.getOrDefault(fileName, Collections.emptyList());
    }

    /**
     * Looks up a single profile by its unique {@code id}.
     *
     * @param profileId the profile's {@link ConnectionProfile#id()}
     * @return an {@link Optional} containing the profile, or empty if not found
     */
    public Optional<ConnectionProfile> getProfileById(String profileId) {
        if (profileId == null || profileId.isBlank()) return Optional.empty();
        return Optional.ofNullable(idIndex.get(profileId));
    }

    /**
     * Returns the names of all currently indexed YAML files.
     *
     * @return unmodifiable sorted set of file names
     */
    public Set<String> getFileNames() {
        return new TreeSet<>(index.keySet()); // sorted for deterministic UI display
    }

    /**
     * Returns a flat, unmodifiable list of every profile across all files.
     *
     * @return all profiles; never {@code null}
     */
    public List<ConnectionProfile> getAllProfilesFlat() {
        return index.values().stream()
            .flatMap(Collection::stream)
            .toList();
    }

    /**
     * Returns the total number of indexed profiles across all files.
     *
     * @return profile count
     */
    public int getTotalProfileCount() {
        return idIndex.size();
    }

    // ── Private — File I/O ─────────────────────────────────────────────────

    /**
     * Resolves and validates the profiles directory path.
     *
     * @return validated {@link Path}
     * @throws ConfigurationException if the path does not exist or is not a directory
     */
    private Path resolveDirectory() {
        Path dir = Paths.get(profilesDir).toAbsolutePath().normalize();
        if (!Files.exists(dir)) {
            try {
                Files.createDirectories(dir);
                log.info("Created profiles directory: {}", dir);
            } catch (IOException e) {
                throw new ConfigurationException(
                    "Cannot create profiles directory: " + dir, e);
            }
        }
        if (!Files.isDirectory(dir)) {
            throw new ConfigurationException(
                "Profiles path is not a directory: " + dir);
        }
        if (!Files.isReadable(dir)) {
            throw new ConfigurationException(
                "Profiles directory is not readable: " + dir);
        }
        return dir;
    }

    /**
     * Walks the directory and collects all {@code *.yml} / {@code *.yaml} files.
     * Ignores subdirectories (non-recursive) and hidden files.
     */
    private List<Path> findYamlFiles(Path dir) {
        try (Stream<Path> files = Files.list(dir)) {
            return files
                .filter(Files::isRegularFile)
                .filter(p -> {
                    String name = p.getFileName().toString().toLowerCase();
                    return name.endsWith(".yml") || name.endsWith(".yaml");
                })
                .filter(p -> !p.getFileName().toString().startsWith("."))
                .sorted() // deterministic order
                .toList();
        } catch (IOException e) {
            throw new ConfigurationException(
                "Failed to list files in profiles directory: " + dir, e);
        }
    }

    /**
     * Parses a single YAML file into a list of connection profiles.
     */
    private List<ConnectionProfile> parseFile(Path file) {
        try (InputStream is = Files.newInputStream(file)) {
            return parser.parse(is, file, appSecret);
        } catch (ConfigurationException e) {
            throw e; // already wrapped
        } catch (IOException e) {
            throw new ConfigurationException(
                "Cannot read profile file: " + file, e);
        }
    }

    // ── Private — Hot Reload (WatchService) ────────────────────────────────

    /**
     * Starts a daemon thread that watches the profiles directory for file
     * system events and triggers {@link #reload()} when any YAML file changes.
     */
    private void startWatchService() {
        Path dir = resolveDirectory();
        try {
            watchService = FileSystems.getDefault().newWatchService();
            dir.register(watchService,
                StandardWatchEventKinds.ENTRY_CREATE,
                StandardWatchEventKinds.ENTRY_MODIFY,
                StandardWatchEventKinds.ENTRY_DELETE);

            watching.set(true);
            watchExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "dis-profile-watcher");
                t.setDaemon(true);
                return t;
            });
            watchExecutor.submit(this::watchLoop);
            log.info("Hot-reload watch service started on: {}", dir);
        } catch (IOException e) {
            log.warn("Could not start hot-reload watch service: {}", e.getMessage());
        }
    }

    /**
     * Background watch loop — blocks on {@link WatchService#take()} and
     * triggers a reload when a relevant YAML file changes.
     */
    private void watchLoop() {
        while (watching.get()) {
            WatchKey key;
            try {
                // Block with a timeout so the loop can check the watching flag
                key = watchService.poll(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (key == null) continue; // timeout — loop again

            boolean yamlChanged = false;
            for (WatchEvent<?> event : key.pollEvents()) {
                Path changed = (Path) event.context();
                String name  = changed.getFileName().toString().toLowerCase();
                if (name.endsWith(".yml") || name.endsWith(".yaml")) {
                    log.info("Profile file changed ({}): {} — triggering hot reload",
                        event.kind().name(), changed);
                    yamlChanged = true;
                }
            }
            key.reset();

            if (yamlChanged) {
                try {
                    // Small debounce delay — file systems often emit multiple events
                    Thread.sleep(300);
                    reload();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    log.error("Error during hot reload: {}", e.getMessage(), e);
                }
            }
        }
        log.debug("Profile watch loop exited.");
    }
}
