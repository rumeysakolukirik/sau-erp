package com.sau.erp.finance.web;

/** Finans yetkileri (İş Analiz §3.2): kayıt MUHASEBE; okuma MUHASEBE ve YONETICI; tahsilatları SATIS da görür. */
final class FinanceRoles {

    static final String WRITE = "hasRole('MUHASEBE')";
    static final String READ = "hasAnyRole('MUHASEBE','YONETICI')";
    static final String READ_WITH_SALES = "hasAnyRole('MUHASEBE','YONETICI','SATIS')";

    private FinanceRoles() {
    }
}
