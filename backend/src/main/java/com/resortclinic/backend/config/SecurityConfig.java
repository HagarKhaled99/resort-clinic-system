package com.resortclinic.backend.config;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Who may call what:
 *  - /api/health, /api/auth/login and POST /api/emergencies/public (login-page emergency button): everyone
 *  - everything else: only with a valid JWT token ("Authorization: Bearer ...")
 *  - which ROLE may call an endpoint is written on the controller with @PreAuthorize("hasRole('DOCTOR')")
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final SecretKey jwtKey;

    public SecurityConfig(@Value("${app.jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret (JWT_SECRET) must be at least 32 characters long");
        }
        this.jwtKey = new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())                 // no cookies/sessions -> CSRF not needed
            .cors(Customizer.withDefaults())              // uses the CORS rules from WebConfig
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/api/health", "/api/auth/login", "/error").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/clinic/settings", "/api/emergencies/public/*").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/emergencies/public", "/api/auth/password-reset-requests",
                        "/api/auth/forgot-password", "/api/auth/forgot-password/confirm").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    /** Passwords are stored as BCrypt hashes, never as plain text. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    JwtEncoder jwtEncoder() {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtKey));
    }

    @Bean
    JwtDecoder jwtDecoder(com.resortclinic.backend.user.UserRepository users) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtKey).macAlgorithm(MacAlgorithm.HS256).build();
        // a session ends when its password is no longer the account's password (new check-in in the room, reset,
        // change) and when the room is checked out – also for a long "keep me signed in" session
        org.springframework.security.oauth2.core.OAuth2TokenValidator<org.springframework.security.oauth2.jwt.Jwt> session = jwt -> {
            String pwd = jwt.getClaimAsString(com.resortclinic.backend.auth.TokenService.PASSWORD_CLAIM);
            if (pwd == null) return org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.success();
            boolean valid = users.findByUsername(jwt.getSubject()) // unknown accounts are refused later (CurrentUserService)
                    .map(u -> pwd.equals(com.resortclinic.backend.auth.TokenService.passwordFingerprint(u))
                            && (!u.isRoomAccount() || u.canLogIn(java.time.LocalDate.now())))
                    .orElse(true);
            return valid ? org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.success()
                    : org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.failure(
                            new org.springframework.security.oauth2.core.OAuth2Error("invalid_token", "Please sign in again.", null));
        };
        decoder.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                org.springframework.security.oauth2.jwt.JwtValidators.createDefault(), session));
        return decoder;
    }

    /** Turns the "roles" claim (e.g. ["DOCTOR"]) into ROLE_DOCTOR, so we can use hasRole("DOCTOR"). */
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}
