package com.dis.common.model;
import com.dis.common.enums.ToolCategory;
/** Metadata snapshot of a registered Tool, safe for JSON serialisation. */
public record ToolDescriptor(String name, String description, ToolCategory category, String parameterSchema) {}
