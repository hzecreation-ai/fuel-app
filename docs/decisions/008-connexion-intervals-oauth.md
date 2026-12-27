# ADR 008 — Connexion à Intervals.icu par OAuth (client public + PKCE), sans serveur ni secret

- **Statut** : **proposé (04/12/2026, architecte)** — à valider par le porteur ; points marqués [LOT 0] à confirmer par l'essai réel décrit plus bas, puis consignés dans la section « Résultats du lot 0 ».
- **Ticket** : 054. **Complète** l'ADR 004 (qui reste valable pour la requête des séances et la correspondance des champs) et **remplace** la décision D6 de `docs/architecture.md` (clé API acceptable en test fermé).
- **Numérotation** : le numéro 008 était **réservé à l'OAuth Intervals.icu** depuis la version 0.2 de l'architecture (en-tête d'`architecture.md`, ADR 011, étude PO du 054). On l'utilise donc plutôt que 012, pour que les renvois existants restent justes.
- **Liens** : ADR 002 (coffre à secrets), ADR 004 (intégration Intervals.icu), ADR 007 (erreurs de fond, `appScope`, `runSuspendCatching`), ADR 011 (règles de packages), tickets 017, 018, 021, 022, 025, 036, 054.

## Contexte

### Pourquoi maintenant
Les **conditions de l'API Intervals.icu** (https://www.intervals.icu/api-terms/, **en vigueur le 31/12/2026**, lues le 04/12/2026) changent la donne par rapport à l'ADR 004 :
- **§ 3.1** : « Third-party Applications designed for multiple users must use OAuth or another approved user-authorisation process ». La clé API personnelle est réservée aux données qu'on a le droit de lire soi-même. Annexe (Schedule 1) point 1 : « For applications used by multiple athletes, register an OAuth client and request only the scopes your Application needs ».
- **§ 3.3** : les « Credentials » (définis comme « API keys, OAuth tokens, client secrets… ») « must not be disclosed, embedded in publicly distributed code or client-side assets ». **Un secret client dans l'APK est donc interdit**, pas seulement risqué.
- **§ 5.4 et 16.2** : cesser rapidement les appels quand l'athlète retire son autorisation. **§ 8.1** : « secure token storage », moindre privilège. **Schedule 1 point 2** : ne pas exposer les jetons dans le code client ni dans les journaux, valider les adresses de retour.
- **§ 9.2** : respecter les 429 et `Retry-After` (déjà fait, ADR 004).
- **§ 11.1** : le logo officiel peut être affiché « to identify a genuine, authorised integration ». **§ 11.2** : ne pas laisser croire à un parrainage. Le porteur garde le logo : c'est l'OAuth enregistré qui en fait une intégration autorisée.
- **Schedule 1 point 6 et § 5.3** : publier une politique de confidentialité et un contact.

Décision du porteur (04/12/2026) : le **054 passe avant la publication en test fermé (021)**.

### Ce que propose Intervals.icu (vérifié le 04/12/2026)
Source principale : guide officiel, 1er message du fil « Intervals.icu OAuth support » (https://forum.intervals.icu/t/intervals-icu-oauth-support/2759), et messages du développeur d'Intervals.icu dans ce fil.

| Point | Ce qui est écrit | Source |
|---|---|---|
| Enregistrement | Formulaire `https://intervals.icu/oauth/apply`, connecté avec le compte du propriétaire. Statut « Pending » tant que l'appli n'est pas approuvée ; le flux ne marche pas avant. La page de gestion donne le `client_id` (et un secret), les adresses de retour, les webhooks, le logo. | Guide ; message du 28/08/2026 (formulaire en ligne) |
| Visibilité | « Your app will start only visible to yourself » ; pour la rendre visible à tous, il faut une politique de confidentialité, puis demander à l'équipe. Délais constatés : quelques jours à trois semaines. **Précision du 14/12/2026** : la visibilité ne concerne que la liste des applis d'Intervals.icu ; n'importe quel utilisateur peut déjà se connecter par la page de consentement. | Messages du 27/06/2025, 25 et 29/11/2026 ; réponse de l'éditeur du 14/12/2026 |
| Autorisation | `GET https://intervals.icu/oauth/authorize` avec `client_id`, `redirect_uri`, `scope`, `state` (facultatif). Retour avec `code` et `state`, ou `error=access_denied`. | Guide |
| Jeton | `POST https://intervals.icu/api/oauth/token`, **dans les 2 minutes**. Réponse : `token_type`, `access_token`, `scope`, `athlete { id, name }`. | Guide |
| Client public | « Public clients (SPA, mobile, desktop) can omit `client_secret` only when using PKCE ». PKCE **S256 seulement**, vérificateur de 43 à 128 caractères non réservés, défi = base64url sans remplissage du SHA-256. Option « Require PKCE » sur la page de l'appli. | Guide ; message du 20/10/2026 : « We have added optional support for PKCE and public clients (SPA, mobile and desktop apps) » |
| Adresses de retour | Un client public doit enregistrer des adresses **exactes** (pas d'exception `localhost` automatique ; port ignoré pour une adresse `localhost` enregistrée). Jokers refusés. **Rien sur les schémas privés.** Indice : l'appli Android « Cadence » se connecte à Intervals.icu avec `redirect_uri=cadence://intervalsicu` (fil « Unable to connect with Cadence (Android App) », 30/09–02/10/2025 : le problème venait de l'appli, Intervals.icu redirigeait bien). | Guide ; forum |
| Droits | `ACTIVITY`, `WELLNESS`, `CALENDAR`, `CHATS`, `LIBRARY`, `SETTINGS`, chacun `:READ` ou `:WRITE` (WRITE inclut READ), séparés par des virgules. `CALENDAR` = séances planifiées. | Guide |
| Appels | `Authorization: Bearer <jeton>` ; l'identifiant d'athlète `0` désigne l'athlète du jeton. | Guide |
| Renouvellement | **Pas de jeton de renouvellement** (« only access tokens », réponse dans le fil). **Durée de vie non documentée.** | Forum |
| Plusieurs jetons | « There can be many access tokens for an athlete linked to an app, once for each time they authorise it » (01/10/2023). Avant 2023, une nouvelle autorisation remplaçait l'ancien jeton. | Forum |
| Révocation | `DELETE https://intervals.icu/api/v1/disconnect-app` avec le Bearer. L'athlète peut aussi retirer l'appli dans Intervals.icu (Réglages › Apps). **Non documenté** : si cet appel révoque ce seul jeton ou toute l'autorisation de l'appli pour l'athlète. | Guide ; message du 12/11/2026 |

### Côté Android (vérifié le 04/12/2026)
- **Auth Tab** (`androidx.browser`, `AuthTabIntent`, stable depuis 1.9.0, dernière stable 1.10.0 du 25/03/2026) : onglet d'authentification de Chrome (≥ 137) qui intercepte lui-même le retour vers un **schéma privé** et le rend à l'appli comme résultat d'activité (`RESULT_OK` + `resultUri`, `RESULT_CANCELED`…), sans filtre d'intent. Support testé par `CustomTabsClient.isAuthTabSupported()`. Sur un navigateur qui ne le gère pas, l'intent ouvre un Custom Tab ordinaire : le retour arrive alors **par un filtre d'intent**, et la fermeture de l'onglet renvoie `RESULT_CANCELED` même si le retour est arrivé (« handle data arriving through both the callback and the Activity intent »). https://developer.chrome.com/docs/android/custom-tabs/guide-auth-tab
- **RFC 8252** (OAuth pour applis natives) : navigateur externe, jamais de WebView (§ 8.12) ; schéma privé au format nom de domaine inversé, ex. `com.example.app:/oauth2redirect` (§ 7.1) ; PKCE obligatoire pour un client public (§ 8.1) ; un secret embarqué n'est pas un secret (§ 8.5).
- `minCompileSdk` de l'AAR `androidx.browser` à vérifier par le développeur (le projet est en compileSdk 36, voir `gradle/libs.versions.toml`) : prendre la dernière version compatible 36, au moins 1.9.0.

## Options

### A. Où vit le secret client
1. **Client public + PKCE, aucun secret** — permis par Intervals.icu depuis le 20/10/2026, conforme au § 3.3 et à RFC 8252. **Retenue.**
2. **Secret dans l'APK** (« risque accepté ») — **interdit** par le § 3.3 (« embedded in publicly distributed code or client-side assets ») ; n'importe qui peut l'extraire de l'APK. Rejetée.
3. **Petit serveur relais** qui garde le secret et fait l'échange du code — contraire à « aucun serveur » (Q1, ADR 004), hébergement, coût, données traitées hors du téléphone, nouvelle surface d'attaque ; inutile depuis l'arrivée du client public. Rejetée (gardée seulement comme repli si Intervals.icu retirait le client public).

### B. Mécanique du flux sur le téléphone
1. **Bibliothèque AppAuth-Android** (OpenID) : gère PKCE, `state`, Custom Tabs et l'activité de retour. Mais : pas de version publiée récente constatée (page des versions GitHub vide le 04/12/2026), pas d'Auth Tab, client HTTP à part (HttpURLConnection) alors que l'appli a Ktor, réponse non standard (`athlete`) à extraire des paramètres additionnels, tests moins naturels (pas de MockEngine). Rejetée.
2. **Code maison mince + `androidx.browser`** : PKCE et `state` (≈ 30 lignes pures, testées sur le vecteur de la RFC 7636), URL d'autorisation, échange et révocation dans le client Ktor existant (MockEngine), Auth Tab avec repli Custom Tab. **Retenue** : moins de dépendances, mêmes outils de test que le 018.
3. **WebView intégrée** : interdite (RFC 8252 § 8.12, l'appli verrait le mot de passe). Rejetée.

### C. Adresse de retour
1. **Schéma privé** `com.hze.kerozen:/oauth/intervals` (RFC 8252 § 7.1). Ni domaine ni fichier à publier ; géré nativement par l'Auth Tab ; une appli malveillante qui déclarerait le même schéma ne pourrait rien faire du code sans le vérificateur PKCE. **Retenue**, sous réserve [LOT 0] qu'Intervals.icu l'accepte (l'exemple de Cadence le laisse penser).
2. **Lien https vérifié (App Link)** sur un domaine du porteur : forme préférée de RFC 8252, mais exige un domaine dont il contrôle la racine (`/.well-known/assetlinks.json`), l'empreinte de signature Play, et la vérification peut échouer sur certains téléphones. **Repli** si le schéma privé est refusé.

### D. Clé API personnelle
1. **La garder dans la version publiée** (mode « avancé », proposition PO du 01/12, antérieure à la lecture des conditions du 31/12/2026) : non conforme au § 3.1 pour une appli diffusée à plusieurs personnes. Rejetée pour la version publiée.
2. **La retirer complètement** : on perd un moyen de développer et d'essayer sans dépendre de l'approbation d'Intervals.icu, alors que le porteur est en droit d'utiliser sa propre clé pour ses propres données (§ 3.1). Rejetée.
3. **Retirer la saisie de clé des builds release, la garder dans les builds debug** (usage du porteur, ses propres données). **Retenue.**

## Décision

### 1. Flux : code d'autorisation + PKCE S256, client public, sans secret
1. L'athlète appuie sur « Se connecter à Intervals.icu » (Réglages › Intervals.icu, et lien direct depuis Nouvelle séance quand rien n'est connecté).
2. L'appli tire un **vérificateur** (32 octets `SecureRandom`, base64url sans remplissage = 43 caractères) et un **`state`** (32 octets, même encodage), calcule le défi `BASE64URL(SHA-256(vérificateur))`, et range `{state, vérificateur, date de création}` dans le **coffre** (une seule tentative en attente : une nouvelle remplace l'ancienne). Le système peut tuer l'appli pendant que l'onglet est ouvert : le coffre survit.
3. Elle ouvre `https://intervals.icu/oauth/authorize?client_id=<id>&redirect_uri=<adresse>&response_type=code&scope=CALENDAR:READ&state=<state>&code_challenge=<défi>&code_challenge_method=S256` (valeurs encodées) :
   - **Auth Tab** si `CustomTabsClient.isAuthTabSupported()` ;
   - sinon **Custom Tab** ;
   - sinon le navigateur par défaut (`ACTION_VIEW`) ;
   - aucun navigateur : message « Aucun navigateur pour te connecter ». **Jamais de WebView.**
   - `response_type=code` n'est pas cité par le guide mais est standard (RFC 6749) ; [LOT 0] le retirer s'il est refusé.
4. **Retour** par deux chemins qui aboutissent au **même** point d'entrée `IntervalsAuthorizer.complete(uri)` :
   - résultat de l'Auth Tab (`RESULT_OK` + `resultUri`) ;
   - filtre d'intent (repli Custom Tab / navigateur) sur une petite activité dédiée **`IntervalsRedirectActivity`** (racine `app.fuel`, exportée, sans interface, `launchMode` `singleTask` ou équivalent) qui passe l'URI à l'autoriseur, ramène `MainActivity` au premier plan et se termine ; l'intent est vidé après lecture.
   - `RESULT_CANCELED` de l'Auth Tab (ou retour à l'appli sans adresse de retour) : l'écran affiche « Connexion annulée », **mais la tentative en attente reste valable jusqu'à son expiration**, car avec un Custom Tab le retour peut arriver par l'intent après l'annulation.
5. **Contrôles du retour**, dans cet ordre, sans rien enregistrer en cas d'échec et sans toucher à la connexion existante :
   - `state` absent, inconnu ou déjà consommé (comparaison à temps constant) → « Connexion échouée, réessaie » ;
   - tentative créée il y a plus de **10 minutes** → même message ;
   - `error=access_denied` → « Connexion annulée » ; autre `error` → « Connexion échouée » ;
   - `code` absent → « Connexion échouée ».
   - La tentative est **consommée** (effacée du coffre) dès le premier retour, réussi ou non.
6. **Échange du code**, tout de suite (limite de 2 minutes) : `POST https://intervals.icu/api/oauth/token` en `application/x-www-form-urlencoded` avec `client_id`, `code`, `code_verifier`, `redirect_uri` et `grant_type=authorization_code` ; **jamais de `client_secret`**. [LOT 0] Le guide ne cite que `client_id`, `client_secret` et `code` (plus `code_verifier` pour PKCE) : retirer `redirect_uri` ou `grant_type` si l'un d'eux est refusé.
7. **Validation de la réponse** : `token_type` égal à `Bearer` (casse ignorée), `access_token` non vide (8 à 512 caractères, sans espace), `athlete.id` présent, `scope` contenant `CALENDAR:READ` ou `CALENDAR:WRITE`. Droit insuffisant → le jeton reçu est révoqué (tentative unique) et n'est pas enregistré, message « Autorisation insuffisante ».
8. **Enregistrement** dans le coffre (point 3 ci-dessous), puis état « Connecté à Intervals.icu (*nom*) ». L'athlète ne saisit **ni identifiant ni clé**.

### 2. Droits demandés
`CALENDAR:READ` seulement (moindre privilège, § 8.1 et Schedule 1). Les écritures (048, V2) demanderont une nouvelle autorisation le moment venu, hors de ce ticket. [LOT 0] Vérifier que `icu_ftp`, `workout_doc` et `description` des événements sont bien renvoyés avec ce seul droit ; sinon ajouter `SETTINGS:READ` (et seulement lui).

### 3. Stockage (coffre Tink existant, ADR 002)
Nouvelles entrées du `SecretStore`, gérées par `IntervalsAccountRepository` (`:data`) :

| Nom | Contenu |
|---|---|
| `intervals_auth_mode` | `OAUTH` ou `API_KEY` (absent = `API_KEY` si `intervals_api_key` existe, compatibilité des installations de développement) |
| `intervals_access_token` | jeton Bearer |
| `intervals_athlete_id` | déjà existante ; reçue de `athlete.id` en OAuth |
| `intervals_athlete_name` | `athlete.name`, pour l'affichage « Connecté à … » |
| `intervals_scope` | droits accordés, tels que reçus |
| `intervals_oauth_pending` | tentative en cours : `state`, vérificateur, date de création (JSON) ; effacée après usage ou expiration |

- **Un seul mode actif** : enregistrer un jeton efface la clé, et inversement (en debug).
- `connected` = jeton présent (OAuth) ou clé présente (API_KEY, debug seulement).
- Le type renvoyé (`IntervalsCredentials`) porte le mode et le secret, avec un `toString` masqué ; `:network` reçoit une autorisation typée (`IntervalsAuth.ApiKey` / `IntervalsAuth.Bearer`, `toString` masqué) définie dans `:network`, sans dépendre de `:data` (ticket 083). L'appel garde l'athlète `0`.
- Le coffre reste **exclu des sauvegardes et de l'export** : nouveau téléphone ou coffre illisible (`wasReset`) = se reconnecter.
- **Le `client_id` n'est pas dans le coffre** : c'est une valeur de build (point 7).

### 4. Cycle de vie et erreurs (ADR 007)
| Situation | Comportement |
|---|---|
| Jeton valide | 022, 036 et 025 inchangés ; seul l'en-tête change. |
| Renouvellement | Inexistant chez Intervals.icu ; aucune tâche de fond. |
| 401 ou 403 en lecture (mode OAuth) | L'appli **arrête les appels automatiques** (drapeau `rejected` en mémoire dans le dépôt de compte, remis à zéro par une nouvelle connexion ou un « Tester la connexion » réussi), conformément au § 5.4. Bandeau « Connexion à Intervals.icu expirée » + « Se reconnecter » sur l'accueil, dans Nouvelle séance et dans les Réglages. Le jeton est gardé pour pouvoir le révoquer. La saisie manuelle reste possible. |
| Déconnexion | `DELETE /api/v1/disconnect-app` (Bearer), **tentative unique bornée à 5 s**, puis effacement local **dans tous les cas** ; caches mémoire (022, 025) vidés. Échec ou hors ligne : texte « Tu peux aussi retirer Kerozen dans Intervals.icu › Réglages › Apps ». |
| Reconnexion alors qu'un jeton existe | Le nouveau jeton remplace l'ancien **seulement après un échange réussi**. Sort de l'ancien jeton selon le [LOT 0] : si `disconnect-app` ne révoque que le jeton appelant, l'ancien est révoqué après l'enregistrement du nouveau ; s'il révoque toute l'autorisation de l'appli, l'ancien n'est **pas** révoqué (sinon le nouveau tomberait aussi), il est seulement effacé. |
| Supprimer toutes mes données (017) | Révocation tentée (≤ 5 s), puis effacement de tout ; jamais bloqué par le réseau. |
| Plusieurs téléphones | Un jeton par téléphone (plusieurs jetons possibles depuis 2023). Si `disconnect-app` est global [LOT 0], se déconnecter sur un téléphone déconnecte aussi les autres : leur prochain appel tombe en « Connexion expirée », ce qui est acceptable. |

Gestion des erreurs, conformément à l'ADR 007 :
- `:network` ne lève rien : échange et révocation renvoient `NetworkResult` (on généralise `safeGet` en une requête sûre commune GET/POST/DELETE dans `network/common`).
- L'échange et la révocation tournent dans **`appScope`** (ils doivent survivre à la fermeture de l'écran et à la fin de `IntervalsRedirectActivity`), avec un `CoroutineName` explicite : `intervals-oauth-exchange`, `intervals-revoke`. Pas d'`async` sur `appScope`.
- Écritures dans le coffre protégées par `runSuspendCatching` ; échec → état « Impossible d'enregistrer la connexion » (comme `SaveFailed` du 018).
- **Jamais** journalisés ni mis dans un état d'écran, un `SavedStateHandle`, un message d'erreur ou un export : le code, le vérificateur, le `state`, le jeton, l'URI de retour complète. Les erreurs sont typées (énumérations), traduites en texte dans l'écran (ADR 011 : `repository/` sans `R`).

### 5. Clé API
- **Builds release** : aucune saisie de clé. Si une clé était trouvée dans le coffre (cas théorique : le changement d'`applicationId` du 021 fait de Kerozen une nouvelle appli au coffre vide), elle est effacée et l'écran invite à se connecter.
- **Builds debug** : saisie de clé gardée, repliée sous « Clé API (développement) », avec la mention « La clé donne un accès complet à ton compte ». Sert au porteur pendant l'attente d'approbation et en dépannage.
- Choix piloté par un booléen de build (`BuildConfig.INTERVALS_API_KEY_ENTRY` = `DEBUG`), injecté dans le ViewModel pour être testé dans les deux sens.
- Il n'y a **pas de migration** de données utilisateur : le 021 change l'`applicationId` (`app.fuel` → `com.hze.kerozen`), Kerozen s'installe à côté de l'ancienne appli de développement.

### 6. Packages (règles de l'ADR 011)
| Élément | Emplacement |
|---|---|
| PKCE, `state`, construction de l'URL d'autorisation, échange du code, révocation, autorisation typée `IntervalsAuth` | `:network`, `app.fuel.network.intervals` (Kotlin pur + Ktor) |
| Entrées du coffre, mode, tentative en attente | `:data`, `app.fuel.data.secrets` (`IntervalsAccountRepository`) |
| `IntervalsAuthorizer` : prépare la tentative, valide le retour, échange, enregistre, révoque ; expose un `StateFlow` d'état typé | `app.fuel.repository` (sans `R` ni Compose) |
| Lancement Auth Tab / Custom Tab (lanceur de résultat Compose) | `app.fuel.feature.settings` |
| `IntervalsRedirectActivity` (filtre d'intent) et câblage | racine `app.fuel` + `AppContainer` |

### 7. Configuration de build (aucun identifiant dans le dépôt)
- Le **`client_id`** n'est pas un secret (RFC 8252 § 8.5 ; il sera de toute façon lisible dans l'APK), mais il n'est **pas commité** : il appartient au compte Intervals.icu du porteur et on évite qu'une copie du dépôt se présente comme Kerozen sur l'écran d'accord.
  - Lecture par Gradle : propriété `intervals.clientId` de `local.properties` (déjà ignoré par Git), sinon variable d'environnement `INTERVALS_CLIENT_ID` (secret GitHub Actions pour le build de publication, ticket 021 / devops), vers `BuildConfig.INTERVALS_CLIENT_ID`.
  - Absent en debug : bouton désactivé avec « Connexion Intervals.icu non configurée dans cette version ». Les tests utilisent un identifiant factice.
  - **Absent en release : `bundleRelease` / `assembleRelease` échoue** avec un message explicite, sauf si `intervals.disabled=true` est passé volontairement (plan B, point 9) : la section Intervals.icu est alors masquée dans la version publiée.
- **Adresse de retour** = `${applicationId}:/oauth/intervals`, soit **`com.hze.kerozen:/oauth/intervals`** en release. Elle sort de l'`applicationId` (placeholder du manifeste + `BuildConfig`) : si le 021 ajoute un suffixe au build debug (ex. `.debug`), le build debug a sa propre adresse (`com.hze.kerozen.debug:/oauth/intervals`), à déclarer aussi chez Intervals.icu. Le schéma passé à `AuthTabIntent.launch` est l'`applicationId`.
- **Aucun `client_secret`** dans le dépôt, `local.properties`, la CI ou l'APK. Si la page de l'appli en affiche un, le porteur le garde pour lui.

### 8. Tests
- **`:network` (JVM)** : vecteur de la RFC 7636 annexe B (vérificateur `dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk` → défi `E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM`) ; longueur et alphabet du vérificateur ; URL d'autorisation (paramètres, encodage, pas de `client_secret`) ; échange sur MockEngine (méthode, URL, corps de formulaire exact sans `client_secret`, réponse valide, `token_type` faux, `scope` insuffisant, 400, JSON illisible, hors ligne) ; révocation (méthode `DELETE`, en-tête Bearer) ; séances avec en-tête Bearer ; `toString` masqué.
- **`:data`** : entrées du coffre (mode, jeton, nom, droits, tentative), un seul mode actif, compatibilité d'une clé sans `intervals_auth_mode`, `toString` masqués ; test des règles de sauvegarde et recherche brute dans les fichiers étendus au jeton.
- **`:app` (Robolectric)** : `IntervalsAuthorizer` avec horloge factice — succès, `state` inconnu / consommé / > 10 min, `access_denied`, `error` autre, `code` absent, échec réseau de l'échange, droit insuffisant (révocation), reconnexion (les deux branches du lot 0), mort du processus (nouvelle instance qui reprend la tentative du coffre) ; `IntervalsRedirectActivity` (transmet l'URI, se termine, vide l'intent) et filtre d'intent du manifeste ; choix Auth Tab / Custom Tab / navigateur derrière une interface remplaçable ; ViewModel et écran des Réglages (états non connecté, en cours, connecté, expiré, échec ; saisie de clé présente seulement si le booléen de build le permet) ; bandeau « expirée » sur l'accueil et Nouvelle séance ; déconnexion et « Supprimer toutes mes données » hors ligne (effacement garanti, délai borné).
- **Garde-fous** : un test échoue si `android.webkit.WebView` apparaît dans `app/src/main` ; `BackgroundScopeGuardTest` reste vert (noms de coroutines).
- **Manuel (S25 du porteur, compte réel)** : Chrome (Auth Tab), un autre navigateur par défaut (repli Custom Tab), refus, onglet fermé, déconnexion puis vérification dans Intervals.icu › Réglages › Apps.

### 9. Plan B si Intervals.icu tarde ou refuse
- **Approbation ou « visible à tous » en retard** au moment d'ouvrir le test fermé : build release avec `intervals.disabled=true` (section masquée, saisie manuelle seule), puis mise à jour dès l'approbation. Une demande d'**accord écrit** pour un petit test fermé avec clés personnelles reste possible (modèle de message dans `docs/publication/intervals-icu-marque.md` § 5), mais n'est pas le chemin prévu.
- **Schéma privé refusé** : adresse https vérifiée (option C2), qui demande un domaine du porteur ; nouvelle décision à consigner ici.
- **Client public retiré par Intervals.icu** : seule parade, un serveur relais (option A3) ; à rediscuter avec le porteur, sinon masquer l'intégration.

## Lot 0 : essai réel avant le développement
Fait par le porteur (son compte, sa machine), guidé par le développeur ; **aucune valeur réelle (code, jeton, `client_id`) n'est écrite dans le dépôt ni dans un ticket**.
1. Appli enregistrée, approuvée, « public client » et « Require PKCE » cochés, adresses de retour déclarées.
2. Sur PC : générer un couple vérificateur / défi (petit script local hors dépôt, ou l'outil de test du développeur), ouvrir l'URL d'autorisation dans le navigateur, autoriser ; le navigateur ne sait pas ouvrir `com.hze.kerozen:/…` mais l'adresse tentée, visible dans la barre ou les outils de développement, contient le `code`.
3. Dans les 2 minutes, échanger le code par une requête `POST` (curl) avec les paramètres du point 1.6 ; noter si `redirect_uri`, `grant_type`, `response_type` sont acceptés.
4. Lire les séances de la semaine avec le jeton et `fields=…` de l'ADR 004 : présence d'`icu_ftp`, `workout_doc`, `description`.
5. Obtenir un **deuxième** jeton (nouvelle autorisation), appeler `disconnect-app` avec le premier, puis lire avec le second : il marche (révocation par jeton) ou non (révocation de toute l'autorisation).
6. Avec un **second compte Intervals.icu** (testeur volontaire), tenter l'autorisation tant que l'appli n'est visible que du porteur : savoir si « visible à tous » est un préalable au test fermé.
7. Noter la date d'obtention du jeton du porteur pour mesurer sa durée de vie pendant le test fermé.

## Résultats du lot 0
*Essai réel du 07/12/2026 (porteur, Samsung S25, version release `com.hze.kerozen`, client 2181 approuvé). Aucune valeur secrète.*
- Schéma privé accepté : **oui**. `com.hze.kerozen:/oauth/intervals` et `com.hze.kerozen.debug:/oauth/intervals` sont acceptés par Intervals.icu ; connexion de bout en bout réussie (Auth Tab, retour dans l'appli, jeton enregistré). Incident : les adresses saisies dans la demande n'avaient pas été gardées (liste vide → `invalid_redirect_uri`) et « Client Public » s'était décoché ; corrigé le 07/12 sur la page du client. Vérification sans compte : `GET https://intervals.icu/api/oauth/app-for-auth?client_id=…&redirect_uri=…&scope=CALENDAR:READ` (422 « Invalid redirect_uri » si refusée). Une ligne d'adresse vide dans le formulaire bloque « Sauvegarder ».
- Paramètres de l'échange acceptés : **oui, tels qu'envoyés** (`response_type`, `redirect_uri`, `grant_type`, `code_verifier`, sans `client_secret`) : réglages par défaut de `IntervalsOAuthParameters` gardés.
- Champs des événements avec `CALENDAR:READ` : …
- Portée de `disconnect-app` : …
- Autorisation par un autre compte avant « visible à tous » : …
- Durée de vie observée du jeton : …

## Conséquences
- **+** Conforme aux conditions de l'API au 31/12/2026 (§ 3.1, 3.3, 5.4, 8.1) ; le logo officiel peut rester (§ 11.1, intégration autorisée), avec la mention d'indépendance (§ 11.2).
- **+** Toujours aucun serveur ni secret ; l'athlète n'a plus de clé à chercher ; le jeton ne donne que la lecture du calendrier.
- **+** Réutilise le coffre, le client Ktor, la gestion d'erreurs et les tests existants.
- **−** **Dépendance au calendrier d'Intervals.icu** : approbation, puis visibilité à tous, demandées à la main et sans délai garanti (de quelques jours à trois semaines constatés). C'est désormais sur le **chemin critique du test fermé** ; plan B prévu. **Levé le 14/12/2026** : la visibilité publique n'est pas nécessaire pour que les testeurs se connectent.
- **−** Durée de vie du jeton inconnue et pas de renouvellement : si elle est courte, l'athlète devra se reconnecter souvent. À mesurer pendant le test fermé ; à remonter sur le forum si besoin.
- **−** Auth Tab seulement avec Chrome ≥ 137 ; ailleurs, repli Custom Tab au comportement moins net (retour par intent, annulation ambiguë), donc deux chemins de retour à tester.
- **−** Le porteur perd la saisie de clé dans la version publiée (gardée en debug).
- **À mettre à jour** à la validation de cet ADR : `docs/architecture.md` (en-tête : ADR 008 rédigé ; décision D6 remplacée ; section intégration Intervals.icu et coffre), ADR 002 (le coffre contient aussi le jeton OAuth et la tentative en attente), ADR 004 (renvoi vers 008 pour l'authentification), politique de confidentialité (021).
- **Mise en œuvre (ticket 054, 04/12/2026)** : `architecture.md` (v0.13), ADR 002 et ADR 004 mis à jour ; politique de confidentialité hors de ce ticket (tickets 021 et 102). Les points [LOT 0] sont codés avec des réglages par défaut (`IntervalsOAuthParameters` : `response_type`, `redirect_uri` et `grant_type` envoyés ; `IntervalsOAuthConfig.revokePreviousOnReconnect = false`), à ajuster d'après les « Résultats du lot 0 ».

## Sources (consultées le 04/12/2026)
- Guide OAuth officiel et messages du développeur : https://forum.intervals.icu/t/intervals-icu-oauth-support/2759 (pages 2 à 4 ; message n° 14 du 15/02/2022)
- Conditions de l'API Intervals.icu, en vigueur le 31/12/2026 : https://www.intervals.icu/api-terms/
- Forum, appli Android Cadence et `redirect_uri` à schéma privé : https://forum.intervals.icu/t/solved-unable-to-connect-with-cadence-android-app/112805
- Spécification OpenAPI (schémas `APIKey` et `AccessToken`) : https://intervals.icu/api/v1/docs
- Chrome, Auth Tab : https://developer.chrome.com/docs/android/custom-tabs/guide-auth-tab
- AndroidX Browser, notes de version : https://developer.android.com/jetpack/androidx/releases/browser
- AppAuth-Android : https://github.com/openid/AppAuth-Android
- RFC 8252 (OAuth 2.0 for Native Apps) : https://www.rfc-editor.org/rfc/rfc8252 ; RFC 7636 (PKCE) : https://www.rfc-editor.org/rfc/rfc7636 ; RFC 6749 : https://www.rfc-editor.org/rfc/rfc6749
