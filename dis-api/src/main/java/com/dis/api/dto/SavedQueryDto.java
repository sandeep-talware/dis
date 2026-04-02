package com.dis.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request / response DTO for saved queries.
 * Used for both creation ({@code POST /api/saved-queries}) and listing.
 *
 * @param name                 Short, descriptive name (required).
 * @param description          Optional longer explanation.
 * @param naturalLanguageQuery The original natural-language query.
 * @param generatedSql         The AI-generated SQL (may be {@code null} for schema tools).
 * @param connectionId         The connection profile this query targets.
 * @param tags                 User-defined tags for categorisation.
 */
public record SavedQueryDto(
    @NotBlank(message = "name must not be blank")
    @Size(max = 200)
    String name,

    String description,

    @NotBlank(message = "naturalLanguageQuery must not be blank")
    String naturalLanguageQuery,

    String       generatedSql,    // nullable

    @NotBlank(message = "connectionId must not be blank")
    String       connectionId,

    List<String> tags
) {}
