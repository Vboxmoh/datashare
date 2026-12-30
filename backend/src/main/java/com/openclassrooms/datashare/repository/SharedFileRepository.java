package com.openclassrooms.datashare.repository;

import com.openclassrooms.datashare.entity.SharedFile;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SharedFileRepository extends JpaRepository<SharedFile, Long> {

    Optional<SharedFile> findByDownloadToken(String downloadToken);

    List<SharedFile> findAllByOwner_EmailOrderByCreatedAtDescIdDesc(String ownerEmail);

    Optional<SharedFile> findByIdAndOwner_Email(Long id, String ownerEmail);

    List<SharedFile> findAllByPurgedFalseAndExpiresAtLessThanEqual(Instant now);
}