package com.sau.erp.inbox.dto;

/**
 * Alış faturasına aktarım (FKB-08). receiveStock=false: mal daha önce alış irsaliyesiyle stoğa girdiyse
 * fatura tekrar stok girişi yapmaz. warehouseId, stok girişi yapılacaksa zorunludur.
 */
public record RegisterRequest(Long warehouseId, Boolean receiveStock) {
}
