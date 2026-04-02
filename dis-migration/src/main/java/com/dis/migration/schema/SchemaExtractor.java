package com.dis.migration.schema;
import com.dis.common.model.ConnectionProfile;
import java.util.List;
public interface SchemaExtractor {
    List<TableSchema> extractAll(ConnectionProfile source);
    TableSchema extractTable(ConnectionProfile source, String schema, String tableName);
    record TableSchema(String schema, String name, List<ColumnDef> columns, String originalDdl) {}
    record ColumnDef(String name, String dataType, boolean nullable, int size, int precision, int scale) {}
}
