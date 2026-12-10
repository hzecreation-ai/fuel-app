# BUG-212 — Accueil : un triathlon prévu s'annonce « tu roules 2 h 45 » et le calendrier montre l'icône du vélo

- **Statut** : **corrigé et vérifié** (10/12/2026 ; correction du développeur sur la branche du 085-d1, contre-vérification QA verte)
- **Gravité** : mineure — **latente** : aucun triathlon ne peut être créé en production avant le 085-d4 (pas de tuile). À corriger **avant le 085-d4** (CA de la maquette § 5 : « jamais l'icône ni le mot Vélo pour un triathlon »).
- **Lié à** : 085-d1 (libellé et icône d'un triathlon), maquette `docs/design/085-triathlon.md` § 5 (texte `home_headline_triathlon`)

## Constat
Le 085-d1 remplace le sport par « Triathlon · M » et l'icône du vélo par `ic_sport_triathlon` dans l'historique, la carte héros et les lignes « à venir ». Deux endroits de l'accueil lisent encore `session.sport` (= `CYCLING` pour une séance `MULTISPORT`, ADR 014 § 1) :
- **Phrase d'accueil** : `HomeHeadlineModel.appCandidate` prend `verb = HeadlineVerb.of(session.sport)` → `RIDE` → `home_headline_ride` « tu roules %1$s. ».
- **Calendrier** : `HomeAgendaModel` (`WeekRow.sport()` → `planned.session.sport` / `session.sport`) puis `HomeSessionsSection.calendarDays` → `day.sport.iconRes()` : icône du vélo sur le jour du triathlon.

## Étapes
1. Enregistrer un triathlon M (par les tests : `NewSessionViewModel.selectTriathlon()`, format M, Calculer, Enregistrer) prévu demain 08:00.
2. Ouvrir l'accueil.

## Attendu
« Demain à 08:00, tu fais un triathlon de 2 h 45. » (maquette § 5, `home_headline_triathlon` : « tu fais un triathlon de %1$s. ») ; jour du calendrier avec l'icône triathlon.

## Obtenu
« Demain à 08:00, tu roules 2 h 45. » ; jour du calendrier avec l'icône du vélo.

## Piste
Un verbe `TRIATHLON` (ou un libellé de séance) choisi d'après `session.format` dans `HomeHeadlineModel.appCandidate` et `WeekRow.sport()` / l'icône du calendrier (`SessionEntity.iconRes()` existe déjà dans `app.fuel.ui`). Test JVM sur `HomeHeadlineModel` et `HomeAgendaModel` avec une séance `MULTISPORT`.

## Correction (développeur, 10/12/2026)
- Verbe `HeadlineVerb.TRIATHLON` choisi d'après `session.format` (`SessionEntity.headlineVerb()`, `app.fuel.ui`) pour la phrase d'accueil (séance prévue et séance en cours) : « tu fais un triathlon de %1$s. » (`home_headline_triathlon`, maquette § 5), « tu fais un triathlon. » sans durée, « tu fais un triathlon depuis %1$s. » (jamais affiché avant le 085-e).
- Calendrier : `AgendaDay.triathlon` (séance retenue `MULTISPORT`) ⇒ icône `ic_sport_triathlon` dans `HomeSessionsSection.calendarDays`.
- Test : `TriathlonHomeTest` (phrase, verbe d'un vélo simple inchangé, jour du calendrier).

## Revue + QA (10/12/2026, qa) — verdict : **vert**
- `SessionEntity.headlineVerb()` donne `TRIATHLON` pour une séance `MULTISPORT`. Il est lu pour une séance prévue et pour une séance en cours (« tu fais un triathlon de %1$s. », « … depuis %1$s. »). Le vélo simple garde « tu roules ».
- Calendrier : `AgendaDay.triathlon` choisit l'icône `ic_sport_triathlon` pour une séance de l'appli et pour une séance faite ; une séance Intervals.icu n'est jamais un triathlon.
- Tests : `TriathlonHomeTest` (phrase d'accueil et jour du calendrier, avec le témoin vélo). La suite complète passe.
