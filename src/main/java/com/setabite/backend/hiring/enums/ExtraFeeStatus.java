package com.setabite.backend.hiring.enums;

public enum ExtraFeeStatus {
    /** extra fee lagu nahi (same city) ya abhi request accept nahi hui */
    NONE,
    /** request accept ho chuki, extra fee pay karni baaki */
    UNPAID,
    PAID,
    REFUNDED
}
