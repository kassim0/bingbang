# Roadmap — Terminer la V0.1 de bingbang

## Comment utiliser ce document

Cette roadmap part du wiki (`V0.1`, `Gestes métiers`, `What do I develope`, `Future ideas`) et de l'état du code au 14/11/2026, une fois le système de compte terminé.

Contrairement à la roadmap du compte, il n'y a **pas de commit de référence** à comparer : tout est à concevoir. Pour chaque étape :

1. Lis l'objectif, les concepts clés et les **décisions à prendre**. Tranche-les avant de coder (note ta décision dans la case prévue).
2. Écris le code toi-même ; demande de l'aide à Claude sur un concept ou une relecture, pas pour qu'il écrive à ta place.
3. Teste avant de passer à la suite : tests back (JUnit) + e2e (Playwright) + un test manuel réel.
4. Un commit par étape terminée, sur `dev` (ou une branche par phase si tu préfères).

---

## Vue d'ensemble

| Phase | Sujet | Estimation |
|---|---|---|
| 0 | Finir le système de compte (0a → 0c ✅, 0d à faire) | 1–2 j |
| 1 | Règle de création d'une liste | 1–2 h |
| 2 | Commentaires sur les jeux | 1–2 j |
| 3 | Fond d'écran personnel (gamesWallet) | ½–1 j |
| 4 | Partage en lecture seule | 2–3 j |
| 5 | Mettre le wiki à jour | 30 min |
| 6 | Nettoyer les comptes invités orphelins | ½ j |
| Après | Idées de `Future ideas` (types de listes, liste coop) | — |

**Total estimé : 6 à 9 jours**, à ton rythme.

Ordre conseillé : 0 → 1 → 2 → 3 → 4. Les commentaires (phase 2) passent avant le reste parce que c'est la raison d'être de l'app (« For each game in their gamesList, they can add a commentary »). Le partage (phase 4) vient en dernier : c'est le plus gros morceau, et il doit afficher les commentaires et le fond, donc autant qu'ils existent déjà.

---

## Phase 0 — Finir le système de compte

### 0a. Commiter l'inscription d'un invité

**État** : ✅ fait et commité (`496bc59`).

### 0b. Un invité qui se connecte à un compte existant garde ses listes

**État** : ✅ fait et commité

**Problème** : un invité crée des listes, puis se connecte à son compte existant (`/login`). Le front remplace le token : les listes de l'invité sont perdues (toujours en base, mais rattachées à un compte que plus personne ne peut ouvrir).

**Concepts clés** :
- Ici on ne peut **pas** transformer l'invité comme à l'inscription : le compte cible existe déjà. Il faut un vrai **transfert** des listes, puis la suppression de l'invité.
- Requête de mise à jour en masse : `@Modifying` + `@Query("update GamesList gl set ...")`, dans une transaction.
- **Positions** : le compte a déjà des listes en positions 1..n, l'invité aussi en 1..m. Après transfert, il faut placer celles de l'invité à la suite (n+1..n+m), sinon deux listes ont la même position.
- `/login` est public : comme pour `/register`, `@AuthenticationPrincipal` peut être `null`.

**Étapes** :
1. Dans `login`, récupérer le principal (peut être `null`).
2. Si c'est un invité : décaler les positions de ses listes de `findMaxOrder(compte)`, les rattacher au compte, supprimer l'invité. Le tout dans **une seule** transaction.
3. Si l'identifiant est faux : rien ne doit avoir bougé (l'invité garde ses listes et son token).

**Décision à prendre** : un invité sans aucune liste qui se connecte → on le supprime aussi ? (Conseil : oui, sinon les invités orphelins s'accumulent.)
> Ma décision : l'invité est toujours supprimé, même sans liste.

**Tests** :
- Back : invité avec 2 listes + compte avec 1 liste → après login, le compte a 3 listes en positions 1, 2, 3 et l'invité n'existe plus.
- Back : login invité avec mauvais mot de passe → 401, l'invité et ses listes sont intacts.
- E2E : un invité crée une liste, se connecte à un compte existant, retrouve sa liste (et après rechargement).

### 0c. Une réponse tardive de `/guest` ne doit pas écraser un vrai compte

**État** : ✅ fait et commité

**Problème** : au chargement sans token, le front appelle `/guest`. Si l'utilisateur se connecte avant la réponse (réseau lent), la réponse de `/guest` arrive après et remplace son vrai compte par un invité.

**Piste** : à la réception de `/guest`, ne connecter l'invité que si aucun utilisateur n'est connecté entre-temps (`connectedUser()` vide).

**Test** : difficile en e2e (il faut ralentir `/guest` avec `page.route`). C'est un bon exercice : intercepter `/api/auth/guest`, attendre la connexion, puis laisser passer la réponse, et vérifier que le pseudo est toujours affiché. Une fois corrigé, l'attente de l'invité dans `openRegisterForm` (`e2e/helpers.ts`), qui contourne ce bug, pourra être retirée.

### 0d. Points de sécurité de l'audit (auth)

**État** : ❌ à faire. Le merge de `claude/improvements` (#44) a appliqué l'audit **sauf** la partie auth, volontairement laissée de côté. Le détail de chaque point (problème, piste de correction) est dans `docs/AUDIT.md`.

| Point | Sujet |
|---|---|
| `SEC-03` | Pas de déconnexion côté backend, tokens très longs et non révocables |
| `SEC-04` | Secret JWT par défaut présent dans le dépôt |
| `SEC-05` | Création de comptes invités illimitée |
| `SEC-06` | Token stocké dans `localStorage` |
| `SEC-07` | Pas de limite de tentatives sur le login |
| `SEC-08` | Swagger et `/v3/api-docs` publics |
| `SEC-09` | `server.error.include-message=always` |

**Conseil d'ordre** : `SEC-04`, `SEC-08` et `SEC-09` sont de la configuration (rapides). `SEC-03` est le plus formateur (révocation : colonne `token_version` ou table de tokens révoqués : **décision à prendre**). `SEC-05` à `SEC-07` peuvent attendre l'ouverture au public, mais doivent être faits **avant**.
> Ma décision (SEC-03) : tokenVersion

#### Plan SEC-03 — révocation par `tokenVersion`

**Principe** : chaque utilisateur a un compteur `tokenVersion` en base. Chaque token emporte la valeur du compteur au moment où il a été créé (un claim). Le filtre refuse un token dont la version ne correspond plus à celle en base. Le logout incrémente le compteur : tous les tokens émis avant deviennent inutilisables. Conséquence acceptée : « se déconnecter » déconnecte **tous** les appareils.

**Décisions à prendre avant de coder** :
1. **Tokens existants sans claim** (tous ceux émis avant ce changement) : on les traite comme version `0`, ou on les refuse ?
   Conseil : **version `0`**. Les refuser déconnecterait tout le monde, et surtout les **invités perdraient définitivement leurs listes** (leur token est leur seul accès, valable 3 ans).
   > Ma décision : version 0
2. **Logout d'un invité** : la navbar n'affiche pas le bouton pour un invité, mais la route sera appelable quand même. On l'accepte (204, sans effet visible), ou on la refuse (403) ?
   Conseil : la refuser. Un invité qui révoque son token perd ses listes, et ça fabrique un invité orphelin (phase 6).
   > Ma décision : la refuser
3. **Échec de l'appel au logout côté front** (réseau coupé, token déjà invalide) : on efface quand même le token local ?
   Conseil : oui, toujours. L'utilisateur a demandé à partir, il ne doit pas rester « connecté » à l'écran.
   > Ma décision : oui

**Étapes** :

1. **Entité `User`** : ajouter `tokenVersion` (entier, commence à 0).
   - ⚠️ `ddl-auto=update` + PostgreSQL : ajouter une colonne `NOT NULL` **sans valeur par défaut** échoue si la table contient déjà des lignes. Mets un `@ColumnDefault("0")`, comme pour `guest`.
   - Reporter la valeur dans `UserPrincipal`, pour que le filtre puisse la comparer.
2. **`JwtService`** :
   - La génération prend la version en paramètre et l'ajoute dans un claim (nom court, par exemple `ver`). Pense à mettre à jour **tous** les appelants : register, login et guest.
   - Ajouter une méthode qui lit la version d'un token, en appliquant la décision 1 si le claim est absent.
   - Évite de parser le token deux fois (email puis version) : extrais les claims une seule fois dans le filtre.
3. **`JwtAuthFilter`** : après `loadUserByUsername`, comparer la version du token à celle du `UserPrincipal`. Si elles diffèrent, **ne pas authentifier** (même comportement qu'un token invalide : la requête continue sans authentification et les routes protégées répondent 401).
   - À vérifier : avec un token révoqué, `/login` et `/register` reçoivent `principal == null`. Ça reste cohérent avec la fusion de 0b (pas de fusion).
4. **Service + contrôleur** : `POST /api/auth/logout`.
   - Authentifié, à vérifier dans `SecurityConfig`.
   - Incrémente `tokenVersion` en base (`@Transactional`), puis répond `204 No Content`.
   - Applique la décision 2 pour les invités.
5. **Front (`AuthService`)** : séparer les deux usages actuels de `logout()`.
   - `clearSession()` (ou un nom de ton choix) : efface `connectedUser` et le `localStorage`, sans appel réseau. C'est ce qu'il faut utiliser dans les `error` du constructeur, où le token est déjà mauvais : appeler le back serait inutile (401 garanti).
   - `logout()` : appelle `POST /api/auth/logout`, **puis** efface la session locale, que l'appel réussisse ou non (décision 3). Pense à `finalize` de RxJS. L'ordre compte : si tu effaces le token avant, l'intercepteur n'a plus rien à envoyer.
   - `navbar.component.ts` doit maintenant s'abonner (`subscribe`) à `logout()`. Sans abonnement, la requête HTTP ne part jamais.

**Tests** :
- Back (`AuthControllerTest`) :
  - login → logout (204) → `/me` avec l'**ancien** token → 401 ;
  - après logout, un nouveau login donne un token qui fonctionne sur `/me` ;
  - logout sans token → 401 ;
  - deux tokens du même compte (deux logins) → logout avec l'un → les **deux** reçoivent 401 (c'est le comportement « tous les appareils », choisi volontairement) ;
  - token sans claim de version : se comporte selon la décision 1 ;
  - logout d'un invité : selon la décision 2.
- Back (`JwtServiceTest`) : la version mise dans le token est bien relue.
- E2E : se connecter, garder le token, se déconnecter, remettre l'ancien token dans le `localStorage`, recharger → l'utilisateur n'est **pas** reconnecté.
- Manuel : deux navigateurs connectés au même compte. On se déconnecte dans l'un, on recharge l'autre → l'autre est déconnecté aussi.

#### Plan SEC-05 — limiter la création d'invités par IP avec Bucket4j

**Périmètre** : uniquement la partie (2) de `SEC-05` dans `docs/AUDIT.md`. La suppression des invités vides par un cron est reportée en phase 6. La création de l'invité dès l'ouverture de la page est gardée telle quelle.

**Décisions déjà prises** :
1. Les chiffres : **5 invités**, avec un retour **progressif** de 5 jetons par heure.
2. L'endroit : **dans le contrôleur**, sur `guest()` et `register()`.
3. Le 429 : **une exception dédiée**, gérée par un `@RestControllerAdvice`.

---

##### Partie A — Comprendre (à lire avant de coder)

**A.1 — Le problème.** Aujourd'hui, `POST /api/auth/guest` crée une ligne dans `users` à chaque appel. Une boucle de trois lignes dans un terminal peut créer un million de comptes. On veut une règle : **« une même adresse IP peut créer 5 invités, puis le droit revient petit à petit »**.

**A.2 — Le seau à jetons (*token bucket*).** C'est une image pour décrire cette règle :

- un seau contient des **jetons**, au maximum 5 : c'est la **capacité** ;
- créer un invité **coûte 1 jeton** ;
- un seau **vide** veut dire **refus** : on répond `429 Too Many Requests` ;
- le seau **se remplit tout seul** avec le temps : c'est le **refill**. Avec « 5 par heure, progressif », 1 jeton revient toutes les 12 minutes, sans jamais dépasser 5.

```
12h00  [●●●●●]  seau plein
12h01  [●●●●○]  création → OK
12h02  [○○○○○]  4 autres créations → OK, le seau est vide
12h03  [○○○○○]  création → REFUSÉE (429, « réessaie dans 9 min »)
12h12  [●○○○○]  un jeton est revenu → une création possible
```

👉 **Tu ne codes pas le seau.** C'est la classe `Bucket` de la bibliothèque **Bucket4j**. Tu la crées en lui donnant la règle, puis tu lui demandes « je peux prendre un jeton ? ». Elle calcule seule combien de jetons sont revenus depuis la dernière fois : pas de minuteur, pas de `@Scheduled`.

**A.3 — Un seau par IP.** Avec un seul seau pour tout le site, les 5 premiers visiteurs de l'heure bloqueraient tous les autres. Il faut donc **un seau par IP**, rangé sous une **clé** :

```
"guest:82.64.1.10"   → [●●●○○]
"guest:90.12.5.33"   → [●●●●●]
"guest:176.3.8.200"  → [○○○○○]   ← ce script est bloqué, les autres non
```

Le préfixe `guest:` servira pour SEC-07 : on mettra `"login:" + ip` dans le même composant, sans que les deux compteurs se mélangent.

**A.4 — Où ranger les seaux : le cache Caffeine.** Il faut une structure « clé → seau ». Une `Map<String, Bucket>` marcherait, mais chaque IP vue une seule fois y resterait **pour toujours**. Au bout de quelques mois, la mémoire du serveur serait pleine : c'est une **fuite mémoire**.

**Caffeine** est une bibliothèque, déjà utilisée dans `GameSearchService`, qui fournit **une `Map` qui fait son propre ménage** : elle oublie les entrées selon une règle que tu choisis.

- `expireAfterAccess(1 h)` : on oublie une IP qui n'est **pas revenue** depuis une heure. Ce n'est pas grave : au bout d'une heure, son seau serait de toute façon redevenu plein. Si elle revient, on lui recrée un seau plein, et le résultat est le même.
- `maximumSize(...)` : un garde-fou sur le **nombre d'IP retenues**, par exemple 100 000. Il n'a **rien à voir** avec les 5 jetons (voir le piège n° 1 plus bas).
- `cache.get(clé, k -> calcul)` : « rends-moi la valeur de cette clé ; si elle n'existe pas, exécute le calcul, retiens le résultat et rends-le ». Ici, le calcul est « fabriquer un seau neuf ».

**A.5 — Le chemin complet d'une requête :**

```
POST /api/auth/guest  (depuis 82.64.1.10)
        │
        ▼
AuthController.guest(request)
   ip = request.getRemoteAddr()
   résultat = rateLimiter.tryConsume("guest:" + ip)
        │
        ▼
RateLimiter.tryConsume(key)
   seau = cache.get(key, k -> nouveau seau plein)   ← Caffeine
   probe = seau.tryConsumeAndReturnRemaining(1)      ← Bucket4j
   renvoie : accepté ? + secondes à attendre
        │
        ▼
AuthController
   refusé  → throw TooManyRequestsException(secondes)  → l'advice répond 429 + Retry-After
   accepté → authService.generateGuestUser()            → 200
```

---

##### Partie B — Qui fait quoi

| Pièce | Fournie par | Son rôle | Ce qu'elle ne connaît pas |
|---|---|---|---|
| `Bucket` | Bucket4j | un seau : compter les jetons, calculer le refill | les IP, HTTP |
| `Cache<String, Bucket>` | Caffeine | ranger un seau par clé, oublier les vieilles clés | les jetons |
| `RateLimiter` | **toi** | assembler les deux : « cette clé a-t-elle droit à une action ? » | HTTP, les invités |
| exception + `@RestControllerAdvice` | **toi** | transformer « refusé » en réponse 429 | les seaux |
| `AuthController` | **toi** | lire l'IP, demander au limiteur, refuser ou créer | comment marche le seau |

`RateLimiter` ne manipule que des `String` (les clés). C'est pour ça qu'on peut le tester sans Spring et le réutiliser pour SEC-07.

---

##### Partie C — Construire pas à pas

Chaque étape doit compiler avant de passer à la suivante.

**Étape 1 — Dépendance Maven** ✅ déjà faite (`com.bucket4j:bucket4j_jdk17-core` dans `pom.xml`).

**Étape 2 — Les réglages dans `application.properties`.**
- Trois propriétés : la capacité (5), le nombre de jetons rendus (5) et la période du refill (`1h`). Spring sait convertir `1h` ou `10m` en `Duration`.
- Pour les noms, inspire-toi de `bingbang.search.cache-duration`, par exemple `bingbang.rate-limit.guest.capacity`.
- La valeur stricte va dans `application.properties` (sûre par défaut, comme pour `JWT_SECRET`), une valeur haute dans `src/test/resources/application.properties` et dans `backend/.env` (voir l'étape 8).

**Étape 3 — Le constructeur de `RateLimiter`.**
- Il reçoit les réglages avec `@Value` (comme `cacheDuration` dans le constructeur de `GameSearchService`), les garde dans des attributs, et construit le cache **lui-même** avec `Caffeine.newBuilder()...build()`.
- Le cache ne doit **pas** être un paramètre du constructeur : Spring chercherait un bean de type `Cache<String, Bucket>` à injecter, n'en trouverait aucun, et l'application ne démarrerait pas.

**Étape 4 — Fabriquer un seau neuf : une méthode privée `newBucket()`.**
- Elle renvoie un `Bucket` plein, construit avec la règle lue à l'étape 3.
- Forme de l'API Bucket4j 8.x : `Bucket.builder().addLimit(limit -> limit.capacity(...).refillGreedy(..., ...)).build()`.
- `refillGreedy` rend les jetons **progressivement** (ta décision). `refillIntervally` les rendrait tous d'un coup à la fin de la période.

**Étape 5 — `tryConsume(String key)`.**
1. Récupérer le seau de cette clé : `cache.get(key, k -> newBucket())`. Garde la valeur renvoyée dans une variable : **c'est** le seau de cette IP.
2. Lui demander un jeton : `bucket.tryConsumeAndReturnRemaining(1)` renvoie une `ConsumptionProbe`.
   - `probe.isConsumed()` : `true` si le jeton a été pris, donc accepté ;
   - `probe.getNanosToWaitForRefill()` : le temps d'attente avant le prochain jeton, **en nanosecondes**.
3. Renvoyer le résultat. Un simple `boolean` ne suffit pas, car le contrôleur a aussi besoin du temps d'attente pour `Retry-After`. Crée un petit `record` à toi, par exemple `RateLimitResult(boolean allowed, long retryAfterSeconds)`.
   - Conversion : `TimeUnit.NANOSECONDS.toSeconds(...)` arrondit **vers le bas** (8 min 59 s donne 539 s). Ajoute 1 pour ne pas dire au client de revenir trop tôt.

**Étape 6 — L'exception et l'advice.**
- `TooManyRequestsException extends RuntimeException`, qui porte `retryAfterSeconds`.
- Une classe `@RestControllerAdvice` (la première du projet) avec une méthode `@ExceptionHandler(TooManyRequestsException.class)` qui renvoie `ResponseEntity.status(429).header("Retry-After", ...)`.

**Étape 7 — Le contrôleur.**
- Ajouter `RateLimiter` comme attribut `final`. Avec `@AllArgsConstructor`, Spring l'injecte tout seul.
- `guest(HttpServletRequest request)` : Spring fournit la requête si tu la déclares en paramètre.
- Appeler le limiteur **avant** `generateGuestUser()`. Si c'est refusé, lancer l'exception : l'invité ne doit **pas** être créé.
- Pareil pour `register()` (ta décision n° 2), avec une autre clé : `"register:" + ip`.

**Étape 8 — Ne pas casser les tests et les e2e.** ⚠️ C'est le piège principal.
- `AuthControllerTest` crée des dizaines d'invités, tous depuis `127.0.0.1`. Avec une limite de 5, il casse. Il faut donc une capacité très haute dans `src/test/resources/application.properties`.
- Les e2e ouvrent des dizaines de pages sans token, et chaque ouverture crée un invité. Il faut aussi une capacité haute dans ton `backend/.env`.

**Étape 9 — Front.** `guest()` peut maintenant échouer en 429. Aujourd'hui, ça tombe dans `clearSession()` et le visiteur reste sans compte. C'est acceptable pour un cas d'abus. Optionnel : afficher « Trop de tentatives, réessaie plus tard ».

**Étape 10 — À noter pour le déploiement (rien à faire maintenant).**
- Derrière un proxy (Nginx, hébergeur), `getRemoteAddr()` renvoie l'IP **du proxy**. Tous les visiteurs partageraient alors le même seau, et le 6e visiteur de l'heure serait bloqué.
- Il faudra activer `server.forward-headers-strategy=native` (ou `framework`), qui lit l'en-tête `X-Forwarded-For`.
- ⚠️ Ne l'active **que** derrière un proxy de confiance : sans proxy, n'importe qui peut inventer cet en-tête et changer d'IP à chaque requête.

---

##### Pièges fréquents

1. **Confondre la capacité du seau et la taille du cache.** « 5 » est le nombre de **jetons par seau**. `maximumSize` est le nombre d'**IP retenues en même temps**. Avec `maximumSize(5)`, la 6e IP ferait oublier une des 5 premières, et donc remettrait son seau à plein : un attaquant n'aurait qu'à alterner quelques IP pour ne jamais être bloqué.
2. **`expireAfterWrite` au lieu de `expireAfterAccess`.** Avec `expireAfterWrite(10 min)`, le seau d'un script bloqué est supprimé 10 minutes après sa création, même si le script continue d'appeler : il retrouve alors 5 jetons. Avec `expireAfterAccess(durée du refill)`, une IP active n'est jamais oubliée.
3. **Copier le code de `GameSearchService` sans l'adapter.** Les deux classes utilisent Caffeine, mais pas pour la même chose : un cache de résultats peut se permettre d'oublier n'importe quand, alors qu'un seau oublié trop tôt est une limite contournée.
4. **La lambda de `cache.get`.** Elle reçoit la clé et renvoie la valeur : `k -> newBucket()`. Le nom `k` ne doit pas être celui du paramètre de la méthode (`key`), sinon Java refuse de compiler (« variable already defined »).
5. **Ignorer ce que renvoie `cache.get`.** Si tu n'utilises pas le seau renvoyé, aucun jeton n'est jamais consommé et la limite ne bloque rien.

---

**Tests** :
- Unitaire (`RateLimiterTest`, sans Spring) : crée le limiteur directement avec une petite capacité (par exemple 2).
  - les N premiers appels passent, le suivant est refusé ;
  - une **autre clé** n'est pas bloquée : c'est ici qu'on simule « une autre IP », puisque `TestRestTemplate` vient toujours de `127.0.0.1` ;
  - le temps d'attente renvoyé est positif quand c'est refusé.
- Intégration (`AuthControllerTest` ou une classe dédiée avec une limite basse via `@TestPropertySource`) :
  - N appels à `/guest` → 200, le suivant → 429 avec un en-tête `Retry-After` ;
  - après le 429, le nombre d'invités en base vaut toujours N ;
  - ⚠️ les seaux survivent d'un test à l'autre (le contexte Spring est partagé) : il faut un moyen de les vider avant chaque test, ou une classe de test à part.
- Manuel : `curl -X POST http://localhost:8080/api/auth/guest` en boucle (avec la limite de prod) → le 6e reçoit 429.

**Limite connue** : en IPv6, un même foyer dispose souvent de milliers d'adresses (un bloc `/64`), et un attaquant peut en changer à chaque requête. Une parade consiste à utiliser le préfixe `/64` comme clé au lieu de l'adresse complète. C'est à garder en tête, pas nécessaire pour la V0.1.

---

#### Plan SEC-06 — le token dans un cookie `HttpOnly`

**Décisions déjà prises** :
1. **Cookie `HttpOnly`** posé par le backend (option A de `docs/AUDIT.md`).
2. **Pas de transition** : les tokens déjà rangés dans `localStorage` ne sont plus acceptés. Tout le monde est déconnecté, et les invités existants perdent leurs listes.
3. **Protection CSRF réactivée** dans Spring Security.

**Décisions à prendre avant de coder** :
1. **Durée de vie du cookie d'un invité.** Les navigateurs limitent la durée d'un cookie à **400 jours** (Chrome, et les autres suivent), alors que le token invité dure 3 ans. Un invité perdrait donc ses listes au bout d'environ 13 mois, même s'il revient régulièrement.
   Options : (a) l'accepter pour la V0.1 ; (b) reposer le cookie à chaque appel de `/me`, pour repousser la date limite.
   Conseil : **(a)**. C'est simple, et un invité qui tient à ses listes a 13 mois pour créer un compte. À noter dans la phase 6.
   > Ma décision :
2. **La course de la phase 0c revient** (voir l'étape 10). Options : (a) le login et le register attendent que l'initialisation du front (`/me`, puis éventuellement `/guest`) soit terminée avant de partir ; (b) les boutons de connexion restent désactivés tant que l'initialisation n'est pas terminée.
   Conseil : **(a)**. C'est invisible pour l'utilisateur, et la fusion de 0b continue de marcher : l'invité existe déjà quand le login part, donc son cookie part avec.
   > Ma décision :

---

##### Partie A — Comprendre (à lire avant de coder)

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

##### Partie B — Construire en tirant le fil

On part du besoin, dans le contrôleur, et chaque étape fait apparaître la suivante. Le back doit compiler à chaque étape, mais il ne sera cohérent qu'à la fin de l'étape 7. Le front casse entre l'étape 5 et l'étape 9 : c'est normal.

**Étape 1 — Le point de départ : `login()` doit poser un cookie.**
- Écris d'abord ce que tu voudrais obtenir : une réponse `200` avec un en-tête `Set-Cookie` et un body qui ne contient que l'utilisateur (`ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, ...).body(...)`).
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
- Applique ta décision 1 (plafond de 400 jours).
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

##### Pièges fréquents

1. **Un cookie d'effacement avec un autre `path`.** Le navigateur garde l'ancien cookie, et le logout ne déconnecte plus rien.
2. **Oublier `maxAge`.** Le cookie devient un cookie de session, effacé à la fermeture du navigateur. Les invités perdent leurs listes.
3. **Confondre 403 et 401.** Après l'étape 7, un `403` sur un POST veut presque toujours dire que l'en-tête `X-XSRF-TOKEN` manque ou ne correspond pas au cookie, pas un problème d'authentification.
4. **Le handler CSRF par défaut.** Avec `XorCsrfTokenRequestAttributeHandler`, la valeur brute du cookie copiée par Angular est refusée : 403 sur tous les POST.
5. **Le token différé.** Sans le filtre qui force la création, `XSRF-TOKEN` n'est jamais posé, et le tout premier POST (`/guest`) reçoit un 403.
6. **Le SSR.** Le serveur SSR (`server.ts`) ne transmet pas les cookies du navigateur au back. Garde les appels d'auth côté navigateur (les `isPlatformBrowser` existants).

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

---

## Phase 1 — Règle de création d'une liste

**Objectif (wiki)** : « for creating a gamesList they need at least a name or games ».

**État actuel** : une liste sans nom et sans jeu est acceptée et nommée « Liste N° x ».

**Concepts clés** :
- La règle porte sur **deux champs à la fois** : une annotation simple sur un champ (`@NotBlank`) ne suffit pas. Options : vérification dans le service (simple), ou contrainte de validation au niveau de la classe (plus avancé, à découvrir si tu veux).
- Ne jamais faire confiance au front seul : la règle doit être dans le back (400), le front ne fait qu'éviter l'erreur à l'utilisateur.

**Étapes** :
1. Back : `createGamesList` renvoie 400 si nom vide (ou que des espaces) **et** aucun jeu.
2. Front : le bouton de création est désactivé (ou la popup ne crée rien) tant qu'il n'y a ni nom ni jeu.

**Décision à prendre** : et à la modification ? Retirer tous les jeux d'une liste sans nom la rend « vide et sans nom ». On l'interdit, ou on la laisse (elle a déjà son nom « Liste N° x ») ?
> Ma décision :

**Tests** :
- Back : sans nom ni jeu → 400 ; avec nom seul → 201 ; avec jeux seuls → 201 avec le nom par défaut.
- E2E : la popup ne crée pas de liste vide sans nom.

---

## Phase 2 — Commentaires sur les jeux

**Objectif (wiki)** :
- Un commentaire par jeu dans une liste.
- Il est **conservé même si le jeu est retiré** de la liste ; si le jeu est ajouté à nouveau, le commentaire réapparaît.
- On le supprime en le supprimant lui-même (vider le texte, ou un bouton).
- Un même jeu dans plusieurs listes → un commentaire **différent** par liste, avec la possibilité de transférer un commentaire vers une autre liste.

### 2a. Modèle de données

**Concepts clés** :
- **Le piège** : mettre le commentaire dans `GamesListEntry`. Quand on retire le jeu, l'entrée est supprimée (`deleteGameByGamesListId`), donc le commentaire aussi. Le commentaire doit vivre dans **sa propre table**.
- Une entité `GameComment` reliée à la liste et au jeu (`@ManyToOne` vers `GamesList` et vers `Game`), plus le texte.
- **Unicité** : au plus un commentaire par couple (liste, jeu) → `@Table(uniqueConstraints = ...)`. C'est la base de données qui garantit la règle, pas seulement le code.
- **Suppression d'une liste** : ses commentaires doivent partir avec elle, sinon la clé étrangère bloque `deleteGamesListByIdAndUserId`. À toi de choisir comment (suppression explicite dans le service, ou cascade).
- **Taille du texte** : fixer une limite (`@Size` + `@Column(length = ...)`), sinon n'importe qui peut envoyer un texte de plusieurs Mo.

**Étapes** :
1. Créer l'entité et son repository ; vérifier la table générée par `ddl-auto=update` dans PostgreSQL.
2. Adapter la suppression d'une liste pour supprimer ses commentaires.

### 2b. API

**Concepts clés** :
- **Propriété** : comme pour les listes, un utilisateur ne peut lire ou modifier que les commentaires de **ses** listes (vérifier le propriétaire de la liste, sinon 404).
- « Ajouter » et « modifier » un commentaire peuvent être la même opération (créer s'il n'existe pas, sinon remplacer), souvent faite en `PUT`.
- **Renvoyer les commentaires avec la liste** : le plus simple pour le front est d'ajouter le commentaire à chaque jeu dans `GamesListDto` (champ `comment`, `null` si aucun). Attention au nombre de requêtes SQL : charger les commentaires d'une liste en une requête, pas une par jeu.

**Étapes** :
1. Écrire / modifier le commentaire d'un jeu d'une liste.
2. Supprimer un commentaire (texte vide → suppression, ou route dédiée : à toi de choisir, et de rester cohérent).
3. Exposer les commentaires dans `GamesListDto`.
4. Vérifier : retirer le jeu puis le rajouter → le commentaire est toujours là.

### 2c. Transfert vers une autre liste

**Décision à prendre** : « transférer » = **copier** (le commentaire reste aussi dans la liste d'origine) ou **déplacer** (il quitte la liste d'origine) ? Et si la liste cible a déjà un commentaire sur ce jeu : on l'écrase, on refuse (409), ou on concatène ?
> Ma décision :

**Concepts clés** :
- Les deux listes doivent appartenir à l'utilisateur.
- La liste cible doit-elle contenir le jeu ? D'après le wiki (« what if a same game is in multiple gamesList »), oui ; mais comme un commentaire survit au retrait, techniquement ce n'est pas obligatoire. Décide.

### 2d. Front

**Étapes** :
1. Dans la vue d'une liste (`my-game-list`), un champ de commentaire par jeu.
2. Enregistrer au moment opportun (bouton, ou perte de focus) ; afficher un retour (enregistré / erreur).
3. Proposer le transfert quand le jeu est présent dans une autre liste.

**Tests** :
- Back : écrire, modifier, supprimer un commentaire ; commentaire conservé après retrait puis ré-ajout du jeu ; deux listes avec le même jeu → deux commentaires indépendants ; liste d'un autre utilisateur → 404 ; supprimer une liste supprime ses commentaires ; texte trop long → 400 ; transfert selon ta décision.
- E2E : écrire un commentaire, recharger, il est là ; retirer le jeu, le rajouter, le commentaire réapparaît.

---

## Phase 3 — Fond d'écran personnel (gamesWallet)

**Objectif (wiki)** : « A gamesWallet = GamesList + special background ». La home doit être « a cozy place, his personal zone ».

**Décision à prendre (la plus importante de la phase)** :
- **Fonds prédéfinis** (une liste d'images ou de couleurs proposées par l'app) : simple, sûr, rien à stocker à part un identifiant.
- **Image envoyée par l'utilisateur** : bien plus de travail (stockage des fichiers, taille maximale, type de fichier vérifié côté serveur, suppression des anciens fichiers).
- **URL d'image fournie par l'utilisateur** : simple à stocker, mais l'image peut disparaître, et une URL doit être validée (uniquement `https://`, jamais `javascript:`).

Conseil : commencer par des fonds prédéfinis ; l'envoi d'image pourra venir plus tard.
> Ma décision :

**Concepts clés** :
- Un champ sur `User` (le fond appartient au compte, pas à une liste). Pense à `@ColumnDefault` pour les comptes existants (même problème que pour `guest`).
- Le renvoyer dans `/me` et dans la réponse d'authentification, pour que le front l'applique dès le chargement.
- L'invité a aussi un fond : comme l'inscription **transforme** l'invité, il le garde automatiquement. À la connexion d'un invité (phase 0b), décider : on garde le fond du compte (logique) ou celui de l'invité ?
- Angular : appliquer le fond à partir d'un signal (le fond change → la home change sans recharger).

**Tests** :
- Back : changer le fond ; valeur refusée (identifiant inconnu ou URL non `https`) → 400 ; le fond est renvoyé par `/me`.
- E2E : choisir un fond, recharger, il est toujours appliqué ; un invité qui s'inscrit garde son fond.

---

## Phase 4 — Partage en lecture seule

**Objectif (wiki)** :
- Partager tout son gamesWallet, une seule liste, ou une **sélection** de listes, avec un lien.
- La personne qui ouvre le lien voit la home avec les listes partagées (et le fond), **en lecture seule** : aucune modification possible.

### 4a. Modèle et API

**Concepts clés** :
- Une entité `Share` : un **token aléatoire** (UUID) qui sert d'identifiant dans le lien, le propriétaire, et ce qui est partagé (tout le wallet, ou une liste d'ids de listes → relation `@ManyToMany`).
- **Pourquoi un UUID et pas l'id de la liste** : avec `/share/12`, il suffit d'essayer 13, 14… pour voir les listes des autres. Un UUID ne se devine pas.
- « Tout le wallet » : le lien doit-il montrer aussi les listes créées **après** le partage ? (Conseil : oui, c'est le sens de « tout mon wallet ».) Pour une sélection, seulement les listes choisies.
- Une route **publique** (`permitAll`) `GET /api/share/{token}` : elle ne doit renvoyer que ce qui est nécessaire à l'affichage, **jamais l'email** ni l'id du propriétaire. C'est un DTO dédié, pas `GamesListDto` réutilisé tel quel s'il contient des informations privées.
- Une liste supprimée doit disparaître du partage (et le partage d'une sélection devenue vide ?).
- Token inconnu → 404.

**Étapes** :
1. Créer un partage (propriétaire seulement ; les listes choisies doivent lui appartenir).
2. Lire un partage (public).
3. Lister ses partages et en **révoquer** un (propriétaire seulement).

**Décisions à prendre** :
- Un invité peut-il partager ? (Techniquement rien ne l'empêche ; mais si son navigateur perd le token, il ne pourra plus révoquer le lien.)
- Le lien expire-t-il ?
- Les commentaires sont-ils visibles dans le partage ?
> Mes décisions :

### 4b. Front

**Concepts clés** :
- Le **routeur Angular** : aujourd'hui il n'existe que `/home`. Il faut une route `/share/:token`, lire le paramètre avec `ActivatedRoute`.
- Réutiliser les composants d'affichage existants (`apercu-games-list`) en mode lecture seule : un `@Input()` pour masquer les boutons, plutôt que dupliquer les composants.
- **Ne pas créer d'invité** pour quelqu'un qui ouvre un lien de partage ? Aujourd'hui tout visiteur sans token devient invité au chargement. Décide si c'est souhaitable sur `/share/...` (sinon chaque visiteur d'un lien crée un compte en base).
- SSR : la page de partage sera rendue côté serveur (bon pour l'aperçu du lien), mais les appels HTTP faits pendant le rendu serveur passent par le serveur Express ; vérifie qu'elle marche aussi en mode production (`server.ts`).
- Sélection de plusieurs listes à partager : cases à cocher sur la home, puis bouton « partager ».

**Tests** :
- Back : créer un partage de listes qui ne m'appartiennent pas → 404 ; lecture publique sans token → 200 sans email ; token inconnu → 404 ; partage révoqué → 404 ; partage « tout » inclut une liste créée après ; liste supprimée absente du partage.
- E2E : un utilisateur partage une liste, un **autre navigateur non connecté** (nouveau `browser.newContext()`) ouvre le lien et voit la liste sans aucun bouton de modification ; après révocation, le lien affiche une erreur.

---

## Phase 5 — Mettre le wiki à jour

La page `Gestes métiers` liste encore « delete gamesList » et « account » dans les fonctionnalités à ajouter. Une fois la V0.1 terminée :
- Mettre à jour `Gestes métiers` avec tout ce qui est possible dans l'app.
- Noter dans `V0.1` les décisions prises dans cette roadmap (commentaires, fond, partage).
- Compléter la phrase coupée de `Future ideas` (« idea of strategy, users can have 10 toke… »).

---

## Phase 6 — Nettoyer les comptes invités orphelins

**État** : ❌ à faire. Couvre le point (3) de `SEC-05` dans `docs/AUDIT.md`.

**Problème** : certains invités restent en base alors que plus personne n'a leur token :
- la réponse tardive de `/guest` ignorée depuis la phase 0c (le back a déjà créé l'invité) ;
- un navigateur qui perd son `localStorage` (navigation privée, données effacées, autre appareil) ;
- les visiteurs qui ouvrent la page une fois et ne reviennent jamais.

La table `users` grossit donc sans fin. (Un invité qui se connecte ou s'inscrit, lui, ne pose plus problème : il est supprimé en 0b, transformé en 0a.)

**Concepts clés** :
- **Tâche planifiée** : `@EnableScheduling` sur une classe de configuration, puis une méthode `@Scheduled(cron = "...")` dans un service. Elle tourne seule, sans requête HTTP, donc sans utilisateur connecté.
- **Savoir qu'un invité est abandonné** : on ne peut pas savoir si quelqu'un a encore son token. Il faut un critère basé sur le temps :
  - `createdAt` existe déjà, mais un invité actif depuis des mois serait supprimé avec ses listes ;
  - `updateAt` n'est mis à jour que si la ligne `users` change, pas quand l'invité utilise l'app ;
  - une colonne « dernière activité » (mise à jour par exemple sur `/me`, appelé à chaque chargement de page) est le critère le plus juste.
- **Ordre de suppression** : les listes référencent l'utilisateur (clé étrangère `user_id`), et les entrées (`games_list_entry`) référencent les listes. Une suppression en masse (`@Modifying @Query("delete ...")`) **ne déclenche pas les cascades JPA** : il faut supprimer les entrées, puis les listes, puis les invités, dans une seule transaction.
- **Ne jamais toucher un vrai compte** : la requête doit filtrer sur `guest = true`. C'est le point à tester en premier.

**Décisions à prendre** :
- Quels invités supprimer : seulement ceux **sans aucune liste** (prudent, ne perd jamais de données), ou aussi ceux **inactifs** avec des listes (nettoie vraiment, mais un invité qui revient après X jours a tout perdu) ?
- Le délai X (7 jours ? 30 jours ?) et la fréquence de la tâche (une fois par nuit suffit).
> Ma décision :

**Tests** :
- Back (appeler directement la méthode de nettoyage, pas attendre le cron) : un invité ancien sans liste est supprimé ; un invité récent est gardé ; un **vrai compte** ancien et inactif est gardé ; selon ta décision, un invité ancien avec des listes est gardé, ou supprimé avec ses listes et leurs entrées.

---

## Après la V0.1 — `Future ideas`

À ne pas commencer avant la fin de la V0.1, mais à garder en tête pendant la conception :

- **Types de listes** (wishlist, meilleurs jeux, pires jeux…) : un champ `type` sur `GamesList`. Le **score d'envie** de la wishlist est une donnée par jeu et par liste, exactement comme un commentaire : le modèle de la phase 2 te servira de base.
- **Types cachés à découvrir**, avec une récompense quand on en trouve un : il faudra garder en base quels types chaque compte a découverts.
- **Liste coop** : la seule liste partagée en **écriture**. Elle repose sur le partage de la phase 4, avec en plus des droits (qui peut modifier), des participants identifiés (donc un compte, au moins invité), et un score d'envie par participant. Sujet bien plus complexe (deux personnes qui modifient en même temps), à prévoir pour une V0.2.
