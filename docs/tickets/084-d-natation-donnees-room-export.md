# Ticket 084-d — Natation : séance enregistrée et exportée (base 8 → 9)

- **Statut** : à faire
- **Taille** : S
- **Agent** : developpeur, puis revue + QA
- **Dépendances** : 084-c
- **Parent** : [084](084-regles-metier-par-sport-natation.md) — décision D7 ; note technique (a), point 2

## Objectif
Enregistrer, relire, exporter et importer une séance de natation avec sa variante et ses conditions d'eau, pour que l'historique et la modification d'une séance n'aient pas à décoder `inputsJson`.

## Critères d'acceptation
- [ ] CA1 — `SessionEntity` gagne `waterVenue: WaterVenue?` (stocké par son nom ; convertisseur tolérant : nom inconnu ⇒ `null`, comme `ProductIcon`), `waterTempC: Double?`, `wetsuit: Boolean?`, `feedSupport: Boolean?` (`null` pour toute séance à terre). Base **8 → 9** par migration automatique ; schéma `9.json` exporté ; test de migration sur le schéma 8 : les séances existantes sont relues à l'identique, colonnes nouvelles à `null`.
- [ ] CA2 — `SessionCalculation.toSessionEntity(...)` (`SessionSnapshot.kt`) remplit ces colonnes depuis `SessionRequest` ; une séance de natation enregistrée puis relue (`SessionRepository`, `SessionTargets.of`) donne la même variante, les mêmes conditions d'eau et la même décision « prises pendant » (`RECALCULATED`).
- [ ] CA3 — **Export / import** : `BackupSession` gagne les quatre champs, **facultatifs** (absents = `null`) ; `BACKUP_FORMAT_VERSION` reste 2 (précédents 049 et 097) ; l'en-tête porte `schemaVersion = 9`. Tests : aller-retour d'une séance de piscine et d'une séance d'eau libre avec ravitaillement ; import d'un fichier du schéma 8 (sans les champs) ; profil dont `sports` contient `SWIMMING` exporté puis réimporté.
- [ ] CA4 — **Limite documentée** (note technique (a)) : test qui vérifie qu'un fichier de `schemaVersion` 9 présenté à un décodeur configuré pour le schéma 8 est refusé en `FUTURE_VERSION` avant la lecture des séances ; `docs/architecture.md` § 5.4 décrit la limite (versions antérieures : export plus récent refusé en bloc, « version plus récente »).
- [ ] CA5 — Aucun changement visible : la natation reste masquée (D6) ; vélo, course et trail : enregistrement, export et import identiques (tests existants verts sans changement de valeur attendue).
- [ ] CA6 — `./gradlew spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :network:testDebugUnitTest :app:assembleDebug` vert ; CI verte.

## Fichiers concernés
- `:data` : `db/entity/SessionEntity.kt`, `db/FuelDatabase.kt` (version 9, migration automatique 8 → 9), `db/Converters.kt`, `schemas/` (9.json), `backup/BackupFormat.kt`, tests de migration et d'export.
- `:app` : `domain/SessionSnapshot.kt` (remplissage des colonnes), éventuellement `domain/SessionEditing.kt` (relecture des champs pour la modification, 023).
- Documentation : `docs/architecture.md` § 5.2 (colonnes) et § 5.4 (limite), ligne d'historique.

## Hors périmètre
Formulaire (084-e) ; affichage (084-f, 084-j). Segments du triathlon (085-b, base 9 → 10).
