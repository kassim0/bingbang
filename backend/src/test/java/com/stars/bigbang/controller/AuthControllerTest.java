package com.stars.bigbang.controller;

import com.stars.bigbang.dto.payload.LoginRequestDto;
import com.stars.bigbang.dto.payload.RegisterRequestDto;
import com.stars.bigbang.dto.AuthResult;
import com.stars.bigbang.dto.response.GamesListDto;
import com.stars.bigbang.dto.response.UserDto;
import com.stars.bigbang.entity.GamesList;
import com.stars.bigbang.entity.User;
import com.stars.bigbang.repository.GamesListRepository;
import com.stars.bigbang.repository.UserRepository;
import com.stars.bigbang.security.JwtService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.Map;
import java.util.Set;

import static com.stars.bigbang.controller.AuthCookies.TOKEN_COOKIE;
import static com.stars.bigbang.controller.AuthCookies.entity;
import static com.stars.bigbang.controller.AuthCookies.headers;
import static com.stars.bigbang.controller.AuthCookies.setCookie;
import static com.stars.bigbang.controller.AuthCookies.tokenFrom;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Depuis SEC-06, le token voyage dans le cookie HttpOnly {@code token_bingbang}, et chaque requête qui modifie
 * quelque chose doit porter le jeton CSRF : voir {@link AuthCookies}.
 * <p>
 * Les helpers {@link #register}, {@link #login} et {@link #guest} renvoient un {@link AuthResult} reconstruit
 * à partir de la réponse : l'utilisateur vient du body, le token du cookie posé par {@code Set-Cookie}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class AuthControllerTest {

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private GamesListRepository gamesListRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    @Value("${jwt.secret}")
    private String jwtSecret;
    @Value("${jwt.expiration-ms}")
    private long expirationMs;

    private static final String API_REGISTER = "/api/auth/register";
    private static final String API_LOGIN = "/api/auth/login";
    private static final String API_ME = "/api/auth/me";
    private static final String API_GUEST = "/api/auth/guest";
    private static final String API_LOGOUT = "/api/auth/logout";
    private static final String API_GET_GAMES_LISTS = "/api/game/getGamesLists";

    /** guest-<uuid>@bingbang.invalid : .invalid est un domaine réservé, aucun mail ne peut y partir. */
    private static final String GUEST_EMAIL = "^guest-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}@bingbang\\.invalid$";

    private static final String USERNAME = "test";
    private static final String EMAIL = "test@test.com";
    private static final String PASSWORD = "password123";

    @BeforeEach
    public void cleanDatabase() {
        // les listes d'abord : elles référencent les comptes (clé étrangère user_id)
        gamesListRepository.deleteAll();
        userRepository.deleteAll();
    }

    // ---------- POST /api/auth/register ----------

    @Test
    public void registerTest_cas_nominal() {
        ResponseEntity<AuthResult> response = register(USERNAME, EMAIL, PASSWORD);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        AuthResult body = response.getBody();
        assertNotNull(body);
        assertNotNull(body.token());
        assertFalse(body.token().isBlank());
        assertEquals(EMAIL, body.user().email());
        assertEquals(USERNAME, body.user().username());
        assertFalse(body.user().guest());

        User newUser = userRepository.findByEmail(EMAIL).orElseThrow();
        assertEquals(USERNAME, newUser.getUsername());
        assertFalse(newUser.isGuest());
        assertNotEquals(PASSWORD, newUser.getPassword());
        assertTrue(passwordEncoder.matches(PASSWORD, newUser.getPassword()));
    }

    @Test
    public void registerTest_email_normalise_en_minuscules() {
        ResponseEntity<AuthResult> response = register(USERNAME, "TeSt@TeSt.CoM", PASSWORD);

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals(EMAIL, response.getBody().user().email());
        assertTrue(userRepository.findByEmail(EMAIL).isPresent());
    }

    @Test
    public void registerTest_token_utilisable_sur_me() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();

        ResponseEntity<UserDto> response = me(token, UserDto.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(EMAIL, response.getBody().email());
    }

    @Test
    public void registerTest_cas_email_existant() {
        register("test1", EMAIL, PASSWORD);

        ResponseEntity<Map> response = post(API_REGISTER, new RegisterRequestDto("test2", EMAIL, PASSWORD), null, Map.class);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Email already in use", response.getBody().get("message"));
        assertEquals(1, userRepository.count());
    }

    @Test
    public void registerTest_cas_email_existant_casse_differente() {
        register("test1", EMAIL, PASSWORD);

        ResponseEntity<Map> response = post(API_REGISTER, new RegisterRequestDto("test2", "TEST@TEST.COM", PASSWORD), null, Map.class);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
    }

    @Test
    public void registerTest_cas_mot_de_passe_trop_court() {
        assertRegisterBadRequest(USERNAME, EMAIL, "1234567");
    }

    @Test
    public void registerTest_cas_mot_de_passe_trop_long() {
        assertRegisterBadRequest(USERNAME, EMAIL, "a".repeat(73));
    }

    @Test
    public void registerTest_cas_email_invalide() {
        assertRegisterBadRequest(USERNAME, "pas-un-email", PASSWORD);
    }

    @Test
    public void registerTest_cas_champs_vides() {
        assertRegisterBadRequest("", EMAIL, PASSWORD);
        assertRegisterBadRequest(USERNAME, "", PASSWORD);
        assertRegisterBadRequest(USERNAME, EMAIL, "");
    }

    // ---------- POST /api/auth/login ----------

    @Test
    public void loginTest_cas_nominal() {
        register(USERNAME, EMAIL, PASSWORD);

        ResponseEntity<AuthResult> response = login(EMAIL, PASSWORD, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        AuthResult body = response.getBody();
        assertNotNull(body.token());
        assertEquals(EMAIL, body.user().email());
        assertEquals(USERNAME, body.user().username());
        assertEquals(HttpStatus.OK, me(body.token(), UserDto.class).getStatusCode());
    }

    @Test
    public void loginTest_email_insensible_a_la_casse() {
        register(USERNAME, EMAIL, PASSWORD);

        ResponseEntity<AuthResult> response = login("TEST@test.COM", PASSWORD, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
    }

    @Test
    public void loginTest_cas_mauvais_mot_de_passe() {
        register(USERNAME, EMAIL, PASSWORD);

        ResponseEntity<Map> response = post(API_LOGIN, new LoginRequestDto(EMAIL, "mauvaisMotDePasse"), null, Map.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("wrong auth", response.getBody().get("message"));
        assertEquals(null, setCookie(response, TOKEN_COOKIE), "un login refusé ne doit pas poser de cookie");
    }

    @Test
    public void loginTest_cas_email_inconnu() {
        ResponseEntity<Map> response = post(API_LOGIN, new LoginRequestDto("inconnu@test.com", PASSWORD), null, Map.class);

        // même réponse que pour un mauvais mot de passe : on ne révèle pas si l'email existe
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("wrong auth", response.getBody().get("message"));
    }

    @Test
    public void loginTest_cas_champs_vides() {
        ResponseEntity<Map> response = post(API_LOGIN, new LoginRequestDto("", ""), null, Map.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    // ---------- SEC-06 : le token dans un cookie HttpOnly ----------

    @Test
    public void cookieTest_login_pose_un_cookie_httponly() {
        register(USERNAME, EMAIL, PASSWORD);

        String cookie = setCookie(post(API_LOGIN, new LoginRequestDto(EMAIL, PASSWORD), null, Map.class), TOKEN_COOKIE);

        assertTokenCookie(cookie);
        // la durée du cookie suit celle du token (jwt.expiration-ms)
        assertTrue(cookie.contains("Max-Age=" + expirationMs / 1000), cookie);
    }

    @Test
    public void cookieTest_register_pose_un_cookie_httponly() {
        String cookie = setCookie(post(API_REGISTER, new RegisterRequestDto(USERNAME, EMAIL, PASSWORD), null, Map.class), TOKEN_COOKIE);

        assertTokenCookie(cookie);
        assertTrue(cookie.contains("Max-Age=" + expirationMs / 1000), cookie);
    }

    @Test
    public void cookieTest_guest_pose_un_cookie_httponly_plus_long_que_celui_d_un_compte() {
        String cookie = setCookie(post(API_GUEST, null, null, Map.class), TOKEN_COOKIE);

        assertTokenCookie(cookie);
        // sans Max-Age, ce serait un cookie de session, effacé à la fermeture du navigateur : l'invité perdrait ses listes
        assertTrue(maxAge(cookie) > expirationMs / 1000, cookie);
    }

    /** Le token ne doit plus jamais passer par le body : le JavaScript de la page ne doit pas pouvoir le lire. */
    @Test
    public void cookieTest_le_body_ne_contient_pas_le_token() {
        Set<String> userFields = Set.of("email", "username", "guest");

        ResponseEntity<Map> register = post(API_REGISTER, new RegisterRequestDto(USERNAME, EMAIL, PASSWORD), null, Map.class);
        ResponseEntity<Map> login = post(API_LOGIN, new LoginRequestDto(EMAIL, PASSWORD), null, Map.class);
        ResponseEntity<Map> guest = post(API_GUEST, null, null, Map.class);

        assertEquals(userFields, register.getBody().keySet());
        assertEquals(userFields, login.getBody().keySet());
        assertEquals(userFields, guest.getBody().keySet());
    }

    /** Décision 2 de SEC-06 : pas de transition, l'en-tête Authorization n'est plus lu. */
    @Test
    public void cookieTest_un_token_valide_en_bearer_n_est_plus_accepte() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);

        ResponseEntity<Map> response = restTemplate.exchange(API_ME, HttpMethod.GET, new HttpEntity<>(headers), Map.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    }

    // ---------- GET /api/auth/me ----------

    @Test
    public void meTest_cas_nominal() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();

        ResponseEntity<UserDto> response = me(token, UserDto.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(EMAIL, response.getBody().email());
        assertEquals(USERNAME, response.getBody().username());
        assertFalse(response.getBody().guest());
    }

    @Test
    public void meTest_cas_sans_token() {
        ResponseEntity<Map> response = me(null, Map.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        // le corps JSON est produit par /error grâce au sendError de l'entry point
        assertEquals(401, response.getBody().get("status"));
        assertEquals(API_ME, response.getBody().get("path"));
    }

    @Test
    public void meTest_cas_token_invalide() {
        assertEquals(HttpStatus.UNAUTHORIZED, me("abc", Map.class).getStatusCode());
    }

    @Test
    public void meTest_cas_token_vide() {
        assertEquals(HttpStatus.UNAUTHORIZED, me("", Map.class).getStatusCode());
    }

    @Test
    public void meTest_cas_token_expire() {
        register(USERNAME, EMAIL, PASSWORD);
        String expiredToken = new JwtService(jwtSecret, -1000, 0).generateToken(EMAIL, 0);

        assertEquals(HttpStatus.UNAUTHORIZED, me(expiredToken, Map.class).getStatusCode());
    }

    @Test
    public void meTest_cas_token_signe_avec_une_autre_cle() {
        register(USERNAME, EMAIL, PASSWORD);
        String forgedToken = new JwtService("une-autre-cle-secrete-qui-n-est-pas-celle-du-serveur-123456", 86400000, 0)
                .generateToken(EMAIL, 0);

        assertEquals(HttpStatus.UNAUTHORIZED, me(forgedToken, Map.class).getStatusCode());
    }

    @Test
    public void meTest_cas_utilisateur_supprime() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();
        userRepository.deleteAll();

        assertEquals(HttpStatus.UNAUTHORIZED, me(token, Map.class).getStatusCode());
    }

    @Test
    public void meTest_cas_token_valide_pour_un_email_inconnu() {
        String token = jwtService.generateToken("fantome@test.com", 0);

        assertEquals(HttpStatus.UNAUTHORIZED, me(token, Map.class).getStatusCode());
    }

    // ---------- POST /api/auth/guest ----------

    @Test
    public void guestTest_cas_nominal() {
        ResponseEntity<AuthResult> response = guest();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        AuthResult body = response.getBody();
        assertNotNull(body);
        assertFalse(body.token().isBlank());
        assertTrue(body.user().guest());
        assertTrue(body.user().email().matches(GUEST_EMAIL), "email invité inattendu : " + body.user().email());

        User guest = userRepository.findByEmail(body.user().email()).orElseThrow();
        assertTrue(guest.isGuest());
        assertFalse(guest.getPassword().isBlank());
    }

    @Test
    public void guestTest_chaque_appel_cree_un_compte_different() {
        String firstEmail = guest().getBody().user().email();
        String secondEmail = guest().getBody().user().email();

        assertNotEquals(firstEmail, secondEmail);
        assertEquals(2, userRepository.count());
    }

    @Test
    public void guestTest_le_token_permet_d_appeler_me() {
        AuthResult body = guest().getBody();

        ResponseEntity<UserDto> response = me(body.token(), UserDto.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(body.user().email(), response.getBody().email());
        assertTrue(response.getBody().guest(), "/me doit indiquer que c'est un invité, sinon le front le prend pour un vrai compte");
    }

    @Test
    public void guestTest_en_get_est_refuse() {
        ResponseEntity<Map> response = restTemplate.getForEntity(API_GUEST, Map.class);

        assertNotEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(0, userRepository.count());
    }

    // ---------- POST /api/auth/register par un invité ----------

    @Test
    public void registerTest_invite_devient_un_vrai_compte_et_garde_ses_listes() {
        AuthResult guest = guest().getBody();
        User guestUser = userRepository.findByEmail(guest.user().email()).orElseThrow();
        createGamesList(guestUser, "Liste de l'invité");

        ResponseEntity<AuthResult> response = register(USERNAME, "TeSt@TeSt.CoM", PASSWORD, guest.token());

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        AuthResult body = response.getBody();
        assertEquals(EMAIL, body.user().email());
        assertEquals(USERNAME, body.user().username());
        assertFalse(body.user().guest());

        // même compte transformé, pas un nouveau compte à côté
        assertEquals(1, userRepository.count());
        User user = userRepository.findById(guestUser.getId()).orElseThrow();
        assertEquals(EMAIL, user.getEmail());
        assertFalse(user.isGuest());
        assertTrue(passwordEncoder.matches(PASSWORD, user.getPassword()));

        // le nouveau token retrouve la liste créée en tant qu'invité
        ResponseEntity<GamesListDto[]> lists = getGamesLists(body.token());
        assertEquals(HttpStatus.OK, lists.getStatusCode());
        assertEquals(1, lists.getBody().length);
        assertEquals("Liste de l'invité", lists.getBody()[0].name());

        // l'ancien token invité portait l'ancien email : il ne doit plus fonctionner
        assertEquals(HttpStatus.UNAUTHORIZED, me(guest.token(), Map.class).getStatusCode());
        // et on peut se reconnecter normalement avec les nouveaux identifiants
        assertEquals(HttpStatus.OK, login(EMAIL, PASSWORD, null).getStatusCode());
    }

    @Test
    public void registerTest_invite_cas_email_existant() {
        register("test1", EMAIL, PASSWORD);
        AuthResult guest = guest().getBody();

        ResponseEntity<Map> response = post(API_REGISTER,
                new RegisterRequestDto("test2", "TEST@test.com", PASSWORD), guest.token(), Map.class);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("Email already in use", response.getBody().get("message"));
        // l'invité est resté invité, avec son token toujours valide
        assertTrue(userRepository.findByEmail(guest.user().email()).orElseThrow().isGuest());
        assertEquals(HttpStatus.OK, me(guest.token(), UserDto.class).getStatusCode());
    }

    @Test
    public void registerTest_cas_vrai_compte_deja_connecte() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();

        ResponseEntity<Map> response = post(API_REGISTER,
                new RegisterRequestDto("autre", "autre@test.com", PASSWORD), token, Map.class);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("already connected", response.getBody().get("message"));
        assertEquals(1, userRepository.count());
        assertEquals(EMAIL, userRepository.findAll().get(0).getEmail());
    }

    // ---------- POST /api/auth/login par un invité (phase 0b) ----------

    @Test
    public void loginTest_invite_transfere_ses_listes_a_la_suite_de_celles_du_compte() {
        register(USERNAME, EMAIL, PASSWORD);
        User account = userRepository.findByEmail(EMAIL).orElseThrow();
        createGamesList(account, "Liste du compte", 1);
        AuthResult guest = guest().getBody();
        User guestUser = userRepository.findByEmail(guest.user().email()).orElseThrow();
        createGamesList(guestUser, "Invité 1", 1);
        createGamesList(guestUser, "Invité 2", 2);

        ResponseEntity<AuthResult> response = login(EMAIL, PASSWORD, guest.token());

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(EMAIL, response.getBody().user().email());

        // les 3 listes appartiennent au compte : la sienne d'abord, puis celles de l'invité, sans trou ni doublon
        GamesListDto[] lists = getGamesLists(response.getBody().token()).getBody();
        assertEquals(3, lists.length);
        assertEquals("Liste du compte", lists[0].name());
        assertEquals("Invité 1", lists[1].name());
        assertEquals("Invité 2", lists[2].name());
        assertEquals(1, lists[0].position());
        assertEquals(2, lists[1].position());
        assertEquals(3, lists[2].position());

        // l'invité n'existe plus, et son ancien token ne fonctionne plus
        assertFalse(userRepository.existsById(guestUser.getId()));
        assertEquals(1, userRepository.count());
        assertEquals(HttpStatus.UNAUTHORIZED, me(guest.token(), Map.class).getStatusCode());
    }

    @Test
    public void loginTest_invite_positions_avec_trou_ordre_conserve() {
        register(USERNAME, EMAIL, PASSWORD);
        User account = userRepository.findByEmail(EMAIL).orElseThrow();
        createGamesList(account, "Compte 1", 1);
        createGamesList(account, "Compte 2", 2);
        AuthResult guest = guest().getBody();
        User guestUser = userRepository.findByEmail(guest.user().email()).orElseThrow();
        // l'invité a supprimé sa liste en position 2 : il reste un trou
        createGamesList(guestUser, "Invité 3", 3);
        createGamesList(guestUser, "Invité 1", 1);

        ResponseEntity<AuthResult> response = login(EMAIL, PASSWORD, guest.token());

        // les positions sont décalées (pas renumérotées) : 1 -> 3, 3 -> 5 ; l'ordre de l'invité est conservé
        GamesListDto[] lists = getGamesLists(response.getBody().token()).getBody();
        assertEquals(4, lists.length);
        assertEquals("Compte 1", lists[0].name());
        assertEquals("Compte 2", lists[1].name());
        assertEquals("Invité 1", lists[2].name());
        assertEquals("Invité 3", lists[3].name());
        assertEquals(3, lists[2].position());
        assertEquals(5, lists[3].position());
    }

    @Test
    public void loginTest_invite_sans_liste_est_supprime() {
        register(USERNAME, EMAIL, PASSWORD);
        AuthResult guest = guest().getBody();

        ResponseEntity<AuthResult> response = login(EMAIL, PASSWORD, guest.token());

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(userRepository.findByEmail(guest.user().email()).isEmpty());
        assertEquals(0, getGamesLists(response.getBody().token()).getBody().length);
    }

    @Test
    public void loginTest_invite_cas_mauvais_mot_de_passe_ne_change_rien() {
        register(USERNAME, EMAIL, PASSWORD);
        User account = userRepository.findByEmail(EMAIL).orElseThrow();
        createGamesList(account, "Liste du compte", 1);
        AuthResult guest = guest().getBody();
        User guestUser = userRepository.findByEmail(guest.user().email()).orElseThrow();
        createGamesList(guestUser, "Invité 1", 1);
        createGamesList(guestUser, "Invité 2", 2);

        ResponseEntity<Map> response = post(API_LOGIN,
                new LoginRequestDto(EMAIL, "mauvaisMotDePasse"), guest.token(), Map.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        // l'invité existe toujours, garde ses 2 listes et son token
        assertTrue(userRepository.existsById(guestUser.getId()));
        assertEquals(HttpStatus.OK, me(guest.token(), UserDto.class).getStatusCode());
        GamesListDto[] guestLists = getGamesLists(guest.token()).getBody();
        assertEquals(2, guestLists.length);
        assertEquals("Invité 1", guestLists[0].name());
        assertEquals(1, guestLists[0].position());
        assertEquals(2, guestLists[1].position());
        // le compte n'a reçu aucune liste
        String accountToken = login(EMAIL, PASSWORD, null).getBody().token();
        assertEquals(1, getGamesLists(accountToken).getBody().length);
    }

    @Test
    public void loginTest_vrai_compte_deja_connecte_ne_transfere_rien() {
        register("autre", "autre@test.com", PASSWORD);
        User other = userRepository.findByEmail("autre@test.com").orElseThrow();
        createGamesList(other, "Liste de l'autre", 1);
        String otherToken = login("autre@test.com", PASSWORD, null).getBody().token();
        register(USERNAME, EMAIL, PASSWORD);

        ResponseEntity<AuthResult> response = login(EMAIL, PASSWORD, otherToken);

        // seul un invité est fusionné : un vrai compte garde ses listes et n'est pas supprimé
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(userRepository.existsById(other.getId()));
        assertEquals(0, getGamesLists(response.getBody().token()).getBody().length);
        assertEquals(1, getGamesLists(otherToken).getBody().length);
    }

    // ---------- POST /api/auth/logout (SEC-03, révocation par tokenVersion) ----------

    @Test
    public void logoutTest_cas_nominal_l_ancien_token_est_refuse() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();
        assertEquals(HttpStatus.OK, me(token, UserDto.class).getStatusCode());

        ResponseEntity<Void> response = logout(token);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertEquals(1, userRepository.findByEmail(EMAIL).orElseThrow().getTokenVersion());
        // le token n'a pas expiré et sa signature est bonne, mais il a été révoqué
        assertEquals(HttpStatus.UNAUTHORIZED, me(token, Map.class).getStatusCode());
    }

    /** SEC-06 : le cookie est HttpOnly, seul le back peut l'effacer. Même nom et même Path, sinon le navigateur le garde. */
    @Test
    public void logoutTest_efface_le_cookie() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();

        String cookie = setCookie(logout(token), TOKEN_COOKIE);

        assertNotNull(cookie, "le logout doit renvoyer un Set-Cookie pour effacer le token");
        assertTrue(cookie.startsWith(TOKEN_COOKIE + "=;"), "valeur vide attendue : " + cookie);
        assertTrue(cookie.contains("Max-Age=0"), cookie);
        assertTrue(cookie.contains("Path=/api"), cookie);
    }

    @Test
    public void logoutTest_un_nouveau_login_donne_un_token_valide() {
        String oldToken = register(USERNAME, EMAIL, PASSWORD).getBody().token();
        logout(oldToken);

        String newToken = login(EMAIL, PASSWORD, null).getBody().token();

        assertEquals(HttpStatus.OK, me(newToken, UserDto.class).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, me(oldToken, Map.class).getStatusCode());
    }

    @Test
    public void logoutTest_revoque_tous_les_tokens_du_compte() {
        // deux appareils connectés au même compte
        String firstDevice = register(USERNAME, EMAIL, PASSWORD).getBody().token();
        String secondDevice = login(EMAIL, PASSWORD, null).getBody().token();

        logout(firstDevice);

        // comportement voulu de tokenVersion : « se déconnecter » déconnecte partout
        assertEquals(HttpStatus.UNAUTHORIZED, me(firstDevice, Map.class).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, me(secondDevice, Map.class).getStatusCode());
    }

    @Test
    public void logoutTest_ne_touche_pas_aux_autres_comptes() {
        String otherToken = register("autre", "autre@test.com", PASSWORD).getBody().token();
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();

        logout(token);

        assertEquals(HttpStatus.OK, me(otherToken, UserDto.class).getStatusCode());
        assertEquals(0, userRepository.findByEmail("autre@test.com").orElseThrow().getTokenVersion());
    }

    @Test
    public void logoutTest_cas_sans_token() {
        ResponseEntity<Void> response = logout(null);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    }

    @Test
    public void logoutTest_cas_token_deja_revoque() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();
        logout(token);

        ResponseEntity<Void> response = logout(token);

        // un token révoqué n'authentifie plus : il ne peut pas incrémenter la version une seconde fois
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals(1, userRepository.findByEmail(EMAIL).orElseThrow().getTokenVersion());
    }

    @Test
    public void logoutTest_invite_est_refuse() {
        AuthResult guest = guest().getBody();

        ResponseEntity<Map> response = post(API_LOGOUT, null, guest.token(), Map.class);

        // un invité qui révoquerait son token perdrait ses listes (décision 2 de SEC-03)
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals("guest cannot logout", response.getBody().get("message"));
        assertEquals(0, userRepository.findByEmail(guest.user().email()).orElseThrow().getTokenVersion());
        assertEquals(HttpStatus.OK, me(guest.token(), UserDto.class).getStatusCode());
    }

    @Test
    public void logoutTest_en_get_est_refuse() {
        String token = register(USERNAME, EMAIL, PASSWORD).getBody().token();

        ResponseEntity<Map> response = restTemplate.exchange(API_LOGOUT, HttpMethod.GET, entity(null, token), Map.class);

        assertNotEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertEquals(0, userRepository.findByEmail(EMAIL).orElseThrow().getTokenVersion());
        assertEquals(HttpStatus.OK, me(token, UserDto.class).getStatusCode());
    }

    @Test
    public void meTest_token_sans_version_est_accepte_comme_version_0() {
        // token émis avant SEC-03 : il n'a pas de claim « ver » (décision 1 : traité comme version 0)
        register(USERNAME, EMAIL, PASSWORD);
        String legacyToken = tokenWithoutVersion(EMAIL);

        assertEquals(HttpStatus.OK, me(legacyToken, UserDto.class).getStatusCode());
    }

    @Test
    public void logoutTest_revoque_aussi_un_token_sans_version() {
        register(USERNAME, EMAIL, PASSWORD);
        String legacyToken = tokenWithoutVersion(EMAIL);

        assertEquals(HttpStatus.NO_CONTENT, logout(legacyToken).getStatusCode());

        assertEquals(HttpStatus.UNAUTHORIZED, me(legacyToken, Map.class).getStatusCode());
    }

    // ---------- outils ----------

    /** POST comme le ferait le front : jeton CSRF, plus le cookie du token si {@code token} n'est pas null. */
    private <T> ResponseEntity<T> post(String url, Object body, String token, Class<T> responseType) {
        return restTemplate.exchange(url, HttpMethod.POST, entity(body, token), responseType);
    }

    /** Reconstruit {@link AuthResult} : l'utilisateur vient du body, le token du cookie. */
    private static ResponseEntity<AuthResult> asAuthResult(ResponseEntity<UserDto> response) {
        UserDto user = response.getBody();
        AuthResult body = user == null ? null : new AuthResult(tokenFrom(response), user);
        return new ResponseEntity<>(body, response.getHeaders(), response.getStatusCode());
    }

    /** Déconnexion, avec ou sans token ({@code null}). */
    private ResponseEntity<Void> logout(String token) {
        return post(API_LOGOUT, null, token, Void.class);
    }

    /** Token tel qu'il était généré avant SEC-03 : même signature, mais sans claim de version. */
    private String tokenWithoutVersion(String email) {
        Date now = new Date();
        return Jwts.builder()
                .subject(email)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + 86_400_000))
                .signWith(Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    /** Connexion, avec le token d'un utilisateur déjà connecté (invité ou non) si {@code token} n'est pas null. */
    private ResponseEntity<AuthResult> login(String email, String password, String token) {
        return asAuthResult(post(API_LOGIN, new LoginRequestDto(email, password), token, UserDto.class));
    }

    private void createGamesList(User user, String name) {
        createGamesList(user, name, 1);
    }

    private void createGamesList(User user, String name, int position) {
        GamesList gamesList = new GamesList();
        gamesList.setName(name);
        gamesList.setPosition(position);
        gamesList.setGames(new ArrayList<>());
        gamesList.setUser(user);
        gamesListRepository.save(gamesList);
    }

    private ResponseEntity<GamesListDto[]> getGamesLists(String token) {
        return restTemplate.exchange(API_GET_GAMES_LISTS, HttpMethod.GET, new HttpEntity<>(headers(token)), GamesListDto[].class);
    }

    private ResponseEntity<AuthResult> register(String username, String email, String password, String token) {
        return asAuthResult(post(API_REGISTER, new RegisterRequestDto(username, email, password), token, UserDto.class));
    }

    private ResponseEntity<AuthResult> register(String username, String email, String password) {
        return register(username, email, password, null);
    }

    private ResponseEntity<AuthResult> guest() {
        return asAuthResult(post(API_GUEST, null, null, UserDto.class));
    }

    /** GET /me avec le cookie du token, ou sans cookie si {@code token} est null. */
    private <T> ResponseEntity<T> me(String token, Class<T> responseType) {
        return restTemplate.exchange(API_ME, HttpMethod.GET, new HttpEntity<>(headers(token)), responseType);
    }

    private void assertRegisterBadRequest(String username, String email, String password) {
        ResponseEntity<Map> response = post(API_REGISTER, new RegisterRequestDto(username, email, password), null, Map.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(0, userRepository.count());
    }

    /** Les attributs de sécurité du cookie du token (SEC-06). */
    private static void assertTokenCookie(String cookie) {
        assertNotNull(cookie, "la réponse doit poser le cookie " + TOKEN_COOKIE);
        assertFalse(cookie.startsWith(TOKEN_COOKIE + "=;"), "le cookie doit contenir le token : " + cookie);
        assertTrue(cookie.contains("HttpOnly"), "illisible par le JavaScript : " + cookie);
        assertTrue(cookie.contains("Secure"), "envoyé seulement en HTTPS : " + cookie);
        assertTrue(cookie.contains("SameSite=Lax"), cookie);
        assertTrue(cookie.contains("Path=/api"), "envoyé seulement aux URL /api : " + cookie);
    }

    private static long maxAge(String cookie) {
        for (String attribute : cookie.split(";")) {
            String trimmed = attribute.trim();
            if (trimmed.startsWith("Max-Age=")) {
                return Long.parseLong(trimmed.substring("Max-Age=".length()));
            }
        }
        throw new AssertionError("pas de Max-Age : " + cookie);
    }
}
