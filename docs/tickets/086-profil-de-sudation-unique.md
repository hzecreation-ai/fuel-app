# Ticket 086 — Un seul profil de sudation (plantage latent)

- **Statut** : en revue — issu de la revue de conception (02/12/2026)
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
