package com.stars.bigbang.security;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CorsConfigurationSource corsConfigurationSource;
    private final JwtAuthFilter jwtAuthFilter;

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // SEC-06 : le token est dans un cookie, que le navigateur envoie tout seul, même pour une requête
                // déclenchée par un autre site. On réactive donc la protection CSRF (double-submit cookie) :
                // Spring pose le cookie XSRF-TOKEN, Angular le recopie dans l'en-tête X-XSRF-TOKEN.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse()) // pièce 1 : Angular doit pouvoir lire le cookie
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())          // pièce 2 : accepter la valeur brute du cookie
                        // Par défaut, Spring efface le jeton CSRF à chaque « nouvelle authentification ». Avec un JWT,
                        // JwtAuthFilter authentifie CHAQUE requête : le cookie XSRF-TOKEN serait effacé à chaque
                        // requête connectée, et le POST suivant d'Angular partirait sans en-tête (403).
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                )
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)    // pièce 3 : poser le cookie dès la 1re réponse
                .cors(cors-> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(session->session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth->auth
                        .requestMatchers("/api/auth/register","/api/auth/login","/api/auth/guest").permitAll()
                        .requestMatchers("/api/games/search").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex ->
                        ex.authenticationEntryPoint((request, response, authException) ->
                                response.sendError(HttpServletResponse.SC_UNAUTHORIZED,authException.getMessage())))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
