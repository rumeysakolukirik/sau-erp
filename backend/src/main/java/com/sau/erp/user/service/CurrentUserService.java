package com.sau.erp.user.service;

import com.sau.erp.common.security.Roles;
import com.sau.erp.user.domain.AppUser;
import com.sau.erp.user.dto.CurrentUserDto;
import com.sau.erp.user.repository.AppUserRepository;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class CurrentUserService {

    private static final Logger log = LogManager.getLogger(CurrentUserService.class);

    private final AppUserRepository repository;

    public CurrentUserService(AppUserRepository repository) {
        this.repository = repository;
    }

    /** Token'daki kullanıcıyı app_user tablosuna yazar/günceller ve oturum bilgisini döner. */
    @Transactional
    public CurrentUserDto syncAndGet(JwtAuthenticationToken authentication) {
        Jwt jwt = authentication.getToken();
        UUID keycloakId = toUuid(jwt.getSubject());
        String username = firstNonBlank(jwt.getClaimAsString("preferred_username"), authentication.getName());
        String fullName = firstNonBlank(
                jwt.getClaimAsString("name"),
                join(jwt.getClaimAsString("given_name"), jwt.getClaimAsString("family_name")),
                username);
        String email = jwt.getClaimAsString("email");

        AppUser user = findUser(jwt).orElseGet(() -> {
            log.info("Yeni kullanıcı kaydı oluşturuluyor: username={}", username);
            return new AppUser(keycloakId, username, fullName, email);
        });
        if (!keycloakId.equals(user.getKeycloakId())) {
            log.warn("Kullanıcının Keycloak kimliği değişmiş, mevcut kayda bağlanıyor: id={} username={}",
                    user.getId(), username);
            user.relink(keycloakId);
        }
        List<String> roles = appRoles(authentication);
        user.syncProfile(username, fullName, email, String.join(",", roles), Instant.now());
        repository.save(user);

        return new CurrentUserDto(user.getId(), username, fullName, email, roles, user.getWarehouseId());
    }

    /**
     * Oturumdaki kullanıcının app_user kimliği (created_by / updated_by için).
     * Kayıt yoksa oluşturur. Kimlik doğrulanmamışsa null döner.
     */
    @Transactional
    public Long currentUserId() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)) {
            return null;
        }
        return findUser(jwt.getToken())
                .map(AppUser::getId)
                .orElseGet(() -> syncAndGet(jwt).id());
    }

    /** Oturumdaki kullanıcının kaydı; hiç giriş kaydı yoksa boş. Kayıt oluşturmaz, salt okunur işlemde de çağrılabilir. */
    @Transactional(readOnly = true)
    public java.util.Optional<AppUser> currentUser() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
                ? findUser(jwt.getToken()) : java.util.Optional.empty();
    }

    /**
     * Önce Keycloak kimliğiyle, bulunamazsa kullanıcı adıyla arar. Keycloak verisi yeniden kurulduğunda aynı LDAP
     * kullanıcısı yeni bir kimlik alır; kullanıcı adı LDAP'ta ve Keycloak'ta tekildir, kullanıcı kendisi değiştiremez.
     */
    private java.util.Optional<AppUser> findUser(Jwt jwt) {
        java.util.Optional<AppUser> byId = repository.findByKeycloakId(toUuid(jwt.getSubject()));
        String username = jwt.getClaimAsString("preferred_username");
        return byId.isPresent() || username == null || username.isBlank() ? byId : repository.findByUsername(username);
    }

    /** Oturumdaki kullanıcının verilen uygulama rolüne sahip olup olmadığı. */
    public boolean hasRole(String role) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    static List<String> appRoles(JwtAuthenticationToken authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .filter(Roles.APP_ROLES::contains)
                .sorted()
                .toList();
    }

    /** Keycloak kullanıcı kimlikleri UUID'dir; değilse kararlı bir UUID türetilir. */
    static UUID toUuid(String subject) {
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException | NullPointerException e) {
            return UUID.nameUUIDFromBytes(String.valueOf(subject).getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String join(String first, String last) {
        String joined = ((first == null ? "" : first) + " " + (last == null ? "" : last)).trim();
        return joined.isEmpty() ? null : joined;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return "bilinmiyor";
    }
}
