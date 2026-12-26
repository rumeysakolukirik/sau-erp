package com.sau.erp.mail;

/** DRAFT → PENDING → SENDING → SENT; üç denemede gönderilemezse FAILED, vazgeçilirse CANCELLED. */
public enum EmailStatus {
    DRAFT, PENDING, SENDING, SENT, FAILED, CANCELLED
}
