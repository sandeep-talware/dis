package com.dis.ai.router;
import com.dis.common.exceptions.AiException;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.IntentResult;
import com.dis.common.utils.JsonUtils;
import com.dis.tools.plugin.Tool;
import com.dis.tools.registry.ToolRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
/**
 * Resolves Tool by name, deserialises parameters, and delegates execution.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultToolRouter implements ToolRouter {
    private final ToolRegistry toolRegistry;
    @Override
    @SuppressWarnings("unchecked")
    public Object route(IntentResult intent, ConnectionProfile conn) {
        Tool<Object, Object> tool = (Tool<Object, Object>) toolRegistry
            .findByName(intent.toolName())
            .orElseThrow(() -> new AiException("No tool for name: " + intent.toolName()));
        Object params;
        try {
            params = JsonUtils.fromJson(JsonUtils.toJson(intent.parameters()), tool.parameterType());
        } catch (Exception e) { throw new AiException("Param deserialisation failed for: " + intent.toolName(), e); }
        log.info("Routing intent '{}' to tool '{}'", intent.toolName(), tool.name());
        return tool.execute(conn, params);
    }
}
