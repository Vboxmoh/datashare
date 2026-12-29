package com.openclassrooms.datashare.service;

import com.openclassrooms.datashare.config.UploadProperties;
import com.openclassrooms.datashare.dto.FileResponse;
import com.openclassrooms.datashare.entity.SharedFile;
import com.openclassrooms.datashare.entity.User;
import com.openclassrooms.datashare.exception.ApiException;
import com.openclassrooms.datashare.exception.EmptyFileException;
import com.openclassrooms.datashare.exception.FileTooLargeException;
import com.openclassrooms.datashare.exception.ForbiddenFileTypeException;
import com.openclassrooms.datashare.exception.InvalidExpirationException;
import com.openclassrooms.datashare.exception.InvalidFilePasswordException;
import com.openclassrooms.datashare.exception.SharedFileNotFoundException;
import com.openclassrooms.datashare.mapper.FileMapper;
import com.openclassrooms.datashare.repository.SharedFileRepository;
import com.openclassrooms.datashare.repository.UserRepository;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
public class FileService {

    private static final int MIN_EXPIRATION_DAYS = 1;
    private static final int MAX_EXPIRATION_DAYS = 7;
    private static final int MIN_PASSWORD_LENGTH = 6;
    private static final int TOKEN_BYTES = 32;
    private static final int MAX_NAME_LENGTH = 255;

    private final SecureRandom secureRandom = new SecureRandom();
    private final SharedFileRepository fileRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;
    private final FileMapper fileMapper;
    private final UploadProperties uploadProperties;
    private final PasswordEncoder passwordEncoder;
    private final String frontendUrl;

    public FileService(SharedFileRepository fileRepository,
                       UserRepository userRepository,
                       StorageService storageService,
                       FileMapper fileMapper,
                       UploadProperties uploadProperties,
                       PasswordEncoder passwordEncoder,
                       @Value("${app.frontend-url}") String frontendUrl) {
        this.fileRepository = fileRepository;
        this.userRepository = userRepository;
        this.storageService = storageService;
        this.fileMapper = fileMapper;
        this.uploadProperties = uploadProperties;
        this.passwordEncoder = passwordEncoder;
        this.frontendUrl = frontendUrl;
    }

    @Transactional(readOnly = true)
    public List<FileResponse> getFiles(String ownerEmail) {
        return fileRepository.findAllByOwner_EmailOrderByCreatedAtDescIdDesc(ownerEmail)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public FileResponse upload(MultipartFile file, int expirationDays, String password, String ownerEmail) {
        validateFile(file);
        validateExpiration(expirationDays);
        validatePassword(password);
        User owner = userRepository.findByEmail(ownerEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Authentification requise"));

        SharedFile sharedFile = new SharedFile();
        sharedFile.setOriginalName(cleanName(file.getOriginalFilename()));
        sharedFile.setStoredName(UUID.randomUUID().toString());
        sharedFile.setSize(file.getSize());
        sharedFile.setMimeType(file.getContentType());
        sharedFile.setDownloadToken(generateToken());
        sharedFile.setExpiresAt(Instant.now().plus(expirationDays, ChronoUnit.DAYS));
        sharedFile.setOwner(owner);
        if (StringUtils.hasLength(password)) {
            sharedFile.setPasswordHash(passwordEncoder.encode(password));
        }

        try (InputStream content = file.getInputStream()) {
            storageService.save(content, sharedFile.getStoredName());
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Le fichier n'a pas pu être lu");
        }

        try {
            return toResponse(fileRepository.save(sharedFile));
        } catch (RuntimeException ex) {
            storageService.delete(sharedFile.getStoredName());
            throw ex;
        }
    }

    @Transactional
    public void delete(Long id, String ownerEmail) {
        SharedFile file = fileRepository.findByIdAndOwner_Email(id, ownerEmail)
                .orElseThrow(SharedFileNotFoundException::new);
        fileRepository.delete(file);
        fileRepository.flush();
        storageService.delete(file.getStoredName());
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new EmptyFileException();
        }
        if (file.getSize() > uploadProperties.maxSize().toBytes()) {
            throw new FileTooLargeException();
        }
        String extension = StringUtils.getFilenameExtension(file.getOriginalFilename());
        if (extension != null && uploadProperties.forbiddenExtensions().contains(extension.toLowerCase(Locale.ROOT))) {
            throw new ForbiddenFileTypeException();
        }
    }

    private void validateExpiration(int expirationDays) {
        if (expirationDays < MIN_EXPIRATION_DAYS || expirationDays > MAX_EXPIRATION_DAYS) {
            throw new InvalidExpirationException();
        }
    }

    private void validatePassword(String password) {
        if (StringUtils.hasLength(password) && password.length() < MIN_PASSWORD_LENGTH) {
            throw new InvalidFilePasswordException();
        }
    }

    private String cleanName(String originalFilename) {
        String name = StringUtils.getFilename(StringUtils.cleanPath(originalFilename == null ? "" : originalFilename));
        if (!StringUtils.hasText(name)) {
            return "fichier";
        }
        return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name;
    }

    private String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private FileResponse toResponse(SharedFile file) {
        String status = file.getExpiresAt().isAfter(Instant.now()) ? "ACTIVE" : "EXPIRED";
        String downloadUrl = frontendUrl + "/download/" + file.getDownloadToken();
        return fileMapper.toResponse(file, downloadUrl, status, file.getPasswordHash() != null);
    }
}