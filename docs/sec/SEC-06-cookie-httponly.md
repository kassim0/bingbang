# SEC-06 — le token dans un cookie `HttpOnly`

> Plan détaillé d'un point de sécurité de la [roadmap V0.1](../roadmap-v0.1.md) (section 0d). Le problème d'origine est décrit dans [`docs/AUDIT.md`](../AUDIT.md).

**Décisions déjà prises** :
1. **Cookie `HttpOnly`** posé par le backend (option A de `docs/AUDIT.md`).
2. **Pas de transition** : les tokens déjà rangés dans `localStorage` ne sont plus acceptés. Tout le monde est déconnecté, et les invités existants perdent leurs listes.
3. **Protection CSRF réactivée** dans Spring Security.

**Décisions prises après analyse** :
1. **Durée de vie du cookie d'un invité.** Chrome ramène tout cookie à **400 jours** maximum (les autres navigateurs suivent la même recommandation), alors que le token invité dure 3 ans. Un invité qui revient après plus de 13 mois ne retrouve donc plus ses listes.
   > Ma décision : on garde le cookie, avec un `maxAge` de 400 jours pour les invités. La promesse « retrouver sa liste dans 2 ou 3 ans » ne peut pas reposer sur le navigateur, de toute façon (Safari efface `localStorage` au bout de 7 jours sans visite, et l'utilisateur aura souvent changé d'appareil) : elle est reportée en V0.2 (voir « Après la V0.1 » dans la [roadmap](../roadmap-v0.1.md)).
2. **La course de la phase 0c revient** (voir l'étape 10). Options : (a) le login et le register attendent que l'initialisation du front (`/me`, puis éventuellement `/guest`) soit terminée avant de partir ; (b) les boutons de connexion restent désactivés tant que l'initialisation n'est pas terminée.
   Conseil : **(a)**. C'est invisible pour l'utilisateur, et la fusion de 0b continue de marcher : l'invité existe déjà quand le login part, donc son cookie part avec.
   > Ma décision : (a)

---

## Partie A — Comprendre (à lire avant de coder)

**A.1 — Avant / après.**

```
AVANT
login ──► réponse { token, user } ──► le front range le token dans localStorage
requête ──► l'intercepteur ajoute  Authorization: Bearer <token>

APRÈS
login ──► réponse { user }   +   Set-Cookie: token=<jwt>; HttpOnly; Secure; SameSite=Lax; Path=/api
requête ──► le NAVIGATEUR renvoie le cookie tout seul (le JS ne le voit jamais)
```

Le front ne voit plus jamais le token, et c'est voulu. Côté front, il ne reste que `connectedUser`.

**A.2 — Pourquoi le CSRF revient.** Le navigateur joint le cookie à **toute** requête vers ton domaine, y compris une requête déclenchée par un autre site (un formulaire caché sur `site-pirate.com` qui fait un POST vers `/api/...`). Avec l'en-tête `Authorization`, ce risque n'existait pas : un autre site ne peut pas l'écrire à ta place.

**A.3 — La parade : le *double-submit cookie*.**

```
1. Spring pose un 2e cookie, XSRF-TOKEN=abc, lisible par le JS (pas HttpOnly)
2. Angular le lit et le recopie dans un en-tête sur chaque POST/PUT/DELETE :  X-XSRF-TOKEN: abc
3. Spring compare le cookie et l'en-tête : différents ou absents → 403
```

Un site tiers peut faire **envoyer** les cookies de ton domaine, mais il ne peut pas les **lire**. Il ne peut donc pas fabriquer l'en-tête. Spring et Angular utilisent par défaut les mêmes noms (`XSRF-TOKEN` / `X-XSRF-TOKEN`) : ils sont faits pour fonctionner ensemble.

---

## Partie B — Construire en tirant le fil

On part du besoin, dans le contrôleur, et chaque étape fait apparaître la suivante. Le back doit compiler à chaque étape, mais il ne sera cohérent qu'à la fin de l'étape 7. Le front casse entre l'étape 5 et l'étape 9 : c'est normal.

**Étape 1 — Le point de départ : `login()` doit poser un cookie.**
- Écris d'abord ce que tu voudrais obtenir : une réponse `200` avec un en-tête `Set-Cookie` et un body qui ne contient que l'utilisateur (`ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, ...).body(...)`).
- **Pourquoi on n'appelle plus le service directement dans `.ok(...)`.** Aujourd'hui, le contrôleur écrit `ResponseEntity.ok(authService.login(...))` : le résultat du service ne sert qu'à **une seule** chose, le body, donc on peut l'écrire en une ligne. Désormais, ce résultat sert à **deux** endroits : le token va dans l'en-tête `Set-Cookie`, et l'utilisateur va dans le body. Il faut donc :
  1. appeler `authService.login(...)` **une seule fois**, **avant** de construire la réponse, et garder le résultat dans une variable ;
  2. construire la réponse avec `ResponseEntity.ok()` **sans argument**, qui renvoie un *builder* sur lequel on ajoute `.header(...)`, puis `.body(...)` en dernier.
  - La fausse bonne idée : appeler le service deux fois, une pour l'en-tête et une pour le body. Ce serait deux connexions complètes : deux vérifications du mot de passe (BCrypt est lent exprès), **deux tokens différents** (le cookie ne correspondrait plus à ce qu'on croit avoir renvoyé), et la fusion invité → compte de la phase 0b lancée deux fois, alors que l'invité est supprimé dès la première.
  - Règle générale : dès qu'un appel a des effets (base de données, création de token) et que son résultat sert à plusieurs endroits, on le met dans une variable.
- 👉 Tu remarques deux manques :
  - le contrôleur a besoin du token pour fabriquer le cookie, mais le token ne doit plus être dans le body (**étape 2**) ;
  - il faut savoir fabriquer le cookie (**étape 3**).

**Étape 2 — Un objet pour transporter le token du service au contrôleur.**
- Le service renvoie aujourd'hui `AuthResponseDto(token, user)`. C'est exactement ce dont le contrôleur a besoin, mais son nom et son dossier (`dto/response`) disent « ceci part dans la réponse HTTP », ce qui ne sera plus vrai.
- Renomme-le (par exemple `AuthResult`) et sors-le de `dto/response`. Le body de la réponse devient un simple `UserDto`.
- 👉 Côté service, `generateAuthReponse` n'a presque rien à changer : il renvoie toujours le token et l'utilisateur. Le changement est dans le contrôleur, pas dans le métier.

**Étape 3 — Fabriquer le cookie : une classe dédiée.**
- `register`, `login`, `guest` et `logout` en ont tous besoin : pas de copier-coller dans le contrôleur. Crée un composant dans `security` (par exemple `AuthCookieFactory`) avec deux méthodes : une qui crée le cookie à partir d'un token, une qui l'efface.
- Spring fournit `ResponseCookie.from(nom, valeur)`, avec `.httpOnly(...)`, `.secure(...)`, `.sameSite("Lax")`, `.path("/api")`, `.maxAge(...)` ; puis `toString()` donne la valeur de l'en-tête `Set-Cookie`.
- Effacer un cookie, c'est renvoyer le **même nom et le même `path`** avec `maxAge(0)`. Avec un autre `path`, le navigateur croit que c'est un autre cookie et garde l'ancien.
- Le nom du cookie (`"token"`) sera relu par le filtre à l'étape 6 : mets-le dans une constante partagée.
- 👉 Pour `maxAge`, il faut la **durée du token**, qui n'est pas la même pour un compte (1 mois) et pour un invité (3 ans). Sans `maxAge`, le cookie disparaît à la fermeture du navigateur, et les invités perdraient leurs listes. Il faut donc ces durées (**étape 4**).

**Étape 4 — Les réglages.**
- Les durées existent déjà (`jwt.expiration-ms` et `jwt.expiration-guest-ms`). Relis ces **mêmes** propriétés plutôt que d'en créer de nouvelles : une seule source de vérité, et le cookie expire en même temps que le token.
- Applique ta décision 1 : pour un invité, `maxAge` vaut 400 jours (la limite des navigateurs), pas 3 ans. Le token, lui, garde ses 3 ans.
- Ajoute une propriété pour `Secure`, par exemple `bingbang.auth.cookie-secure`, à `true` par défaut. Les navigateurs acceptent un cookie `Secure` sur `http://localhost`, donc `true` doit marcher en dev aussi. Garde quand même la propriété, au cas où un outil (Playwright, `curl`) le refuserait.

**Étape 5 — Brancher le cookie sur les routes.**
- `login`, `register` et `guest` : même schéma qu'à l'étape 1. Si les trois méthodes se ressemblent trop, une méthode privée dans le contrôleur peut construire la réponse.
- Le cookie dépend du type de compte (invité ou non) : l'information est déjà dans `UserDto`.
- `logout` : renvoie le cookie d'effacement avec le `204`.
- 👉 Les routes **posent** maintenant le cookie, mais le filtre lit encore l'en-tête `Authorization`. Rien n'est encore authentifié par le cookie (**étape 6**).

**Étape 6 — `JwtAuthFilter` lit le cookie.**
- Remplace la lecture de l'en-tête par celle du cookie. Spring a un utilitaire pour ça : `WebUtils.getCookie(request, nom)`.
- La suite du filtre (claims, `tokenVersion`) ne change pas.
- Supprime la lecture de `Bearer` (décision 2 : pas de transition).
- 👉 Maintenant que l'auth passe par un cookie, n'importe quel site peut déclencher un POST authentifié (A.2) (**étape 7**).

**Étape 7 — Réactiver le CSRF dans `SecurityConfig`.**
- Lis la section *« Single-Page Applications »* de la doc Spring Security **6.2** (ta version, avec Spring Boot 3.2). Elle décrit trois pièces :
  - `CookieCsrfTokenRepository.withHttpOnlyFalse()` : pose le cookie `XSRF-TOKEN`, que le JS doit pouvoir lire ;
  - un *request handler* : `CsrfTokenRequestAttributeHandler`, le plus simple, ou le `SpaCsrfTokenRequestHandler` de la doc. Le handler par défaut (`Xor...`) attend une valeur masquée, et ne marche pas avec la simple copie du cookie que fait Angular ;
  - un petit filtre qui **force** la création du cookie. Par défaut, Spring ne pose `XSRF-TOKEN` que si quelqu'un lit le token pendant la requête (on dit que le token est *différé*), et personne ne le lit chez toi.
- ⚠️ **Désactive la rotation du jeton CSRF** : `.sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())` dans la configuration `.csrf(...)`. La doc prévient que Spring efface le jeton CSRF « après une authentification réussie ». Avec un JWT, `JwtAuthFilter` authentifie **chaque** requête : Spring effacerait donc le cookie `XSRF-TOKEN` à chaque requête connectée (`Set-Cookie: XSRF-TOKEN=; Max-Age=0`), et le POST suivant d'Angular partirait sans en-tête (403). Ce bug a été trouvé par les e2e, et il est couvert par `CsrfProtectionTest`.
- N'exclus **pas** `login`, `register` et `guest` du CSRF. Sinon un site tiers pourrait te connecter à **son** compte à ton insu : c'est le *login CSRF*.
- 👉 Le cookie `XSRF-TOKEN` doit exister **avant** le premier POST, c'est-à-dire avant `/guest` au chargement de la page. Il faut donc que le front commence par une requête GET (**étape 9**).
- À vérifier : la réponse `401` de `GET /api/auth/me` (sans cookie de session) contient bien un `Set-Cookie: XSRF-TOKEN=...`.

**Étape 8 — Front : l'intercepteur n'a plus rien à faire.**
- Il ne fait qu'ajouter `Authorization`. Supprime-le, ainsi que sa déclaration dans `app.config.ts`.
- Le CSRF côté Angular : `provideHttpClient` active déjà la protection XSRF, avec les mêmes noms que Spring. **Rien à coder**, mais vérifie dans l'onglet Réseau que les POST portent l'en-tête `X-XSRF-TOKEN`. Angular ne l'ajoute que pour les URL relatives (`/api/...`), ce qui est ton cas grâce au proxy.

**Étape 9 — Front : `AuthService` ne voit plus le token.**
- Les réponses de `login`, `register` et `guest` ne contiennent plus qu'un `User` : adapte les types (`AuthResponse` disparaît) et `connectUser`, qui ne prend plus de token.
- `getToken()` n'a plus de sens : supprime-le.
- **Le constructeur** ne peut plus tester `localStorage.getItem('token')`. Il appelle donc **toujours** `getMe()` d'abord, et n'appelle `guest()` que si `getMe()` échoue. C'est aussi ce GET qui récupère le cookie `XSRF-TOKEN` (étape 7).
- `clearSession()` ne peut plus effacer le cookie (il est `HttpOnly`) : elle ne remet plus que `connectedUser` à `null`. C'est le back qui efface le cookie, au logout.
- Optionnel : un `localStorage.removeItem('token')` au démarrage, pour faire le ménage des anciens tokens chez les utilisateurs existants.
- ⚠️ Conséquence sur la décision 3 de SEC-03 : si l'appel au logout échoue à cause du réseau, le cookie reste, et l'utilisateur sera encore connecté au prochain chargement. On ne peut plus faire mieux sans accès au cookie. C'est acceptable.
- 👉 En relisant le constructeur, tu remarques que la course de la phase 0c revient (**étape 10**).

**Étape 10 — La course de 0c, version cookie.**
- La correction de 0c ignore côté front une réponse tardive de `/guest`. Mais le `Set-Cookie` de cette réponse est appliqué par le **navigateur**, que le front l'ignore ou non :

```
1. chargement : /me → 401 → POST /guest part (réseau lent)
2. l'utilisateur se connecte → cookie = compte
3. la réponse de /guest arrive → cookie = invité   ← le compte est remplacé en silence
```

- Le back ne peut pas l'empêcher : quand `/guest` est parti, il n'y avait pas encore de cookie de compte.
- Applique ta décision 2. Pour l'option (a) : `AuthService` garde l'`Observable` de l'initialisation, et `login()` / `register()` attendent qu'il soit terminé avant d'envoyer leur requête (regarde `switchMap` et `shareReplay` de RxJS).
- Le test e2e de 0c (`guest.spec.ts`, avec `page.route`) doit détecter le problème : lance-le avant et après ta correction.

---

## Pièges fréquents

1. **Un cookie d'effacement avec un autre `path`.** Le navigateur garde l'ancien cookie, et le logout ne déconnecte plus rien.
2. **Oublier `maxAge`.** Le cookie devient un cookie de session, effacé à la fermeture du navigateur. Les invités perdent leurs listes.
3. **Confondre 403 et 401.** Après l'étape 7, un `403` sur un POST veut presque toujours dire que l'en-tête `X-XSRF-TOKEN` manque ou ne correspond pas au cookie, pas un problème d'authentification.
4. **Le handler CSRF par défaut.** Avec `XorCsrfTokenRequestAttributeHandler`, la valeur brute du cookie copiée par Angular est refusée : 403 sur tous les POST.
5. **Le token différé.** Sans le filtre qui force la création, `XSRF-TOKEN` n'est jamais posé, et le tout premier POST (`/guest`) reçoit un 403.
6. **La rotation du jeton CSRF à chaque requête.** Le premier POST passe, puis tout POST qui suit une requête connectée reçoit un 403 : dans l'onglet Réseau, une réponse contient `Set-Cookie: XSRF-TOKEN=; Max-Age=0`. Voir l'étape 7 (`NullAuthenticatedSessionStrategy`).
7. **Le SSR.** Le serveur SSR (`server.ts`) ne transmet pas les cookies du navigateur au back. Garde les appels d'auth côté navigateur (les `isPlatformBrowser` existants).

---

**Tests** (je peux les écrire) :
- Back : ajouter `spring-security-test` (scope test) pour `.with(csrf())` dans MockMvc. Les tests qui envoient `Authorization: Bearer` passent au cookie (`AuthControllerTest`, `JeuxRestControllerTest`, `MockCatalogTest`).
  - login / register / guest → `Set-Cookie` avec `HttpOnly`, `SameSite=Lax`, `Path=/api` et un `Max-Age` qui dépend du type de compte ; le body ne contient **pas** de token ;
  - `/me` avec le cookie → 200 ; avec un en-tête `Bearer` valide mais sans cookie → 401 (décision 2) ;
  - logout → `Set-Cookie` avec `Max-Age=0` ;
  - POST authentifié **sans** jeton CSRF → 403 ; avec → OK ;
  - `GET /api/auth/me` sans cookie → la réponse pose `XSRF-TOKEN`.
- E2E : le helper `storedToken` lit le cookie avec `page.context().cookies()` (Playwright voit les cookies `HttpOnly`). `games-list-ownership.spec.ts` envoie le cookie et l'en-tête XSRF au lieu de `Bearer`.
  - `document.cookie` ne contient **pas** le token (preuve de `HttpOnly`), et `localStorage` ne contient plus de token ;
  - le test SEC-03 « remettre l'ancien token » passe par `context.addCookies` ;
  - le test de 0c passe toujours.
- Manuel : DevTools → Application → Cookies : `token` a la case `HttpOnly` cochée. `curl -X POST` sur une route protégée avec le cookie mais sans en-tête `X-XSRF-TOKEN` → 403.
