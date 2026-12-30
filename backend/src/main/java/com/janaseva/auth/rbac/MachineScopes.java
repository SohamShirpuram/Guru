package com.janaseva.auth.rbac;

import java.util.Set;

final class MachineScopes {
    private MachineScopes() {}
    static final Set<String> ALL = Set.of("ai:grievance:analyze", "ai:grievance:classify",
            "ai:grievance:summarize", "ai:document:ocr", "ai:document:extract", "ai:document:check",
            "ai:speech:transcribe", "ai:knowledge:retrieve", "ai:workflow:assess", "ai:result:return");
}
