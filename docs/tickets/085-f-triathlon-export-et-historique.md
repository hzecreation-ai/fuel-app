# Ticket 085-f — Triathlon : export et historique

- **Statut** : En revue
- **Taille** : M (élargi le 10/12/2026 : revue de l'architecte du 085-d, `docs/revues/2026-12-10-085d-architecte.md` § 6 à § 8)
- **Dépendances** : 085-b ; 085-d3 (colonnes de la base 11). **Préalable du 085-d4** (triathlon visible) : sans lui, un triathlon sauvegardé puis restauré reviendrait en séance simple cassée.
- **Parent** : 085 (ADR 014 § 5), 017 (export)

## Objectif
Sauvegarder et restaurer les séances multisport ; les reconnaître dans l'historique et les filtrer.

## Critères d'acceptation
- [x] `BACKUP_FORMAT_VERSION` reste 2 (décision du porteur du 09/12/2026, remplace le format 3 du 07/12) ; `schemaVersion` celui de la base (11 après le 085-d3). Ajouts facultatifs : `format` et `segments` de la séance, `segmentPosition` des produits emportés et des prises ; jamais écrits pour une séance simple (`EncodeDefault.NEVER`, comme les champs de natation du 084-d) : l'export d'une séance simple est identique à celui du schéma 9.
- [x] Import d'un fichier sans ces champs (formats 1 et 2, schémas ≤ 9) : `format = SINGLE`, aucun segment (tests sur fichiers de référence).
- [x] Champs exportés et importés : `format` de la séance ; `segments` (position, `kind`, sport, durée, `distanceKm`, `elevationGainM`, intensité, `startedAt`, et les colonnes facultatives de la base 11 `intakeIntervalMin`, `hydrationRhythmMin`) ; `segmentPosition` des produits emportés (`session_item`) et des prises (`scheduled_intake`).
- [x] Import : invariant `SessionSegmentEntity.isConsistent()` et ordre fixe (positions 0 / 2 / 4 = natation / vélo / course, 1 / 3 = transitions ; `session.sport` = sport du vélo ; tout `segmentPosition` désigne un segment sportif existant) ; une séance `MULTISPORT` sans ses 5 segments est refusée ; fichier refusé sinon.
- [x] Aller-retour export / import d'une séance multisport : segments (distances comprises), ordre, `startedAt`, intervalles par segment, `segmentPosition`, `inputsJson` et `calcDetailsJson` (`MultisportDetailsSnapshot`) identiques ; rouverte, la séance redonne la même saisie et le même résultat.
- [x] Un fichier de schéma 10 est refusé proprement par une appli de schéma 9 (comportement actuel) : testé par `decode(texte, supportedSchemaVersion = 9)` → `FUTURE_VERSION`.
- [x] Historique : une séance multisport est signalée comme triathlon avec sa durée totale (icône et ligne « Triathlon · M · 2 h 45 » faites au 085-d1).
- [x] Filtre par sport de l'historique : option « Triathlon » dès qu'une séance triathlon existe (`history_filter_triathlon`) ; filtre sur `session.format` : un triathlon n'apparaît **pas** sous « Vélo » (même si `session.sport` = vélo) ; `HistoryFilters` et requête DAO testés.

## Réalisation (10/12/2026, développeur)

- **Format** : `BACKUP_FORMAT_VERSION` = 2, `schemaVersion` = 11. Ajouts facultatifs (`EncodeDefault.NEVER`) : `format` et `segments` (`BackupSegment` : position, `kind`, sport, durée, `distanceKm`, `elevationGainM`, intensité, `startedAt`, `intakeIntervalMin`, `hydrationRhythmMin` ; l'`id` du segment n'est pas exporté, redonné à l'import) sur la séance, `segmentPosition` sur les produits emportés et les prises. Séance simple : export identique au schéma 9 (testé).
- **Import** (`BackupCodec.hasConsistentSegments`) : séance simple sans segment ni `segmentPosition` ; `MULTISPORT` = exactement les 5 positions de `MultisportLeg` (sport et `kind` de chaque position, `isConsistent()`), `session.sport` = vélo ; `segmentPosition` d'un produit ou d'une prise = un segment sportif de sa séance (`null` toléré). Plausibilité : durée ≥ 0 (transition) ou > 0 (sport), distance et dénivelé ≥ 0, intervalle et rythme > 0. Sinon fichier refusé (`INVALID`).
- **Base** : `DatabaseContent.segments`, `BackupDao` lit, vide et insère `session_segment` dans la transaction.
- **Historique** : `HistoryFilters.triathlon` ; requête `observeHistory(sport, fromMs, nowMs, format)` : un sport ⇒ `format = SINGLE` (un triathlon n'apparaît pas sous « Vélo »), « Triathlon » ⇒ `MULTISPORT`. Option `history_filter_triathlon` en fin de rangée dès qu'un triathlon existe (`observeHasMultisport`) ou si le filtre est déjà choisi (état sauvegardé). Icône et ligne « Triathlon · M · 2 h 45 » : déjà faites au 085-d1, non retouchées.
- **Politique de confidentialité** : inchangée. Rien ne sort de l'appareil sans action de l'utilisateur ; les segments sont des données de séance de même nature que celles déjà exportées.
- Triathlon toujours invisible à la création (tuile = 085-d4) : l'option du filtre n'apparaît qu'avec un triathlon enregistré.

### Comment tester
- `:data:testDebugUnitTest --tests app.fuel.data.backup.TriathlonBackupTest` (aller-retour codec et Room, séance simple sans nouvelle clé, fichier de référence du format 1 et schéma 9, schéma 10 refusé par une appli de schéma 9, refus des incohérences, filtre de l'historique sur la base) ; `:app:testDebugUnitTest --tests app.fuel.feature.history.HistoryTriathlonFilterTest`.
- `docs/tests.md` § 144.

### Points à trancher
- `segmentPosition` `null` toléré sur un produit ou une prise d'un triathlon (fichier retouché, ou plan sans segment) : accepté, à confirmer par l'architecte.
- L'option « Triathlon » apparaît dès qu'un triathlon existe, même hors de la période choisie.
