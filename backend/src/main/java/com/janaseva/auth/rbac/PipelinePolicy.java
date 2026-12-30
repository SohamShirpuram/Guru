package com.janaseva.auth.rbac;

import java.util.UUID;

// Internal predicates for future adapters, never a client DTO or standalone authorization grant.
final class PipelinePolicy {
    enum Pipeline { GRIEVANCE, APPLICATION }
    enum Sensitivity { ORDINARY, SENSITIVE }
    enum Operation { SUBMIT_MINOR, SUBMIT_MAJOR, OPEN_DOCUMENT, REVIEW, APPROVE, REJECT }
    enum Artifact { DATASET_READ, DATASET_EXPORT, MODEL_READ, MODEL_PROMOTE }

    record Resource(Pipeline pipeline, UUID owner, UUID assignedUser, UUID assignment,
                    Sensitivity sensitivity, boolean confirmed) {}

    private PipelinePolicy() {}

    static boolean eligible(Actor actor, Operation operation, Resource resource) {
        if (actor==null || operation==null || resource==null || resource.owner()==null ||
                resource.pipeline()==null || resource.sensitivity()==null ||
                !"ACTIVE".equals(actor.status()) || actor.kind()==Actor.Kind.SERVICE) return false;
        boolean own = actor.id().equals(resource.owner());
        boolean human = actor.kind()==Actor.Kind.HUMAN;
        boolean grievance = resource.pipeline()==Pipeline.GRIEVANCE;
        boolean strong = actor.assurance()==Actor.Assurance.MFA;
        if (resource.sensitivity()==Sensitivity.SENSITIVE && !strong) return false;
        return switch (operation) {
            case SUBMIT_MINOR -> grievance && own && resource.confirmed();
            case SUBMIT_MAJOR -> grievance && human && own && resource.confirmed();
            case OPEN_DOCUMENT -> !grievance && human && own;
            case REVIEW -> human && strong && !own && resource.assignment()!=null
                    && actor.id().equals(resource.assignedUser());
            // No official decision permission exists in Step 3.
            case APPROVE, REJECT -> false;
        };
    }

    // No appointed dataset or release authority in this milestone.
    static boolean artifactAllowed(Artifact action) { return false; }
}
