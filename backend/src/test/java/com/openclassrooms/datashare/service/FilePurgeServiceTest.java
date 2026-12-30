package com.openclassrooms.datashare.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.exception.StorageException;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FilePurgeServiceTest {

    @Mock
    private SharedFileRepository fileRepository;
    @Mock
    private StorageService storageService;
    @InjectMocks
    private FilePurgeService filePurgeService;

    private SharedFile expiredFile(String storedName) {
        SharedFile file = new SharedFile();
        file.setStoredName(storedName);
        return file;
    }

    @Test
    void disk_failure_on_one_file_does_not_stop_the_purge() {
        // FP1 - Si le disque refuse de supprimer un fichier, la purge continue avec les autres,
        // et la ligne du fichier en échec est gardée pour être retentée à la purge suivante
        SharedFile failing = expiredFile("en-echec");
        SharedFile deletable = expiredFile("supprimable");
        when(fileRepository.findAllByExpiresAtLessThanEqual(any(Instant.class)))
                .thenReturn(List.of(failing, deletable));
        doThrow(new StorageException("disque indisponible", null)).when(storageService).delete("en-echec");

        int purgedCount = filePurgeService.purgeExpiredFiles();

        assertThat(purgedCount).isEqualTo(1);
        verify(fileRepository, never()).delete(failing);
        verify(storageService).delete("supprimable");
        verify(fileRepository).delete(deletable);
    }
}