package com.openclassrooms.datashare.service;

import com.openclassrooms.datashare.dto.DownloadInfo;
import com.openclassrooms.datashare.dto.DownloadedFile;
import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.exception.FileExpiredException;
import com.openclassrooms.datashare.exception.LinkNotFoundException;
import com.openclassrooms.datashare.mapper.FileMapper;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DownloadService {

    private final SharedFileRepository fileRepository;
    private final StorageService storageService;
    private final FileMapper fileMapper;

    @Transactional(readOnly = true)
    public DownloadInfo getInfo(String token) {
        SharedFile file = findAvailable(token);
        return fileMapper.toDownloadInfo(file, file.getPasswordHash() != null);
    }

    @Transactional(readOnly = true)
    public DownloadedFile download(String token) {
        SharedFile file = findAvailable(token);
        Resource content = storageService.load(file.getStoredName());
        if (!content.exists()) {
            throw new LinkNotFoundException();
        }
        return new DownloadedFile(content, file.getOriginalName(), file.getSize());
    }

    private SharedFile findAvailable(String token) {
        SharedFile file = fileRepository.findByDownloadToken(token)
                .orElseThrow(LinkNotFoundException::new);
        if (file.isPurged() || !file.getExpiresAt().isAfter(Instant.now())) {
            throw new FileExpiredException();
        }
        return file;
    }
}