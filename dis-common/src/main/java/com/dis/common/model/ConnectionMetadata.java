package com.dis.common.model;
import java.util.List;
public record ConnectionMetadata(String description, String environment, String team, List<String> tags) {}
