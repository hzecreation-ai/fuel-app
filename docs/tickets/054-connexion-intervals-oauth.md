# Ticket 054 — Connexion à Intervals.icu gérée par l'appli (remplacer la saisie de la clé API)

- **Statut** : à faire — **prioritaire, avant la publication en test fermé (021)** (décision du porteur, 04/12/2026). Lot 0 (démarches du porteur + essai réel) à lancer tout de suite ; développement après le lot 0.
- **Taille** : **L** — lot 0 : S côté équipe, mais délai d'approbation par Intervals.icu non maîtrisé ; développement : M+ (flux PKCE, deux chemins de retour, coffre, Réglages, expiration, révocation, clé API en debug seulement, tests).
- **Décision technique** : **ADR 008** (`docs/decisions/008-connexion-intervals-oauth.md`).
- **Dépendances** :
  - **021 technique** : renommage de l'`applicationId` en `com.hze.kerozen` (branche `feature/021-release-kerozen`, pas encore fusionnée). L'adresse de retour en dépend : le développement du 054 part de develop **après** cette fusion ;
  - 101 (déplace `IntervalsPlannedWorkoutSource` dans `repository/`) s'il n'est pas encore fusionné : il passe avant, pour éviter des conflits ;
  - 018 (coffre, Réglages Intervals.icu), 022, 036, 025 (séances Intervals.icu), 017 (suppression totale) : terminés, à adapter ;
  - politique de confidentialité **publiée** (brouillon dans `docs/publication/politique-de-confidentialite.md`, ticket 021) : exigée par Intervals.icu pour rendre l'appli visible à tous ;
  - le 048 (écritures, V2) **n'est pas** une dépendance : seul `CALENDAR:READ` est demandé ; le 053 est terminé sans écriture.

## Décisions du porteur (04/12/2026)
- OAuth avant la publication en test fermé (conditions de l'API Intervals.icu, § 3.1).
- Saisie de la clé API retirée des builds release, gardée dans la version dev (« Kerozen dev », `com.hze.kerozen.debug`) : validé.
- Logo officiel Intervals.icu gardé (intégration autorisée par OAuth, § 11.1).
- Politique de confidentialité publiée sur Google Sites, par le porteur.

## Besoin (porteur)
Aujourd'hui, l'athlète doit copier sa **clé API** Intervals.icu dans l'appli. Le porteur veut la remplacer par une **connexion à Intervals.icu gérée par l'appli** : un bouton « Se connecter à Intervals.icu », la page de connexion d'Intervals.icu, puis le retour dans l'appli, sans clé à recopier.

**Pourquoi avant le 021 (04/12/2026)** : les conditions de l'API Intervals.icu en vigueur le 31/12/2026 imposent OAuth à toute appli destinée à plusieurs utilisateurs (§ 3.1) et interdisent d'embarquer un secret dans une appli distribuée (§ 3.3). Le porteur garde le logo officiel Intervals.icu, permis pour une intégration « authentique et autorisée » (§ 11.1), ce qu'apporte l'appli OAuth enregistrée.

## Faisabilité (architecte, 04/12/2026)
**Faisable sans serveur et sans secret** : Intervals.icu accepte depuis le 20/10/2026 les clients publics (applis mobiles) avec PKCE S256, sans `client_secret`. Flux retenu : code d'autorisation + PKCE, Auth Tab de Chrome (repli Custom Tab, puis navigateur), adresse de retour à schéma privé `com.hze.kerozen:/oauth/intervals`, jeton dans le coffre Tink, droit `CALENDAR:READ` seul. Détail, options écartées et sources : ADR 008.

Points non documentés par Intervals.icu, à trancher par l'essai du lot 0 (ADR 008, § « Lot 0 ») : acceptation du schéma privé, paramètres exacts de l'échange, champs lisibles avec `CALENDAR:READ`, portée de `disconnect-app` (jeton seul ou toute l'autorisation), possibilité pour un autre compte d'autoriser l'appli avant qu'elle soit « visible à tous », durée de vie du jeton (pas de renouvellement).

## Actions du porteur
Comptes et identifiants gérés par le porteur seul (CLAUDE.md). Rien n'est envoyé à Intervals.icu sans lui.

1. **Publier la politique de confidentialité** à une adresse publique (brouillon du 021), avec un paragraphe sur la connexion Intervals.icu : autorisation OAuth, droit `CALENDAR:READ` (lecture des séances planifiées), données traitées sur le téléphone seulement, jeton chiffré sur le téléphone, jamais sauvegardé ni exporté, déconnexion dans l'appli ou dans Intervals.icu › Réglages › Apps. Intervals.icu l'exige pour rendre l'appli visible à tous.
2. **Enregistrer l'appli** sur `https://intervals.icu/oauth/apply`, connecté avec son compte Intervals.icu :
   - nom **Kerozen**, courte description (« Appli Android de nutrition d'endurance : lit tes séances planifiées pour préparer ton ravitaillement »), icône **de Kerozen** (pas le logo Intervals.icu), adresse de la politique de confidentialité et un contact ;
   - droit demandé : **`CALENDAR:READ`** ;
   - adresse de retour exacte : **`com.hze.kerozen:/oauth/intervals`** ; si le 021 donne au build debug un `applicationId` suffixé (ex. `com.hze.kerozen.debug`), ajouter aussi **`com.hze.kerozen.debug:/oauth/intervals`**. Si le formulaire refuse ce format, ne pas improviser : prévenir l'architecte (repli de l'ADR 008, option C2).
3. **Après l'approbation**, sur la page de gestion de l'appli : cocher **« public client »** et **« Require PKCE »**, vérifier les adresses de retour.
4. **Identifiant client (`client_id`)** : l'écrire lui-même dans `C:/DEV/claude/fuel/local.properties` (fichier ignoré par Git) sous la forme `intervals.clientId=<valeur>`, et le créer comme secret GitHub Actions `INTERVALS_CLIENT_ID` pour le build de publication (avec le devops). Il ne le colle dans aucun ticket, commit ou message.
5. **Secret client** : si la page en affiche un, **ne le transmettre à personne, ne l'écrire nulle part** dans le projet ni la CI. L'appli n'en a pas besoin.
6. **Demander que l'appli soit visible à tous** une fois la politique publiée (message à `@david` sur le fil « Intervals.icu OAuth support » du forum, ou à support@intervals.icu), le plus tôt possible : c'est sur le chemin critique du test fermé (délais constatés : quelques jours à trois semaines).
7. **Essai réel du lot 0** avec le développeur (procédure dans l'ADR 008), dont un essai d'autorisation avec un **second compte Intervals.icu** (un testeur volontaire).
8. Si l'approbation tarde au moment d'ouvrir le test fermé : choisir le plan B de l'ADR 008 (version publiée sans Intervals.icu, puis mise à jour) ou envoyer la demande d'accord écrit (`docs/publication/intervals-icu-marque.md` § 5).

## Critères d'acceptation (retenus le 04/12/2026, remplacent les critères proposés plus bas)

**Lot 0 — démarches et essai (porteur + architecte)**
- [ ] L0-1 : appli Intervals.icu « Kerozen » approuvée, en client public avec « Require PKCE », adresses de retour déclarées ; `client_id` présent dans `local.properties` du porteur ; aucun identifiant ni secret dans le dépôt ou les tickets.
- [ ] L0-2 : les six points de l'essai réel sont notés dans l'ADR 008 (« Résultats du lot 0 »), et l'ADR est mis à jour si un résultat change une décision (adresse de retour, paramètres, droits, reconnexion).
- [ ] L0-3 : demande de visibilité à tous envoyée (date notée ici) ; réponse notée.

**Développement** (une fois le lot 0 terminé et le 021 technique fusionné)
- [ ] CA1 — Configuration : `BuildConfig.INTERVALS_CLIENT_ID` vient de `intervals.clientId` (`local.properties`) ou de la variable `INTERVALS_CLIENT_ID` ; aucun `client_id` réel ni `client_secret` dans le dépôt. L'adresse de retour vaut `${applicationId}:/oauth/intervals` (manifeste et `BuildConfig`). Sans identifiant : en debug, bouton désactivé avec « Connexion Intervals.icu non configurée dans cette version » ; en release, le build échoue avec un message clair, sauf `intervals.disabled=true` qui masque la section Intervals.icu (plan B). Tests de la configuration et de l'état désactivé.
- [ ] CA2 — PKCE et `state` : vérificateur et `state` de 32 octets aléatoires (`SecureRandom`), base64url sans remplissage (43 caractères) ; défi S256. Test sur le vecteur de la RFC 7636, annexe B.
- [ ] CA3 — URL d'autorisation : `https://intervals.icu/oauth/authorize` avec `client_id`, `redirect_uri` exacte, `response_type=code` (sauf retrait décidé au lot 0), `scope=CALENDAR:READ`, `state`, `code_challenge`, `code_challenge_method=S256`, valeurs encodées ; jamais de `client_secret`. Test unitaire.
- [ ] CA4 — Ouverture : Auth Tab si le navigateur le gère, sinon Custom Tab, sinon navigateur par défaut ; aucun navigateur → message clair. **Aucune WebView** : un garde-fou échoue si `android.webkit.WebView` apparaît dans `app/src/main`. Choix testé derrière une interface remplaçable.
- [ ] CA5 — Retour : le résultat de l'Auth Tab et le filtre d'intent de `IntervalsRedirectActivity` (schéma = `applicationId`) mènent au même traitement ; l'intent est vidé après lecture ; l'activité se termine et ramène l'appli. Une tentative en attente survit à la mort du processus (rangée dans le coffre). Tests Robolectric (manifeste, transmission, reprise par une nouvelle instance).
- [ ] CA6 — Retours refusés : `state` absent, inconnu ou déjà consommé, tentative de plus de 10 minutes, `error=access_denied` (« Connexion annulée »), autre `error`, `code` absent, échec réseau de l'échange (« Connexion échouée, réessaie ») : **rien n'est enregistré** et la connexion existante est intacte. Fermer l'onglet affiche « Connexion annulée » sans invalider la tentative (un retour tardif par l'intent aboutit). Un test par cas.
- [ ] CA7 — Échange : `POST https://intervals.icu/api/oauth/token` en formulaire avec `client_id`, `code`, `code_verifier` (et `redirect_uri`, `grant_type` selon le lot 0), **sans `client_secret`**, lancé aussitôt le retour reçu. Réponse validée (`token_type` Bearer, `access_token` 8 à 512 caractères sans espace, `athlete.id`, `scope` contenant `CALENDAR:READ` ou `CALENDAR:WRITE`) ; droit insuffisant → jeton reçu révoqué, rien d'enregistré, « Autorisation insuffisante ». Tests MockEngine (corps exact, réponses valide, incomplète, 400, JSON illisible, hors ligne).
- [ ] CA8 — Stockage : mode `OAUTH`, jeton, identifiant et nom de l'athlète, droits rangés dans le coffre (ADR 008 § 3) ; un seul mode actif. Jeton, code, vérificateur, `state` et URI de retour absents des journaux, états d'écran, `SavedStateHandle`, messages d'erreur, export (017) et sauvegardes : `toString` masqués testés, test des règles de sauvegarde et recherche brute dans les fichiers étendus au jeton.
- [ ] CA9 — Usage : une fois connecté, Réglages affiche « Connecté à Intervals.icu (*nom*) » sans champ identifiant ni clé ; accueil (022), Nouvelle séance (036) et pré-calcul (025) fonctionnent comme avec la clé, avec `Authorization: Bearer` et l'athlète `0`. Les tests existants de ces parcours passent aussi en mode OAuth (MockEngine).
- [ ] CA10 — Jeton refusé (401, ou 403 en lecture) : plus aucun appel automatique jusqu'à une reconnexion ou un « Tester la connexion » réussi ; bandeau « Connexion à Intervals.icu expirée » + « Se reconnecter » sur l'accueil, dans Nouvelle séance et dans les Réglages ; la saisie manuelle reste possible. Test : aucun deuxième appel après le refus.
- [ ] CA11 — Déconnexion : confirmation, puis `DELETE /api/v1/disconnect-app` (Bearer), tentative unique bornée à 5 s, puis effacement local **même en cas d'échec** ; caches 022/025 vidés, boutons de séances Intervals.icu masqués. Hors ligne ou échec : texte indiquant Intervals.icu › Réglages › Apps. Tests en ligne, hors ligne et délai dépassé.
- [ ] CA12 — « Supprimer toutes mes données » (017) : révocation tentée (≤ 5 s) puis tout est effacé ; jamais bloqué hors ligne. Test.
- [ ] CA13 — Reconnexion avec un jeton existant : le nouveau jeton remplace l'ancien seulement après un échange réussi ; l'ancien est révoqué ou seulement effacé selon le résultat du lot 0 (ADR 008 § 4). Test.
- [ ] CA14 — Clé API : en release, aucune saisie de clé et une clé trouvée dans le coffre est effacée avec invitation à se connecter ; en debug, saisie gardée sous « Clé API (développement) » repliée, avec « La clé donne un accès complet à ton compte Intervals.icu ». Un seul mode actif. Tests dans les deux configurations (booléen de build injecté).
- [ ] CA15 — Erreurs (ADR 007) : échange et révocation dans `appScope` avec `CoroutineName` `intervals-oauth-exchange` / `intervals-revoke`, écritures du coffre sous `runSuspendCatching`, échec d'écriture → « Impossible d'enregistrer la connexion » sans plantage ; `BackgroundScopeGuardTest` et `PackageDependencyGuardTest` verts (`IntervalsAuthorizer` dans `repository/`, sans `R`).
- [ ] CA16 — Marque : le logo officiel Intervals.icu reste (intégration autorisée, § 11.1) ; « À propos » contient « Kerozen est une appli indépendante, sans lien officiel avec Intervals.icu. Intervals.icu est une marque d'Intervals.icu LTD. » (§ 11.2).
- [ ] CA17 — Interface : textes au tutoiement dans les ressources, mode sombre, cibles ≥ 48 dp, contrastes AA, libellés sur les boutons. Captures `docs/captures/054-*.png` : non connecté, connexion en cours, connecté, expirée, échec.
- [ ] CA18 — Essai manuel du porteur sur le S25 (compte réel), noté dans ce ticket : Chrome (Auth Tab), autre navigateur par défaut (Custom Tab), refus, onglet fermé, déconnexion puis disparition de Kerozen dans Intervals.icu › Réglages › Apps.

## À instruire avant de planifier (note du 01/12/2026, instruit par l'ADR 008)
1. **Mécanisme proposé par Intervals.icu** : vérifier qu'Intervals.icu propose une connexion OAuth pour les applis tierces, comment enregistrer l'appli (identifiant client, adresse de retour), quels **droits** (lecture du calendrier ; écriture pour les tickets 048 et 053) et quelle durée de vie du jeton.
2. **Sécurité sur Android** :
   - connexion dans un Custom Tab du navigateur, jamais dans une WebView qui verrait le mot de passe ;
   - PKCE ;
   - adresse de retour par App Link vérifié ;
   - jeton rangé dans le coffre du 018 (Keystore) ;
   - aucun secret client dans le code de l'appli.
3. **Cycle de vie** : renouvellement du jeton, déconnexion (révocation), jeton expiré ou révoqué, suppression totale des données (017).
4. **Migration** : les utilisateurs qui ont déjà une clé API la gardent, ou sont invités à se reconnecter ; on garde la clé API en mode « avancé » ou on la retire.
5. **Comptes et publication** : l'enregistrement de l'appli auprès d'Intervals.icu est fait **par le porteur** (comptes et secrets gérés par lui uniquement, CLAUDE.md). Politique de confidentialité (021) à mettre à jour.

## Critères d'acceptation provisoires (01/12/2026, remplacés par la section « Critères d'acceptation » ci-dessus)
- [ ] Étude du mécanisme d'Intervals.icu documentée (fiche ou ADR).
- [ ] « Se connecter à Intervals.icu » sans saisie de clé ; jeton dans le coffre ; déconnexion qui révoque.
- [ ] Parcours actuels (022, 036, pré-calcul 025) inchangés une fois connecté.

## Étude PO (01/12/2026)

> Note de l'architecte (04/12/2026) : étude conservée pour l'historique. Là où elle diffère, l'**ADR 008** et les sections ci-dessus font foi, notamment : priorité (avant le 021, décision du porteur), clé API retirée des builds release et gardée en debug (conditions de l'API § 3.1, lues après cette étude), adresse de retour à schéma privé, reconnexion selon la portée de `disconnect-app` (lot 0), lots 2 et 3 non repris (pas de migration grâce au nouvel `applicationId`, pas d'écriture tant que le 048 est en V2).

Statut inchangé : **à faire plus tard**. Cette étude prépare la planification, elle ne la décide pas : le porteur tranche (liste en fin de section).

### Synthèse
- **Faisable sans serveur et sans secret dans l'appli**, sous conditions :
  1. le porteur enregistre l'appli auprès d'Intervals.icu et la fait approuver ;
  2. il la déclare en **client public** avec **PKCE obligatoire** ;
  3. l'adresse de retour choisie est acceptée par Intervals.icu (à vérifier en lot 0).
- Intervals.icu accepte les clients publics avec PKCE **depuis le 20/10/2026**. Avant cette date, il fallait un secret client, donc un serveur : c'est ce qui avait fait écarter OAuth dans l'ADR 004.
- **Il n'y a pas de jeton de renouvellement.** Quand le jeton ne marche plus, l'athlète se reconnecte d'un appui.
- **Valeur pour le sportif** :
  - Utilisateur public : on supprime l'étape la plus pénible de la mise en route. Il n'a plus à trouver une clé dans les réglages développeur d'Intervals.icu, puis à la recopier.
  - Sécurité : la clé API donne accès à **tout** le compte, alors qu'un jeton OAuth est limité aux droits demandés.
  - Pour le porteur seul, le gain est faible.
- **Place dans le backlog (proposition)** :
  - pas nécessaire au test fermé (021), où chaque testeur peut utiliser sa clé (D6 de l'architecture) ;
  - **prérequis avant la diffusion publique (production)**, comme le prévoyaient l'ADR 004 et D6 ;
  - à planifier juste après l'ouverture du test fermé, puisque l'enregistrement et l'approbation par Intervals.icu prennent un délai qu'on ne maîtrise pas.

### Sources consultées (01/12/2026)
- [S1] Guide officiel OAuth : forum Intervals.icu, « Intervals.icu OAuth support », 1er message du développeur, avec les messages n° 64 (20/10/2026, PKCE et clients publics) et n° 68 (12/11/2026). https://forum.intervals.icu/t/intervals-icu-oauth-support/2759 (aussi `?page=2`, `?page=3`, `?page=4`).
- [S2] « Intervals.icu API Terms and Conditions », en vigueur depuis le 23/10/2025. https://forum.intervals.icu/t/intervals-icu-api-terms-and-conditions/114087
- [S3] Spécification OpenAPI : https://intervals.icu/api/v1/docs (schémas `APIKey` et `AccessToken`). Routes d'écriture : `PUT /api/v1/athlete/{id}/events/{eventId}` et `PUT /api/v1/activity/{id}`. La spécification précise que les activités venues de Strava ne peuvent pas être modifiées, ce qui concerne le 048.
- [S4] RFC 8252, *OAuth 2.0 for Native Apps* (BCP 212) : navigateur externe plutôt qu'une WebView, adresses de retour, PKCE. https://www.rfc-editor.org/rfc/rfc8252
- [S5] RFC 7636 (PKCE) : https://www.rfc-editor.org/rfc/rfc7636. RFC 9700, *OAuth 2.0 Security Best Current Practice* (2025) : https://www.rfc-editor.org/rfc/rfc9700
- [S6] Chrome for Developers, « Auth Tab » : `AuthTabIntent`, `androidx.browser` 1.9, Chrome 132 ou plus récent, retour par schéma privé ou par https vérifié, repli sur un Custom Tab. https://developer.chrome.com/docs/android/custom-tabs/guide-auth-tab
- [S7] Android, App Links vérifiés (Digital Asset Links, `/.well-known/assetlinks.json`) : https://developer.android.com/training/app-links/verify-android-applinks
- [S8] Google Play, définitions de la section « Sécurité des données » (collecte, partage, traitement éphémère, transfert à l'initiative de l'utilisateur, « Fitness info ») : https://support.google.com/googleplay/android-developer/answer/10787469
- [S9] Google Play, suppression de compte : https://support.google.com/googleplay/android-developer/answer/13327111

Légende : **[VÉRIFIÉ]** = écrit dans une source officielle ; **[FORUM]** = réponse du développeur d'Intervals.icu sur le forum ; **[INCERTAIN]** = non documenté, à vérifier en lot 0.

### 1. Mécanisme d'Intervals.icu

**Ce qu'on sait** :
- **Enregistrement** [VÉRIFIÉ, S1] :
  - Formulaire `https://intervals.icu/oauth/apply`, à remplir connecté avec le compte du propriétaire de l'appli, donc **celui du porteur**.
  - L'appli reste « Pending » tant qu'Intervals.icu ne l'a pas approuvée, et le flux ne marche pas pendant ce temps.
  - Une fois approuvée, elle n'est d'abord visible que de son propriétaire [FORUM, 27/06/2025]. Pour figurer dans l'annuaire public des applis, il faut contacter l'équipe d'Intervals.icu.
  - Délais d'approbation constatés sur le forum : de quelques jours à plus d'une semaine, avec parfois une relance par e-mail [FORUM, 11/07/2025].
- **Page de gestion de l'appli** [VÉRIFIÉ, S1] : on y règle les adresses de retour, l'option « client public » et l'option « Require PKCE ».
- **Autorisation** [VÉRIFIÉ, S1] :
  - Requête : `https://intervals.icu/oauth/authorize?client_id=…&redirect_uri=…&scope=…&state=…`, avec `code_challenge` et `code_challenge_method=S256`.
  - Refus de l'athlète : retour avec `error=access_denied`.
- **Échange du code** [VÉRIFIÉ, S1] :
  - `POST https://intervals.icu/api/oauth/token`, en formulaire, **dans les 2 minutes**.
  - Client public avec PKCE : **pas de `client_secret`**. Seule la méthode S256 est acceptée, avec un vérificateur de 43 à 128 caractères.
- **Réponse** [VÉRIFIÉ, S1] : `token_type: "Bearer"`, `access_token`, `scope` (droits réellement accordés), et `athlete.id` + `athlete.name`. L'athlète n'a donc **plus à saisir d'identifiant**.
- **Appels** [VÉRIFIÉ, S1] :
  - En-tête `Authorization: Bearer <jeton>`.
  - `0` reste utilisable comme identifiant d'athlète, donc les routes du 018 ne changent pas.
- **Droits** [VÉRIFIÉ, S1] :
  - Domaines : `ACTIVITY`, `WELLNESS`, `CALENDAR`, `CHATS`, `LIBRARY`, `SETTINGS`, chacun en `:READ` ou `:WRITE`, séparés par des virgules.
  - `WRITE` inclut `READ`.
  - Besoins de l'appli :

    | Usage | Droit |
    |---|---|
    | 018, 022, 036, 025 (lecture des séances planifiées) | `CALENDAR:READ` |
    | 053 (déplacer l'événement, si retenu) | `CALENDAR:WRITE` |
    | 048 (écrire `carbs_ingested` sur l'activité) | `ACTIVITY:WRITE` |

  - **[INCERTAIN]** : `icu_ftp` est renvoyé dans l'événement, donc sans doute sans `SETTINGS:READ`. À confirmer en lot 0.
- **Durée de vie du jeton** :
  - **Aucun jeton de renouvellement** [FORUM : « doesn't use refresh tokens, only access tokens »].
  - Durée de vie **non documentée** [INCERTAIN]. Un utilisateur a signalé en 2022 des 403 au bout de quelques heures, sans réponse officielle.
  - **Un jeton par autorisation** : chaque nouvelle autorisation crée un nouveau jeton, et plusieurs jetons peuvent coexister pour un même athlète et une même appli [FORUM, 01/10/2023]. Plusieurs téléphones restent donc possibles.
- **Révocation** [VÉRIFIÉ, S1] : `DELETE https://intervals.icu/api/v1/disconnect-app` avec le jeton Bearer. L'athlète peut aussi retirer l'appli depuis Intervals.icu, onglet « Apps » des réglages [FORUM, n° 68].
- **Adresses de retour** :
  - Pour un client public, il faut enregistrer les adresses **exactes**. L'exception qui accepte n'importe quel port sur `localhost` ne s'applique pas aux clients publics [VÉRIFIÉ, S1].
  - Les jokers sont refusés (« Invalid redirect_uri ») [FORUM, 25/04/2025].
  - Rien ne dit si un **schéma privé** (`com.exemple.appli:/oauth`) est accepté [INCERTAIN]. Un message du forum de 2022 évoque une appli qui revient par une URL personnalisée.
- **Conditions d'usage** [VÉRIFIÉ, S2] :
  - Usage commercial autorisé et pas d'interdiction particulière.
  - **Attribution à Garmin** obligatoire si l'appli affiche des données venant de Garmin. Ce n'est pas le cas des séances planifiées. À revoir pour le 048 si l'appli affiche des données d'activité.
  - Interdiction d'« abuser » de l'API.
  - Suspension possible en cas de manquement, avec un préavis de 7 jours si possible.
  - Rien sur l'usage de la marque : la note du 021 sur le logo reste valable.
- **Limites de débit** : documentées par clé (ADR 004). Pour un jeton OAuth, elles ne sont pas précisées [INCERTAIN]. On garde la même gestion du 429.

**Option recommandée** : OAuth « code d'autorisation + PKCE (S256) », appli enregistrée en **client public**, avec **« Require PKCE » activé**. Droit demandé au départ : **`CALENDAR:READ` seulement**. Les droits d'écriture ne sont demandés que quand l'athlète active le 048 ou le 053 (voir le lot 3). Ce découpage limite ce que l'appli peut faire sur le compte et rend l'écran d'accord d'Intervals.icu plus rassurant.

### 2. Sécurité sur Android

- **Navigateur** :
  - Auth Tab (`AuthTabIntent`, S6) quand le navigateur le gère, sinon Custom Tab, sinon le navigateur par défaut.
  - **Jamais de WebView** (RFC 8252 §8.12) : l'appli ne doit voir ni le mot de passe ni les cookies d'Intervals.icu.
  - Avantage pour le sportif : s'il est déjà connecté à Intervals.icu dans son navigateur, il n'a qu'à appuyer sur « Autoriser ».
- **PKCE + `state`** :
  - Un vérificateur aléatoire (32 octets, encodé en base64url) et un `state` aléatoire **à chaque tentative**.
  - Au retour, on refuse tout `state` inconnu ou déjà utilisé, et tout retour arrivé plus de 10 minutes après le lancement.
  - Vérificateur et `state` sont rangés dans le **coffre** (le système peut tuer l'appli pendant que le navigateur est ouvert), puis effacés après usage ou à l'expiration.
- **Adresse de retour** : deux possibilités, à trancher par le porteur (décision D-054-2).
  - **A. Lien https vérifié (App Link)** sur un domaine du porteur, par exemple `https://<domaine>/oauth/intervals`.
    - C'est la forme préférée par RFC 8252 §7.2 : aucune autre appli ne peut capter le retour.
    - Elle demande un domaine dont le porteur contrôle la racine, pour y publier `/.well-known/assetlinks.json` (S7). Un site de projet GitHub Pages (`<compte>.github.io/<projet>/`) ne suffit pas, puisque le fichier doit être à la racine du domaine. Il faut un site utilisateur `<compte>.github.io` ou un domaine à soi.
    - Ce domaine peut aussi héberger la politique de confidentialité (021).
    - Risque : si la vérification échoue sur un téléphone, le retour s'ouvre dans le navigateur. L'Auth Tab (option `HTTPS_REDIRECT_HOST`/`PATH`, S6) réduit ce risque avec Chrome.
  - **B. Schéma privé** au format nom de domaine inversé, par exemple `com.<package>:/oauth/intervals` (RFC 8252 §7.1).
    - Ni domaine, ni fichier à publier.
    - Une autre appli peut déclarer le même schéma, mais PKCE rend le code intercepté inutilisable.
    - Condition : Intervals.icu doit accepter ce format [INCERTAIN, à tester en lot 0].
  - **Recommandation PO** : **A** si le porteur a déjà, ou accepte de prendre, un domaine pour la politique de confidentialité. **B** sinon, pourvu qu'Intervals.icu l'accepte. Les deux sont sûres avec PKCE.
- **Jeton** :
  - Rangé dans le **coffre du 018** (Keystore + Tink, exclu des sauvegardes et de l'export), avec l'identifiant et le nom de l'athlète, les droits accordés, la date de connexion et le mode (`OAUTH` ou `API_KEY`).
  - **Un seul mode actif** à la fois.
- **Aucun secret client** :
  - Le `client_id` n'est pas un secret (RFC 8252 §8.5). Il peut être écrit dans la configuration de build.
  - **Aucun `client_secret`** nulle part, ni dans le dépôt ni dans l'APK.
  - Si Intervals.icu refusait un jour le client public, la seule parade serait un **petit serveur** (relais) qui garde le secret. Cela irait contre « aucun serveur » (ADR 004) et ajouterait hébergement, coût et données traitées hors du téléphone. **Non recommandé** : on garderait alors la clé API.
- **Journaux** :
  - Le code, le vérificateur, le `state` et le jeton n'apparaissent dans aucun journal, état d'écran, `SavedStateHandle`, message d'erreur ou rapport.
  - L'`Intent` de retour (qui contient le code) est vidé après traitement.

### 3. Cycle de vie

| Situation | Comportement recommandé |
|---|---|
| Jeton valide | Parcours 018, 022, 036 et 025 inchangés. Seul l'en-tête change (Bearer au lieu de Basic). |
| Renouvellement | Il n'existe pas. On ne tente aucun renouvellement en tâche de fond. |
| Jeton expiré ou révoqué (401, ou 403 sur un appel qui marchait) | On arrête les appels. Bandeau « Connexion à Intervals.icu expirée » avec le bouton « Se reconnecter », à la place de « Clé refusée » sur l'accueil (022), dans Nouvelle séance (036) et dans les Réglages. La saisie manuelle reste toujours possible (INT-1 CA3). On garde le jeton jusqu'à la reconnexion ou la déconnexion, pour pouvoir le révoquer proprement. |
| Droit manquant (403 sur une écriture, ou `scope` reçu plus petit que demandé) | Message « Autorisation insuffisante » avec « Autoriser l'écriture ». La lecture n'est pas touchée. |
| Refus sur la page d'Intervals.icu (`access_denied`) ou navigateur fermé | « Connexion annulée ». Rien n'est enregistré et l'ancienne connexion reste en place. |
| Retour invalide (`state` faux, délai dépassé, échec de l'échange) | Message d'échec, « Réessayer ». Rien n'est enregistré. |
| Déconnexion | `DELETE /api/v1/disconnect-app` en tentative unique, puis effacement local **dans tous les cas**. Hors ligne ou en cas d'échec, l'appli précise que l'accès peut aussi être retiré depuis Intervals.icu (Réglages › Apps). |
| Reconnexion alors qu'un jeton existe | Le nouveau jeton remplace l'ancien, puis l'ancien est révoqué. |
| Coffre illisible (`wasReset`, 018) | « Reconnectez Intervals.icu ». Le jeton perdu reste actif chez Intervals.icu jusqu'à ce que l'athlète le retire. C'est acceptable, et la fiche d'aide le signale. |
| Suppression totale (017) | Une tentative de révocation avec un délai court, puis effacement du coffre. La suppression **n'est jamais bloquée** par le réseau. |
| Nouveau téléphone, restauration | Le coffre n'est pas restauré : il faut se reconnecter, comme aujourd'hui avec la clé. |

### 4. Migration depuis la clé API

- **Utilisateurs qui ont déjà une clé** (porteur et testeurs du test fermé) :
  - Rien ne casse, la clé continue de marcher.
  - Les Réglages proposent « Passer à la connexion Intervals.icu (recommandé) ». On n'impose rien et on n'affiche pas de fenêtre au démarrage.
  - Après un passage réussi, la clé est **effacée du coffre** et l'appli conseille de la régénérer dans Intervals.icu si elle n'y sert à rien d'autre. On ne la révoque pas à la place de l'athlète, car elle peut servir à d'autres outils.
- **Garder un mode « clé API (avancé) »** :
  - **Pour** :
    - solution de secours si l'appli n'est pas approuvée, est suspendue (S2 §4) ou si le flux OAuth casse ;
    - utile aux testeurs et à ceux qui n'ont pas de navigateur compatible ;
    - garde un parcours qui marche pendant l'attente de l'approbation.
  - **Contre** : un second parcours à maintenir et à tester. De plus, la clé donne accès à **tout** le compte, au-delà de ce dont l'appli a besoin.
  - **Recommandation PO** : **garder** la clé API sous un lien replié « Utiliser une clé API (avancé) », avec une phrase qui explique que la clé donne un accès complet au compte. On réexamine son retrait après 3 mois de production sans incident OAuth.

### 5. Démarches du porteur (comptes et secrets gérés par lui seul, CLAUDE.md)

1. **Fixer le nom et l'identifiant (package) définitifs de l'appli** (D4). L'écran d'accord d'Intervals.icu affiche le nom de l'appli : il vaut mieux l'enregistrer une seule fois sous le bon nom.
2. **Publier la politique de confidentialité** (021) **avant la demande** : il est probable que le formulaire en demande l'adresse [INCERTAIN, FORUM 27/06/2025]. Ajouts à prévoir :
   - connexion à Intervals.icu par autorisation, avec les droits demandés ;
   - données lues (séances planifiées), traitées sur le téléphone et jamais envoyées ailleurs ;
   - jeton chiffré sur le téléphone, jamais sauvegardé ni exporté ;
   - comment se déconnecter et révoquer l'accès (dans l'appli et sur Intervals.icu) ;
   - plus tard, les écritures du 048 et du 053.
3. **Enregistrer l'appli** sur `https://intervals.icu/oauth/apply` avec son compte :
   - nom, description et icône **originale** (pas le logo d'Intervals.icu, pas de Bike Fuel) ;
   - adresses de retour exactes ;
   - case « client public » cochée ;
   - « Require PKCE » activé.
   - Il transmet ensuite **seulement le `client_id`** à l'équipe. Il n'y a pas de secret à garder ; s'il en voit un, il ne le transmet pas.
4. **Option A** : publier `/.well-known/assetlinks.json` à la racine de son domaine, avec l'empreinte SHA-256 de la clé de signature **Play App Signing** (lisible dans la Play Console) et celle de la clé de debug pour les tests.
5. **Attendre l'approbation**, et relancer Intervals.icu par e-mail ou sur le forum si besoin.
6. Plus tard, et seulement s'il le souhaite : demander l'inscription dans l'annuaire des applis d'Intervals.icu.
7. **Google Play, section « Sécurité des données »** (S8) :
   - Les données lues dans Intervals.icu et traitées seulement sur le téléphone ne sont pas « collectées ».
   - Le jeton ne part que vers Intervals.icu.
   - **[INCERTAIN]** : les écritures du 048 (données de forme envoyées à Intervals.icu à la demande de l'athlète) pourraient compter comme une « collecte » de « Fitness info ». Elles ne relèvent sans doute pas du « partage », puisque l'envoi vient d'une action explicite de l'athlète. À trancher par le porteur au moment du 048.
   - L'exigence de suppression de compte (S9) ne s'applique a priori pas : l'appli ne crée pas de compte [INCERTAIN, à confirmer par le porteur dans la Play Console]. « Supprimer toutes mes données » et la déconnexion couvrent de toute façon le besoin.

### Décisions à faire trancher par le porteur
- **D-054-1, priorité** : 054 est-il un prérequis à la diffusion publique, mais pas au test fermé ? Proposition PO : **oui**.
- **D-054-2, adresse de retour** : A (lien https vérifié sur un domaine du porteur) ou B (schéma privé) ? Proposition : A si un domaine est disponible, B sinon. Le lot 0 doit confirmer qu'Intervals.icu accepte l'option choisie.
- **D-054-3, droits** : `CALENDAR:READ` seul au départ, et droits d'écriture demandés au moment où l'athlète active le 048 ou le 053 ? Proposition : **oui**.
- **D-054-4, clé API** : la garder en mode « avancé » ou la retirer ? Proposition : **la garder**, et la réexaminer après 3 mois de production.
- **D-054-5, migration** : simple proposition dans les Réglages, sans rien imposer ? Proposition : **oui**.
- **D-054-6, enregistrement** : quand le faire ? Le nom de l'appli (D4) et l'adresse de la politique de confidentialité doivent être prêts. Le porteur fait la démarche et ne transmet que le `client_id`.
- **D-054-7, annuaire Intervals.icu** : demander à y figurer ? Proposition : plus tard, après la production.

### Découpage proposé
- **Lot 0, étude et démarches** (S, porteur + architecte) :
  - le porteur fait les démarches 1 à 5 ;
  - l'architecte rédige un **ADR 008** (OAuth Intervals.icu) qui complète l'ADR 004 et met à jour D6 dans l'architecture ;
  - **essai réel** avec le `client_id` du porteur pour vérifier les points [INCERTAIN] : adresse de retour acceptée, `icu_ftp` lisible avec `CALENDAR:READ`, durée de vie observée du jeton, limites de débit.
  - Aucun développement avant la fin de ce lot.
- **Lot 1, connexion OAuth en lecture** (M, développeur) : flux PKCE, Auth Tab / Custom Tab, retour, coffre, Réglages, gestion de l'expiration, déconnexion avec révocation, branchement sur 017, 022, 036 et 025.
- **Lot 2, migration et mode avancé** (S) : passage de la clé à OAuth, lien « Utiliser une clé API (avancé) », textes d'aide.
- **Lot 3, droits d'écriture** (S, **avec le 048 ou le 053** et seulement s'ils sont retenus) : nouvelle autorisation avec `CALENDAR:WRITE` et/ou `ACTIVITY:WRITE`, puis révocation de l'ancien jeton.
- **Lot 4, publication** (rattaché au 021) : politique de confidentialité, Sécurité des données, captures pour la fiche du Play Store.

### Critères d'acceptation proposés (remplaceront les critères provisoires ci-dessus à la planification)
**Lot 0**
- [ ] ADR 008 rédigé et validé : mécanisme, droits, adresse de retour, sources.
- [ ] Le porteur a fourni le `client_id` d'une appli Intervals.icu **approuvée**, en client public avec « Require PKCE » activé. Aucun secret dans le dépôt ni dans la fiche.
- [ ] Les points [INCERTAIN] de cette étude sont tranchés par un essai réel, et notés dans l'ADR.

**Lot 1**
- [ ] CA1 : dans Réglages › Intervals.icu, sans connexion, le bouton principal « Se connecter à Intervals.icu » ouvre la page d'Intervals.icu dans un **Auth Tab ou un Custom Tab**. Un test vérifie qu'aucune WebView n'est utilisée.
- [ ] CA2 : l'URL d'autorisation contient `client_id`, `redirect_uri` exacte, `scope=CALENDAR:READ`, un `state` aléatoire et `code_challenge` (S256). Elle ne contient jamais de `client_secret`. Test unitaire sur l'URL construite.
- [ ] CA3 : après « Autoriser », l'appli reprend la main, échange le code (en moins de 2 minutes, sans secret) et affiche « Connecté à Intervals.icu (*nom de l'athlète*) ». Aucun champ « identifiant athlète » ni « clé » à remplir.
- [ ] CA4 : `state` inconnu, déjà utilisé ou de plus de 10 minutes, `access_denied`, navigateur fermé, échec réseau de l'échange : message clair (« Connexion annulée » ou « Échec, réessayer »), **rien n'est enregistré**, l'ancienne connexion éventuelle est intacte. Un test couvre chaque cas.
- [ ] CA5 : jeton, identifiant et nom de l'athlète, droits et mode sont rangés dans le coffre du 018. Ni jeton, ni code, ni vérificateur dans les journaux, états, `SavedStateHandle`, erreurs, l'export (017) ou les sauvegardes. Le test des règles de sauvegarde et la recherche brute dans les fichiers sont étendus au jeton.
- [ ] CA6 : une fois connecté, accueil (022), Nouvelle séance (036) et pré-calcul (025) fonctionnent comme avec la clé. Les appels utilisent `Authorization: Bearer`. Les tests existants passent en mode OAuth (MockEngine).
- [ ] CA7 : sur un 401 (ou un 403 en lecture), le bandeau « Connexion à Intervals.icu expirée » avec « Se reconnecter » apparaît sur l'accueil, dans Nouvelle séance et dans les Réglages. Aucune boucle d'appels. La saisie manuelle reste possible.
- [ ] CA8 : « Déconnecter » appelle `DELETE /api/v1/disconnect-app`, puis efface le coffre **même si cet appel échoue**. Hors ligne, le texte indique comment retirer l'accès depuis Intervals.icu. Le bouton de séances Intervals.icu disparaît.
- [ ] CA9 : « Supprimer toutes mes données » (017) tente la révocation avec un délai de 5 secondes au plus, puis efface tout. La suppression n'est jamais bloquée hors ligne. Test.
- [ ] CA10 : se reconnecter alors qu'un jeton existe remplace le jeton, puis révoque l'ancien.
- [ ] CA11 : la mise en page tient en mode sombre, les cibles font au moins 48 dp et les textes sont en français dans les ressources. Captures `docs/captures/054-*.png` : non connecté, connecté, expirée, échec.

**Lot 2**
- [ ] CA12 : un utilisateur qui a déjà une clé garde un accès qui marche après la mise à jour, sans action de sa part. Test de migration du coffre.
- [ ] CA13 : les Réglages proposent « Passer à la connexion Intervals.icu (recommandé) ». Après un passage réussi, la clé est effacée du coffre et un texte conseille de la régénérer dans Intervals.icu si elle ne sert plus.
- [ ] CA14 : le lien replié « Utiliser une clé API (avancé) » ouvre la saisie du 018, avec la mention « La clé donne un accès complet à votre compte Intervals.icu ». Un seul mode est actif à la fois.

**Lot 3** (avec le 048 ou le 053)
- [ ] CA15 : activer une écriture lance une nouvelle autorisation avec le droit d'écriture nécessaire. Si le `scope` reçu est insuffisant, l'option reste désactivée avec un message. La lecture continue de marcher.

**Lot 4** (avec le 021)
- [ ] CA16 : la politique de confidentialité publiée décrit la connexion, les droits, le stockage du jeton et la révocation. La section « Sécurité des données » est relue par le porteur.

### Risques et réserves
- **Dépendance à un tiers** : approbation, suspension (S2 §4) ou changement du flux par Intervals.icu. Parade : mode clé API gardé (D-054-4), et saisie manuelle toujours possible.
- **Durée de vie inconnue** : si le jeton expire souvent, il faudra se reconnecter souvent et l'expérience se dégradera. À mesurer en lot 0 et pendant le test fermé. Il faudra alors revoir avec Intervals.icu (forum).
- **Santé (R5)** : aucun effet direct sur les calculs. Une connexion en panne ne doit **jamais** empêcher de calculer un ravito. La saisie manuelle reste le recours (INT-1 CA3, CA7 ci-dessus).
- La relecture juridique de la politique de confidentialité et de la section « Sécurité des données » reste à la charge du porteur. Cette étude n'est pas un avis juridique.
