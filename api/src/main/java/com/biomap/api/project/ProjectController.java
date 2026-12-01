package com.biomap.api.project;

import com.biomap.api.user.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {
    private final ProjectService service;
    private final CurrentUserService currentUser;

    public ProjectController(ProjectService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    public record CreateRequest(@NotBlank @Size(max = 200) String name, @Size(max = 4000) String description) {}

    public record UpdateRequest(@Size(max = 200) String name, @Size(max = 4000) String description) {}

    public record AddMemberRequest(@NotBlank @Email String email, @NotNull ProjectRole role) {}

    @GetMapping
    public List<ProjectService.ProjectView> list() {
        return service.listFor(currentUser.require().getId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectService.ProjectView create(@Valid @RequestBody CreateRequest req) {
        return service.create(currentUser.require().getId(), req.name(), req.description());
    }

    @GetMapping("/{id}")
    public ProjectService.ProjectView get(@PathVariable UUID id) {
        return service.get(id, currentUser.require().getId());
    }

    @PatchMapping("/{id}")
    public ProjectService.ProjectView update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest req) {
        return service.update(id, currentUser.require().getId(), req.name(), req.description());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id, currentUser.require().getId());
    }

    @GetMapping("/{id}/members")
    public List<ProjectService.MemberView> members(@PathVariable UUID id) {
        return service.members(id, currentUser.require().getId());
    }

    @PostMapping("/{id}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectService.MemberView addMember(@PathVariable UUID id, @Valid @RequestBody AddMemberRequest req) {
        return service.addMember(id, currentUser.require().getId(), req.email(), req.role());
    }

    @DeleteMapping("/{id}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable UUID id, @PathVariable UUID userId) {
        service.removeMember(id, currentUser.require().getId(), userId);
    }
}
