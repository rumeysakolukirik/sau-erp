package com.sau.erp.radar;

/** İzleniyor, Açık, İnceleniyor, Çözüldü, Yanlış alarm. */
public enum FindingStatus {
    WATCHING, OPEN, IN_REVIEW, RESOLVED, FALSE_ALARM;

    boolean isClosed() {
        return this == RESOLVED || this == FALSE_ALARM;
    }
}
