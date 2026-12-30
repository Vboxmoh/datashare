package com.openclassrooms.datashare.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.openclassrooms.datashare.AbstractIntegrationTest;
import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import com.openclassrooms.datashare.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

// La purge planifiée (cron désactivé en test) est appelée directement, sur la vraie base et le vrai disque
class FilePurgeServiceIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private FilePurgeService filePurgeService;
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

    private long upload(String token, String originalName) throws Exception {
        String body = mockMvc.perform(multipart("/api/files")
                        .file(new MockMultipartFile("file", originalName, "text/plain",
                                "contenu".getBytes(StandardCharsets.UTF_8)))
                        .param("expirationDays", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private void expire(long id) {
        jdbcTemplate.update("UPDATE files SET created_at = now() - interval '2 days', "
                + "expires_at = now() - interval '1 day' WHERE id = ?", id);
    }

    @Test
    void purge_deletes_the_expired_file_and_its_data_and_keeps_the_others() throws Exception {
        // P1 - Seul le fichier expiré est purgé : effacé du disque ET supprimé de la base (US10) ;
        // le fichier encore valide n'est pas touché
        String token = registerAndLogin("lisa@mail.com");
        long expiredId = upload(token, "ancien.txt");
        long activeId = upload(token, "recent.txt");
        String expiredStoredName = fileRepository.findById(expiredId).orElseThrow().getStoredName();
        expire(expiredId);

        int purgedCount = filePurgeService.purgeExpiredFiles();

        assertThat(purgedCount).isEqualTo(1);
        assertThat(fileRepository.findById(expiredId)).isEmpty();
        assertThat(storageService.load(expiredStoredName).exists()).isFalse();
        SharedFile active = fileRepository.findById(activeId).orElseThrow();
        assertThat(storageService.load(active.getStoredName()).exists()).isTrue();
    }

    @Test
    void a_second_purge_does_nothing_and_the_purged_link_no_longer_exists() throws Exception {
        // P2 - Une deuxième purge ne trouve plus rien, et le lien d'un fichier purgé renvoie une erreur explicite (404)
        String token = registerAndLogin("lisa@mail.com");
        long id = upload(token, "ancien.txt");
        String linkToken = fileRepository.findById(id).orElseThrow().getDownloadToken();
        expire(id);
        filePurgeService.purgeExpiredFiles();

        int secondPurgeCount = filePurgeService.purgeExpiredFiles();

        assertThat(secondPurgeCount).isZero();
        mockMvc.perform(get("/api/download/{token}", linkToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Ce lien de téléchargement n'existe pas"));
    }
}