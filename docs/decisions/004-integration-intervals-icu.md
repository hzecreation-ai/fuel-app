# ADR 004 — Intégration unique : Intervals.icu (séances planifiées), sans serveur

- **Statut** : proposé (25/11/2026) — remplace la version du 24/11/2026 (« intégrations et OAuth »)
- **Authentification** : remplacée par l'[ADR 008](008-connexion-intervals-oauth.md) (04/12/2026, ticket 054) : OAuth avec PKCE dans la version publiée, clé API en debug seulement. La requête des séances et la correspondance des champs ci-dessous restent valables.
- **Besoins** : INT-1 (besoins v1.1), ENF-3, ENF-5, Q1. INT-2 et INT-3 sont **Won't** (décision du porteur du 25/11/2026).

## Contexte
Le porteur ne garde qu'une intégration, pour un seul usage : au moment du calcul, choisir une séance planifiée dans Intervals.icu pour pré-remplir durée et intensité. Pas d'import d'activités réalisées. Les rappels sur la montre / le compteur passent par le relais des notifications du téléphone, sans intégration (RAP-2).

Doc officielle lue le 25/11/2026 : spécification OpenAPI https://intervals.icu/api/v1/docs et guide https://forum.intervals.icu/t/api-access-to-intervals-icu/609.

- **Authentification** : schéma `APIKey` = HTTP Basic, utilisateur `API_KEY`, mot de passe = clé API personnelle (Settings > Developer Settings). Un schéma `AccessToken` (OAuth, Bearer) existe pour les applis multi-utilisateurs.
- **Endpoint** : `GET https://intervals.icu/api/v1/athlete/{id}/events` (`{id}` = `0` pour l'athlète de la clé). Paramètres : `oldest` / `newest` (dates locales ISO-8601 ; par défaut aujourd'hui et +6 jours, bornes incluses), `category` (liste séparée par des virgules), `limit`, `fields` (ne renvoie que les champs listés, sans valeurs nulles), `resolve` (convertit les cibles en W/bpm/m·s⁻¹). Réponse : tableau d'`Event`.
- **Champs d'`Event` utiles** : `id`, `name`, `category` (`WORKOUT`, `RACE_A`, `RACE_B`, `RACE_C`, `NOTE`…), `type` (sport, ex. `Ride`, `VirtualRide`, `Run`, `TrailRun`…), `start_date_local`, `moving_time` (durée prévue, en secondes), `icu_intensity` (intensité prévue), `icu_ftp` (FTP connue d'Intervals.icu), `joules` (travail prévu), `icu_training_load`, `distance`, `indoor`, `carbs_per_hour` (cible glucidique saisie dans Intervals.icu), `workout_doc` (structure de la séance).
- **Limites** : 5 000 requêtes/jour et 2 500 / 15 min par clé ; 10 req/s par IP ; HTTP 429 + `Retry-After`.

## Options
1. **Clé API personnelle saisie par l'utilisateur** (Basic), appels directs depuis le téléphone.
2. OAuth Intervals.icu (Bearer) — recommandé par la doc pour les applis multi-utilisateurs, mais demande d'enregistrer une appli et probablement un secret côté serveur.
3. Export manuel (fichier) — pénible et inutile puisque l'API suffit.

## Décision
- **Option 1.** L'utilisateur saisit son identifiant athlète (ou `0`) et sa clé dans Réglages > Intervals.icu ; la clé est dans le coffre chiffré (ADR 002) ; bouton « Tester la connexion ». **Aucun serveur.**
- Requête : `GET /api/v1/athlete/0/events?oldest=<aujourd'hui>&newest=<aujourd'hui+6>&category=WORKOUT,RACE_A,RACE_B,RACE_C&fields=id,name,category,type,start_date_local,moving_time,icu_intensity,icu_ftp,joules,icu_training_load,distance,indoor,carbs_per_hour`.
- Correspondance vers l'entrée du moteur (`PlannedWorkoutMapper`, testée sur fixtures) :

| Champ Intervals.icu | Usage dans l'appli |
|---|---|
| `type` | Sport : `Ride`/`VirtualRide`/`GravelRide`/`MountainBikeRide` → vélo ; `Run`/`VirtualRun` → course ; `TrailRun` → trail ; **natation (ticket 084-h)** : `Swim` → natation en piscine, `OpenWaterSwim` → natation en eau libre **sans ravitaillement** (aucun champ d'Intervals.icu ne le dit ; l'utilisateur l'active), un type par variante d'eau (`IntervalsSportTypes.typeOf(WaterVenue)`), ni puissance, ni FTP (`icu_ftp` ignoré), ni travail prévu, ni température de l'eau (défaut du moteur) ; autre → sport à choisir par l'utilisateur |
| `start_date_local` | Date et heure de départ (aussi utilisées pour la météo) |
| `moving_time` | Durée prévue (s → min). Absente ⇒ saisie manuelle demandée |
| `icu_intensity` | IF prévu pour le vélo. **D5 (25/11/2026, ticket 018)** : pourcentage (ex. 72,4 ⇒ IF 0,724), non documenté dans l'OpenAPI, déduit de l'interface, du forum officiel et d'un client open source ; le mapper normalise aussi une fraction. À confirmer sur une réponse réelle (test fermé) |
| `joules` | Travail prévu : si présent, `kJ/h` calculé directement (affiché dans le détail du calcul). **Absent (ticket 096)** : vélo, travail prévu déduit des blocs du `workout_doc` = FTP du profil × moyenne pondérée des % FTP (rampe : moyenne début/fin ; plage : milieu ; watts ramenés en % de `icu_ftp`) × durée, passé par le même chemin ; repli sur le calcul habituel si moins de 90 % de la durée en cible de puissance, bloc libre ou en distance, durée des blocs à plus de 5 % de `moving_time`, ou VI implicite (IF / fraction) hors [1,0 ; 1,3] |
| `icu_ftp` | Proposé si le profil n'a pas de FTP ; si différent de la FTP du profil, l'appli affiche les deux et utilise celle du profil par défaut |
| `distance` | Trail : pré-remplit la distance (le moteur en tire les kilomètres-effort avec le D+ ; sans durée, la durée reste à saisir). Course : non transmise, le moteur n'utilise pas la distance en course (ticket 018) |
| `icu_training_load` | Sans `icu_intensity` : IF déduit (TSS = h × IF² × 100), puis niveau équivalent (seuils du mapper, propres au sport, ticket 098 : vélo sans FTP au profil < 0,60 très facile / < 0,75 facile / < 0,85 tempo / < 0,95 seuil / sinon course, milieux de la table IF → indice de l'hydratation, décision du porteur du 03/12/2026 ; course, trail et sport inconnu < 0,65 / 0,80 / 0,90 / 1,00 ; écart restant avec le calcul avec FTP documenté dans `engine/SOURCES.md`, CAL-2) ; sinon niveau à choisir. Les mêmes seuils servent à `icu_intensity` quand l'IF n'est pas utilisable (vélo sans FTP au profil, course, trail) |
| `name`, `id` | Affichés dans la liste ; stockés dans la séance (`originName`, `originExternalId`) |
| `carbs_per_hour` | Affiché pour information (« cible saisie dans Intervals.icu »), jamais utilisé comme résultat |

- Tous les champs pré-remplis restent modifiables. Hors réseau, clé invalide (401) ou quota (429) ⇒ message clair et saisie manuelle (INT-1 CA3).
- Les séances planifiées ne sont pas stockées en base (lues à la demande).

## Conséquences
- + Aucun serveur, aucun secret d'application, aucune démarche auprès d'un tiers ; compatible ENF-3.
- + Petit périmètre : un client, un mapper, un écran de liste.
- − Chaque utilisateur doit créer sa clé dans Intervals.icu. La doc recommande OAuth pour les applis à plusieurs utilisateurs : acceptable en test fermé (chaque testeur utilise sa propre clé), à réexaminer avant une diffusion publique. **Réexaminé : ADR 008 (OAuth).**
- − Les séances sans durée ni intensité exploitables (notes, séances libres) demandent une saisie complémentaire.
