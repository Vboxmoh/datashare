package com.openclassrooms.datashare.dto;

import java.time.Instant;

public record DownloadInfo(
        String originalName,
        Long size,
        Instant expiresAt,
        boolean passwordProtected
) {
}