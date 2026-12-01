package com.biomap.api.user;

import com.biomap.api.billing.EntitlementService;
import com.biomap.api.billing.Plan;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class MeController {
    private final CurrentUserService currentUser;
    private final EntitlementService entitlements;

    public MeController(CurrentUserService currentUser, EntitlementService entitlements) {
        this.currentUser = currentUser;
        this.entitlements = entitlements;
    }

    public record MeResponse(UUID id, String email, Plan plan, Plan.Limits limits, EntitlementService.Usage usage) {}

    @GetMapping("/api/me")
    public MeResponse me() {
        AppUser u = currentUser.require();
        Plan plan = entitlements.planOf(u.getId());
        return new MeResponse(u.getId(), u.getEmail(), plan, plan.limits(), entitlements.usageOf(u.getId()));
    }
}
