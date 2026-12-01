package com.biomap.api.project;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectRoleTest {
    @Test
    void rolesAreOrdered() {
        assertThat(ProjectRole.OWNER.atLeast(ProjectRole.EDITOR)).isTrue();
        assertThat(ProjectRole.EDITOR.atLeast(ProjectRole.VIEWER)).isTrue();
        assertThat(ProjectRole.VIEWER.atLeast(ProjectRole.EDITOR)).isFalse();
    }
}
