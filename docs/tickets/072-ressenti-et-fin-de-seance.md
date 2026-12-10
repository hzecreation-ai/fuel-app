# Ticket 072 — Séance terminée et ressenti (J)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : S/M
- **Dépendances** : 058, 059
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §2 (`FeelingScale`), §3.10 ; tickets 016, 034, 042 ; HIS-2
- **Parallélisme** : en même temps que 071 (ce ticket possède `FeedbackScreen.kt` et `FeedbackScales.kt` ; `FeelingViews.kt` appartient à 071) et que les autres écrans.

## Objectif
Après la séance, retour au thème de l'appli : résumé en trois jauges « réalisé sur prévu », une question par bloc, et la paire « Plus tard » + « Enregistrer le ressenti ».

## Périmètre
- `FeedbackScreen.kt` : résumé en trois `ShapeGauge` (fin de séance seulement) ; une question par bloc ; symptômes et commentaire en composants du kit ; paire « Plus tard » + « Enregistrer le ressenti » en `FloatingBottomAction`.
- `FeedbackScales.kt` : `FeelingScale` (dans `feature/history/`) : 3 à 5 choix, pictogramme + mot, choisi = tonal + contour citron ; pictogrammes du 034 / 042 redessinés au trait de 2 dp (dessins originaux).

## Critères d'acceptation
- [ ] CA1 : faisable en moins de 30 s : 3 appuis + « Enregistrer » (test Compose qui compte les actions).
- [ ] CA2 : chaque choix = pictogramme + mot, cible ≥ 56 dp ; choix sélectionné repérable sans la couleur (contour).
- [ ] CA3 : « Plus tard » ne perd rien (séance déjà terminée, ressenti à noter depuis l'historique) ; modifications non enregistrées protégées au retour.
- [ ] CA4 : à 200 %, les choix s'empilent en colonne, aucun mot coupé.

## Tests existants impactés
`FeedbackScalesTest`, `FeedbackScalesQaTest`, `FeedbackLabelsWrapQaTest`, tests du ressenti dans `HistoryScreensTest` : textes et descriptions conservés.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : fin de séance, ressenti depuis l'historique → `docs/captures/072-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026)
Branche `feature/072-ressenti-et-fin-de-seance` (partie de `integration/024-vague1`). Comprend aussi la partie « Ressenti » de BUG-112.

### Fait
- `FeedbackScales.kt` : composant `FeelingScale` (une question dans son bloc `surfaceContainer`, coins 24 dp) : 3 à 5 choix pictogramme + mot, rôle « bouton radio », lus « Effort : Difficile ». Choix sélectionné : conteneur tonal, **contour de 2 dp** couleur d'action (citron en sombre, encre en clair) et mot en gras ; les autres sont sans contour (`surfaceContainerHigh`). Choix ≥ 56 dp. `TileLayout` déplacé ici (même nom, mêmes règles BUG-050) avec `stacks(fontScale)` : au-delà de 130 %, colonne d'office (CA4).
- `FeedbackScreen.kt` : `SubScreen(floatingAction)` avec `ActionPair` flottante « Plus tard » (ou « Annuler » depuis la fiche) + « Enregistrer le ressenti » (chargement pendant l'écriture) ; rappel « Réponds aux 3 questions… » au-dessus de la paire. Résumé de fin de séance : nom, durée, prises « Pris », puis **trois `ShapeGauge`** « réalisé sur prévu » calculées par `RecordComparisonModel` (même tolérance, mêmes phrases et même lecture que la fiche du 071) ; sans plan : « Glucides : x g ». Une question par bloc ; symptômes dans un bloc, en bascules pilule (tonal + contour 2 dp + coche, rôle « case à cocher », ≥ 48 dp) ; note libre en `FuelTextField` (multiligne, compteur en aide).
- Pictogrammes `ic_feeling_*.xml` : trait uniforme 1,5 sur 24, soit **2 dp à la taille affichée (32 dp)** (avant : 1,2 à 1,6) ; dents serrées de « Difficile » redessinées (rectangle plus haut, un seul trait médian) pour rester lisibles à ce trait. Dessins originaux conservés.
- BUG-112 (Ressenti) : confirmation seulement si `FeedbackUi.hasUnsavedChanges`, sur la flèche, le retour système (`BackHandler`), « Plus tard » et « Annuler » ; boîte « Quitter sans enregistrer le ressenti ? — Ce que tu as noté sera perdu. », boutons « Quitter » / « Annuler » **tous deux en bouton texte** (l'action destructrice n'est pas mise en avant) ; état `rememberSaveable`. Textes dans `res/values/strings_feedback.xml`. Branché dans `FeedbackContent` (mon fichier) : `HistoryRoutes.kt` (071) n'est pas touché.

### Tests
- Nouveau `FeedbackJScreenTest` (vrai `FeedbackRoute` + Room) : CA1 (4 appuis comptés, « Enregistrer » visible sans défiler), CA2 (seul le choix sélectionné porte le contour), CA4 (3 questions en colonne à 200 %, choix ≥ 56 dp), BUG-112 CA6 (sans saisie : sortie directe ; flèche : boîte, « Annuler » garde la saisie, « Quitter » n'écrit rien ; modification d'un ressenti enregistré + retour système : base inchangée), CA7 (« Plus tard » sans / avec saisie), CA8 (boîte et saisie restaurées, `StateRestorationTester`).
- `FeedbackScalesTest` : nouveau cas `stacks` / `columnsFor(fontScale)`.
- Nouveau `FeedbackJCaptureTest` (captures, ignoré sans `FUEL_CAPTURES_DIR`).
- Tests modifiés (aucun retiré) :
  - `HistoryScreensTest` « after the session… » : la ligne « Glucides : 65 g sur 90 g prévus » et « dont ~40 g estimé » sont remplacées par la jauge ; le test vérifie maintenant la description de la jauge (« Glucides : 65 g réalisés sur 90 g prévus », « dont ≈ 40 g estimés »).
  - `FeedbackScalesQaTest` « later leaves without saving… » et `HistoryQaScreensTest` « system back on the feedback form… » : une réponse étant donnée, ils passent désormais par la boîte (« Quitter ») — comportement voulu par BUG-112.

### Libellés
**Libellé renommé (BUG-133, 02/12/2026)** : `feedback_cancel` « Annuler » → « Quitter » (bouton de l'écran ouvert depuis la fiche) ; `FeedbackJQaTest` suit la ressource et vérifie le nouveau texte. Autres libellés inchangés (`feedback_save`, `feedback_later`, `feedback_missing`, descriptions « Effort : … » conservés). `feedback_summary_carbs` et `record_estimated` ne s'affichent plus en fin de séance quand il y a un plan (remplacés par les jauges) ; `feedback_summary_carbs` reste utilisé hors jauges.

### Captures
`docs/captures/072-{avant,apres}-{fin-de-seance,fin-de-seance-rempli,depuis-historique}-{100,200}-{clair,sombre}.png` (360 dp, rendu natif). La boîte de confirmation (fenêtre à part) n'est pas capturée.

### Comment tester
1. `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.history.*"`.
2. Sur téléphone : terminer une séance → écran « Séance terminée » : 3 jauges, 3 appuis + « Enregistrer le ressenti ». Répondre à une question puis flèche / geste retour / « Plus tard » ⇒ boîte ; « Annuler » garde la saisie, « Quitter » sort, la séance reste terminée. Sans réponse ⇒ sortie directe. Depuis la fiche : « Noter / Modifier le ressenti », même protection. Police à 200 % : choix en colonne.

### Hypothèses et points à signaler
- **Écart signalé (QA du 069)** : dans la boîte « Quitter sans enregistrer ? » des horaires (`ScheduleScreens.kt`, ticket 069/070), « Quitter » est en `Danger` et « Annuler » en texte, contraire à BUG-112 (« l'action destructrice n'est pas mise en avant »). Non corrigé ici (fichier hors périmètre) ; la boîte du ressenti suit BUG-112 (deux boutons texte).
- « Quitter » (ressenti ouvert depuis la fiche, « Annuler » avant BUG-133) passe par la même boîte que « Plus tard » quand il y a une saisie (il jette la saisie lui aussi).
- Le kit n'a pas de choix multiple (`ChoiceGroup` est à choix unique) : les symptômes sont des bascules locales au style du `ChoiceGroup` (tonal + coche + contour). Si d'autres écrans en ont besoin, à remonter dans le kit.
- La jauge du résumé reprend la logique d'affichage de la jauge de la fiche (071, privée dans `HistoryScreens.kt`) : duplication d'environ 60 lignes, à factoriser dans un fichier commun après fusion (hors périmètre ici).
- Trait de 2 dp compris « à la taille affichée » (32 dp, `FEELING_ICON_SIZE` du 071) : 1,5 sur la grille de 24.
- Accord du porteur et test sur le S25 (dont BUG-112 CA10) : à faire.

## Revue + QA (02/12/2026)
Tête relue : `f41f7a7` (comparée à `origin/develop`). Détail des cas : `docs/tests.md` §65.

**Verdict : favorable**, sous réserve du test sur le S25 et de l'accord du porteur (CA10 de BUG-112 compris).

- CA1 à CA4 : OK (tests du développeur relus, cas ajoutés dans `FeedbackJQaTest`). 200 % sur 360 dp en rendu natif : aucun mot coupé ni texte rogné sur l'écran le plus chargé ni dans la boîte.
- BUG-112, partie « Ressenti » (CA6 à CA9) : OK. Boîte seulement s'il y a une saisie ; flèche, retour système, « Plus tard » et « Annuler » ; retour système sans saisie non intercepté ; mort du processus (nouveau ViewModel) : boîte et saisie restaurées ; textes exacts ; deux boutons texte de même poids (rendu vérifié), ≥ 48 dp.
- Jauges de fin de séance : `RecordComparisonModel`, mêmes phrases que la fiche, aucun jugement (prescrire, pas contrôler). **Duplication levée en QA** : les jauges de la fiche (071) et du résumé (072) sont désormais dans `feature/history/RecordGauges.kt` (`RecordGaugesRow`, `RecordNutrientGauge`, `gapTexts`, `unitOf`), déplacement sans changement de rendu ni de lecture (suite complète verte).
- Pictogrammes : trait uniforme de 1,5 sur 24 (2 dp à 32 dp), dessins originaux. Contrastes AA clair et sombre vérifiés.
- Code : rien hors périmètre (ViewModel, modèle, routes inchangés) ; aucune valeur visuelle en dur ajoutée ; `TileLayout` déplacé tel quel.
- **BUG-133** (mineur) — **corrigé** : bouton de l'écran renommé « Quitter » (décision du 02/12/2026) : depuis la fiche, « Annuler » puis, dans la boîte, un second « Annuler » qui veut dire « rester ». Proposition : renommer le bouton de l'écran en « Quitter » (la boîte reste celle de BUG-112).
- Écart connu, non refiché : boîte des horaires (`ScheduleScreens.kt`) avec « Quitter » en `Danger`.
- Suite complète : appli 1 512 tests (96 ignorés), données 158 (1 ignoré), moteur 439 ; spotlessCheck, lintDebug, assembleDebug verts.
