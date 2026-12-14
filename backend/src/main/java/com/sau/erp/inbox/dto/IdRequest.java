package com.sau.erp.inbox.dto;

import jakarta.validation.constraints.NotNull;

/** Tek kimlik taşıyan istek (cari / ürün eşleştirme, kullanıcı atama). */
public record IdRequest(@NotNull Long id) {
}
