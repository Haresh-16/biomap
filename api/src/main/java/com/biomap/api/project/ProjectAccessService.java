package com.biomap.api.project;

import com.biomap.api.common.ApiException;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * The single place project-level authorization is decided.
 * Non-members get 404 rather than 403 so project ids can't be probed.
 */
@Service
public class ProjectAccessService {
    private final ProjectMemberRepository members;

    public ProjectAccessService(ProjectMemberRepository members) {
        this.members = members;
    }

    public ProjectRole require(UUID projectId, UUID userId, ProjectRole minimum) {
        ProjectRole role = members.findByProjectIdAndUserId(projectId, userId)
                .map(ProjectMember::getRole)
                .orElseThrow(() -> ApiException.notFound("Project"));
        if (!role.atLeast(minimum)) {
            throw ApiException.forbidden("This needs the " + minimum + " role on the project (you are " + role + ")");
        }
        return role;
    }
}
