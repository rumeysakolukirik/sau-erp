package com.sau.erp.invoice.domain;

/** Belge türü: alıcı e-Fatura mükellefiyse E_INVOICE, değilse E_ARCHIVE (BR-06). */
public enum DocumentKind {
    E_INVOICE, E_ARCHIVE, PAPER
}
