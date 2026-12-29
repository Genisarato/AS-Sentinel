package com.assentinel.core.infrastructure.security;

import com.assentinel.core.infrastructure.adapter.out.persistence.JpaProjectMemberRepository;
import com.assentinel.core.infrastructure.adapter.out.persistence.ProjectMemberEntity;
import com.assentinel.core.infrastructure.adapter.out.persistence.UserEntity;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ProjectAccessServiceTest {

    private final JpaProjectMemberRepository membershipRepository = mock(JpaProjectMemberRepository.class);
    private final UserAccountService userAccountService = mock(UserAccountService.class);
    private final ProjectAccessService service = new ProjectAccessService(
            membershipRepository,
            userAccountService);

    @Test
    void allowsViewersToReadButNotEdit() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity user = user(userId, "viewer", GlobalRole.USER);
        given(userAccountService.getByUsername("viewer")).willReturn(user);
        given(membershipRepository.findByProjectIdAndUserId(projectId, userId))
                .willReturn(Optional.of(new ProjectMemberEntity(
                        UUID.randomUUID(),
                        projectId,
                        userId,
                        ProjectRole.VIEWER,
                        Instant.now())));
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "viewer",
                "n/a",
                java.util.List.of());

        service.requireRead(projectId, authentication);

        assertThatThrownBy(() -> service.requireEdit(projectId, authentication))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void adminsBypassProjectMembershipChecks() {
        var authentication = UsernamePasswordAuthenticationToken.authenticated(
                "admin",
                "n/a",
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                        "ROLE_ADMIN")));

        service.requireOwner(UUID.randomUUID(), authentication);

        verify(membershipRepository, org.mockito.Mockito.never())
                .findByProjectIdAndUserId(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    private UserEntity user(UUID id, String username, GlobalRole role) {
        return new UserEntity(id, username, "hash", role, true, Instant.now());
    }
}
