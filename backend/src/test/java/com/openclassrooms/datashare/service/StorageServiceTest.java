package com.openclassrooms.datashare.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.openclassrooms.datashare.exception.StorageException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

// Objet réel sur un dossier temporaire créé puis supprimé par JUnit
class StorageServiceTest {

    @TempDir
    Path tempDir;

    private Path storageRoot;
    private StorageService storageService;

    @BeforeEach
    void setUp() {
        storageRoot = tempDir.resolve("storage");
        storageService = new StorageService(storageRoot.toString());
    }

    private InputStream content(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void constructor_creates_the_storage_folder() {
        // ST1 - Le dossier de stockage est créé au démarrage s'il n'existe pas
        assertThat(storageRoot).isDirectory();
    }

    @Test
    void saved_file_can_be_loaded_with_the_same_content() throws IOException {
        // ST2 - Un fichier enregistré se relit à l'identique
        storageService.save(content("contenu du fichier"), "abc");

        Resource loaded = storageService.load("abc");

        assertThat(loaded.exists()).isTrue();
        assertThat(loaded.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("contenu du fichier");
    }

    @Test
    void delete_removes_the_file_and_ignores_a_missing_one() {
        // ST3 - La suppression efface le fichier, et supprimer un fichier absent ne provoque pas d'erreur
        storageService.save(content("contenu"), "abc");

        storageService.delete("abc");
        storageService.delete("inexistant");

        assertThat(storageService.load("abc").exists()).isFalse();
    }

    @Test
    void path_outside_the_storage_folder_is_rejected() {
        // ST4 - Un nom qui tente de sortir du dossier de stockage (../) est refusé
        assertThrows(IllegalArgumentException.class, () -> storageService.load("../secret.txt"));
        assertThrows(IllegalArgumentException.class, () -> storageService.save(content("pirate"), "../../pirate.txt"));
    }

    @Test
    void saving_twice_with_the_same_name_throws_StorageException() {
        // ST5 - Un fichier existant n'est jamais écrasé : une deuxième écriture du même nom échoue
        storageService.save(content("premier"), "abc");

        assertThrows(StorageException.class, () -> storageService.save(content("second"), "abc"));
    }
}