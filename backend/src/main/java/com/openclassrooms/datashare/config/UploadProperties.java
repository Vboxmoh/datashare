package com.openclassrooms.datashare.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties(prefix = "upload")
public record UploadProperties(
        DataSize maxSize,
        List<String> forbiddenExtensions
) {
}