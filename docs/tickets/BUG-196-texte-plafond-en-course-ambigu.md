# BUG-196 — « plafond conseillé en course » se lit « en compétition »

- **Statut** : corrigé — fusionné dans develop (PR #137, 04/12/2026) — statut précédent : en revue — proposition du PO (recette du 083), texte validé par le porteur (04/12/2026)
- **Gravité** : mineure (texte)

## Constat
`engine_warning_capped_at_soft_cap_running` (`app/src/main/res/values/strings_engine.xml`) : « Ta cible est ramenée à %1$s g/h, le plafond conseillé en course : en courant, ton intestin tolère moins bien de forts apports. »
Un traileur peut lire « en course » = « en compétition », et le texte laisse croire à un plafond propre à la course à pied alors que c'est le plafond général.

## Attendu
- [x] Texte : « Ta cible est ramenée à %1$s g/h, le plafond conseillé : à pied, ton intestin tolère moins bien de forts apports. » (espace insécable U+00A0 avant « g/h », `NumberUnitSpaceGuardTest`).
- [x] Aucun autre texte n'emploie « en course » au sens « en courant » de façon ambiguë (rechercher et lister ; corriger seulement si même ambiguïté, sinon le signaler).
- [x] Tests qui reconstruisent ce texte mis à jour ; aucune logique du moteur changée (`ENGINE_VERSION` inchangée).

## Réalisation
Branche `fix/196-texte-plafond-a-pied` (depuis `integration/021-kerozen`).

- `app/src/main/res/values/strings_engine.xml` : `engine_warning_capped_at_soft_cap_running` devient « Ta cible est ramenée à %1$s g/h, le plafond conseillé : à pied, ton intestin tolère moins bien de forts apports. » (espace insécable U+00A0 conservée avant « g/h »).
- `app/src/test/kotlin/app/fuel/feature/fueling/SessionCarbsSoftCapAppTest.kt` : texte attendu de la variante D mis à jour (seul test qui reconstruit ce texte).
- Aucun fichier de `engine/` touché, `ENGINE_VERSION` inchangée.

### Autres emplois de « course » relevés (aucun corrigé : pas la même ambiguïté)
- `strings_home_intervals.xml` `intervals_incomplete_sport` : « Choisis vélo, course ou trail. » — nom du sport dans une liste de sports, sans ambiguïté.
- `strings_method.xml` `method_perceived_table` / `method_perceived_examples` : « seuil ou course », « au niveau course » — nom du niveau d'intensité (allure de compétition), sens voulu.
- `strings_session.xml` `level_race_help` : « Allure de course, à fond sur la durée. » — compétition, sens voulu.
- `strings_onboarding.xml` `disclaimer_test` : « le jour d'une course » — compétition, sens voulu.
- `strings_intervals.xml` `intervals_list_help` : « Séances et courses prévues » — compétitions, sens voulu.
- Aucune autre occurrence de « en course » dans les ressources ni le code de l'appli (seul `values/` est traduit).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*SessionCarbsSoftCapAppTest*"` (variante D) ; `NumberUnitSpaceGuardTest` reste vert.
- Sur l'appareil : séance course à pied ou trail longue et intense dont la cible dépasse le plafond conseillé → l'avertissement affiche le nouveau texte.

Build : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL.

## Revue et QA (04/12/2026, branche `integration/vague5`)
Verdict : **validé**, sans correction. Détail : `docs/tests.md` § 107.
- Texte conforme mot pour mot ; espace insécable U+00A0 (octets `C2 A0`) avant « g/h » vérifiée dans le fichier ; espace simple avant « : » comme les 35 autres deux-points de `strings_engine.xml`.
- Recherche « en course » dans `app/src/main` (ressources et code) : plus aucune occurrence ; la liste des autres « course » de la fiche est juste (sens « sport » ou « compétition », voulu). Seule occurrence restante dans le dépôt : un KDoc de `engine/.../HydrationParameters.kt` (« masse surtout en course »), commentaire de code, non affiché.
- Aucun fichier de `engine/src/main` modifié par rapport à `develop` (`ENGINE_VERSION` inchangée) ; `SessionCarbsSoftCapAppTest` (variante D) et `NumberUnitSpaceGuardTest` verts dans le passage complet.
