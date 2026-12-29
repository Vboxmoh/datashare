package com.openclassrooms.datashare.controller;

import com.openclassrooms.datashare.dto.FileResponse;
import com.openclassrooms.datashare.service.FileService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    @GetMapping
    public ResponseEntity<List<FileResponse>> getFiles(Authentication authentication) {
        return ResponseEntity.ok(fileService.getFiles(authentication.getName()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileResponse> upload(@RequestParam(value = "file", required = false) MultipartFile file,
                                               @RequestParam(defaultValue = "7") int expirationDays,
                                               @RequestParam(required = false) String password,
                                               Authentication authentication) {
        FileResponse response = fileService.upload(file, expirationDays, password, authentication.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, Authentication authentication) {
        fileService.delete(id, authentication.getName());
        return ResponseEntity.noContent().build();
    }
}