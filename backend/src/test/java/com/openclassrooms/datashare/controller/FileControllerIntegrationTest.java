package com.openclassrooms.datashare.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.openclassrooms.datashare.AbstractIntegrationTest;
import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import com.openclassrooms.datashare.repository.UserRepository;
import com.openclassrooms.datashare.service.StorageService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

class FileControllerIntegrationTest extends AbstractIntegrationTest {

    private static final byte[] CONTENT = "contenu du fichier".getBytes(StandardCharsets.UTF_8);
    private static final String EMAIL_A = "lisa@mail.com";
    private static final String EMAIL_B = "tom@mail.com";

    @Autowired
    private SharedFileRepository fileRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private StorageService storageService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanDatabase() {
        fileRepository.deleteAll();
        userRepository.deleteAll();
    }

    private MockMultipartFile file(String originalName) {
        return new MockMultipartFile("file", originalName, "application/pdf", CONTENT);
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private long upload(String token, String originalName) throws Exception {
        String body = mockMvc.perform(multipart("/api/files")
                        .file(file(originalName))
                        .param("expirationDays", "7")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    @Test
    void upload_returns_201_with_the_link_and_stores_the_file() throws Exception {
        // F1 - L'upload renvoie 201 avec un lien de téléchargement unique, et le fichier est bien écrit sur le disque
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(multipart("/api/files")
                        .file(file("rapport.pdf"))
                        .param("expirationDays", "3")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.originalName").value("rapport.pdf"))
                .andExpect(jsonPath("$.size").value(CONTENT.length))
                .andExpect(jsonPath("$.downloadUrl").value(matchesPattern(".+/download/[A-Za-z0-9_-]{43}$")))
                .andExpect(jsonPath("$.passwordProtected").value(false))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        SharedFile saved = fileRepository.findAll().get(0);
        Instant expectedExpiration = Instant.now().plus(3, ChronoUnit.DAYS);
        assertThat(saved.getExpiresAt()).isBetween(expectedExpiration.minusSeconds(60), expectedExpiration.plusSeconds(60));
        assertThat(saved.getPasswordHash()).isNull();
        assertThat(storageService.load(saved.getStoredName()).getContentAsByteArray()).isEqualTo(CONTENT);
    }

    @Test
    void upload_with_password_stores_only_a_bcrypt_hash() throws Exception {
        // F2 - Un mot de passe de fichier est accepté et seul son hash BCrypt est enregistré
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(multipart("/api/files")
                        .file(file("rapport.pdf"))
                        .param("expirationDays", "7")
                        .param("password", "secret123")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.passwordProtected").value(true));

        SharedFile saved = fileRepository.findAll().get(0);
        assertThat(saved.getPasswordHash()).startsWith("$2").isNotEqualTo("secret123");
    }

    @Test
    void upload_of_an_empty_file_returns_400() throws Exception {
        // F3 - Un fichier vide est refusé
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(multipart("/api/files")
                        .file(new MockMultipartFile("file", "vide.txt", "text/plain", new byte[0]))
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier est vide"));
    }

    @Test
    void upload_without_file_returns_400() throws Exception {
        // F4 - Une requête sans fichier est refusée
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(multipart("/api/files")
                        .param("expirationDays", "7")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le fichier est vide"));
    }

    @Test
    void upload_of_a_forbidden_extension_returns_400() throws Exception {
        // F5 - Une extension interdite est refusée, quelle que soit sa casse (.EXE)
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(multipart("/api/files")
                        .file(file("installeur.EXE"))
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ce type de fichier n'est pas autorisé"));
        assertThat(fileRepository.count()).isZero();
    }

    @Test
    void upload_with_expiration_out_of_range_returns_400() throws Exception {
        // F6 - Une durée d'expiration hors de 1 à 7 jours est refusée
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(multipart("/api/files")
                        .file(file("rapport.pdf"))
                        .param("expirationDays", "8")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La durée d'expiration doit être comprise entre 1 et 7 jours"));
    }

    @Test
    void upload_with_too_short_password_returns_400() throws Exception {
        // F7 - Un mot de passe de fichier de moins de 6 caractères est refusé
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(multipart("/api/files")
                        .file(file("rapport.pdf"))
                        .param("password", "abc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Le mot de passe du fichier doit contenir au moins 6 caractères"));
    }

    @Test
    void upload_without_token_returns_401() throws Exception {
        // F8 - L'upload est réservé aux utilisateurs connectés
        mockMvc.perform(multipart("/api/files").file(file("rapport.pdf")))
                .andExpect(status().isUnauthorized());
        assertThat(fileRepository.count()).isZero();
    }

    @Test
    void list_returns_only_own_files_newest_first() throws Exception {
        // F9 - Mon espace ne montre que les fichiers de l'utilisateur, du plus récent au plus ancien
        String tokenA = registerAndLogin(EMAIL_A);
        String tokenB = registerAndLogin(EMAIL_B);
        upload(tokenA, "premier.pdf");
        upload(tokenA, "second.pdf");
        upload(tokenB, "fichier-de-tom.pdf");

        mockMvc.perform(get("/api/files").header(HttpHeaders.AUTHORIZATION, bearer(tokenA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].originalName").value("second.pdf"))
                .andExpect(jsonPath("$[1].originalName").value("premier.pdf"));
    }

    @Test
    void list_shows_expired_files_with_the_EXPIRED_status() throws Exception {
        // F10 - Un fichier dont la date d'expiration est passée reste listé, avec le statut EXPIRED
        String token = registerAndLogin(EMAIL_A);
        long id = upload(token, "ancien.pdf");
        jdbcTemplate.update("UPDATE files SET created_at = now() - interval '2 days', "
                + "expires_at = now() - interval '1 day' WHERE id = ?", id);

        mockMvc.perform(get("/api/files").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].originalName").value("ancien.pdf"))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"));
    }

    @Test
    void owner_can_delete_a_file_from_database_and_disk() throws Exception {
        // F11 - Le propriétaire supprime son fichier : 204, ligne supprimée et fichier effacé du disque
        String token = registerAndLogin(EMAIL_A);
        long id = upload(token, "rapport.pdf");
        String storedName = fileRepository.findById(id).orElseThrow().getStoredName();

        mockMvc.perform(delete("/api/files/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isNoContent());

        assertThat(fileRepository.findById(id)).isEmpty();
        assertThat(storageService.load(storedName).exists()).isFalse();
    }

    @Test
    void deleting_another_user_file_returns_404_and_keeps_the_file() throws Exception {
        // F12 - Protection IDOR : un utilisateur ne peut pas supprimer le fichier d'un autre, et ne sait même pas qu'il existe
        String tokenA = registerAndLogin(EMAIL_A);
        String tokenB = registerAndLogin(EMAIL_B);
        long id = upload(tokenA, "rapport.pdf");
        String storedName = fileRepository.findById(id).orElseThrow().getStoredName();

        mockMvc.perform(delete("/api/files/{id}", id).header(HttpHeaders.AUTHORIZATION, bearer(tokenB)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ce fichier est introuvable"));

        assertThat(fileRepository.findById(id)).isPresent();
        assertThat(storageService.load(storedName).exists()).isTrue();
    }

    @Test
    void deleting_an_unknown_file_returns_404() throws Exception {
        // F13 - La suppression d'un identifiant inexistant renvoie 404
        String token = registerAndLogin(EMAIL_A);

        mockMvc.perform(delete("/api/files/{id}", 999999).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isNotFound());
    }
}