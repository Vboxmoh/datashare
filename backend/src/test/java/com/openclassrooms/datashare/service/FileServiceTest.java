package com.openclassrooms.datashare.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.openclassrooms.datashare.config.UploadProperties;
import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.entity.User;
import com.openclassrooms.datashare.exception.ApiException;
import com.openclassrooms.datashare.exception.FileTooLargeException;
import com.openclassrooms.datashare.mapper.FileMapper;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import com.openclassrooms.datashare.repository.UserRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

@ExtendWith(MockitoExtension.class)
class FileServiceTest {

    private static final String OWNER_EMAIL = "lisa@mail.com";
    private static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final String TOKEN_PATTERN = "[A-Za-z0-9_-]{43}";

    @Mock
    private SharedFileRepository fileRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private StorageService storageService;
    @Mock
    private FileMapper fileMapper;
    @Mock
    private PasswordEncoder passwordEncoder;

    private FileService fileService;

    @BeforeEach
    void setUp() {
        UploadProperties uploadProperties = new UploadProperties(DataSize.ofGigabytes(1), List.of("exe", "sh"));
        fileService = new FileService(fileRepository, userRepository, storageService, fileMapper,
                uploadProperties, passwordEncoder, "http://localhost:4200");
    }

    private MockMultipartFile textFile(String originalName) {
        return new MockMultipartFile("file", originalName, "text/plain",
                "contenu".getBytes(StandardCharsets.UTF_8));
    }

    private void ownerExists() {
        User owner = new User();
        owner.setEmail(OWNER_EMAIL);
        when(userRepository.findByEmail(OWNER_EMAIL)).thenReturn(Optional.of(owner));
    }

    private void databaseSavesWhatItReceives() {
        when(fileRepository.save(any(SharedFile.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void file_larger_than_1GB_is_rejected_before_anything_is_written() {
        // FS1 - Un fichier de 1 Go + 1 octet est refusé, rien n'est écrit sur le disque
        MultipartFile hugeFile = mock(MultipartFile.class);
        when(hugeFile.isEmpty()).thenReturn(false);
        when(hugeFile.getSize()).thenReturn(DataSize.ofGigabytes(1).toBytes() + 1);

        assertThrows(FileTooLargeException.class, () -> fileService.upload(hugeFile, 7, null, OWNER_EMAIL));
        verify(storageService, never()).save(any(), any());
    }

    @Test
    void unreadable_file_returns_400_and_nothing_is_saved() throws IOException {
        // FS2 - Un fichier impossible à lire renvoie une erreur 400 et aucune ligne n'est créée en base
        MultipartFile unreadable = mock(MultipartFile.class);
        when(unreadable.isEmpty()).thenReturn(false);
        when(unreadable.getSize()).thenReturn(10L);
        when(unreadable.getOriginalFilename()).thenReturn("notes.txt");
        when(unreadable.getInputStream()).thenThrow(new IOException("lecture impossible"));
        ownerExists();

        ApiException exception = assertThrows(ApiException.class,
                () -> fileService.upload(unreadable, 7, null, OWNER_EMAIL));

        assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(exception.getMessage()).isEqualTo("Le fichier n'a pas pu être lu");
        verify(fileRepository, never()).save(any());
    }

    @Test
    void database_failure_deletes_the_file_already_written() {
        // FS3 - Si l'enregistrement en base échoue, le fichier déjà écrit sur le disque est supprimé (pas d'orphelin)
        ownerExists();
        when(fileRepository.save(any(SharedFile.class))).thenThrow(new RuntimeException("base indisponible"));

        assertThrows(RuntimeException.class,
                () -> fileService.upload(textFile("notes.txt"), 7, null, OWNER_EMAIL));

        ArgumentCaptor<String> storedName = ArgumentCaptor.forClass(String.class);
        verify(storageService).save(any(InputStream.class), storedName.capture());
        verify(storageService).delete(storedName.getValue());
    }

    @Test
    void unknown_owner_returns_401() {
        // FS4 - Un token valide dont l'utilisateur n'existe plus en base est refusé avec 401
        when(userRepository.findByEmail(OWNER_EMAIL)).thenReturn(Optional.empty());

        ApiException exception = assertThrows(ApiException.class,
                () -> fileService.upload(textFile("notes.txt"), 7, null, OWNER_EMAIL));

        assertThat(exception.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        verify(storageService, never()).save(any(), any());
    }

    @Test
    void path_in_the_file_name_is_removed() {
        // FS5 - Un nom contenant un chemin (../../secret/rapport.pdf) est réduit au seul nom du fichier
        ownerExists();
        databaseSavesWhatItReceives();

        fileService.upload(textFile("../../secret/rapport.pdf"), 7, null, OWNER_EMAIL);

        ArgumentCaptor<SharedFile> saved = ArgumentCaptor.forClass(SharedFile.class);
        verify(fileRepository).save(saved.capture());
        assertThat(saved.getValue().getOriginalName()).isEqualTo("rapport.pdf");
    }

    @Test
    void empty_file_name_is_replaced_by_a_default_name() {
        // FS6 - Un fichier envoyé sans nom reçoit le nom par défaut « fichier »
        ownerExists();
        databaseSavesWhatItReceives();

        fileService.upload(textFile(""), 7, null, OWNER_EMAIL);

        ArgumentCaptor<SharedFile> saved = ArgumentCaptor.forClass(SharedFile.class);
        verify(fileRepository).save(saved.capture());
        assertThat(saved.getValue().getOriginalName()).isEqualTo("fichier");
    }

    @Test
    void each_upload_gets_a_unique_random_token_and_stored_name() {
        // FS7 - Chaque upload reçoit un token de lien aléatoire (43 caractères URL-safe) et un nom de stockage UUID, tous uniques
        ownerExists();
        databaseSavesWhatItReceives();

        fileService.upload(textFile("a.txt"), 7, null, OWNER_EMAIL);
        fileService.upload(textFile("a.txt"), 7, null, OWNER_EMAIL);

        ArgumentCaptor<SharedFile> saved = ArgumentCaptor.forClass(SharedFile.class);
        verify(fileRepository, times(2)).save(saved.capture());
        SharedFile first = saved.getAllValues().get(0);
        SharedFile second = saved.getAllValues().get(1);
        assertThat(first.getDownloadToken()).matches(TOKEN_PATTERN).isNotEqualTo(second.getDownloadToken());
        assertThat(first.getStoredName()).matches(UUID_PATTERN).isNotEqualTo(second.getStoredName());
        verify(storageService).save(any(InputStream.class), eq(first.getStoredName()));
    }
}
