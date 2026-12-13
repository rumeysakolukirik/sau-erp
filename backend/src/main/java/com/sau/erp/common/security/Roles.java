package com.sau.erp.common.security;

import java.util.Set;

/** Uygulama rolleri. Keycloak realm rolleriyle (ve LDAP gruplarıyla) aynı adı taşır. */
public final class Roles {

    public static final String YONETICI = "YONETICI";
    public static final String MUHASEBE = "MUHASEBE";
    public static final String SATIS = "SATIS";
    public static final String DEPO = "DEPO";

    /** Uygulamanın tanıdığı roller; Keycloak'ın kendi rolleri (offline_access vb.) bunların dışındadır. */
    public static final Set<String> APP_ROLES = Set.of(YONETICI, MUHASEBE, SATIS, DEPO);

    /** @PreAuthorize ifadesi: herhangi bir uygulama rolü. */
    public static final String ANY_APP_ROLE = "hasAnyRole('YONETICI','MUHASEBE','SATIS','DEPO')";

    private Roles() {
    }
}
