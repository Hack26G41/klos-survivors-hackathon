package com.klx.learninghub.security;

import com.klx.learninghub.common.Props;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Service
public class TokenService {
    private final Props props;
    private final JwtEncoder encoder;
    private final SecretKeySpec key;

    public TokenService(Props props) {
        this.props = props;
        byte[] k = props.jwtSecret.getBytes(StandardCharsets.UTF_8);
        this.key = new SecretKeySpec(k, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    public JwtDecoder decoder() {
        NimbusJwtDecoder d = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        d.setJwtValidator(token -> {
            var iss = org.springframework.security.oauth2.jwt.JwtValidators.createDefaultWithIssuer(props.issuer).validate(token);
            if (iss.hasErrors()) return iss;
            if (token.getAudience() == null || !token.getAudience().contains(props.audience))
                return org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.failure(
                        new org.springframework.security.oauth2.core.OAuth2Error("invalid_token", "bad audience", null));
            return iss;
        });
        return d;
    }

    public String issue(UUID userId, UUID employeeId, UUID sessionId, String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(props.issuer).audience(java.util.List.of(props.audience))
                .issuedAt(now).expiresAt(now.plusSeconds(props.accessTtlMinutes * 60L))
                .subject(userId.toString()).claim("sid", sessionId.toString()).claim("eid", employeeId.toString())
                .claim("role", role).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
