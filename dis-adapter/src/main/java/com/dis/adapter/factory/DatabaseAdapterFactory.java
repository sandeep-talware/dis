package com.dis.adapter.factory;
import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.DatabaseType;
import com.dis.common.model.ConnectionProfile;
/** Abstract Factory — resolves the correct DatabaseAdapter for a DatabaseType. */
public interface DatabaseAdapterFactory {
    DatabaseAdapter create(DatabaseType dbType);
    default DatabaseAdapter create(ConnectionProfile profile) { return create(profile.dbType()); }
    boolean supports(DatabaseType dbType);
}
