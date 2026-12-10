package com.stars.bigbang.controller;

import com.stars.bigbang.dto.RateLimitResult;
import com.stars.bigbang.dto.payload.LoginRequestDto;
import com.stars.bigbang.dto.payload.RegisterRequestDto;
import com.stars.bigbang.dto.response.AuthResponseDto;
import com.stars.bigbang.dto.response.UserDto;
import com.stars.bigbang.exception.TooManyRequestsException;
import com.stars.bigbang.security.RateLimiter;
import com.stars.bigbang.security.UserPrincipal;
import com.stars.bigbang.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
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

    @PostMapping(value = "/register")
    public ResponseEntity<AuthResponseDto> register(HttpServletRequest request,
                                                    @Valid @RequestBody RegisterRequestDto registerRequestDto,
                                                    @AuthenticationPrincipal UserPrincipal userPrincipal) {
        assertRateLimit("register "+request.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.createAccount(registerRequestDto,userPrincipal));
    }

    @PostMapping(value = "/login")
    public ResponseEntity<AuthResponseDto> login(@Valid @RequestBody LoginRequestDto loginRequestDto,
                                                 @AuthenticationPrincipal UserPrincipal userPrincipal) {
        return ResponseEntity.ok(authService.login(loginRequestDto,userPrincipal));
    }

    @GetMapping(value = "/me")
    public ResponseEntity<UserDto> me(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        return ResponseEntity.ok(authService.getMe(userPrincipal));
    }

    @PostMapping(value="/guest")
    public ResponseEntity<AuthResponseDto> guest(HttpServletRequest request) {
        assertRateLimit("guest "+request.getRemoteAddr());
        return ResponseEntity.ok(authService.generateGuestUser());
    }

    @PostMapping(value="/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        authService.logout(userPrincipal);
        return ResponseEntity.noContent().build();
    }

    private void assertRateLimit(String key) {
        RateLimitResult rateLimiterResult = rateLimiter.tryConsume(key);

        if (!rateLimiterResult.allowed()) {
            throw new TooManyRequestsException(rateLimiterResult.retryAfterSeconds());
        }
    }
}
