package com.stars.bigbang.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Force la création du cookie {@code XSRF-TOKEN} à chaque réponse (SEC-06, pièce 3).
 * <p>
 * Spring ne crée le jeton CSRF que si quelqu'un le demande pendant la requête (jeton « différé »).
 * Dans une SPA, personne ne le demande : sans ce filtre, le cookie ne serait jamais posé,
 * et le tout premier POST ({@code /api/auth/guest}) recevrait un 403.
 * <p>
 * Volontairement <b>pas</b> un {@code @Component} : Spring Boot l'enregistrerait alors aussi
 * comme filtre de servlet, en dehors de la chaîne de Spring Security, où le jeton n'existe pas encore.
 * Il est créé avec {@code new} dans {@link SecurityConfig}.
 * <p>
 * Repris de la documentation Spring Security 6.2, section « Single-Page Applications ».
 */
final class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            // Lire la valeur suffit : Spring génère alors le jeton et le range dans le cookie.
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
