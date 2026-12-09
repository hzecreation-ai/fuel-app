# BUG-208 — Historique d'une séance de natation : statuts « Non confirmé » / « Pas démarrée » et conseils « Après » absents

- **Statut** : corrigé (09/12/2026, dans le 084-g, corrections après revue ; à vérifier par la QA)
- **Gravité** : mineure — vocabulaire de contrôle contraire au principe « l'appli prescrit » et à la maquette ; **latente** (natation masquée, D6)
- **Lié à** : 084-g (CA9, point 7), maquette `docs/design/084-natation.md` § 5 (« Fin et historique », « Séance sans prise »)

## Constat (lecture du code, non reproduit à l'écran : natation masquée)
1. **« Non confirmé » sur chaque arrêt** : à la fin d'une séance, `LiveSessionController.finish` appelle `sessions.markMissed` (`SessionDao.markMissed` : `PENDING`/`FIRED` → `MISSED`) pour tous les sports. Une natation terminée a donc tous ses arrêts `MISSED`, et la fiche de l'historique (`HistoryScreens.IntakeRow`, sous-titre `intake.status.labelRes()`) affiche « Non confirmé » sous chaque arrêt. Le développeur pensait voir « en attente » (« Prévu »).
2. **« Pas démarrée »** : une séance sans prise (piscine) n'a pas de « Démarrer » ; une fois passée, elle reste `PLANNED` et l'historique la classe `RecordKind.NOT_STARTED` (« Pas démarrée », bloc « Séance prévue, jamais démarrée dans l'appli. Faite quand même ? Enregistre-la, puis coche les prises faites. »). La maquette : « après l'heure de fin, la séance passe en historique comme les autres (sans statut « Pas démarrée » : rien n'était à démarrer) ».
3. **Conseils « Après »** : la maquette demande que la fiche montre « le plan prévu (ou « Rien à prendre pendant ») et les conseils « Après » » ; la fiche n'affiche pas de conseils.

## Attendu
Pour un sport sans rappel (`Sport.remindersDuringEffort` faux) : arrêts sans statut de suivi (heure + contenu, ou « Prévu ») ; séance sans prise passée classée comme faite (ou statut neutre), sans « coche les prises faites » ; conseils « Après » visibles.

## Piste de correction (développeur)
- `app/src/main/kotlin/app/fuel/feature/history/HistoryScreens.kt` `IntakeRow` : sous-titre neutre quand `!record.tracksIntakes` (ou ne pas appeler `markMissed` dans `LiveSessionController.finish` pour ce sport — préférer l'affichage, la donnée reste cohérente avec les autres sports).
- `HistoryModel` (classement `NOT_STARTED`) : règle pour une séance `nothingDuring` passée — à trancher par le PO / designer (statut, et action « Enregistrer » sans « coche les prises »).
- Conseils « Après » : lire `SavedSessionIntakes.outlook(session).advice.after` dans la fiche.
- Tests : `SwimmingRecordTest` avec des prises `MISSED` (aucun « Non confirmé »), séance de piscine passée.

## Corrections après revue (développeur, 09/12/2026)
- `LiveSessionController.finish` : `markMissed` seulement si `session.sport.remindersDuringEffort` (vélo, course, trail inchangés : `LiveSessionControllerQaTest` vert sans modification).
- Fiche : sous-titre de statut retiré quand `!record.tracksIntakes` ; section « Après » (`RecordAfterAdvice.rows`, conseils du calcul refait via `SavedSessionIntakes.outlook`, qui rend aussi la récupération CAL-3) ; rien sans conseil « après » du moteur.
- Séance prévue passée d'un sport sans rappel : `HistoryModel.kindOf` ⇒ `DONE` (« Terminée »), donc ni « Pas démarrée » ni « coche les prises faites » ; ligne passée de « Mes séances » : pastille « Terminée ». Choix du développeur, à confirmer par le PO / designer (la maquette dit « passe en historique comme les autres »).
Tests : `SwimmingRecordTest` (piscine passée, vélo et course « Pas démarrée », lignes « Après », fiche d'une piscine enregistrée), `SwimmingRemindersTest` (fin de natation sans `MISSED`) ; contre-épreuves (`markMissed` et `kindOf` sans condition) rouges. Captures : `084-g-historique-natation-terminee-*.png`, `084-g-historique-piscine-passee-*.png`.
