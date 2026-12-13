package com.sau.erp.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakJwtAuthenticationConverterTest {

    private final KeycloakJwtAuthenticationConverter converter = new KeycloakJwtAuthenticationConverter();

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("t").header("alg", "RS256").subject("2b6f0cc9-1c1c-4f6e-9d2b-1f0d7d3c2a11");
    }

    @Test
    void realm_rolleri_ROLE_onekiyle_yetkiye_donusur_ve_kullanici_adi_preferred_username_olur() {
        Jwt jwt = token()
                .claim("preferred_username", "satis")
                .claim("realm_access", Map.of("roles", List.of("SATIS", "offline_access")))
                .build();

        var auth = converter.convert(jwt);

        assertThat(auth.getName()).isEqualTo("satis");
        assertThat(auth.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_SATIS", "ROLE_offline_access");
    }

    @Test
    void bilesik_rol_MFA_REQUIRED_da_yetki_olarak_gelir() {
        Jwt jwt = token()
                .claim("realm_access", Map.of("roles", List.of("YONETICI", "MFA_REQUIRED")))
                .build();

        assertThat(converter.convert(jwt).getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .contains("ROLE_YONETICI", "ROLE_MFA_REQUIRED");
    }

    @Test
    void realm_access_yoksa_yetki_bos_ve_ad_subject_olur() {
        Jwt jwt = token().claim("scope", "openid").build();

        var auth = converter.convert(jwt);

        assertThat(auth.getAuthorities()).isEmpty();
        assertThat(auth.getName()).isEqualTo("2b6f0cc9-1c1c-4f6e-9d2b-1f0d7d3c2a11");
    }
}
