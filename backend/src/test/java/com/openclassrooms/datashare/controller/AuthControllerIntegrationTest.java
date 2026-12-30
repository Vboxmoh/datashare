package com.openclassrooms.datashare.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.openclassrooms.datashare.AbstractIntegrationTest;
import com.openclassrooms.datashare.entity.User;
import com.openclassrooms.datashare.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class AuthControllerIntegrationTest extends AbstractIntegrationTest {

    private static final String EMAIL = "lisa@mail.com";
    private static final String PASSWORD = "motdepasse123";

    @Autowired
    private UserRepository userRepository;

    @AfterEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    private ResultActions register(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    private String loginAndGetToken() throws Exception {
        register(EMAIL, PASSWORD);
        String body = login(EMAIL, PASSWORD).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    @Test
    void register_creates_the_account_and_stores_a_bcrypt_hash() throws Exception {
        // I1 - L'inscription renvoie 201 avec l'utilisateur, sans jamais exposer le mot de passe,
        // et la base contient un hash BCrypt et non le mot de passe en clair
        register("Lisa@Mail.com", PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        User saved = userRepository.findByEmail(EMAIL).orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2").isNotEqualTo(PASSWORD);
    }

    @Test
    void register_with_existing_email_returns_409() throws Exception {
        // I2 - Un email déjà inscrit est refusé avec 409, même écrit avec une autre casse
        register(EMAIL, PASSWORD);

        register("LISA@Mail.com", PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Cet email est déjà utilisé"));
    }

    @Test
    void register_with_invalid_email_returns_400() throws Exception {
        // I3 - Un email mal formé est rejeté par la validation
        register("pas-un-email", PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("L'email n'est pas valide"));
    }

    @Test
    void register_with_short_password_returns_400() throws Exception {
        // I4 - Un mot de passe de moins de 8 caractères est rejeté par la validation
        register(EMAIL, "court")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le mot de passe doit contenir au moins 8 caractères"));
    }

    @Test
    void login_with_valid_credentials_returns_token() throws Exception {
        // I5 - Des identifiants corrects renvoient 200 avec un token et sa durée de validité
        register(EMAIL, PASSWORD);

        login(EMAIL, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(3600000));
    }

    @Test
    void login_with_wrong_password_returns_401() throws Exception {
        // I6 - Un mauvais mot de passe est refusé avec 401
        register(EMAIL, PASSWORD);

        login(EMAIL, "mauvais-mot-de-passe")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Email ou mot de passe incorrect"));
    }

    @Test
    void login_with_unknown_email_returns_401() throws Exception {
        // I7 - Un email inconnu reçoit exactement la même réponse qu'un mauvais mot de passe
        login("inconnu@mail.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Email ou mot de passe incorrect"));
    }

    @Test
    void login_with_invalid_json_returns_400() throws Exception {
        // I8 - Un corps de requête qui n'est pas du JSON valide est refusé avec 400
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{pas du json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le corps de la requête est invalide"));
    }

    @Test
    void protected_route_without_token_returns_401() throws Exception {
        // I9 - Une route protégée sans token est refusée avec 401
        mockMvc.perform(get("/api/files"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentification requise"));
    }

    @Test
    void protected_route_with_invalid_token_returns_401() throws Exception {
        // I10 - Une route protégée avec un faux token est refusée avec 401
        mockMvc.perform(get("/api/files").header(HttpHeaders.AUTHORIZATION, "Bearer faux-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protected_route_with_valid_token_returns_200() throws Exception {
        // I11 - Le token obtenu à la connexion donne accès aux routes protégées
        String token = loginAndGetToken();

        mockMvc.perform(get("/api/files").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
    }
}