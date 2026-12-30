package com.openclassrooms.datashare.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.exception.LinkNotFoundException;
import com.openclassrooms.datashare.exception.WrongFilePasswordException;
import com.openclassrooms.datashare.mapper.FileMapper;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class DownloadServiceTest {

    private static final String LINK_TOKEN = "token-du-lien";

    @Mock
    private SharedFileRepository fileRepository;
    @Mock
    private StorageService storageService;
    @Mock
    private FileMapper fileMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @InjectMocks
    private DownloadService downloadService;

    private SharedFile activeFile() {
        SharedFile file = new SharedFile();
        file.setStoredName("nom-stocke");
        file.setOriginalName("rapport.pdf");
        file.setSize(7L);
        file.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        return file;
    }

    @Test
    void file_missing_from_disk_returns_404() {
        // DS1 - Si la ligne existe mais que le fichier a disparu du disque, le lien est traité comme introuvable
        Resource missing = mock(Resource.class);
        when(missing.exists()).thenReturn(false);
        when(fileRepository.findByDownloadToken(LINK_TOKEN)).thenReturn(Optional.of(activeFile()));
        when(storageService.load("nom-stocke")).thenReturn(missing);

        assertThrows(LinkNotFoundException.class, () -> downloadService.download(LINK_TOKEN, null));
    }

    @Test
    void empty_password_on_a_protected_file_is_refused_without_comparison() {
        // DS2 - Un mot de passe vide est refusé directement, sans lancer de comparaison BCrypt
        SharedFile protectedFile = activeFile();
        protectedFile.setPasswordHash("hash-bcrypt");
        when(fileRepository.findByDownloadToken(LINK_TOKEN)).thenReturn(Optional.of(protectedFile));

        assertThrows(WrongFilePasswordException.class, () -> downloadService.download(LINK_TOKEN, ""));
        verify(passwordEncoder, never()).matches(anyString(), anyString());
        verify(storageService, never()).load(anyString());
    }
}