package com.assentinel.core.infrastructure.adapter.out.persistence;

import com.assentinel.core.infrastructure.security.ProjectRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaProjectMemberRepository extends JpaRepository<ProjectMemberEntity, UUID> {
    Optional<ProjectMemberEntity> findByProjectIdAndUserId(UUID projectId, UUID userId);
    List<ProjectMemberEntity> findAllByProjectIdOrderByCreatedAtAsc(UUID projectId);
    List<ProjectMemberEntity> findAllByUserId(UUID userId);
    long countByProjectIdAndRole(UUID projectId, ProjectRole role);
    void deleteByProjectIdAndUserId(UUID projectId, UUID userId);
}
