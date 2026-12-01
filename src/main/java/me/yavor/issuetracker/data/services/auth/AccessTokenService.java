package me.yavor.issuetracker.data.services.auth;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.services.security.SecurityConfig;
import me.yavor.issuetracker.data.services.security.properties.SecurityProperties;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/** The short-lived signed token (JWT) that proves who is calling. Nothing about it is stored. */
@Service
@RequiredArgsConstructor
public class AccessTokenService {
    private final JwtEncoder jwtEncoder;
    private final SecurityProperties securityProperties;

    /** The subject is the user id; "sid" names the session the token belongs to. */
    public String create(UUID userId, UUID sessionId) {
        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(SecurityConfig.ISSUER)
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(now.plus(securityProperties.accessTokenLifetime()))
                .claim("sid", sessionId.toString())
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long lifetimeSeconds() {
        return securityProperties.accessTokenLifetime().toSeconds();
    }
}
