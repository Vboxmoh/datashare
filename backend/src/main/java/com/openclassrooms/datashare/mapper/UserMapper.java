package com.openclassrooms.datashare.mapper;

import com.openclassrooms.datashare.dto.RegisterRequest;
import com.openclassrooms.datashare.dto.UserResponse;
import com.openclassrooms.datashare.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "passwordHash", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    User toEntity(RegisterRequest request);

    UserResponse toResponse(User user);
}