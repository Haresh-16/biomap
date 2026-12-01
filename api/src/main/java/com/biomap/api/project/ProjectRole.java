package com.biomap.api.project;

/** Ordered: a higher role includes every permission of the lower ones. */
public enum ProjectRole {
    VIEWER,  // see imagery, annotations, export
    EDITOR,  // + create surveys, upload, process, annotate
    OWNER;   // + manage members, delete project; billing is the owner's plan

    public boolean atLeast(ProjectRole required) {
        return this.ordinal() >= required.ordinal();
    }
}
