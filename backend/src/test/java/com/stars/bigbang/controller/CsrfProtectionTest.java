package com.stars.bigbang.controller;

import com.stars.bigbang.dto.payload.NewGamesListDto;
import com.stars.bigbang.repository.GamesListRepository;
import com.stars.bigbang.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SEC-06, étape 7 : la protection CSRF (double-submit cookie).
 * <p>
 * Spring pose le cookie {@code XSRF-TOKEN} ; le client doit renvoyer la même valeur dans l'en-tête
 * {@code X-XSRF-TOKEN} sur chaque requête qui modifie quelque chose (POST, PUT, DELETE).
 * Un site tiers peut faire envoyer les cookies de bingbang, mais pas les lire : il ne peut pas fabriquer l'en-tête.
 * <p>
 * {@link TestRestTemplate} ne garde pas les cookies d'une requête à l'autre : on les recopie à la main,
 * comme le ferait le navigateur.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class CsrfProtectionTest {

    private static final String API_ME = "/api/auth/me";
    private static final String API_GUEST = "/api/auth/guest";
    private static final String API_NEW_GAMES_LIST = "/api/game/newGamesList";

    private static final String XSRF_COOKIE = AuthCookies.XSRF_COOKIE;
    private static final String XSRF_HEADER = AuthCookies.XSRF_HEADER;
    private static final String TOKEN_COOKIE = AuthCookies.TOKEN_COOKIE;

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private GamesListRepository gamesListRepository;

    @BeforeEach
    public void cleanDatabase() {
        gamesListRepository.deleteAll();
        userRepository.deleteAll();
    }

    /** Pièce 3 (CsrfCookieFilter) : sans elle, le cookie ne serait jamais posé et le premier POST serait refusé. */
    @Test
    public void le_premier_get_pose_le_cookie_xsrf() {
        ResponseEntity<String> response = restTemplate.getForEntity(API_ME, String.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        String xsrf = cookieValue(response, XSRF_COOKIE);
        assertNotNull(xsrf, "la réponse de GET /me doit poser le cookie XSRF-TOKEN");
        assertTrue(!xsrf.isBlank());
    }

    /** Pièce 1 : Angular doit pouvoir lire ce cookie pour le recopier dans l'en-tête. */
    @Test
    public void le_cookie_xsrf_est_lisible_par_le_javascript() {
        ResponseEntity<String> response = restTemplate.getForEntity(API_ME, String.class);

        String setCookie = setCookieHeader(response, XSRF_COOKIE);
        assertNotNull(setCookie);
        assertTrue(!setCookie.toLowerCase().contains("httponly"), "XSRF-TOKEN ne doit pas être HttpOnly : " + setCookie);
    }

    @Test
    public void post_sans_jeton_csrf_est_refuse() {
        ResponseEntity<String> response = restTemplate.postForEntity(API_GUEST, null, String.class);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(0, userRepository.count(), "aucun invité ne doit être créé");
    }

    /** Cas d'Angular : il recopie la valeur brute du cookie (pièce 2, SpaCsrfTokenRequestHandler). */
    @Test
    public void post_avec_le_cookie_et_l_en_tete_identiques_est_accepte() {
        String xsrf = fetchXsrfToken();

        ResponseEntity<String> response = restTemplate.exchange(API_GUEST, HttpMethod.POST,
                new HttpEntity<>(null, csrfHeaders(xsrf, xsrf, null)), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1, userRepository.count());
    }

    @Test
    public void post_avec_un_en_tete_different_du_cookie_est_refuse() {
        String xsrf = fetchXsrfToken();

        ResponseEntity<String> response = restTemplate.exchange(API_GUEST, HttpMethod.POST,
                new HttpEntity<>(null, csrfHeaders(xsrf, "une-autre-valeur", null)), String.class);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(0, userRepository.count());
    }

    /**
     * L'attaque CSRF elle-même : un autre site déclenche une requête, le navigateur joint le cookie du token,
     * mais l'attaquant ne peut pas fournir l'en-tête X-XSRF-TOKEN.
     */
    @Test
    public void requete_authentifiee_sans_en_tete_csrf_est_refusee() {
        String xsrf = fetchXsrfToken();
        String token = createGuestAndGetToken(xsrf);

        HttpHeaders attaque = new HttpHeaders();
        attaque.add(HttpHeaders.COOKIE, TOKEN_COOKIE + "=" + token + "; " + XSRF_COOKIE + "=" + xsrf);
        ResponseEntity<String> response = restTemplate.exchange(API_NEW_GAMES_LIST, HttpMethod.PUT,
                new HttpEntity<>(new NewGamesListDto("liste pirate", null), attaque), String.class);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(0, gamesListRepository.count(), "aucune liste ne doit être créée");
    }

    @Test
    public void requete_authentifiee_avec_en_tete_csrf_est_acceptee() {
        String xsrf = fetchXsrfToken();
        String token = createGuestAndGetToken(xsrf);

        ResponseEntity<String> response = restTemplate.exchange(API_NEW_GAMES_LIST, HttpMethod.PUT,
                new HttpEntity<>(new NewGamesListDto("ma liste", null), csrfHeaders(xsrf, xsrf, token)), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(1, gamesListRepository.count());
    }

    /**
     * Le bug trouvé par les e2e : avec un JWT, chaque requête connectée est une « nouvelle authentification »,
     * et Spring effaçait alors le cookie XSRF-TOKEN. Le POST suivant d'Angular partait sans en-tête : 403.
     */
    @Test
    public void une_requete_connectee_n_efface_pas_le_cookie_xsrf() {
        String xsrf = fetchXsrfToken();
        String token = createGuestAndGetToken(xsrf);

        ResponseEntity<String> response = restTemplate.exchange(API_ME, HttpMethod.GET,
                new HttpEntity<>(null, csrfHeaders(xsrf, xsrf, token)), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        String setCookie = setCookieHeader(response, XSRF_COOKIE);
        assertTrue(setCookie == null || !setCookie.contains("Max-Age=0"),
                "le cookie XSRF-TOKEN ne doit pas être effacé : " + setCookie);

        // et le jeton d'origine marche toujours pour le POST suivant
        ResponseEntity<String> post = restTemplate.exchange(API_NEW_GAMES_LIST, HttpMethod.PUT,
                new HttpEntity<>(new NewGamesListDto("après un GET", null), csrfHeaders(xsrf, xsrf, token)), String.class);
        assertEquals(HttpStatus.OK, post.getStatusCode());
    }

    /** Les GET ne modifient rien : ils ne demandent pas de jeton CSRF. */
    @Test
    public void get_authentifie_sans_en_tete_csrf_est_accepte() {
        String xsrf = fetchXsrfToken();
        String token = createGuestAndGetToken(xsrf);

        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, TOKEN_COOKIE + "=" + token);
        ResponseEntity<String> response = restTemplate.exchange(API_ME, HttpMethod.GET,
                new HttpEntity<>(null, headers), String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
    }

    // --- outils ---

    private String fetchXsrfToken() {
        String xsrf = cookieValue(restTemplate.getForEntity(API_ME, String.class), XSRF_COOKIE);
        assertNotNull(xsrf);
        return xsrf;
    }

    private String createGuestAndGetToken(String xsrf) {
        ResponseEntity<String> response = restTemplate.exchange(API_GUEST, HttpMethod.POST,
                new HttpEntity<>(null, csrfHeaders(xsrf, xsrf, null)), String.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        String token = cookieValue(response, TOKEN_COOKIE);
        assertNotNull(token, "POST /guest doit poser le cookie du token");
        return token;
    }

    /** Les en-têtes qu'envoie le navigateur avec Angular : les cookies, plus l'en-tête X-XSRF-TOKEN. */
    private static HttpHeaders csrfHeaders(String xsrfCookie, String xsrfHeader, String token) {
        HttpHeaders headers = new HttpHeaders();
        String cookies = XSRF_COOKIE + "=" + xsrfCookie;
        if (token != null) {
            cookies += "; " + TOKEN_COOKIE + "=" + token;
        }
        headers.add(HttpHeaders.COOKIE, cookies);
        headers.add(XSRF_HEADER, xsrfHeader);
        return headers;
    }

    private static String setCookieHeader(ResponseEntity<?> response, String name) {
        return AuthCookies.setCookie(response, name);
    }

    private static String cookieValue(ResponseEntity<?> response, String name) {
        return AuthCookies.cookieValue(response, name);
    }
}
