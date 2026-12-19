package com.assentinel.core.infrastructure.adapter.in.rest.dto;

import com.assentinel.core.infrastructure.security.GlobalRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
    @NotBlank
    @Size(min = 3, max = 100)
    @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9._-]{2,99}")
    String username,

    @NotBlank
    @Size(min = 12, max = 72)
    String password,

    @NotNull
    GlobalRole role
) {
}
