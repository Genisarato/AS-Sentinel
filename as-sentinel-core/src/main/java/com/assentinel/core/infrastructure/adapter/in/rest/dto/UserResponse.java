package com.assentinel.core.infrastructure.adapter.in.rest.dto;

import com.assentinel.core.infrastructure.adapter.out.persistence.UserEntity;
import com.assentinel.core.infrastructure.security.GlobalRole;

import java.util.UUID;

public record UserResponse(UUID id, String username, GlobalRole role) {
    public static UserResponse from(UserEntity user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getRole());
    }
}
