package com.biomap.api.project;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, ProjectMember.Key> {
    Optional<ProjectMember> findByProjectIdAndUserId(UUID projectId, UUID userId);

    List<ProjectMember> findByProjectId(UUID projectId);

    List<ProjectMember> findByUserId(UUID userId);

    @Query("select count(m) from ProjectMember m where m.projectId = ?1 and m.role <> com.biomap.api.project.ProjectRole.OWNER")
    long countCollaborators(UUID projectId);
}
