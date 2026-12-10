# Ticket 085-f — Triathlon : export et historique

- **Statut** : À faire
- **Taille** : M (élargi le 10/12/2026 : revue de l'architecte du 085-d, `docs/revues/2026-12-10-085d-architecte.md` § 6 à § 8)
- **Dépendances** : 085-b ; 085-d3 (colonnes de la base 11). **Préalable du 085-d4** (triathlon visible) : sans lui, un triathlon sauvegardé puis restauré reviendrait en séance simple cassée.
- **Parent** : 085 (ADR 014 § 5), 017 (export)

## Objectif
Sauvegarder et restaurer les séances multisport ; les reconnaître dans l'historique et les filtrer.

## Critères d'acceptation
- [ ] `BACKUP_FORMAT_VERSION` reste 2 (décision du porteur du 09/12/2026, remplace le format 3 du 07/12) ; `schemaVersion` celui de la base (11 après le 085-d3). Ajouts facultatifs : `format` et `segments` de la séance, `segmentPosition` des produits emportés et des prises ; jamais écrits pour une séance simple (`EncodeDefault.NEVER`, comme les champs de natation du 084-d) : l'export d'une séance simple est identique à celui du schéma 9.
- [ ] Import d'un fichier sans ces champs (formats 1 et 2, schémas ≤ 9) : `format = SINGLE`, aucun segment (tests sur fichiers de référence).
- [ ] Champs exportés et importés : `format` de la séance ; `segments` (position, `kind`, sport, durée, `distanceKm`, `elevationGainM`, intensité, `startedAt`, et les colonnes facultatives de la base 11 `intakeIntervalMin`, `hydrationRhythmMin`) ; `segmentPosition` des produits emportés (`session_item`) et des prises (`scheduled_intake`).
- [ ] Import : invariant `SessionSegmentEntity.isConsistent()` et ordre fixe (positions 0 / 2 / 4 = natation / vélo / course, 1 / 3 = transitions ; `session.sport` = sport du vélo ; tout `segmentPosition` désigne un segment sportif existant) ; une séance `MULTISPORT` sans ses 5 segments est refusée ; fichier refusé sinon.
- [ ] Aller-retour export / import d'une séance multisport : segments (distances comprises), ordre, `startedAt`, intervalles par segment, `segmentPosition`, `inputsJson` et `calcDetailsJson` (`MultisportDetailsSnapshot`) identiques ; rouverte, la séance redonne la même saisie et le même résultat.
- [ ] Un fichier de schéma 10 est refusé proprement par une appli de schéma 9 (comportement actuel) : testé par `decode(texte, supportedSchemaVersion = 9)` → `FUTURE_VERSION`.
- [ ] Historique : une séance multisport est signalée comme triathlon avec sa durée totale (icône et ligne « Triathlon · M · 2 h 45 » faites au 085-d1).
- [ ] Filtre par sport de l'historique : option « Triathlon » dès qu'une séance triathlon existe (`history_filter_triathlon`) ; filtre sur `session.format` : un triathlon n'apparaît **pas** sous « Vélo » (même si `session.sport` = vélo) ; `HistoryFilters` et requête DAO testés.
