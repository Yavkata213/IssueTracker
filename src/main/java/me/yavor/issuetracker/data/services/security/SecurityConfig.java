package me.yavor.issuetracker.data.services.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import me.yavor.issuetracker.data.services.live.LiveConfig;
import me.yavor.issuetracker.data.services.security.properties.AccountProperties;
import me.yavor.issuetracker.data.services.security.properties.SecurityProperties;
import me.yavor.issuetracker.utils.exceptions.impl.technical.TechnicalResourceNotFoundException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

/**
 * Who may call what. Everything needs a valid access token, except the account endpoints under
 * /api/auth. No server-side HTTP session and no form login.
 */
@Configuration
@EnableConfigurationProperties({SecurityProperties.class, AccountProperties.class})
public class SecurityConfig {
    public static final String ISSUER = "issue-tracker";
    private static final String PUBLIC_PATHS = "/api/auth/";
    private static final int MIN_SECRET_BYTES = 32;

    @Bean
    SecurityFilterChain apiFilterChain(HttpSecurity http, SecurityErrorHandler securityErrorHandler) throws Exception {
        return http
                // CSRF tokens protect cookie sessions. The API authenticates with a header; the only
                // cookie (refresh) is SameSite=Strict and limited to /api/auth.
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(PUBLIC_PATHS + "**").permitAll()
                        // A browser cannot send a header with a WebSocket: the connection signs in with its first message.
                        .requestMatchers(LiveConfig.PATH).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server
                        .bearerTokenResolver(bearerTokenResolver())
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler)
                        .jwt(jwt -> {
                        }))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler))
                .build();
    }

    /** The public endpoints ignore a token, so an expired one cannot block signing in again. */
    private BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver standard = new DefaultBearerTokenResolver();

        return request -> request.getRequestURI().startsWith(request.getContextPath() + PUBLIC_PATHS)
                ? null
                : standard.resolve(request);
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    JwtEncoder jwtEncoder(SecurityProperties securityProperties) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(signingKey(securityProperties)));
    }

    /** Checks the signature, the expiry time and the issuer of every access token. */
    @Bean
    JwtDecoder jwtDecoder(SecurityProperties securityProperties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(signingKey(securityProperties))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));

        return decoder;
    }

    private static SecretKey signingKey(SecurityProperties securityProperties) {
        String secret = securityProperties.jwtSecret();

        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new TechnicalResourceNotFoundException(
                    "app.security.jwt-secret is missing or shorter than %d bytes".formatted(MIN_SECRET_BYTES));
        }

        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
