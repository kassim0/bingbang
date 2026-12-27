package com.stars.bigbang.controller;

import com.stars.bigbang.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Limite basse, donc contexte Spring à part, avec sa propre base H2 pour ne pas toucher à celle des autres tests.
 * Les seaux survivent d'un test à l'autre : chaque test utilise ses propres adresses IP, que MockMvc permet
 * de choisir (TestRestTemplate viendrait toujours de 127.0.0.1).
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:ratelimitdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "bingbang.rate-limit.bucket.max-tokens=2",
        "bingbang.rate-limit.bucket.refill-tokens=2",
        "bingbang.rate-limit.bucket.refill-period=1h"
})
class AuthRateLimitTest {

    private static final int MAX_TOKENS = 2;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void guest_refuse_au_dela_de_la_limite_sans_creer_de_compte() throws Exception {
        String ip = "10.0.0.1";
        for (int i = 0; i < MAX_TOKENS; i++) {
            guest(ip).andExpect(status().isOk());
        }

        assertTooManyRequests(guest(ip));

        assertEquals(MAX_TOKENS, userRepository.count());
    }

    @Test
    void register_refuse_au_dela_de_la_limite_sans_creer_de_compte() throws Exception {
        String ip = "10.0.0.2";
        for (int i = 0; i < MAX_TOKENS; i++) {
            register(ip, "user" + i + "@test.com").andExpect(status().isCreated());
        }

        assertTooManyRequests(register(ip, "refused@test.com"));

        assertEquals(MAX_TOKENS, userRepository.count());
        assertTrue(userRepository.findByEmail("refused@test.com").isEmpty());
    }

    @Test
    void une_autre_ip_nest_pas_bloquee() throws Exception {
        String ip = "10.0.0.3";
        for (int i = 0; i < MAX_TOKENS; i++) {
            guest(ip).andExpect(status().isOk());
        }
        assertTooManyRequests(guest(ip));

        guest("10.0.0.4").andExpect(status().isOk());
    }

    /** Ouvrir trop de pages (un invité à chaque fois) ne doit pas empêcher de s'inscrire. */
    @Test
    void guest_et_register_ne_partagent_pas_le_meme_seau() throws Exception {
        String ip = "10.0.0.5";
        for (int i = 0; i < MAX_TOKENS; i++) {
            guest(ip).andExpect(status().isOk());
        }
        assertTooManyRequests(guest(ip));

        register(ip, "separate@test.com").andExpect(status().isCreated());
    }

    private ResultActions guest(String ip) throws Exception {
        return mockMvc.perform(from(ip, post("/api/auth/guest")));
    }

    private ResultActions register(String ip, String email) throws Exception {
        return mockMvc.perform(from(ip, post("/api/auth/register"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"username": "test", "email": "%s", "password": "password123"}
                        """.formatted(email)));
    }

    private static MockHttpServletRequestBuilder from(String ip, MockHttpServletRequestBuilder builder) {
        // SEC-06 : sans jeton CSRF, Spring répondrait 403 avant même d'atteindre le limiteur
        return AuthCookies.withCsrf(builder).with(request -> {
            request.setRemoteAddr(ip);
            return request;
        });
    }

    private static void assertTooManyRequests(ResultActions result) throws Exception {
        String retryAfter = result.andExpect(status().isTooManyRequests())
                .andReturn().getResponse().getHeader(HttpHeaders.RETRY_AFTER);
        // 2 jetons par heure : le prochain arrive dans 30 minutes au plus
        long seconds = Long.parseLong(retryAfter);
        assertTrue(seconds > 0 && seconds <= 1_801, "Retry-After inattendu : " + retryAfter);
    }
}
