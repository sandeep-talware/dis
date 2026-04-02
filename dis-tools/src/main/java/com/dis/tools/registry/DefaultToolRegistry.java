package com.dis.tools.registry;
import com.dis.common.model.ToolDescriptor;
import com.dis.tools.plugin.Tool;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
/** Default ToolRegistry — all Tool beans injected by Spring, registered at startup. */
@Slf4j
@Component
public class DefaultToolRegistry implements ToolRegistry {
    private final List<Tool<?, ?>> discoveredTools;
    private final Map<String, Tool<?, ?>> registry = new ConcurrentHashMap<>();
    public DefaultToolRegistry(List<Tool<?, ?>> discoveredTools) { this.discoveredTools = discoveredTools; }
    @PostConstruct
    public void init() {
        discoveredTools.forEach(this::register);
        log.info("ToolRegistry initialized with {} tools: {}", registry.size(), registry.keySet());
    }
    @Override public void register(Tool<?, ?> tool) { registry.put(tool.name(), tool); }
    @Override public Optional<Tool<?, ?>> findByName(String name) { return Optional.ofNullable(registry.get(name)); }
    @Override public Collection<Tool<?, ?>> listAll() { return Collections.unmodifiableCollection(registry.values()); }
    @Override public Collection<ToolDescriptor> listDescriptors() {
        return registry.values().stream().map(t -> new ToolDescriptor(t.name(), t.description(), t.category(), null)).toList();
    }
}
