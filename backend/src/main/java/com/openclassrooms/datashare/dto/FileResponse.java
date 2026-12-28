package com.openclassrooms.datashare.dto;

import java.time.Instant;

public record FileResponse(
        Long id,
        String originalName,
        Long size,
        String downloadUrl,
        boolean passwordProtected,
        String status,
        Instant expiresAt,
        Instant createdAt
) {
}
