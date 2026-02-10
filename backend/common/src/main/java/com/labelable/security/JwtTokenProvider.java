package com.labelable.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;  // 👈 추가
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Collections;
import java.util.Date;

@Slf4j  // 👈 추가
@Component
public class JwtTokenProvider {

    @Value("${jwt.secret}")
    private String secretKey;

    @Value("${jwt.expiration}")
    private long validityInMilliseconds;

    private Key key;

    @PostConstruct
    protected void init() {
        byte[] keyBytes = resolveSigningKey(secretKey);
        key = Keys.hmacShaKeyFor(keyBytes);
        log.info("JWT Key 초기화 완료 (Secret Key 길이: {} bytes)", keyBytes.length);
    }

    public String createToken(String email, String role) {
        Claims claims = Jwts.claims().setSubject(email);
        claims.put("role", role);

        Date now = new Date();
        Date validity = new Date(now.getTime() + validityInMilliseconds);

        String token = Jwts.builder()
                .setClaims(claims)
                .setIssuedAt(now)
                .setExpiration(validity)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
        
        log.debug("토큰 생성: email={}, role={}, 만료={}", email, role, validity);
        return token;
    }

    public Authentication getAuthentication(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();

        String email = claims.getSubject();
        String role = (String) claims.get("role");
        
        log.debug("토큰에서 추출: email={}, role={}", email, role);

        return new UsernamePasswordAuthenticationToken(
                email,
                "",
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    public String getEmailFromToken(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody()
                .getSubject();
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token);
            return true;
        } catch (ExpiredJwtException e) {
            log.warn("❌ 토큰 만료: {}", e.getMessage());
            return false;
        } catch (UnsupportedJwtException e) {
            log.warn("❌ 지원하지 않는 토큰: {}", e.getMessage());
            return false;
        } catch (MalformedJwtException e) {
            log.warn("❌ 잘못된 토큰 형식: {}", e.getMessage());
            return false;
        } catch (SignatureException e) {
            log.warn("❌ 토큰 서명 오류: {}", e.getMessage());
            return false;
        } catch (IllegalArgumentException e) {
            log.warn("❌ 빈 토큰: {}", e.getMessage());
            return false;
        } catch (Exception e) {
            log.error("❌ 토큰 검증 중 알 수 없는 에러", e);
            return false;
        }
    }

    private byte[] resolveSigningKey(String rawSecret) {
        if (!StringUtils.hasText(rawSecret)) {
            throw new IllegalStateException("jwt.secret must be configured");
        }
        String trimmed = rawSecret.trim();
        // Try Base64 first (common when reusing existing secrets)
        try {
            byte[] decoded = Decoders.BASE64.decode(trimmed);
            if (decoded.length >= 32) {
                return decoded;
            }
            log.warn("JWT secret decoded from Base64 is shorter than 32 bytes ({}). Using UTF-8 bytes instead.", decoded.length);
        } catch (IllegalArgumentException ignore) {
            // not Base64, fall back to raw bytes
        }

        byte[] utf8 = trimmed.getBytes(StandardCharsets.UTF_8);
        if (utf8.length < 32) {
            throw new IllegalStateException("jwt.secret must be at least 32 bytes for HS256 (current: " + utf8.length + " bytes)");
        }
        return utf8;
    }
}
