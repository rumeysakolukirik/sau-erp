package com.sau.erp.inbox.domain;

/** Gelen faturanın kaynağı (FKB-01): entegratörden e-Fatura, e-posta ile PDF/XML, kâğıt (taranmış). */
public enum InboxSource {
    E_INVOICE, EMAIL, PAPER
}
