package com.sau.erp.common.security;

import java.util.Set;

/** Uygulama rolleri. Keycloak realm rolleriyle (ve LDAP gruplarıyla) aynı adı taşır. */
public final class Roles {

    public static final String YONETICI = "YONETICI";
    public static final String MUHASEBE = "MUHASEBE";
    public static final String SATIS = "SATIS";
    public static final String DEPO = "DEPO";

    public static final String BOLGE_MUDURU = "BOLGE_MUDURU";

    /** Uygulamanın tanıdığı roller; Keycloak'ın kendi rolleri (offline_access vb.) bunların dışındadır. */
    public static final Set<String> APP_ROLES = Set.of(YONETICI, MUHASEBE, SATIS, DEPO, BOLGE_MUDURU);

    /** @PreAuthorize ifadesi: merkez rolleri. Bölge müdürü cari ve belgeleri görmez, o yüzden burada yoktur. */
    public static final String ANY_APP_ROLE = "hasAnyRole('YONETICI','MUHASEBE','SATIS','DEPO')";

    /** Stok ekranları: bölge müdürü de görür, kayıtlar kendi bölgesiyle sınırlanır (BranchScope). */
    public static final String STOCK_READERS = "hasAnyRole('YONETICI','MUHASEBE','SATIS','DEPO','BOLGE_MUDURU')";

    private Roles() {
    }
}
