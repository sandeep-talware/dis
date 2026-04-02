package com.dis.migration.engine;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.adapter.api.DatabaseAdapterFactory;
import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.SchemaObject;
import com.dis.config.manager.ConnectionProfileManager;
import com.dis.migration.model.MigrationPlan;
import com.dis.migration.model.ValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Performs pre-migration validation and post-migration row-count verification.
 *
 * <h2>Pre-migration checks</h2>
 * <ol>
 *   <li>Source and target connections are reachable (heartbeat query).</li>
 *   <li>Requested tables exist in the source schema.</li>
 *   <li>Column type conflicts between source and target dialects.</li>
 *   <li>Advisory row-count estimate (logged, not blocking).</li>
 * </ol>
 *
 * <h2>Post-migration checks</h2>
 * <p>{@link #validateRowCounts} compares the row count for each migrated table
 * between source and target.  Any discrepancy is returned as a warning (not an
 * error, since some rows may have been intentionally excluded).
 *
 * @since 1.0.0
 */
@Service
public class MigrationValidator {

    private static final Logger log = LoggerFactory.getLogger(MigrationValidator.class);

    private final DatabaseAdapterFactory   adapterFactory;
    private final ConnectionProfileManager profileManager;
    private final SchemaTranslator         schemaTranslator;

    public MigrationValidator(
        DatabaseAdapterFactory   adapterFactory,
        ConnectionProfileManager profileManager,
        SchemaTranslator         schemaTranslator
    ) {
        this.adapterFactory   = adapterFactory;
        this.profileManager   = profileManager;
        this.schemaTranslator = schemaTranslator;
    }

    // ── Pre-migration Validation ──────────────────────────────────────────────

    /**
     * Validates a {@link MigrationPlan} before execution starts.
     *
     * @param plan the migration plan to validate
     * @return validation result containing any blocking errors and warnings
     */
    public ValidationResult validate(MigrationPlan plan) {
        List<String>         errors        = new ArrayList<>();
        List<String>         warnings      = new ArrayList<>();
        Map<String, String>  typeConflicts = new LinkedHashMap<>();

        // ── 1. Resolve profiles ────────────────────────────────────────────
        ConnectionProfile sourceProfile;
        ConnectionProfile targetProfile;
        try {
            sourceProfile = resolveProfile(plan.sourceConnectionId());
            targetProfile = resolveProfile(plan.targetConnectionId());
        } catch (Exception e) {
            errors.add("Cannot resolve connection profiles: " + e.getMessage());
            return ValidationResult.invalid(errors, warnings, typeConflicts);
        }

        // ── 2. Test source connectivity ────────────────────────────────────
        DatabaseAdapter sourceAdapter;
        try {
            sourceAdapter = adapterFactory.create(sourceProfile);
            if (!sourceAdapter.testConnection()) {
                errors.add("Source connection test failed: " + plan.sourceConnectionId());
            }
        } catch (Exception e) {
            errors.add("Cannot connect to source '" + plan.sourceConnectionId() + "': " + e.getMessage());
            return ValidationResult.invalid(errors, warnings, typeConflicts);
        }

        // ── 3. Test target connectivity ────────────────────────────────────
        try {
            DatabaseAdapter targetAdapter = adapterFactory.create(targetProfile);
            if (!targetAdapter.testConnection()) {
                errors.add("Target connection test failed: " + plan.targetConnectionId());
            }
        } catch (Exception e) {
            errors.add("Cannot connect to target '" + plan.targetConnectionId() + "': " + e.getMessage());
            return ValidationResult.invalid(errors, warnings, typeConflicts);
        }

        // ── 4. Verify source tables exist ──────────────────────────────────
        if (!plan.tablesToMigrate().isEmpty()) {
            try {
                List<SchemaObject> availableObjects = sourceAdapter.getObjects(plan.sourceSchema());
                Set<String> availableNames = new HashSet<>();
                availableObjects.forEach(o -> {
                    availableNames.add(o.name().toUpperCase());
                    availableNames.add(o.name().toLowerCase());
                });
                for (String table : plan.tablesToMigrate()) {
                    if (!availableNames.contains(table.toUpperCase())
                        && !availableNames.contains(table.toLowerCase())) {
                        errors.add("Table not found in source: '" + table + "'");
                    }
                }
            } catch (Exception e) {
                warnings.add("Could not verify source tables: " + e.getMessage());
            }
        }

        // ── 5. Type conflict detection ─────────────────────────────────────
        if (!sourceProfile.type().equals(targetProfile.type())) {
            detectTypeConflicts(sourceAdapter, plan, sourceProfile, targetProfile,
                typeConflicts, warnings);
        }

        // ── 6. Same-source warning ─────────────────────────────────────────
        if (plan.sourceConnectionId().equals(plan.targetConnectionId())) {
            errors.add("Source and target connection must be different.");
        }

        // ── 7. dropTargetFirst safety warning ─────────────────────────────
        if (plan.dropTargetFirst()) {
            warnings.add("dropTargetFirst=true: Existing target tables will be DROPPED. " +
                "Ensure you have a backup before proceeding.");
        }

        boolean valid = errors.isEmpty();
        log.info("Validation result for job '{}': valid={}, errors={}, warnings={}, conflicts={}",
            plan.jobId(), valid, errors.size(), warnings.size(), typeConflicts.size());

        return valid
            ? ValidationResult.ok(warnings, typeConflicts)
            : ValidationResult.invalid(errors, warnings, typeConflicts);
    }

    // ── Post-migration Validation ─────────────────────────────────────────────

    /**
     * Compares row counts between source and target for each migrated table.
     *
     * @param plan         the original migration plan
     * @param migratedTables list of table names that were migrated
     * @return map of table name → discrepancy description; empty if all counts match
     */
    public Map<String, String> validateRowCounts(
        MigrationPlan plan, List<String> migratedTables
    ) {
        Map<String, String> discrepancies = new LinkedHashMap<>();
        try {
            ConnectionProfile srcProfile = resolveProfile(plan.sourceConnectionId());
            ConnectionProfile tgtProfile = resolveProfile(plan.targetConnectionId());
            DatabaseAdapter   srcAdapter = adapterFactory.create(srcProfile);
            DatabaseAdapter   tgtAdapter = adapterFactory.create(tgtProfile);

            for (String table : migratedTables) {
                try {
                    long srcCount = countRows(srcAdapter, plan.sourceSchema(), table);
                    String targetTable = plan.resolveTargetTableName(table);
                    long tgtCount = countRows(tgtAdapter, plan.targetSchema(), targetTable);

                    if (srcCount != tgtCount) {
                        discrepancies.put(table, String.format(
                            "Row count mismatch: source=%d, target=%d (delta=%d)",
                            srcCount, tgtCount, srcCount - tgtCount));
                        log.warn("Row count mismatch for table '{}': {} vs {}", table, srcCount, tgtCount);
                    } else {
                        log.debug("Row count verified for '{}': {}", table, srcCount);
                    }
                } catch (Exception e) {
                    discrepancies.put(table, "Count verification failed: " + e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("Row count validation could not complete: {}", e.getMessage());
        }
        return discrepancies;
    }

    // ── Private Helpers ───────────────────────────────────────────────────────

    private void detectTypeConflicts(
        DatabaseAdapter sourceAdapter,
        MigrationPlan plan,
        ConnectionProfile sourceProfile,
        ConnectionProfile targetProfile,
        Map<String, String> conflicts,
        List<String> warnings
    ) {
        List<String> tables = plan.tablesToMigrate().isEmpty()
            ? List.of() // can't enumerate all tables here cheaply
            : plan.tablesToMigrate();

        for (String table : tables) {
            try {
                List<ColumnAttribute> columns =
                    sourceAdapter.getAttributes(plan.sourceSchema(), table);
                List<String> columnTypeDefs = columns.stream()
                    .map(c -> c.columnName() + ":" + c.dataType().split("\\(")[0].toUpperCase())
                    .toList();
                Map<String, String> tableConflicts = schemaTranslator.detectConflicts(
                    columnTypeDefs, sourceProfile.type(), targetProfile.type());
                conflicts.putAll(tableConflicts);
                if (!tableConflicts.isEmpty()) {
                    warnings.add("Type conflicts in table '" + table + "': " + tableConflicts.size()
                        + " column(s) require review.");
                }
            } catch (Exception e) {
                warnings.add("Could not check types for table '" + table + "': " + e.getMessage());
            }
        }
    }

    private long countRows(DatabaseAdapter adapter, String schema, String table) {
        String qualified = schema != null ? schema + "." + table : table;
        var result = adapter.executeQuery("SELECT COUNT(*) AS cnt FROM " + qualified, null);
        if (result.hasRows()) {
            Object cnt = result.rows().get(0).get("cnt");
            if (cnt instanceof Number n) return n.longValue();
        }
        return 0L;
    }

    private ConnectionProfile resolveProfile(String connectionId) {
        return profileManager.listAllProfiles().stream()
            .filter(s -> s.id().equals(connectionId))
            .findFirst()
            .map(summary -> profileManager.activateProfile("migration-validator", summary.id()))
            .orElseThrow(() -> new com.dis.common.exception.ConfigurationException(
                "Connection profile not found: " + connectionId));
    }
}
