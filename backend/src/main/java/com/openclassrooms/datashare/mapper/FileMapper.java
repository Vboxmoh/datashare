package com.openclassrooms.datashare.mapper;

import com.openclassrooms.datashare.dto.FileResponse;
import com.openclassrooms.datashare.entity.SharedFile;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface FileMapper {

    FileResponse toResponse(SharedFile file, String downloadUrl, String status, boolean passwordProtected);
}