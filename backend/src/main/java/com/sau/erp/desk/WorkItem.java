package com.sau.erp.desk;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.sau.erp.common.text.TrFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Bugün Masası'ndaki bir iş (BGN-01).
 *
 * @param legalDeadline yasal süre varsa son gün (listede en önde sıralanır)
 * @param dueDate       ekranda gösterilen son tarih: yasal süre, yoksa vade veya yanıt süresi; sıralamayı değiştirmez
 * @param amountTry     TL etkisi; depo rolünde verilmez (BR-28)
 * @param waitingDays   işin kaç gündür beklediği
 * @param link          web uygulamasındaki sayfa yolu
 */
public record WorkItem(String type, String title, String detail, LocalDate legalDeadline, LocalDate dueDate,
                       BigDecimal amountTry, long waitingDays, String link) {

    WorkItem(String type, String title, String detail, LocalDate legalDeadline, BigDecimal amountTry, long waitingDays, String link) {
        this(type, title, detail, legalDeadline, legalDeadline, amountTry, waitingDays, link);
    }

    WorkItem due(LocalDate day) {
        return new WorkItem(type, title, detail, legalDeadline, day, amountTry, waitingDays, link);
    }

    WorkItem withoutAmount() {
        return new WorkItem(type, title, detail, legalDeadline, dueDate, null, waitingDays, link);
    }

    @JsonIgnore
    public String detailWithAmount() {
        return amountTry == null ? detail : detail + " · " + TrFormat.money(amountTry, "TRY");
    }
}
