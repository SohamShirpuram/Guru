package com.janaseva.auth.rbac;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.janaseva.auth.rbac.PipelinePolicy.*;
import static com.janaseva.auth.rbac.PipelinePolicy.Operation.*;

class PipelinePolicyTest {
    UUID owner = UUID.randomUUID();
    UUID worker = UUID.randomUUID();
    Actor human = AuthorizationIT.human(owner,false);
    Actor guest = new Actor(owner,Actor.Kind.GUEST,"ACTIVE",0,Actor.Assurance.BASIC,
            null,null,null,Set.of(),Set.of());
    Resource draft = new Resource(Pipeline.GRIEVANCE,owner,null,null,Sensitivity.ORDINARY,true);
    Resource document = new Resource(Pipeline.APPLICATION,owner,worker,UUID.randomUUID(),Sensitivity.ORDINARY,true);

    @Test void principalInvariants() {
        assertThrows(NullPointerException.class,()->AuthorizationIT.human(null,true));
        assertThrows(IllegalArgumentException.class,()->Actor.Kind.valueOf("ROOT"));
        assertThrows(IllegalArgumentException.class,()->new Actor(owner,Actor.Kind.HUMAN,"ACTIVE",0,
                Actor.Assurance.MFA,null,worker,Actor.Audience.GURU_API,Set.of(),Set.of()));
        assertThrows(UnsupportedOperationException.class,()->human.authorities().add("ADMIN"));
        assertFalse(human.toString().contains(owner.toString()));
    }

    @Test void pipelineAndOwner() {
        assertTrue(eligible(guest,SUBMIT_MINOR,draft));
        assertFalse(eligible(guest,SUBMIT_MAJOR,draft));
        assertFalse(eligible(guest,OPEN_DOCUMENT,document));
        assertTrue(eligible(human,SUBMIT_MAJOR,draft));
        assertFalse(eligible(human,SUBMIT_MAJOR,new Resource(Pipeline.GRIEVANCE,owner,null,null,Sensitivity.ORDINARY,false)));
        assertFalse(eligible(human,OPEN_DOCUMENT,draft));
        assertFalse(eligible(human,SUBMIT_MINOR,document));
        assertTrue(eligible(human,OPEN_DOCUMENT,document));
        assertFalse(eligible(AuthorizationIT.human(worker,true),OPEN_DOCUMENT,document));
        assertFalse(eligible(human,OPEN_DOCUMENT,new Resource(Pipeline.APPLICATION,null,worker,null,null,true)));
    }

    @Test void humanReviewAndArtifactGovernance() {
        Actor reviewer = AuthorizationIT.human(worker,true);
        Actor service = new Actor(worker,Actor.Kind.SERVICE,"ACTIVE",0,Actor.Assurance.MACHINE,
                null,worker,Actor.Audience.GURU_API,MachineScopes.ALL,Set.of());
        var sensitive = new Resource(Pipeline.APPLICATION,owner,worker,UUID.randomUUID(),Sensitivity.SENSITIVE,true);
        assertTrue(eligible(reviewer,REVIEW,sensitive));
        assertFalse(eligible(AuthorizationIT.human(worker,false),REVIEW,sensitive));
        assertFalse(eligible(AuthorizationIT.human(UUID.randomUUID(),true),REVIEW,sensitive));
        assertFalse(eligible(human,OPEN_DOCUMENT,sensitive));
        for (Operation op : Operation.values()) assertFalse(eligible(service,op,document));
        assertFalse(eligible(reviewer,APPROVE,document));
        assertFalse(eligible(reviewer,REJECT,document));
        for (Artifact permission : Artifact.values()) assertFalse(artifactAllowed(permission));
    }
}
