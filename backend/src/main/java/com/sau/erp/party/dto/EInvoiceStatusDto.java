package com.sau.erp.party.dto;

import java.time.Instant;

public record EInvoiceStatusDto(boolean registered, String alias, Instant checkedAt) {
}
