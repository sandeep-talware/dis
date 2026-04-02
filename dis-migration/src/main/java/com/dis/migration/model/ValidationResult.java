package com.dis.migration.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Result of pre-migration validation performed by
 * {@link com.dis.migration.engine.MigrationValidator}.
 *
 * <p>Contains any blocking errors (which prevent migration from starting),
 * non-blocking warnings, and a map of detected column type conflicts between
 * source and target databases.
 *
 * @param valid          {@code true} only if there are no blocking errors.
 * @param errors         Blocking issues (e.g. no permission, unreachable DB).
 * @param warnings       Non-blocking issues (e.g. lossy type conversions).
 * @param typeConflicts  Column path → description of the conflict.
 *                       Key format: {@code "TABLE.COLUMN"}.
 *
 * @since 1.0.0
 */
public record ValidationResult(
    boolean              valid,
    List<String>         errors,
    List<String>         warnings,
    Map<String, String>  typeConflicts   // "TABLE.COLUMN" -> conflict description
) {

    /** Compact constructor — wraps collections as unmodifiable. */
    public ValidationResult {
        errors        = errors        != null ? Collections.unmodifiableList(errors)        : Collections.emptyList();
        warnings      = warnings      != null ? Collections.unmodifiableList(warnings)      : Collections.emptyList();
        typeConflicts = typeConflicts  != null ? Collections.unmodifiableMap(typeConflicts)  : Collections.emptyMap();
    }

    public static ValidationResult ok() {
        return new ValidationResult(true, Collections.emptyList(), Collections.emptyList(), Collections.emptyMap());
    }

    public static ValidationResult ok(List<String> warnings, Map<String, String> typeConflicts) {
        return new ValidationResult(true, Collections.emptyList(), warnings, typeConflicts);
    }

    public static ValidationResult invalid(List<String> errors, List<String> warnings, Map<String, String> typeConflicts) {
        return new ValidationResult(false, errors, warnings, typeConflicts);
    }

    /** Returns {@code true} if there are any type conflicts. */
    public boolean hasTypeConflicts() { return !typeConflicts.isEmpty(); }

    /** Returns {@code true} if there are any warnings. */
    public boolean hasWarnings() { return !warnings.isEmpty(); }
}
