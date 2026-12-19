package com.assentinel.core.infrastructure.adapter.in.rest.dto;

import com.assentinel.core.infrastructure.security.ProjectRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record ProjectMemberRequest(
    @NotBlank
    @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9._-]{2,99}")
    String username,

    @NotNull
    ProjectRole role
) {
}
