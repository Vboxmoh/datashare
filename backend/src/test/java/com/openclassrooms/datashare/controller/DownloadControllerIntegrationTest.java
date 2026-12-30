package com.openclassrooms.datashare.controller;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.openclassrooms.datashare.AbstractIntegrationTest;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import com.openclassrooms.datashare.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

// Le destinataire n'est pas connecté : aucune requête de téléchargement n'envoie de token JWT
class DownloadControllerIntegrationTest extends AbstractIntegrationTest {

    private static final byte[] CONTENT = "contenu du fichier".getBytes(StandardCharsets.UTF_8);
    private static final String OWNER_EMAIL = "lisa@mail.com";

    @Autowired
    private SharedFileRepository fileRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanDatabase() {
        fileRepository.deleteAll();
        userRepository.deleteAll();
    }

    // Uploade un fichier avec le compte du propriétaire et renvoie le token de son lien de téléchargement
    private String uploadAndGetLinkToken(String originalName, String password) throws Exception {
        String ownerToken = registerAndLogin(OWNER_EMAIL);
        MockMultipartHttpServletRequestBuilder request = multipart("/api/files")
                .file(new MockMultipartFile("file", originalName, "application/pdf", CONTENT));
        request.param("expirationDays", "7");
        if (password != null) {
            request.param("password", password);
        }
        String body = mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andReturn().getResponse().getContentAsString();
        String downloadUrl = JsonPath.read(body, "$.downloadUrl");
        return downloadUrl.substring(downloadUrl.lastIndexOf('/') + 1);
    }

    private void expire(String linkToken) {
        jdbcTemplate.update("UPDATE files SET created_at = now() - interval '2 days', "
                + "expires_at = now() - interval '1 day' WHERE download_token = ?", linkToken);
    }

    @Test
    void link_info_is_public_and_describes_the_file() throws Exception {
        // D1 - Sans être connecté, le destinataire voit le nom, le type, la taille, la date d'expiration
        // et si le fichier est protégé (métadonnées demandées par l'US02)
        String linkToken = uploadAndGetLinkToken("rapport.pdf", null);

        mockMvc.perform(get("/api/download/{token}", linkToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.originalName").value("rapport.pdf"))
                .andExpect(jsonPath("$.mimeType").value("application/pdf"))
                .andExpect(jsonPath("$.size").value(CONTENT.length))
                .andExpect(jsonPath("$.expiresAt").exists())
                .andExpect(jsonPath("$.passwordProtected").value(false));
    }

    @Test
    void download_returns_the_exact_content_with_safe_headers() throws Exception {
        // D2 - Le fichier est renvoyé à l'identique, forcé en téléchargement et jamais interprété par le navigateur
        String linkToken = uploadAndGetLinkToken("rapport.pdf", null);

        mockMvc.perform(post("/api/download/{token}", linkToken))
                .andExpect(status().isOk())
                .andExpect(content().bytes(CONTENT))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(CONTENT.length)))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void download_keeps_an_accented_file_name() throws Exception {
        // D3 - Un nom accentué est transmis correctement au navigateur (encodage UTF-8 du nom)
        String linkToken = uploadAndGetLinkToken("résumé.pdf", null);

        mockMvc.perform(post("/api/download/{token}", linkToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        containsString("filename*=UTF-8''r%C3%A9sum%C3%A9.pdf")));
    }

    @Test
    void unknown_link_returns_404() throws Exception {
        // D4 - Un lien qui n'existe pas renvoie 404, en consultation comme en téléchargement
        mockMvc.perform(get("/api/download/{token}", "lien-inexistant"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ce lien de téléchargement n'existe pas"));
        mockMvc.perform(post("/api/download/{token}", "lien-inexistant"))
                .andExpect(status().isNotFound());
    }

    @Test
    void expired_link_returns_410() throws Exception {
        // D5 - Un lien expiré (pas encore purgé) renvoie 410 Gone, en consultation comme en téléchargement
        String linkToken = uploadAndGetLinkToken("rapport.pdf", null);
        expire(linkToken);

        mockMvc.perform(get("/api/download/{token}", linkToken))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.message").value("Ce fichier n'est plus disponible en téléchargement car il a expiré."));
        mockMvc.perform(post("/api/download/{token}", linkToken))
                .andExpect(status().isGone());
    }

    @Test
    void protected_file_is_announced_as_protected() throws Exception {
        // D6 - Les infos d'un fichier protégé indiquent qu'un mot de passe est demandé
        String linkToken = uploadAndGetLinkToken("rapport.pdf", "secret123");

        mockMvc.perform(get("/api/download/{token}", linkToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordProtected").value(true));
    }

    @Test
    void protected_file_without_password_returns_401() throws Exception {
        // D7 - Un fichier protégé ne se télécharge pas sans mot de passe
        String linkToken = uploadAndGetLinkToken("rapport.pdf", "secret123");

        mockMvc.perform(post("/api/download/{token}", linkToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Le mot de passe est incorrect"));
    }

    @Test
    void protected_file_with_wrong_password_returns_401() throws Exception {
        // D8 - Un mauvais mot de passe est refusé avec 401
        String linkToken = uploadAndGetLinkToken("rapport.pdf", "secret123");

        mockMvc.perform(post("/api/download/{token}", linkToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"password": "mauvais1"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Le mot de passe est incorrect"));
    }

    @Test
    void protected_file_with_right_password_is_downloaded() throws Exception {
        // D9 - Avec le bon mot de passe, le fichier protégé est téléchargé à l'identique
        String linkToken = uploadAndGetLinkToken("rapport.pdf", "secret123");

        mockMvc.perform(post("/api/download/{token}", linkToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"password": "secret123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().bytes(CONTENT));
    }
}