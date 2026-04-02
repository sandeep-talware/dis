package com.dis.common.model;
/** JSON IR produced by the AI intent engine before tool routing. */
public record IntentResult(
    String toolName,
    Object parameters,
    double confidence,
    String rawAiResponse
) {}
