package com.assentinel.core.infrastructure.security;

import com.assentinel.core.domain.model.Project;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.ProjectMemberResponse;
import com.assentinel.core.infrastructure.adapter.out.persistence.JpaProjectMemberRepository;
import com.assentinel.core.infrastructure.adapter.out.persistence.ProjectMemberEntity;
import com.assentinel.core.infrastructure.adapter.out.persistence.UserEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProjectAccessService {

    private final JpaProjectMemberRepository membershipRepository;
    private final UserAccountService userAccountService;

    public ProjectAccessService(
        JpaProjectMemberRepository membershipRepository,
        UserAccountService userAccountService
    ) {
        this.membershipRepository = membershipRepository;
        this.userAccountService = userAccountService;
    }

    @Transactional
    public void addInitialOwner(UUID projectId, Authentication authentication) {
        UserEntity user = currentUser(authentication);
        membershipRepository.save(new ProjectMemberEntity(
                UUID.randomUUID(),
                projectId,
                user.getId(),
                ProjectRole.OWNER,
                Instant.now()));
    }

    @Transactional(readOnly = true)
    public List<Project> filterReadable(List<Project> projects, Authentication authentication) {
        if (isAdmin(authentication)) {
            return projects;
        }
        UserEntity user = currentUser(authentication);
        Set<UUID> readableIds = membershipRepository.findAllByUserId(user.getId()).stream()
                .map(ProjectMemberEntity::getProjectId)
                .collect(Collectors.toSet());
        return projects.stream()
                .filter(project -> readableIds.contains(project.id()))
                .toList();
    }

    @Transactional(readOnly = true)
    public void requireRead(UUID projectId, Authentication authentication) {
        requireRole(projectId, authentication, Set.of(
                ProjectRole.OWNER,
                ProjectRole.EDITOR,
                ProjectRole.VIEWER));
    }

    @Transactional(readOnly = true)
    public void requireEdit(UUID projectId, Authentication authentication) {
        requireRole(projectId, authentication, Set.of(ProjectRole.OWNER, ProjectRole.EDITOR));
    }

    @Transactional(readOnly = true)
    public void requireOwner(UUID projectId, Authentication authentication) {
        requireRole(projectId, authentication, Set.of(ProjectRole.OWNER));
    }

    @Transactional(readOnly = true)
    public List<ProjectMemberResponse> listMembers(UUID projectId, Authentication authentication) {
        requireRead(projectId, authentication);
        return membershipRepository.findAllByProjectIdOrderByCreatedAtAsc(projectId).stream()
                .map(member -> new ProjectMemberResponse(
                        userAccountService.getById(member.getUserId()).getUsername(),
                        member.getRole()))
                .toList();
    }

    @Transactional
    public ProjectMemberResponse addMember(
        UUID projectId,
        String username,
        ProjectRole role,
        Authentication authentication
    ) {
        requireOwner(projectId, authentication);
        if (role == ProjectRole.OWNER && !isAdmin(authentication)) {
            throw new AccessDeniedException("Only an administrator can assign another project owner");
        }
        UserEntity user = userAccountService.getByUsername(username);
        if (membershipRepository.findByProjectIdAndUserId(projectId, user.getId()).isPresent()) {
            throw new IllegalArgumentException("User is already a member of this project");
        }
        ProjectMemberEntity member = membershipRepository.save(new ProjectMemberEntity(
                UUID.randomUUID(),
                projectId,
                user.getId(),
                role,
                Instant.now()));
        return new ProjectMemberResponse(user.getUsername(), member.getRole());
    }

    @Transactional
    public void removeMember(UUID projectId, String username, Authentication authentication) {
        requireOwner(projectId, authentication);
        UserEntity user = userAccountService.getByUsername(username);
        ProjectMemberEntity member = membershipRepository.findByProjectIdAndUserId(projectId, user.getId())
                .orElseThrow(() -> new IllegalArgumentException("User is not a member of this project"));
        if (member.getRole() == ProjectRole.OWNER) {
            throw new IllegalArgumentException("Project owners cannot be removed through member management");
        }
        membershipRepository.deleteByProjectIdAndUserId(projectId, user.getId());
    }

    private void requireRole(
        UUID projectId,
        Authentication authentication,
        Set<ProjectRole> allowedRoles
    ) {
        if (isAdmin(authentication)) {
            return;
        }
        UserEntity user = currentUser(authentication);
        ProjectRole role = membershipRepository.findByProjectIdAndUserId(projectId, user.getId())
                .map(ProjectMemberEntity::getRole)
                .orElseThrow(() -> new AccessDeniedException("You do not have access to this project"));
        if (!allowedRoles.contains(role)) {
            throw new AccessDeniedException("Your project role does not allow this action");
        }
    }

    private UserEntity currentUser(Authentication authentication) {
        return userAccountService.getByUsername(authentication.getName());
    }

    private boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
    }
}
