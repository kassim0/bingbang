package com.stars.bigbang.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserPrincipalService userPrincipalService;

    private static final String BEARER = "Bearer ";
    private static final String TOKEN_BINGBANG = "token_bingbang";

    @Override
    protected void doFilterInternal(HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull FilterChain filterChain) throws ServletException, IOException {
        String headerAuth = request.getHeader(HttpHeaders.AUTHORIZATION);
        Cookie cookie = WebUtils.getCookie(request, TOKEN_BINGBANG);
        if(cookie == null) {
            filterChain.doFilter(request, response);
            return;
        }
        String token = cookie.getValue();
        try {
            Claims claims = jwtService.extractClaims(token);
            String email = claims.getSubject();
            int tokenVersion = jwtService.extractTokenVersion(claims);
            UserPrincipal userDetails = userPrincipalService.loadUserByUsername(email);

            if(userDetails.getTokenVersion() == tokenVersion) {
                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }catch (JwtException | UsernameNotFoundException | IllegalArgumentException exception){ //IllegalArgumentException permet de renvoyer un 401  si mauvais token
            logger.debug(exception.getMessage());
        }
        filterChain.doFilter(request, response);
    }

}
