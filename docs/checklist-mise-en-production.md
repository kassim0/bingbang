# Checklist avant la mise en production

Ce qu'il faut faire ou vérifier **avant** d'ouvrir l'application au public. Chaque point indique d'où il vient.
Coche la case une fois le point fait **sur l'environnement de production**.

---

## Rate limiting (SEC-05)

Origine : `docs/roadmap-v0.1.md`, plan SEC-05, étapes 8 et 10.

### - [ ] Mettre les valeurs strictes dans le `.env` du serveur

En local et en test, les limites sont volontairement très hautes (sinon les tests et les e2e se bloquent).
En production, il faut les valeurs strictes :

```
RATE_LIMIT_BUCKET_MAX_TOKENS    = 5
RATE_LIMIT_BUCKET_REFILL_TOKENS = 5
RATE_LIMIT_BUCKET_REFILL_PERIOD = 1h
RATE_LIMIT_CACHE_MAX_ENTRIES    = 100000
```

- Les nombres s'écrivent **sans espace** (`100000`, pas `100 000`), sinon l'application ne démarre pas.
- `application.properties` n'a pas de valeur par défaut : si une variable manque, l'application refuse de démarrer
  (c'est voulu, on ne tourne jamais sans limite par accident).

### - [ ] Derrière un proxy : faire lire la vraie IP du client

Derrière un proxy (Nginx, hébergeur, load balancer), `request.getRemoteAddr()` renvoie l'IP **du proxy**, pas celle
du visiteur. Tous les visiteurs partageraient alors le même seau : le 6e visiteur de l'heure serait bloqué.

- Activer dans `application.properties` (ou via une variable d'environnement) :
  `server.forward-headers-strategy=native` (ou `framework`).
  Spring lit alors l'en-tête `X-Forwarded-For` et `getRemoteAddr()` renvoie la vraie IP, sans changer le code.
- ⚠️ À activer **uniquement** derrière un proxy de confiance, qui **écrase** l'en-tête `X-Forwarded-For` envoyé par le
  client. Sans proxy, n'importe qui peut inventer cet en-tête et changer d'IP à chaque requête : la limite ne sert
  plus à rien.
- Ne jamais lire `X-Forwarded-For` à la main dans le code.

### - [ ] Vérifier sur le serveur que la limite fonctionne

Depuis une machine extérieure (pas depuis le serveur lui-même) :

```
curl -i -X POST https://<domaine>/api/auth/guest   # x6
```

- Les 5 premiers appels → `200`.
- Le 6e → `429` avec un en-tête `Retry-After`.
- Depuis une **autre** connexion (autre IP, par exemple en 4G) → `200` : la limite est bien par IP, pas globale.

### - [ ] (Optionnel) Décider pour l'IPv6

En IPv6, un même foyer dispose souvent de milliers d'adresses (un bloc `/64`), et un attaquant peut en changer à
chaque requête. Parade possible : utiliser le préfixe `/64` comme clé au lieu de l'adresse complète.
Pas nécessaire pour la V0.1, mais à réévaluer si des abus apparaissent.
