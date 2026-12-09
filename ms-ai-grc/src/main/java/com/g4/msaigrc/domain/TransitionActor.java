package com.g4.msaigrc.domain;

import java.util.List;

public record TransitionActor(String uid, List<String> roles) {
    public TransitionActor {
        if (uid == null || uid.isBlank()) {
            throw new IllegalArgumentException("Actor uid is required for an audited transition.");
        }
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
