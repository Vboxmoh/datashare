package com.openclassrooms.datashare.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

// Objet réel, sans mock : JwtService n'a besoin que d'une clé et d'une durée
class JwtServiceTest {

    private static final String SECRET = "ZGF0YXNoYXJlLXRlc3Qtc2VjcmV0LWtleS1ub3QtZm9yLXByb2R1Y3Rpb24=";
    private static final String OTHER_SECRET = "YW5vdGhlci1zZWNyZXQta2V5LXVzZWQtdG8tc2lnbi1mb3JlaWduLXRva2Vucw==";
    private static final String EMAIL = "lisa@mail.com";

    private final JwtService jwtService = new JwtService(SECRET, 3600000L);

    @Test
    void generated_token_contains_the_email() {
        // J1 - Le token généré permet de retrouver l'email de l'utilisateur
        String token = jwtService.generateToken(EMAIL);

        assertThat(token.split("\\.")).hasSize(3);
        assertThat(jwtService.extractEmail(token)).isEqualTo(EMAIL);
        assertThat(jwtService.getExpirationMs()).isEqualTo(3600000L);
    }

    @Test
    void token_signed_with_another_key_is_rejected() {
        // J2 - Un token signé avec une autre clé (forgé) est refusé
        String foreignToken = new JwtService(OTHER_SECRET, 3600000L).generateToken(EMAIL);

        assertThrows(JwtException.class, () -> jwtService.extractEmail(foreignToken));
    }

    @Test
    void expired_token_is_rejected() {
        // J3 - Un token dont la date d'expiration est passée est refusé
        String expiredToken = new JwtService(SECRET, -1000L).generateToken(EMAIL);

        assertThrows(ExpiredJwtException.class, () -> jwtService.extractEmail(expiredToken));
    }

    @Test
    void malformed_token_is_rejected() {
        // J4 - Une chaîne qui n'est pas un JWT est refusée
        assertThrows(JwtException.class, () -> jwtService.extractEmail("pas-un-jwt"));
    }
}