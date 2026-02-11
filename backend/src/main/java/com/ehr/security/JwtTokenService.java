package com.ehr.security;

import java.time.Instant;
import java.util.List;

import com.ehr.domain.SysUser;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {
    private final JwtEncoder jwtEncoder;
    private final EhrSecurityProperties props;

    public JwtTokenService(JwtEncoder jwtEncoder, EhrSecurityProperties props) {
        this.jwtEncoder = jwtEncoder;
        this.props = props;
    }

    public String issueAccessToken(SysUser user, List<String> roles, List<String> authorities) {
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("user is null");
        }

        Instant now = Instant.now();
        Instant exp = now.plus(props.getJwt().getAccessTokenTtl());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(props.getJwt().getIssuer())
                .issuedAt(now)
                .expiresAt(exp)
                .subject(user.getUsername())
                .claim("uid", user.getId())
                .claim("roles", roles == null ? List.of() : roles)
                .claim(props.getJwt().getAuthoritiesClaim(), authorities == null ? List.of() : authorities)
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
