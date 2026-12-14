package com.sau.erp.inbox.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Entegratörden gelen e-Fatura (UBL-TR XML metni). En fazla 5 MB. */
public record EInvoiceUploadRequest(@NotBlank @Size(max = 5_000_000) String xml) {
}
