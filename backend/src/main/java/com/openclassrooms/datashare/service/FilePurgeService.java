package com.openclassrooms.datashare.service;

import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.exception.StorageException;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class FilePurgeService {

    private final SharedFileRepository fileRepository;
    private final StorageService storageService;

    @Scheduled(cron = "${purge.cron}", zone = "${purge.zone}")
    @Transactional
    public int purgeExpiredFiles() {
        List<SharedFile> expiredFiles = fileRepository.findAllByPurgedFalseAndExpiresAtLessThanEqual(Instant.now());
        int purgedCount = 0;
        for (SharedFile file : expiredFiles) {
            try {
                storageService.delete(file.getStoredName());
                file.setPurged(true);
                purgedCount++;
            } catch (StorageException ex) {
                log.error("Purge impossible pour le fichier {}", file.getId(), ex);
            }
        }
        log.info("Purge terminée : {} fichier(s) supprimé(s) sur {} expiré(s)", purgedCount, expiredFiles.size());
        return purgedCount;
    }
}