package com.setabite.backend.hiring.enums;

public enum OrderStatus {
    PENDING_PAYMENT,
    ACTIVE,
    /** shopkeeper ne khud cancel kiya */
    CANCELLED,
    /** payment time par nahi hua, system ne band kiya */
    EXPIRED,
    /** poora paisa wapas ho chuka */
    REFUNDED
}
