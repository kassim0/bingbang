package com.stars.bigbang.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;


@Component
public class AuthCookieFactory {

    private final long expirationMs;
    private final long expirationGuestMs;
    private final static String TOKEN_BINGBANG = "token_bingbang";

    public AuthCookieFactory(
            @Value("${jwt.expiration-ms}") long expirationMs,
            @Value("${jwt.expiration-guest-ms}") long expirationGuestMs
    ){
        this.expirationMs = TimeUnit.MILLISECONDS.toSeconds(expirationMs);
        this.expirationGuestMs = TimeUnit.MILLISECONDS.toSeconds(expirationGuestMs);
    }


    public String newGuestCookie(String token){
        return ResponseCookie.from(TOKEN_BINGBANG,token)
                .httpOnly(true)
                .secure(true)
                .maxAge(expirationGuestMs)
                .sameSite("Lax")
                .path("/api")
                .build()
                .toString();
    }

    public String newCookie(String token){
        return ResponseCookie.from(TOKEN_BINGBANG,token)
                .httpOnly(true)
                .secure(true)
                .maxAge(expirationMs)
                .sameSite("Lax")
                .path("/api")
                .build()
                .toString();
    }

    public ResponseCookie deleteCookie(ResponseCookie cookie){
        return cookie.mutate().maxAge(0).build();
    }
}
