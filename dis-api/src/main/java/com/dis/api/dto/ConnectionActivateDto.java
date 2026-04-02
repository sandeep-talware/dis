package com.dis.api.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request body for {@code POST /api/connections/activate}.
 *
 * @param sessionId  Session that will be bound to the profile.
 * @param profileId  Profile ID to activate for the session.
 */
public record ConnectionActivateDto(
    @NotBlank(message = "sessionId must not be blank") String sessionId,
    @NotBlank(message = "profileId must not be blank") String profileId
) {}
