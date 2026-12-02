# BUG-129 — Frise de la séance : la perle « en cours » est recouverte par la perle suivante sur un plan serré

- **Statut** : corrigé en revue + QA du ticket 068 (PR #87), 02/12/2026
- **Gravité** : mineure (la prise à prendre se lit mal sur la frise ; la carte ambre reste juste)
- **Lié à** : ticket 068 (`feature/live/WavyTimeline.kt`), BUG-130

## Étapes
1. Ultra de 16 h, une prise toutes les 15 min (64 prises), 30 répondues, à 7:35 de course.
2. Ouvrir la séance en cours (360 dp).

## Attendu
La perle « en cours » (ambre plein, 20 dp) est entière, au-dessus des autres.

## Obtenu
Les perles sont dessinées dans l'ordre des horaires : l'anneau « à venir » suivant (fond noir + anneau ambre, 16 dp), à environ 5 dp, recouvre la moitié droite de la perle en cours. Pixel mesuré à 6 dp à droite de son centre : `ff000000` (fond) au lieu de l'ambre `tertiary`.

## Correction
Perles « en cours » dessinées en dernier (`partition` sur `PearlKind.CURRENT`). Test : `WavyTimelineQaTest` « ultra of 16 h… current pearl drawn on top » (rouge avant, vert après).
