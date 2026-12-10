# Ticket 086 — Un seul profil de sudation (plantage latent)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : revue + QA vertes — issu de la revue de conception (02/12/2026)
- **Taille** : S
- **Priorité** : 1

## Contexte
Source : revue de conception du tech lead, `docs/revues/2026-12-02-revue-conception.md`, §1 « Autre écart » et recommandation 3.
`SweatProfile` existe en double, dans `:data` (`Enums.kt:110`) et dans `:engine` (`HydrationParameters.kt:6`). La conversion passe par `valueOf(it.name)` (`SessionCalculator.kt:178`) : si les deux listes divergent un jour, l'appli plante.

## Critères d'acceptation
- [x] CA1 : une seule énumération, celle du moteur, utilisée par `:data`.
- [x] CA2 : plus de `valueOf(name)` entre les deux modules.
- [x] CA3 : profils, séances et exports existants relus à l'identique (DataStore, Room, format 017) ; tests existants verts.

## Réalisation (02/12/2026)
### Fait
- `:data` : l'énumération `SweatProfile` de `Enums.kt` est supprimée ; `UserProfile`, `ProfilePreferences` (DataStore) et `BackupProfile` (export 017) utilisent `app.fuel.engine.SweatProfile` (`:data` dépend déjà de `:engine` en `api`, comme pour `IntensityLevel`).
- `:app` : `SessionRequest.sweatProfile` est du type du moteur et passe tel quel à `HydrationInput` (fin du `EngineSweatProfile.valueOf(it.name)` de `SessionCalculator`) ; écrans Profil et Accueil importent l'énumération du moteur.
- `:engine` : KDoc de `SweatProfile` (seule énumération, stockée par le nom de l'entrée ; ne pas renommer). Aucune valeur ni `ENGINE_VERSION` modifiée.
- Formats inchangés : DataStore (clé `sweatProfile`, valeur = nom), `SessionEntity.inputsJson` (Room, nom sérialisé) et fichier 017 (`"sweatProfile": "HEAVY"`) ; mêmes noms `LIGHT`, `MEDIUM`, `HEAVY`. Aucune migration.

### Comment tester
- `./gradlew :data:testDebugUnitTest :app:testDebugUnitTest :engine:test`.
- Nouveaux tests : `SweatProfileCompatibilityTest` (app : `inputsJson` d'avant le 086 relu et réécrit à l'identique, profil transmis au moteur, noms des entrées figés), `ProfileRepositoryTest` « sweat profile stored before 086 is read back unchanged » (DataStore), `BackupFormatTest` « sweat profile is exported by name and read back unchanged » (export 017).
- Manuel : appli déjà installée avec un profil « Fort » puis mise à jour ⇒ le profil reste « Fort », les séances enregistrées s'ouvrent avec la même hydratation, un export ancien se réimporte.

### Hypothèses
- Room ne stocke le profil que dans `inputsJson` (aucune colonne dédiée) : aucune migration de schéma.

### Tests modifiés
- Imports seulement (`app.fuel.data.model.SweatProfile` → `app.fuel.engine.SweatProfile`) dans les tests `:app` et `:data` existants ; aucun test retiré.

### Libellés
- Aucun nouveau texte.

## Revue + QA (02/12/2026)
**Verdict : vert, prêt à fusionner.** Détail : `docs/tests.md` §79.

### Revue
- Périmètre respecté : `:data`, `SessionCalculator`, imports des écrans Profil / Accueil, KDoc du moteur ; aucun écran ni texte modifié, aucune valeur moteur ni `ENGINE_VERSION` touchée (pas de `SOURCES.md` à mettre à jour).
- CA1 : seule `enum class SweatProfile` restante dans `:engine` ; `:data` l'utilise (dépendance `api` déjà en place, comme `IntensityLevel`).
- CA2 : plus de `valueOf(name)` ni d'alias `EngineSweatProfile`.
- CA3 : formats inchangés. Les deux énumérations avaient les mêmes entrées, aucune n'avait `@SerialName` : kotlinx.serialization écrit toujours le nom de l'entrée (Room `inputsJson`, export 017), DataStore passe par `name` / `enumOrNull` (repli MEDIUM inchangé). Hypothèse « pas de colonne Room dédiée » confirmée (profil seulement dans `inputsJson`).
- Tests modifiés : imports seulement, aucun retiré.
- Remarque mineure (sans suite) : la KDoc supprimée de `:data` citait PRO-1 CA3 et le défaut MEDIUM ; l'information reste dans `UserProfile` et `BackupProfile` (défaut MEDIUM).

### QA (ajouts)
- `SweatProfileQaTest` (app) : `inputsJson` complet d'avant le 086 relu puis réécrit octet pour octet (LIGHT / MEDIUM / HEAVY / `null`) ; séance relue ⇒ hydratation identique à une saisie neuve.
- `SweatProfileBackupQaTest` (data) : vrai export du 017 (profil HEAVY) relu HEAVY.
- `ProfileRepositoryTest` : valeur DataStore inconnue, vide ou en minuscules ⇒ MEDIUM sans plantage.
- Suite complète verte (app 1883, data 168, engine 439, network 82 ; 0 échec).

### Bugs
Aucun (BUG-164 et BUG-165 non utilisés).

### À vérifier sur le S25
Mise à jour par-dessus une version installée avec un profil « Fort » : profil conservé, séances enregistrées identiques, ancien export réimportable.
