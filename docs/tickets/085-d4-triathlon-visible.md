# Ticket 085-d4 — Triathlon visible

- **Statut** : Revue + QA verte
- **Taille** : S
- **Dépendances** : 085-d1, 085-d2, 085-d3, **085-f** (sans l'export des segments, un triathlon restauré serait cassé : architecte § 8, risque 1), **123** (perte de poids attendue cumulée sur le triathlon : bloquant, décision du porteur du 10/12/2026), **124** (marge d'eau de 2 % partagée sur tout le triathlon, moteur v12 : bloquant, décision du porteur du 10/12/2026)
- **Parent** : 085-d (découpage de l'architecte, `docs/revues/2026-12-10-085d-architecte.md` § 8)
- **Sources** : maquette `docs/design/085-triathlon.md` § 1.1 et « Décisions du porteur (10/12/2026) » n° 1 ; revue du PO § 3 et § 4.

## Objectif
Rendre le triathlon accessible : la tuile « Triathlon » est la seule porte d'entrée, ajoutée en dernier. Fusionné après 085-f ; pas d'installation sur le S25 entre d1 et d4 si un état intermédiaire montre des trous (note de PR, comme 084-h).

## Critères d'acceptation
- [ ] Choix « Triathlon » dans la création de séance (CA 2 de la fiche 085-d) : le groupe Sport garde ses 4 tuiles inchangées (libellés, tailles, ordre) et reçoit une tuile pleine largeur « Triathlon » (64 dp, icône triathlon, sous-titre « Natation, vélo, course ») ; choisir « Triathlon » désélectionne le sport simple et inversement.
- [ ] À 200 % sur 360 dp : sport en 3 rangées, options de format sur 2 rangées, compteur de transition sous le titre de la ligne ; aucun mot coupé.
- [ ] En modification, les tuiles de l'autre forme sont désactivées avec l'aide « Pour passer d'un triathlon à une séance simple, crée une nouvelle séance. » / « Pour faire un triathlon, crée une nouvelle séance. ».
- [ ] « Triathlon » n'est pas proposé comme sport principal du profil (premier lancement, Réglages › Profil) (CA 5 de la fiche 085-d).
- [ ] Test UI du parcours complet de la maquette : saisie → résultat → enregistrement → ravito → horaires → historique.
- [ ] Relecture finale des textes (tutoiement, aucun « Ironman » ni « 70.3 », aucun texte sur le froid ni l'accompagnateur).
- [ ] Parcours d'une séance simple inchangé (tests UI existants verts).
- [ ] Fiche Play Store : paragraphe « TRIATHLON » proposé par le PO (revue du 10/12, § 3), sans dose ni marque, sans rappel pendant avant le 085-e (ticket du chef de projet, à la livraison).

## Exigences du PO (revue des points du 085-d1, point 5 — `docs/revues/2026-12-10-085d1-po-points.md`)
Le choix d'un sport dans une saisie de triathlon **non enregistrée** la fait redevenir une séance simple (possible pour l'utilisateur à partir de ce ticket) :
- [ ] Revenir sur « Triathlon » dans la même saisie restitue ce qui avait été saisi (format, durées, distances, transitions, intensités) ; **à défaut**, dialogue de confirmation avant de quitter le triathlon si une de ses valeurs a été saisie ou modifiée (même règle que le changement de format).
- [ ] Aucun résultat de triathlon ne reste affiché ni enregistrable après le passage en séance simple (test).

## Réalisation (développeur, 11/12/2026)
**Fait**
- `ChoiceGroup` (`ui/components`) : option `wide` (+ `wideSubtitle`) en layout `Tiles` : tuile pleine largeur de 64 dp en dernière rangée, même groupe connecté (les tuiles du haut perdent leurs coins bas extérieurs), icône et libellé à gauche, sous-titre `bodySmall` secondaire à droite, dessous en grande police (`FlowRow`, aucun mot coupé) ; sémantique bouton radio comme les autres options ; ≥ 48 dp. Sans `wide`, rendu inchangé.
- `NewSessionScreens` : le groupe Sport est toujours affiché (séance simple et triathlon) ; tuile « Triathlon » (`ic_sport_triathlon`, « Natation, vélo, course ») qui appelle `selectTriathlon()` ; choisir un sport quitte le triathlon (`selectSport` → `leave`). Tuiles de l'autre forme désactivées en modification **et** une fois la séance enregistrée (mêmes règles que `enter`/`leave`), avec l'aide de la maquette. Pas de lieu de nage pour un triathlon.
- Exigence du PO (point 5) : **restitution** retenue (pas de dialogue) — `leave` met la saisie de côté (`NewSessionUiState.parkedTriathlon`, gardée dans le `SavedStateHandle`), `enter` la restitue (marquée modifiée), sans le résultat : il faut recalculer. La durée du formulaire simple est vidée en quittant le triathlon.
- Verrous « invisible » retirés : commentaires « aucune tuile avant le 085-d4 » (`TriathlonController`, `NewSessionViewModel`) et test `a single session form has no Triathlon tile (085-d4)` remplacé par les tests de la tuile. Le profil n'a pas la tuile (il liste `Sport.entries`, sans triathlon).
- Textes ajoutés : `session_triathlon_locked_to_single`, `session_triathlon_locked_to_multi` (tutoiement, sans marque).

**Comment tester** : « + » → tuile « Triathlon » sous les 4 sports → format M → Calculer → Enregistrer → Composer le ravito → Horaires. Choisir « Course à pied » puis revenir sur « Triathlon » : la saisie revient, le résultat non. Modifier une séance simple ou un triathlon enregistré : tuiles de l'autre forme grisées avec l'aide. À 200 % : 3 rangées, sous-titre sous « Triathlon ». Tests : `docs/tests.md` § 146.

**Reste / suites**
- Fiche Play Store (paragraphe « TRIATHLON ») : chef de projet, à la livraison (CA du ticket) ; site et politique de confidentialité non touchés (le ticket ne le demande pas).
- Le test de parcours s'arrête aux horaires ; l'historique d'un triathlon est couvert par les tests du 085-f, pas chaîné dans ce parcours.
- Compteur de transition sous le titre à 200 % : rendu du 085-d1, non retouché ici.

## Revue + QA (11/12/2026)
**Verdict : vert.** Revue du diff du commit ca6c946 (fiche et code), sans exploration large.

- Tuile « Triathlon » : `SportSection` → `onTriathlon()` → `selectTriathlon()` → `TriathlonController.enter()` ; choisir un sport passe par `selectSport` → `leave()`. OK.
- `ChoiceGroup` : `wide` et `wideSubtitle` valent `null` par défaut ; sans eux, `TileGrid` mesure toutes les options comme avant (`hasWide = false`) et `optionShape` garde ses coins (`openBottom = false`). Rendu inchangé. OK.
- Aucun « Ironman » ni « 70.3 » dans le diff ni dans `res/` ; textes ajoutés au tutoiement. OK.
- Cibles : la tuile large fait au moins 64 dp (`heightIn(min = fabHeight)`), sémantique bouton radio (`selectable`, `Role.RadioButton`), libellé « Triathlon » lisible par les tests ; icône décorative (`contentDescription = null`, le libellé suffit). OK.
- Verrous « aucune tuile avant le 085-d4 » retirés (commentaires et ancien test) ; la séance simple reste couverte par les tests existants, tous verts. OK.
- Exigence du PO (point 5) : **restitution** de la saisie retenue à la place du dialogue de confirmation. C'est une **décision du chef de projet**, validée comme telle. Tests : restitution, survie à la mort du processus, aucun résultat affiché ni enregistrable après le passage en séance simple.
- Non vérifié ici : le rendu à 200 % sur un vrai appareil (seulement le test Robolectric) ; le parcours de test s'arrête aux horaires (l'historique d'un triathlon est couvert par le 085-f) ; la fiche Play Store est à faire par le chef de projet à la livraison.

**Contre-épreuve** : la tuile n'appelle plus `onTriathlon()` → `TriathlonVisibleJourneyTest` (parcours) et `TriathlonScreensTest` (« 4 tiles and a full width Triathlon tile ») échouent (2 sur 24) ; modification annulée.

**Suite complète** (JDK 21 d'Android Studio, `--rerun-tasks`) : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :engine:check :network:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL, 185 tâches exécutées ; `:app` : 2734 tests, 0 échec, 201 ignorés. Release non relancée (faite par le développeur).
