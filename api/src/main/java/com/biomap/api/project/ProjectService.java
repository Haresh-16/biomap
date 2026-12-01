package com.biomap.api.project;

import com.biomap.api.billing.EntitlementService;
import com.biomap.api.common.ApiException;
import com.biomap.api.survey.StorageService;
import com.biomap.api.user.AppUser;
import com.biomap.api.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProjectService {
    private final ProjectRepository projects;
    private final ProjectMemberRepository members;
    private final AppUserRepository users;
    private final ProjectAccessService access;
    private final EntitlementService entitlements;
    private final StorageService storage;

    public ProjectService(ProjectRepository projects, ProjectMemberRepository members, AppUserRepository users,
                          ProjectAccessService access, EntitlementService entitlements, StorageService storage) {
        this.projects = projects;
        this.members = members;
        this.users = users;
        this.access = access;
        this.entitlements = entitlements;
        this.storage = storage;
    }

    public record ProjectView(UUID id, String name, String description, UUID ownerId, ProjectRole myRole, Instant createdAt) {}

    public record MemberView(UUID userId, String email, ProjectRole role, Instant addedAt) {}

    @Transactional(readOnly = true)
    public List<ProjectView> listFor(UUID userId) {
        Map<UUID, ProjectRole> roles = members.findByUserId(userId).stream()
                .collect(Collectors.toMap(ProjectMember::getProjectId, ProjectMember::getRole));
        return projects.findAllById(roles.keySet()).stream()
                .sorted(Comparator.comparing(Project::getCreatedAt).reversed())
                .map(p -> view(p, roles.get(p.getId())))
                .toList();
    }

    @Transactional
    public ProjectView create(UUID userId, String name, String description) {
        entitlements.checkCanCreateProject(userId);
        Project p = projects.save(new Project(name.trim(), description, userId));
        members.save(new ProjectMember(p.getId(), userId, ProjectRole.OWNER));
        return view(p, ProjectRole.OWNER);
    }

    @Transactional(readOnly = true)
    public ProjectView get(UUID projectId, UUID userId) {
        ProjectRole role = access.require(projectId, userId, ProjectRole.VIEWER);
        return view(load(projectId), role);
    }

    @Transactional
    public ProjectView update(UUID projectId, UUID userId, String name, String description) {
        ProjectRole role = access.require(projectId, userId, ProjectRole.EDITOR);
        Project p = load(projectId);
        if (name != null && !name.isBlank()) p.setName(name.trim());
        if (description != null) p.setDescription(description);
        return view(p, role);
    }

    @Transactional
    public void delete(UUID projectId, UUID userId) {
        access.require(projectId, userId, ProjectRole.OWNER);
        projects.delete(load(projectId)); // members, surveys, annotations cascade in the DB
        storage.deletePrefix("raw/" + projectId + "/");
        storage.deletePrefix("processed/" + projectId + "/");
    }

    @Transactional(readOnly = true)
    public List<MemberView> members(UUID projectId, UUID userId) {
        access.require(projectId, userId, ProjectRole.VIEWER);
        List<ProjectMember> list = members.findByProjectId(projectId);
        Map<UUID, AppUser> byId = users.findAllById(list.stream().map(ProjectMember::getUserId).toList()).stream()
                .collect(Collectors.toMap(AppUser::getId, Function.identity()));
        return list.stream()
                .map(m -> new MemberView(m.getUserId(), byId.get(m.getUserId()).getEmail(), m.getRole(), m.getAddedAt()))
                .sorted(Comparator.comparing(MemberView::role).reversed().thenComparing(MemberView::email))
                .toList();
    }

    /** Invitee must have signed in once so they exist locally (keeps the API free of an email service). */
    @Transactional
    public MemberView addMember(UUID projectId, UUID userId, String email, ProjectRole role) {
        access.require(projectId, userId, ProjectRole.OWNER);
        if (role == ProjectRole.OWNER) throw ApiException.badRequest("A project has exactly one owner");
        Project p = load(projectId);
        AppUser invitee = users.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> ApiException.notFound("No user with that email has signed in yet; ask them to sign up first. User"));
        var existing = members.findByProjectIdAndUserId(projectId, invitee.getId());
        if (existing.isPresent()) {
            if (existing.get().getRole() == ProjectRole.OWNER) throw ApiException.badRequest("That user owns the project");
            existing.get().setRole(role);
            return new MemberView(invitee.getId(), invitee.getEmail(), role, existing.get().getAddedAt());
        }
        entitlements.checkCanAddCollaborator(projectId, p.getOwnerId());
        ProjectMember m = members.save(new ProjectMember(projectId, invitee.getId(), role));
        return new MemberView(invitee.getId(), invitee.getEmail(), role, m.getAddedAt());
    }

    @Transactional
    public void removeMember(UUID projectId, UUID userId, UUID memberId) {
        boolean leavingSelf = userId.equals(memberId);
        access.require(projectId, userId, leavingSelf ? ProjectRole.VIEWER : ProjectRole.OWNER);
        ProjectMember m = members.findByProjectIdAndUserId(projectId, memberId)
                .orElseThrow(() -> ApiException.notFound("Member"));
        if (m.getRole() == ProjectRole.OWNER) throw ApiException.badRequest("The owner can't be removed; delete the project instead");
        members.delete(m);
    }

    private Project load(UUID id) {
        return projects.findById(id).orElseThrow(() -> ApiException.notFound("Project"));
    }

    private static ProjectView view(Project p, ProjectRole role) {
        return new ProjectView(p.getId(), p.getName(), p.getDescription(), p.getOwnerId(), role, p.getCreatedAt());
    }
}
