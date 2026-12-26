package com.stars.bigbang.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;

import java.util.function.Supplier;

/**
 * Lit le jeton CSRF envoyé par le front (SEC-06, pièce 2).
 * <p>
 * Par défaut, Spring masque le jeton (protection BREACH) et attend en retour la version masquée.
 * Angular, lui, recopie la valeur <b>brute</b> du cookie {@code XSRF-TOKEN} dans l'en-tête
 * {@code X-XSRF-TOKEN} : sans cette classe, tous les POST recevraient un 403.
 * <p>
 * Repris de la documentation Spring Security 6.2, section « Single-Page Applications ».
 */
final class SpaCsrfTokenRequestHandler extends CsrfTokenRequestAttributeHandler {

    private final CsrfTokenRequestHandler delegate = new XorCsrfTokenRequestAttributeHandler();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        // Quand le jeton est écrit dans une réponse, on garde la version masquée (protection BREACH).
        this.delegate.handle(request, response, csrfToken);
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        // Le jeton arrive dans l'en-tête X-XSRF-TOKEN (cas d'Angular) : c'est la valeur brute du cookie,
        // on la compare telle quelle.
        if (StringUtils.hasText(request.getHeader(csrfToken.getHeaderName()))) {
            return super.resolveCsrfTokenValue(request, csrfToken);
        }
        // Sinon (paramètre d'un formulaire HTML rendu par le serveur) : version masquée, comme par défaut.
        return this.delegate.resolveCsrfTokenValue(request, csrfToken);
    }
}
