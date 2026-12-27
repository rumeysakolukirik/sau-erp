package com.sau.erp.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * API, Keycloak'ın verdiği JWT ile korunan stateless bir resource server'dır.
 * URL seviyesinde: /api/** kimlik ister. Rol kontrolü metot seviyesinde (@PreAuthorize).
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] PUBLIC = {
            "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness", "/actuator/info",
            "/swagger-ui/**", "/swagger-ui.html", "/api-docs/**",
            "/error"
    };

    @Bean
    public SecurityFilterChain apiSecurity(HttpSecurity http, ObjectMapper objectMapper) throws Exception {
        RestAuthHandlers handlers = new RestAuthHandlers(objectMapper);
        http
                .csrf(AbstractHttpConfigurer::disable)               // Cookie yok, yalnızca Bearer token
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC).permitAll()
                        // Dış bağımlılıkların adresleri ve hataları yalnızca yöneticiye; kalan sağlık adresleri kapalı
                        .requestMatchers("/actuator/health/external", "/actuator/health/external/**").hasRole(Roles.YONETICI)
                        .requestMatchers("/actuator/**").denyAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(new KeycloakJwtAuthenticationConverter()))
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    /**
     * İmza anahtarları jwk-set-uri'den (container ağı içinden) alınır, "iss" ise tarayıcının
     * gördüğü Keycloak adresine göre doğrulanır. İkisi docker ortamında farklı olabilir.
     */
    @Bean
    public JwtDecoder jwtDecoder(@Value("${erp.security.jwk-set-uri}") String jwkSetUri,
                                 @Value("${erp.security.issuer-uri}") String issuerUri) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuerUri));
        return decoder;
    }
}
