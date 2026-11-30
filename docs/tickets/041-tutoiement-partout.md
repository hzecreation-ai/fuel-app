# Ticket 041 — Tutoiement dans toute l'appli

- **Statut** : en revue — branche `feature/041-tutoiement` (décision du porteur du 30/11/2026)
- **Taille** : S/M
- **Dépendances** : à lancer une fois fusionnés les tickets en cours (034, 036, 040), pour limiter les conflits sur les fichiers de textes

## Besoin (porteur)
« On tutoie partout. » Le formulaire de ressenti (034) tutoie déjà, mais le reste de l'appli vouvoie. Tous les textes visibles passent au **tutoiement**.

## Critères d'acceptation
- [ ] CA1 : tous les textes de `app/src/main/res/values/*.xml` (chaînes et pluriels) sont au tutoiement : « tu, te, ton, ta, tes », impératifs à la 2ᵉ personne du singulier (« Choisis », « Vérifie »…). Ils restent courts et naturels, sans changer le sens.
- [ ] CA2 : mêmes règles pour les textes des notifications (≤ 40 caractères, 015), de l'avertissement santé, des pages d'aide (Rappels & batterie, montre/compteur) et des messages d'erreur.
- [ ] CA3 : la règle « tutoiement » est ajoutée à `docs/design/principes.md`, section « Ton et rédaction », pour les prochains tickets.
- [ ] CA4 : aucun libellé tronqué à 360 dp, notifications toujours ≤ 40 caractères, tests mis à jour (textes attendus) ; quelques captures avant/après `docs/captures/041-*.png`.
- [ ] CA5 : la relecture des textes de santé et de sécurité par un professionnel qualifié (Q12) reste prévue ; le ticket change seulement la forme, pas le contenu.

## Réalisation (développeur)
- **140 textes modifiés** (136 chaînes + 4 items de pluriels) dans 16 fichiers `app/src/main/res/values/strings*.xml` : « vous/votre/vos » → « tu/ton/ta/tes », impératifs au singulier (« Réessaie », « Saisis », « Vérifie-la », « Crées-en », « Ajoutes-en »…). Fichiers déjà neutres ou au tutoiement (ressenti 034, `strings_home*.xml`, `strings_reminders.xml`, `data/…/strings.xml`) inchangés.
- Consignes à l'infinitif impersonnel harmonisées : « Appuyer pour… » → « Appuie pour… » (lecture des vignettes 022), « ne pas rattraper, reprenez » → « ne rattrape pas, reprends » (prises manquées), « Maintenir 1 s » → « Maintiens 1 s », « on peut parler » → « tu peux parler » (niveaux d'intensité).
- Conservés : boutons et titres à l'infinitif (« Enregistrer », « Tester un rappel »), libellés à la 1ʳᵉ personne (« Mes données », « Rappels sur ma montre »).
- **Notifications** : aucun texte ne vouvoyait (`strings_reminders.xml` inchangé), longueurs ≤ 40 caractères intactes.
- **Aucun texte codé en dur** dans le Kotlin (seuls des `Log` techniques).
- **Avertissement santé** : forme seulement, fond identique ; `HealthDisclaimer.CURRENT_VERSION` **non incrémentée** (la règle l'impose pour un changement de fond ; pas de nouvelle acceptation demandée). À trancher par le porteur s'il souhaite la faire réaccepter.
- `docs/design/principes.md` : nouvelle section « Ton et rédaction » (CA3).
- Tests : textes attendus mis à jour dans `LiveSessionScreenTest` (prises manquées) et `HomeUpcomingScreenTest` (« Appuie pour calculer ») ; nouveau `TutoiementCaptureTest` (captures, ignoré sans `FUEL_CAPTURES_DIR`).
- Captures avant/après à 360 dp (non versionnées, `captures/` est ignoré par git) : `docs/captures/041-{avertissement,accueil-sport,aide-montre,seance-en-cours}-{avant,apres}.png`.

## Comment tester
1. `./gradlew spotlessCheck lint test assembleDebug` : vert (dont les tests de non-troncature à 360 dp et de longueur des notifications).
2. `grep -niE "\b(vous|votre|vos)\b" app/src/main/res/values/strings*.xml` : aucun résultat.
3. Captures : `FUEL_CAPTURES_DIR=$PWD/docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.TutoiementCaptureTest"`.
4. Sur téléphone : parcourir l'accueil du premier lancement, Réglages › Rappels & batterie, l'aide montre, une séance en cours avec prises manquées, des messages d'erreur (Intervals.icu, météo, import).

## Revue et QA (30/11/2026)

**Verdict : validé.** Aucune faute de français dans les textes modifiés.

- `./gradlew spotlessCheck lint test assembleDebug` : **BUILD SUCCESSFUL** (dont non-troncature à 360 dp et longueur des notifications).
- Relecture des 140 textes : tutoiement cohérent, impératifs corrects (« Crées-en », « Ajoutes-en », « Réessaie », « Vérifie-la », « Termine-la »), accords justes (« la montre ou le compteur connecté »), apostrophes échappées, pluriels (`one`/`many`/`other`) cohérents. Sens inchangé pour les textes de santé et de sécurité (avertissement, hyponatrémie, chaleur, prises manquées « ne rattrape pas, reprends au rythme prévu »).
- `grep` « vous / votre / vos » : rien dans `res/values` ni dans le Kotlin applicatif. Reste une assertion négative de test (`HomeAddButtonVisibilityTest`, « Calculez vos glucides » absent, section supprimée en 038) : conservée volontairement.
- Captures régénérées à 360 dp (avertissement, sport, aide montre, séance en cours) : aucun texte tronqué.
- Corrections faites en revue (commentaires seulement) : citations de l'ancien texte mises à jour dans `LiveSessionController.kt` (KDoc « ne rattrape pas, reprends… ») et `FuelingViewModelTest.kt` (« tes favoris… »).
- Remarques (sans bug) : les consignes de boisson restent à l'infinitif (« Boire ~x mL… », notifications et frise), neutres et conformes à `principes.md`. Le porteur décide s'il faut faire réaccepter l'avertissement santé (version non incrémentée).
- Non vérifié : essai sur téléphone.
