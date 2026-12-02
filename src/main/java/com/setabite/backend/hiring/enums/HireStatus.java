package com.setabite.backend.hiring.enums;

import java.util.List;

public enum HireStatus {
    REQUESTED, ACCEPTED, REJECTED, CANCELLED;

    // Plan ke video quota mein sirf ye gine jaate hain
    public static final List<HireStatus> COUNTED = List.of(REQUESTED, ACCEPTED);
}