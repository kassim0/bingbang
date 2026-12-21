package com.stars.bigbang.security;

import org.springframework.http.ResponseCookie;

public class AuthCookieFactory {

    public ResponseCookie newCookie(String token){
        return ResponseCookie.from("token",token)
                .httpOnly(true)
                .secure(true)
                .maxAge(3600)
                .sameSite("Lax")
                .path("/api")
                .build();
    }

    public ResponseCookie deleteCookie(ResponseCookie cookie){
        return cookie.mutate().maxAge(0).build();
    }
}
