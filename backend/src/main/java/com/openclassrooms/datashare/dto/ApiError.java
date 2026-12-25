package com.openclassrooms.datashare.dto;

public record ApiError(
        int status,
        String message
) {
}