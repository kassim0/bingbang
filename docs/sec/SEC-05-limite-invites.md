# SEC-05 — limiter la création d'invités par IP avec Bucket4j

> Plan détaillé d'un point de sécurité de la [roadmap V0.1](../roadmap-v0.1.md) (section 0d). Le problème d'origine est décrit dans [`docs/AUDIT.md`](../AUDIT.md).

**Périmètre** : uniquement la partie (2) de `SEC-05` dans `docs/AUDIT.md`. La suppression des invités vides par un cron est reportée en phase 6. La création de l'invité dès l'ouverture de la page est gardée telle quelle.

**Décisions déjà prises** :
1. Les chiffres : **5 invités**, avec un retour **progressif** de 5 jetons par heure.
2. L'endroit : **dans le contrôleur**, sur `guest()` et `register()`.
3. Le 429 : **une exception dédiée**, gérée par un `@RestControllerAdvice`.

---

## Partie A — Comprendre (à lire avant de coder)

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

## Partie B — Qui fait quoi

| Pièce | Fournie par | Son rôle | Ce qu'elle ne connaît pas |
|---|---|---|---|
| `Bucket` | Bucket4j | un seau : compter les jetons, calculer le refill | les IP, HTTP |
| `Cache<String, Bucket>` | Caffeine | ranger un seau par clé, oublier les vieilles clés | les jetons |
| `RateLimiter` | **toi** | assembler les deux : « cette clé a-t-elle droit à une action ? » | HTTP, les invités |
| exception + `@RestControllerAdvice` | **toi** | transformer « refusé » en réponse 429 | les seaux |
| `AuthController` | **toi** | lire l'IP, demander au limiteur, refuser ou créer | comment marche le seau |

`RateLimiter` ne manipule que des `String` (les clés). C'est pour ça qu'on peut le tester sans Spring et le réutiliser pour SEC-07.

---

## Partie C — Construire pas à pas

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

## Pièges fréquents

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
