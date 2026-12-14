package com.sau.erp.finance.dto;

import java.math.BigDecimal;

/** Yaşlandırma (RAP-03): cari bazında açık bakiye vade dilimleri (TL). */
public record AgingRowDto(Long partyId, String partyCode, String partyName, BigDecimal notDue, BigDecimal days0to30,
                          BigDecimal days31to60, BigDecimal days61to90, BigDecimal over90, BigDecimal total) {
}
