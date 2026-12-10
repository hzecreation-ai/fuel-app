# Ticket 102 — Lien vers la politique de confidentialité dans « À propos »

- **Statut** : terminé — fusionné dans develop (PR #136, 04/12/2026), essai du porteur sur le S25 sans remarque — statut précédent : en revue — décision du porteur (04/12/2026), préalable au test fermé (ticket 021)
- **Taille** : XS
- **Suite** : note du 09/12/2026, l'appli renvoie désormais à https://kerozen.pages.dev/confidentialite (ticket 120, décision du porteur) ; l'adresse Google Sites citée ci-dessous reste en ligne comme copie.
- **Priorité** : 1 (bloque la publication)
- **Dépendances** : partie technique du 021 (nom Kerozen, branche `integration/021-kerozen`) ; politique publiée le 04/12/2026

## Contexte
Le règlement Google Play exige un lien vers la politique de confidentialité **dans l'appli** en plus de la fiche du store. La politique est publiée par hze creation : https://sites.google.com/view/kerozen-confidentialite (source : `docs/publication/politique-de-confidentialite.md`, partie 1).
L'écran « À propos » (`feature/settings/AboutScreen.kt`, `strings_about.xml`) a déjà des liens externes (Open-Meteo, licence CC BY, Intervals.icu) : le nouveau lien suit le même modèle.

## Critères d'acceptation
- [ ] CA1 : « À propos » affiche un lien « Politique de confidentialité » qui ouvre l'URL ci-dessus dans le navigateur, comme les autres liens de l'écran (même composant, même comportement si aucun navigateur).
- [ ] CA2 : l'URL est définie à un seul endroit (ressource non traduisible ou constante), testée.
- [ ] CA3 : le texte `about_intervals` ne parle plus de « ta propre clé d'accès » mais de la connexion à ton compte Intervals.icu (OAuth, ADR 008), sans promettre plus que ce que fait l'appli. Le reste du texte (marque, absence d'affiliation) est inchangé.
- [ ] CA4 : tutoiement, cible ≥ 48 dp, libellé du lien lisible, police 200 % sur 360 dp sans texte coupé (capture).
- [ ] CA5 : test d'interface : le lien est présent et déclenche l'ouverture de la bonne URL.

## Réalisation (développeur, 04/12/2026)
Branche `feature/102-lien-confidentialite`, depuis `origin/integration/021-kerozen`.

### Fait
- **CA1** : nouvelle section « Confidentialité » dans « À propos », juste après l'avertissement santé : une phrase (`about_privacy`) et le lien « Lire la politique de confidentialité » (`about_privacy_link`), avec le même `LinkRow` et la même ouverture que les autres liens (navigateur du téléphone, rien ne se passe s'il n'y en a pas).
- **CA2** : l'URL est la constante `PRIVACY_POLICY_URL` de `AboutScreen.kt` (seul endroit où elle est écrite), vérifiée par un test contre l'adresse publiée.
- **CA3** : `about_intervals` dit maintenant « lues depuis ton compte une fois que tu l'as connecté, avec une autorisation de lecture de ton calendrier » (droit `CALENDAR:READ`, ADR 008). Les deux phrases sur la marque et l'absence d'affiliation sont inchangées (testé).
- **CA4** : tutoiement (chaînes ajoutées au test anti-vouvoiement), cible ≥ 48 dp, police 200 % sur 360 dp : le libellé passe sur deux lignes sans être coupé (capture `102-a-propos-confidentialite-200.png`, produite par `AboutPrivacyTest` si `FUEL_CAPTURES_DIR` est défini).
- **CA5** : `AboutPrivacyTest` vérifie que le lien est présent, cliquable, et ouvre l'URL via le `UriHandler` du téléphone.

### Fichiers
- `app/src/main/kotlin/app/fuel/feature/settings/AboutScreen.kt` (constante, section, KDoc)
- `app/src/main/res/values/strings_about.xml` (`about_privacy_title`, `about_privacy`, `about_privacy_link`, `about_intervals`)
- `app/src/test/kotlin/app/fuel/feature/settings/AboutPrivacyTest.kt` (nouveau)
- `app/src/test/kotlin/app/fuel/feature/settings/AboutMethodScreensTest.kt`, `MethodAboutQaTest.kt` : le lien ajouté aux listes de liens (10 au lieu de 9), au test à 200 % et au test du tutoiement. Aucun test retiré.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.settings.*About*"`
- Sur téléphone : Réglages › À propos › section « Confidentialité » › « Lire la politique de confidentialité » ouvre https://sites.google.com/view/kerozen-confidentialite.

### Hypothèses
- Libellé du lien « Lire la politique de confidentialité » (verbe d'action comme « Lire la licence… » des autres liens) plutôt que « Politique de confidentialité » seul, qui aurait doublé le titre de section.
- Section placée après l'avertissement santé, avant « Données et services », pour être visible sans défiler longtemps.
- Le texte `about_intervals` décrit la connexion OAuth du ticket 054 (développé en parallèle) : les deux doivent partir ensemble dans la version publiée.

## Revue + QA (04/12/2026)
**Verdict : vert.** Les 5 critères sont tenus (détail : `docs/tests.md` §101).

- Revue : diff limité à `AboutScreen.kt` et `strings_about.xml` (+ tests) ; même `LinkRow` et même ouverture que les autres liens (rien ne se passe sans navigateur) ; URL à un seul endroit ; aucune valeur visuelle en dur ; tutoiement. Hypothèses acceptées par le chef de projet (libellé, place).
- `about_intervals` : exact au regard de l'ADR 008 (`CALENDAR:READ` seul) et de la politique publiée (« lire ton calendrier, et rien d'autre ») ; marque et non-affiliation inchangées. À publier avec le 054.
- Ajouté : `AboutPrivacyQaTest` (200 % sur 360 dp en sombre, contrastes AA clair/sombre du lien sur le fond du bloc, ordre des sections).
- Build : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert (app 2110 tests, data 176, network 109, engine 494 ; 0 échec).
- Bug : **BUG-193** (mineure, hors périmètre du 102) — d'autres textes parlent encore de « clé Intervals.icu » (`strings_data.xml`, `strings_home_intervals.xml`) ; à traiter avec le 054.
- Reste au téléphone : ouverture réelle de la page dans le navigateur.
