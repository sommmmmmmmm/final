package com.labelable.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;  // 👈 추가
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Slf4j  // 👈 추가
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        
        String path = request.getRequestURI();
        log.debug("=== JWT Filter: {} ===", path);
        
        String token = resolveToken(request);
        log.debug("Token 존재: {}", token != null);
        
        if (token != null) {
            boolean isValid = jwtTokenProvider.validateToken(token);
            log.debug("Token 유효성: {}", isValid);
            
            if (isValid) {
                try {
                    Authentication auth = jwtTokenProvider.getAuthentication(token);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                    log.debug("✅ 인증 성공: {}", auth.getName());
                } catch (Exception e) {
                    log.error("❌ 인증 실패", e);
                }
            } else {
                log.warn("⚠️ 토큰 검증 실패");
            }
        } else {
            log.debug("토큰 없음");
        }

        filterChain.doFilter(request, response);
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}