package com.sau.erp.radar;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class RadarDtos {

    private RadarDtos() {
    }

    /**
     * @param link                       kanıt belgesinin web yolu (RAD-03)
     * @param falseAlarmRequestedById    doluysa yanlış alarm isteği ikinci kişinin onayını bekliyor
     * @param closedByName               kapatan; boşsa ve bulgu kapalıysa durum kendiliğinden ortadan kalkmıştır
     */
    public record FindingDto(Long id, String ruleCode, String ruleTitle, RadarRule.Category category, FindingStatus status,
                             boolean minor, BigDecimal amountTry, String detail, String suggestion, String docType,
                             Long docId, String docNo, String link, LocalDate dueDate, String assignedRole,
                             String assignedToName, Instant firstSeenAt, Instant lastSeenAt, String falseAlarmReason,
                             Long falseAlarmRequestedById, String falseAlarmRequestedByName, Instant closedAt,
                             String closedByName, String closeNote, BigDecimal recoveredTry) {
    }

    public record ScanDto(String trigger, String status, Instant startedAt, Instant finishedAt, int detected, int opened,
                          int closed, String error) {
    }

    public record CategoryTotal(RadarRule.Category category, BigDecimal amountTry, long count) {
    }

    public record RuleCount(String ruleCode, String ruleTitle, long count, BigDecimal amountTry) {
    }

    public record MonthlyGain(String month, BigDecimal recoveredTry, long count) {
    }

    /**
     * @param falseAlarmPercent kullanıcıların kapattığı bulgularda yanlış alarm oranı (RAD-05); kapatılan yoksa null
     * @param overdueScan       son başarılı tarama 26 saatten eski veya hiç yok
     */
    public record SummaryDto(List<CategoryTotal> totals, List<RuleCount> rules, long watching, long minor,
                             BigDecimal falseAlarmPercent, List<MonthlyGain> gains, ScanDto lastScan,
                             Instant lastSuccessAt, boolean overdueScan) {
    }

    public record ResolveRequest(@NotBlank @Size(max = 500) String note,
                                 @PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal recoveredTry) {
    }

    public record FalseAlarmRequest(@NotBlank(message = "Yanlış alarm gerekçesi zorunludur") @Size(max = 500) String reason) {
    }
}
