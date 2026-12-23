package com.stars.bigbang.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;


@Component
public class AuthCookieFactory {

    private final long expirationMs;
    private final long expirationGuestMs;
    private final boolean secure;
    private final static String TOKEN_BINGBANG = "token_bingbang";
    private final static String PATH = "/api";

    public AuthCookieFactory(
            @Value("${jwt.expiration-ms}") long expirationMs,
            @Value("${jwt.expiration-guest-ms}") long expirationGuestMs,
            @Value("${bingbang.auth.cookie-secure}") boolean secure
    ){
        this.expirationMs = TimeUnit.MILLISECONDS.toSeconds(expirationMs);
        this.expirationGuestMs = TimeUnit.MILLISECONDS.toSeconds(expirationGuestMs);
        this.secure = secure;
    }


    public String newGuestCookie(String token){
        return ResponseCookie.from(TOKEN_BINGBANG,token)
                .httpOnly(true)
                .secure(secure)
                .maxAge(expirationGuestMs)
                .sameSite("Lax")
                .path(PATH)
                .build()
                .toString();
    }

    public String newCookie(String token){
        return ResponseCookie.from(TOKEN_BINGBANG,token)
                .httpOnly(true)
                .secure(secure)
                .maxAge(expirationMs)
                .sameSite("Lax")
                .path(PATH)
                .build()
                .toString();
    }

    public String deleteCookie(){
        return ResponseCookie.from(TOKEN_BINGBANG,"")
                .httpOnly(true)
                .secure(secure)
                .maxAge(0)
                .sameSite("Lax")
                .path(PATH)
                .build()
                .toString();
    }
}
