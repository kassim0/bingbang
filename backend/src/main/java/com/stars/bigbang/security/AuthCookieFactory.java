package com.stars.bigbang.security;

import lombok.AllArgsConstructor;
import org.springframework.http.ResponseCookie;

@AllArgsConstructor
public class AuthCookieFactory {

    private final static int max400Jours = 34560000;
    private final static int max30Jours = 2592000;
    private final static String TOKEN_BINGBANG = "token_bingbang";
    private final JwtService jwtService;


    public ResponseCookie newGuestCookie(String email, int tokenVersion){
        String token = jwtService.generateGuestToken(email, tokenVersion);
        return ResponseCookie.from(TOKEN_BINGBANG,token)
                .httpOnly(true)
                .secure(true)
                .maxAge(max400Jours)
                .sameSite("Lax")
                .path("/api")
                .build();
    }

    public ResponseCookie newCookie(String email, int tokenVersion){
        String token = jwtService.generateToken(email, tokenVersion);
        return ResponseCookie.from(TOKEN_BINGBANG,token)
                .httpOnly(true)
                .secure(true)
                .maxAge(max30Jours)
                .sameSite("Lax")
                .path("/api")
                .build();
    }

    public ResponseCookie deleteCookie(ResponseCookie cookie){
        return cookie.mutate().maxAge(0).build();
    }
}
