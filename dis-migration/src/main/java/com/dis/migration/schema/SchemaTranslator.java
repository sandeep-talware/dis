package com.dis.migration.schema;
import com.dis.common.enums.DatabaseType;
/** Translates DDL from source dialect to target dialect. */
public interface SchemaTranslator {
    String translate(String sourceDdl, DatabaseType sourceType, DatabaseType targetType);
}
