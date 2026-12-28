package com.openclassrooms.datashare.controller;

import com.openclassrooms.datashare.dto.DownloadInfo;
import com.openclassrooms.datashare.dto.DownloadedFile;
import com.openclassrooms.datashare.service.DownloadService;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/download")
@RequiredArgsConstructor
public class DownloadController {

    private final DownloadService downloadService;

    @GetMapping("/{token}")
    public ResponseEntity<DownloadInfo> getInfo(@PathVariable String token) {
        return ResponseEntity.ok(downloadService.getInfo(token));
    }

    @PostMapping("/{token}")
    public ResponseEntity<Resource> download(@PathVariable String token) {
        DownloadedFile file = downloadService.download(token);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.originalName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.size())
                .body(file.content());
    }
}