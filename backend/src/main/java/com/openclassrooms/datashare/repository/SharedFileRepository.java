package com.openclassrooms.datashare.repository;

import com.openclassrooms.datashare.entity.SharedFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SharedFileRepository extends JpaRepository<SharedFile, Long> {
}