package com.sau.erp.report.dto;

import java.math.BigDecimal;
import java.util.List;

/** Yönetici panosu (RAP-14): bu ayın ciro ve tahsilatı, alacak/borç, nakit, bekleyen işler, son 6 ay satış. TL. */
public record DashboardDto(BigDecimal salesThisMonth, BigDecimal collectionsThisMonth, BigDecimal openReceivables,
                           BigDecimal overdueReceivables, BigDecimal openPayables, BigDecimal cashAndBank,
                           long belowMinimumProducts, long openInbox, long pendingApprovals, long draftInvoices,
                           long einvoiceErrors, List<Month> salesByMonth) {

    public record Month(String month, BigDecimal sales, BigDecimal collections) {
    }
}
