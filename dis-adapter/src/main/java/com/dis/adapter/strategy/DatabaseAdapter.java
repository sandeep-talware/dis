package com.dis.adapter.strategy;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.QueryResult;
import java.util.List;
import java.util.Map;
/**
 * Strategy interface — one implementation per supported database engine.
 * Add a new DB: implement + annotate @Component + register in DefaultDatabaseAdapterFactory.
 */
public interface DatabaseAdapter {
    void testConnection(ConnectionProfile profile);
    QueryResult executeQuery(ConnectionProfile profile, String sql, int maxRows);
    int executeUpdate(ConnectionProfile profile, String sql);
    List<String> listSchemas(ConnectionProfile profile);
    List<String> listTables(ConnectionProfile profile, String schema);
    List<Map<String, Object>> describeTable(ConnectionProfile profile, String schema, String table);
    String explainQuery(ConnectionProfile profile, String sql);
}
