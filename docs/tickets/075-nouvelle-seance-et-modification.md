# Ticket 075 — Nouvelle séance et modification d'une séance (J)

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : M/L
- **Dépendances** : 065 (le résultat sort de `NewSessionScreens.kt` dans son premier commit), 058, 060
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.3 ; planche 2 écran 1 ; tickets 010, 011, 023, BUG-018, BUG-019, BUG-033 ; CAL-1, CAL-2, HYD-2
- **Parallélisme** : en même temps que 076 (ce ticket possède `NewSessionScreens.kt` hors résultat, `WeatherSection.kt`, `SessionEditScreens.kt` ; 076 possède `IntervalsSection.kt` et `IntervalsPick.kt`) et que les autres écrans.

## Objectif
Le formulaire de J : raccourci Intervals.icu en première ligne, sport, jour et mode d'intensité en choix groupés, champs habillés, « Calculer » en bouton géant flottant. Même formulaire, pré-rempli, pour « Modifier la séance ».

## Périmètre
- `NewSessionScreens.kt` (formulaire) : `ChoiceGroup` pour le sport (citron plein), le jour (Aujourd'hui, Demain, date) et le mode d'intensité (IF, puissance, ressenti, type de séance) ; `FuelNumberField` (heure, durée en heures + minutes, distance et D+ en trail, IF…) ; aide sous le champ (« FTP du profil : 210 W ») ; « Calculer » en `FloatingBottomAction`.
- `WeatherSection.kt` : météo en bloc connecté ; chargement en ligne fantôme ; hors ligne → « Météo indisponible : saisis-la » (jaune) ; attribution Open-Meteo conservée.
- `SessionEditScreens.kt` : titre « Modifier la séance », paire « Supprimer » (`Danger`) + « Recalculer », dialogues de confirmation inchangés.

## Critères d'acceptation
- [ ] CA1 : aucun bouton radio brut ; les choix exposent l'état sélectionné (tests existants qui vérifient la sélection verts).
- [ ] CA2 : le champ actif reste visible au-dessus du clavier et du bouton flottant (BUG-018).
- [ ] CA3 : une erreur indique le champ par contour + icône + phrase.
- [ ] CA4 : à 200 %, les champs côte à côte s'empilent.
- [ ] CA5 : libellés existants conservés ; saisie et étape conservées à la mort du processus ; modifications non enregistrées protégées au retour.
- [ ] CA6 : modification : suppression et recalcul (règles du 023 : horaires gardés si seul le départ change, sinon confirmation) inchangés.

## Tests existants impactés
`NewSessionFlowTest`, `NewSessionViewModelTest` (inchangé), `SessionQaTest`, `SessionFormTest`, `SessionEditScreenTest`, `Weather*Test`, `TutoiementCaptureTest` : textes conservés ; libellés renommés listés ici.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : vélo avec IF, course au ressenti, trail (distance + D+), erreur de saisie, météo hors ligne, modification → `docs/captures/075-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026) — avec BUG-112 (partie « Nouvelle séance / Modifier la séance »)

### Fait
- `NewSessionScreens.kt` (formulaire) : sport en `ChoiceGroup` plein (citron) avec pictogrammes, jour (Aujourd'hui / Demain / date Intervals.icu) et mode d'intensité en `ChoiceGroup` tonal, type de séance en `ChoiceGroup` + explication du niveau choisi ; champs `FuelNumberField` (heure, durée heures + minutes avec unités « h » / « min », distance et D+ en trail, IF / puissance avec l'aide « FTP du profil : 210 W » sous le champ, VI, température, humidité) ; titres de section du kit (`SectionHeader`) ; « Calculer » en bouton géant flottant (`SubScreen(floatingAction)`), indicateur de chargement pendant le calcul (BUG-054 inchangé). Plus aucun `RadioButton`, `FilterChip` ni `OutlinedTextField`.
- CA3 : une erreur (champ obligatoire, illisible **ou borne du moteur**) s'écrit sous son champ (contour + icône + phrase, état d'erreur) ; le bloc « À corriger » (`InfoBlock` Sécurité) ne garde que les erreurs sans champ affiché (ex. FTP du profil) — plus de message en double. Durée : phrase sous « Heures », contour aussi sur « Minutes ».
- CA4 : deux champs côte à côte (durée, distance / D+, température / humidité) s'empilent au-delà de 130 % (`SessionFormLayout.stacksFields`).
- CA2 : la zone de contenu s'arrête au-dessus de l'action flottante, elle-même au-dessus du clavier (kit du 065) ; focus du premier champ en erreur gardé (BUG-016).
- `WeatherSection.kt` : météo en bloc connecté (« Récupérer la météo » tonal, puis champs et source) ; chargement : bouton « Récupération de la météo… » inactif + ligne fantôme (`LoadingBlock`) ; échec : bloc jaune (`InfoBlock` Warning) titré « Météo indisponible : saisis-la » + la cause existante (hors ligne, service, position, horizon), sans titre pour les messages qui demandent d'agir sur la saisie (heure manquante, départ / durée modifiés) ; « Autoriser dans les réglages » / « Fermer » en boutons texte ; attribution Open-Meteo conservée (lien en `accentText`).
- `SessionEditScreens.kt` : en modification, paire flottante « Supprimer la séance » (`Danger`) + « Recalculer » ; dialogues de confirmation inchangés ; chargement en lignes fantômes ; séance indisponible : « Retour » en bouton géant flottant. Le bouton « Supprimer la séance » du bas du formulaire disparaît (il est dans la paire).
- BUG-112 (CA1 à CA5, CA8, CA9) : `confirmLeave` en `rememberSaveable` dans `NewSessionRoute`, boîte affichée là où `viewModel.back()` renvoie `false` et qu'il y a une saisie non enregistrée (`hasUnsavedChanges`, hors lecture de la séance et calcul direct de l'accueil : `SessionFormLayout.confirmsLeave`) ; `BackHandler` étendu à ce cas ; flèche et retour système passent par la même demande. Textes exacts du tableau (`strings_session_form.xml`), « Quitter » / « Annuler » en boutons texte de même poids, 48 dp.
- Kit : `FuelTextField` / `FuelNumberField` reçoivent `errorOutline` (contour corail sans phrase ni état d'erreur), test `FuelTextFieldOutlineTest`.
- Aucun ViewModel, modèle, moteur ni donnée modifiés. `IntervalsSection.kt` / `IntervalsPick.kt` (076) non touchés.

### Libellés renommés / tests adaptés
- Action principale en modification : « Calculer » ⇒ « Recalculer » (`session_recalculate`, nouveau) ; `SessionEditScreenTest` mis à jour.
- « Supprimer la séance » (libellé gardé) passe dans la paire flottante : `performScrollTo()` retiré dans `SessionEditScreenTest` (toujours à l'écran, `assertIsDisplayed`).
- Retour pendant le calcul avec une saisie : calcul annulé **puis** boîte BUG-112 (règle « boîte là où `back()` renvoie `false` ») ; `CalculatingScreenTest` et `CalculatingQaTest` passent par « Quitter » (sortie et base vide toujours vérifiées).
- Aucun test retiré.

### Tests ajoutés
- `SessionFormLayoutTest` (JVM) : empilement, champs visibles, erreurs sous le champ / bloc, règle de confirmation, titre « Météo indisponible ».
- `SessionFormJScreenTest` : CA1 (sélection exposée, rôle radio), aide FTP, niveaux, CA3, CA4 (100 % côte à côte, 200 % empilés), météo hors ligne et chargement, modification (titre, paire), bouton géant.
- `NewSessionBackTest` (BUG-112) : CA1, CA2, CA3 (y compris pré-remplie, retour système non intercepté), CA4, CA5 (texte de modification, base inchangée ; pas de boîte après suppression), CA8 (rotation et mort du processus).
- `SessionFormCaptureTest` : captures `docs/captures/075-*-{avant,apres}.png` (vélo IF, course au ressenti, trail, erreur, météo hors ligne, météo en chargement, modification ; clair / sombre, 100 / 200 %, haut et bas d'écran).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.session.*"` ; captures : `FUEL_CAPTURES_DIR=<chemin absolu> FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "*SessionFormCaptureTest"`.
- S25 : « + » ⇒ nouvelle séance, saisir, geste retour depuis le bord et flèche ⇒ boîte ; « Annuler » garde la saisie ; sans saisie ⇒ sortie directe ; clavier ouvert sur « Humidité » (champ visible au-dessus de « Calculer ») ; police 200 % ; mode avion ⇒ « Récupérer la météo » ⇒ bloc jaune ; « Modifier la séance » ⇒ paire « Supprimer la séance » / « Recalculer ».

### Hypothèses (à valider)
1. Retour pendant le calcul avec une saisie : la boîte s'affiche (le calcul est annulé dans tous les cas). BUG-112 cite « calcul annulé » parmi les retours internes mais fixe aussi la règle « boîte là où `back()` renvoie `false` » ; j'ai appliqué la règle, qui protège la saisie (PO).
2. Une séance choisie dans la liste Intervals.icu **depuis** l'écran est une saisie : quitter ensuite demande confirmation (seules les séances ouvertes pré-remplies depuis l'accueil ou par `prefill` partent sans boîte ; aucun ViewModel modifié).
3. Le rappel « Facultatif. Sans saisie, 20 °C et 50 % d'humidité sont utilisés. » n'est affiché que tant que la météo n'a pas de source (sinon l'attribution Open-Meteo ou « Météo saisie à la main. » le remplace).
4. Effort ressenti : le curseur Material 3 (couleurs du thème) est gardé, le kit n'a pas de curseur.
5. Les quatre modes d'intensité ont des libellés longs : le groupe passe sur plusieurs rangées (pas de sous-titre par option dans `ChoiceGroup`).

## Revue + QA (02/12/2026)
Tête relue : `83a20b6` (PR #105) ; fusion avec `develop` (`e4cde64`) sans conflit. Détail : `docs/tests.md` §69.

**Verdict : à corriger avant fusion (BUG-144), le reste est conforme.**

- Revue : conforme aux specs J §3.3 et au kit (aucun composant refait en double) ; garde-fou 061 respecté ; aucun ViewModel, moteur, donnée ni modèle modifié ; `IntervalsSection.kt` / `IntervalsPick.kt` non touchés ; aucune ressource retirée ; tests adaptés à juste titre (« Recalculer », paire flottante, retour pendant le calcul), aucun test retiré. Kit : `errorOutline` (075) et `warning` (074) coexistent dans `FuelTextField`.
- CA1, CA3, CA4, CA6 : OK par test. CA2 : OK en test (contenu au-dessus de l'action flottante, focus de l'erreur) ; clavier réel à voir sur le S25. CA5 : libellés et mort du processus OK ; retour protégé OK **sauf BUG-144**.
- Bornes du moteur : sous leur champ, une seule fois (y compris 60 °C sous « Température ») ; « À corriger » ne garde que les erreurs sans champ.
- Météo : chargement, échec (« Météo indisponible : saisis-la » + cause), saisie manuelle, attribution Open-Meteo, BUG-019 / BUG-033 inchangés : OK.
- Police 200 % sur 360 dp (rendu natif) : aucun mot coupé ni texte rogné (trail en erreur, météo hors ligne, paire, boîte). Contrastes AA clair et sombre : OK.
- Hypothèses : 1 (retour pendant le calcul ⇒ calcul annulé puis boîte) — règle proposée à retenir, voir §69.1 ; 2 à 5 : acceptables, 2 à acter par le PO.
- BUG-154 : non fait ici ; simple côté écran, mais logique dans `SessionForm.kt` (hors périmètre) : ticket à part après la fusion.
- Bug : **BUG-144** (moyenne, bloquant) — « Modifier la séance » ouverte puis quittée sans rien toucher affiche « Quitter sans enregistrer les modifications ? » (`saveStatus` vaut `CHANGED` sans calcul). Correction d'une ligne proposée dans la fiche ; test QA `@Ignore` à réactiver.
- Tests QA ajoutés : `SessionFormQaTest` (8, dont 1 ignoré pour BUG-144). Suite complète, spotless, lint, assemblage : verts.
- Reste : S25 (CA2 clavier réel, CA10 de BUG-112, 200 %, mode avion) et accord du porteur.

## Suite de la revue + QA (développeur, 02/12/2026)
- Hypothèses 1 (boîte au retour pendant le calcul avec une saisie) et 2 (séance choisie dans la liste Intervals.icu depuis l'écran = saisie) : **acceptées** par le chef de projet (délégation du porteur, 02/12/2026).
- BUG-144 corrigé (`SessionFormLayout.confirmsLeave`), test QA réactivé.
- BUG-154 corrigé dans cette branche (date seule ⇒ heure à saisir), voir sa fiche.
- Bloc météo hors ligne : les causes ne répètent plus « saisis » sous le titre « Météo indisponible : saisis-la » (ex. « Pas de connexion : indique la température et l'humidité prévues. ») ; textes `weather_error_*` de `strings_session.xml` reformulés (les tests les lisent par ressource).
