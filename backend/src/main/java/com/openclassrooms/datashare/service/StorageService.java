package com.openclassrooms.datashare.service;

import com.openclassrooms.datashare.exception.StorageException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

@Service
public class StorageService {

    private final Path root;

    public StorageService(@Value("${storage.path}") String storagePath) {
        this.root = Path.of(storagePath).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new StorageException("Impossible de créer le dossier de stockage", ex);
        }
    }

    public void save(InputStream content, String storedName) {
        try {
            Files.copy(content, resolve(storedName));
        } catch (IOException ex) {
            throw new StorageException("Impossible d'enregistrer le fichier", ex);
        }
    }

    public Resource load(String storedName) {
        return new FileSystemResource(resolve(storedName));
    }

    public void delete(String storedName) {
        try {
            Files.deleteIfExists(resolve(storedName));
        } catch (IOException ex) {
            throw new StorageException("Impossible de supprimer le fichier", ex);
        }
    }

    private Path resolve(String storedName) {
        Path target = root.resolve(storedName).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("Chemin de stockage invalide");
        }
        return target;
    }
}