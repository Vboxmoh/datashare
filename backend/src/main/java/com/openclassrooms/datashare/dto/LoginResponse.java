package com.openclassrooms.datashare.dto;

public record LoginResponse(
        String token,
        long expiresIn
) {
}