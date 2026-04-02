package com.dis.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for {@code POST /api/query}.
 *
 * @param sessionId    Client session identifier (UUID).
 * @param query        Natural-language query; must be non-blank, max 2000 chars.
 * @param connectionId Optional connection profile ID override. When {@code null},
 *                     the session's active profile is used.
 */
public record QueryRequestDto(
    @NotBlank(message = "sessionId must not be blank")
    String sessionId,

    @NotBlank(message = "query must not be blank")
    @Size(max = 2000, message = "query must not exceed 2000 characters")
    String query,

    String connectionId   // nullable — falls back to session active profile
) {}
