package com.dis.tools.plugin;
import com.dis.common.enums.ToolCategory;
import com.dis.common.model.ConnectionProfile;
/**
 * Plugin SPI — implement + annotate @Component to auto-register in ToolRegistry.
 * P = parameter record type, R = result type.
 */
public interface Tool<P, R> {
    String name();
    String description();
    ToolCategory category();
    Class<P> parameterType();
    R execute(ConnectionProfile connection, P parameters);
}
