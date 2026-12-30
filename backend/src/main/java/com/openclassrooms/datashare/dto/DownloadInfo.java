package com.openclassrooms.datashare.dto;

import java.time.Instant;

public record DownloadInfo(
        String originalName,
        String mimeType,
        Long size,
        Instant expiresAt,
        boolean passwordProtected
) {
}