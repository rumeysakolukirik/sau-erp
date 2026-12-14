package com.sau.erp.invoice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Ticari faturaya alıcının kabul/ret yanıtı. Gerçekte entegratörden (uygulama yanıtı) gelir;
 * sahte entegratörde bu uç nokta ile işlenir.
 */
public record ReceiverResponseRequest(@NotNull Boolean accepted, @Size(max = 500) String reason) {
}
