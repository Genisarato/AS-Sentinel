package com.assentinel.core.infrastructure.adapter.in.rest.dto;

import com.assentinel.core.infrastructure.security.ProjectRole;

public record ProjectMemberResponse(String username, ProjectRole role) {
}
