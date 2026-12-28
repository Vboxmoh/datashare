package com.openclassrooms.datashare.dto;

import org.springframework.core.io.Resource;

public record DownloadedFile(
        Resource content,
        String originalName,
        long size
) {
}