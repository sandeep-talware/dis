package com.dis.migration.validate;
import com.dis.common.model.ConnectionProfile;
import java.util.List;
/** Post-migration validator — compares row counts and checksums. */
public interface MigrationValidator {
    ValidationReport validate(ConnectionProfile source, ConnectionProfile target, List<String> tables);
    record ValidationReport(List<TableValidation> tableResults, boolean passed, String summary) {}
    record TableValidation(String tableName, long sourceRowCount, long targetRowCount, boolean rowCountMatch, String errorMessage) {}
}
