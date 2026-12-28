package com.openclassrooms.datashare.repository;

import com.openclassrooms.datashare.entity.SharedFile;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SharedFileRepository extends JpaRepository<SharedFile, Long> {

    Optional<SharedFile> findByDownloadToken(String downloadToken);
}