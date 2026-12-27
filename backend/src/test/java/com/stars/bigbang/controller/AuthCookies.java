package com.stars.bigbang.controller;

import jakarta.servlet.http.Cookie;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

/**
 * Outils de test pour SEC-06 : reproduire ce que fait le navigateur avec Angular.
 * <ul>
 *     <li>le token voyage dans le cookie {@code token_bingbang} (plus dans {@code Authorization: Bearer}) ;</li>
 *     <li>chaque requête porte le cookie {@code XSRF-TOKEN} et l'en-tête {@code X-XSRF-TOKEN}, avec la même valeur.</li>
 * </ul>
 * Avec le double-submit cookie, Spring vérifie seulement que le cookie et l'en-tête sont égaux :
 * une valeur fixe suffit en test.
 * <p>
 * {@code TestRestTemplate} ne garde pas les cookies d'une requête à l'autre : on les envoie à la main.
 */
final class AuthCookies {

    static final String TOKEN_COOKIE = "token_bingbang";
    static final String XSRF_COOKIE = "XSRF-TOKEN";
    static final String XSRF_HEADER = "X-XSRF-TOKEN";
    static final String XSRF_VALUE = "jeton-csrf-de-test";

    private AuthCookies() {
    }

    /** En-têtes d'une requête du front : jeton CSRF, plus le cookie du token si {@code token} n'est pas null. */
    static HttpHeaders headers(String token) {
        HttpHeaders headers = new HttpHeaders();
        String cookies = XSRF_COOKIE + "=" + XSRF_VALUE;
        if (token != null) {
            cookies += "; " + TOKEN_COOKIE + "=" + token;
        }
        headers.add(HttpHeaders.COOKIE, cookies);
        headers.add(XSRF_HEADER, XSRF_VALUE);
        return headers;
    }

    static <T> HttpEntity<T> entity(T body, String token) {
        return new HttpEntity<>(body, headers(token));
    }

    /** Pour MockMvc : ajoute le jeton CSRF (cookie + en-tête) à la requête. */
    static MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder builder) {
        return builder.cookie(new Cookie(XSRF_COOKIE, XSRF_VALUE)).header(XSRF_HEADER, XSRF_VALUE);
    }

    /** L'en-tête {@code Set-Cookie} complet (avec ses attributs) du cookie {@code name}, ou null. */
    static String setCookie(ResponseEntity<?> response, String name) {
        List<String> setCookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        if (setCookies == null) {
            return null;
        }
        return setCookies.stream().filter(c -> c.startsWith(name + "=")).findFirst().orElse(null);
    }

    /** La valeur du cookie {@code name} posé par la réponse, ou null. */
    static String cookieValue(ResponseEntity<?> response, String name) {
        String setCookie = setCookie(response, name);
        if (setCookie == null) {
            return null;
        }
        return setCookie.substring(name.length() + 1).split(";", 2)[0];
    }

    /** Le token posé par login, register ou guest. */
    static String tokenFrom(ResponseEntity<?> response) {
        return cookieValue(response, TOKEN_COOKIE);
    }
}
