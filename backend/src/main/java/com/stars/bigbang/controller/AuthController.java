package com.stars.bigbang.controller;

import com.stars.bigbang.dto.RateLimitResult;
import com.stars.bigbang.dto.payload.LoginRequestDto;
import com.stars.bigbang.dto.payload.RegisterRequestDto;
import com.stars.bigbang.dto.AuthResult;
import com.stars.bigbang.dto.response.UserDto;
import com.stars.bigbang.exception.TooManyRequestsException;
import com.stars.bigbang.security.AuthCookieFactory;
import com.stars.bigbang.security.RateLimiter;
import com.stars.bigbang.security.UserPrincipal;
import com.stars.bigbang.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("api/auth")
@AllArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RateLimiter rateLimiter;
    private final AuthCookieFactory authCookieFactory;

    @PostMapping(value = "/register")
    public ResponseEntity<UserDto> register(HttpServletRequest request,
                                               @Valid @RequestBody RegisterRequestDto registerRequestDto,
                                               @AuthenticationPrincipal UserPrincipal userPrincipal) {
        assertRateLimit("register "+request.getRemoteAddr());
        AuthResult authResult = authService.createAccount(registerRequestDto,userPrincipal);
        String cookie = cookieAccordingUser(authResult);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.SET_COOKIE,cookie).body(authResult.user());
    }

    @PostMapping(value = "/login")
    public ResponseEntity<UserDto> login(@Valid @RequestBody LoginRequestDto loginRequestDto,
                                            @AuthenticationPrincipal UserPrincipal userPrincipal) {

        AuthResult authResult = authService.login(loginRequestDto,userPrincipal);
        String cookie = cookieAccordingUser(authResult);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE,cookie).body(authResult.user());
    }

    @GetMapping(value = "/me")
    public ResponseEntity<UserDto> me(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        return ResponseEntity.ok(authService.getMe(userPrincipal));
    }

    @PostMapping(value="/guest")
    public ResponseEntity<UserDto> guest(HttpServletRequest request) {
        assertRateLimit("guest "+request.getRemoteAddr());

        AuthResult authResult =authService.generateGuestUser();
        String cookie = cookieAccordingUser(authResult);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE,cookie).body(authResult.user());
    }

    @PostMapping(value="/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        authService.logout(userPrincipal);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE,authCookieFactory.deleteCookie()).build();
    }

    private void assertRateLimit(String key) {
        RateLimitResult rateLimiterResult = rateLimiter.tryConsume(key);

        if (!rateLimiterResult.allowed()) {
            throw new TooManyRequestsException(rateLimiterResult.retryAfterSeconds());
        }
    }

    private String cookieAccordingUser(AuthResult authResult) {
        return authResult.user().guest()
                ? authCookieFactory.newGuestCookie(authResult.token())
                :authCookieFactory.newCookie(authResult.token());
    }
}
