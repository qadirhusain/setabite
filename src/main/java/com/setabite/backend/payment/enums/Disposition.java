package com.setabite.backend.payment.enums;

/** Ek captured payment ke saath hamne kya kiya */
public enum Disposition {
    /** abhi decide nahi hua (authorized/failed ya naya) */
    PENDING,
    /** isi payment se order/extra fee activate hua */
    APPLIED,
    /** order pehle hi paid tha: auto refund */
    DUPLICATE,
    /** order expire/cancel ho chuka tha: auto refund */
    LATE,
    /** amount order se match nahi hua: admin dekhe */
    AMOUNT_MISMATCH
}
