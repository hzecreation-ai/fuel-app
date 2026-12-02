# BUG-138 — Plan, ravito, horaires : pouvoir fermer sans démarrer ni revenir en arrière

- **Statut** : en revue — demandé par le porteur sur le S25 (02/12/2026), corrigé le 02/12/2026 (branche `fix/BUG-138-fermer-parcours`)
- **Gravité** : moyenne (ergonomie)
- **Lié à** : 062 (coque, barre masquée sur les détails), 066, 069, 070

## Constat
Sur « Horaires des prises », les seules sorties sont « Démarrer la séance » et la flèche de retour, qui ramène à l'écran précédent (plan, ravito…). Le porteur veut **fermer** l'écran directement.

## Attendu
- Une action « Fermer » (icône croix, cible ≥ 48 dp, description « Fermer ») en haut à droite des écrans du parcours d'une séance : **Voir le plan**, **Composer le ravito**, **Horaires des prises** (et le résultat d'une séance enregistrée s'il fait partie du même parcours).
- « Fermer » ramène à l'**écran racine de l'onglet d'origine** (en général l'Accueil), en vidant la pile du parcours.
- Les protections de saisie restent : s'il y a des modifications non enregistrées, la boîte de confirmation (BUG-112) s'affiche avant de fermer.
- La flèche de retour garde son comportement (écran précédent).

## Critères d'acceptation
- [ ] CA1 : croix « Fermer » présente sur les écrans listés, ≥ 48 dp.
- [ ] CA2 : depuis l'accueil → plan → ravito → horaires, « Fermer » ramène à l'accueil en un appui ; le retour système ensuite quitte l'appli comme depuis l'accueil (pile vidée).
- [ ] CA3 : modifications non enregistrées ⇒ boîte BUG-112 ; « Annuler » reste sur l'écran.
- [ ] CA4 : ouvert depuis un autre onglet (ex. Historique), « Fermer » ramène à cet onglet.

## Même capture : « Départ prévu à 00:00 »
L'écran des horaires d'une séance Intervals.icu posée sans heure affiche « Départ prévu à 00:00 ». Voir BUG-137 (heure inconnue après enregistrement).

## Réalisation (développeur, 02/12/2026)
### Fait
- **Kit** (`ui/components/SubScreen.kt`) : paramètre facultatif `onClose`. S'il est donné, une croix « Fermer » (icône `ic_close`, cible de 48 dp, voile de 44 dp comme la flèche) s'affiche à droite du titre ; sinon rien ne change pour les autres écrans. Le bouton retour et la croix partagent `TopBarIconButton`. Texte `navigate_close` (« Fermer ») dans `res/values/strings_close_flow.xml`.
- **Navigation** (`ui/FuelApp.kt`, minimum) : `NavController.closeFlow(entry)` dépile jusqu'à l'**écran racine de l'onglet d'origine** (l'onglet autre que l'accueil présent dans la pile, sinon l'accueil ; `currentBackStack` est une API restreinte, refusée par lint), sans garder la pile du parcours (`saveState` faux). Même garde que `popIfCurrent` (BUG-055) : rien si l'écran n'est plus celui du dessus (double appui, transition). Branchée sur les routes « Composer le ravito / Voir le plan » (`FUELING_ROUTE`) et « Horaires des prises » (`SCHEDULE_ROUTE`).
- **Écrans** (`FuelingScreens.kt`, `ScheduleScreens.kt`) : paramètre `onClose` (dans `ScheduleActions` pour les horaires). La croix passe par la **même boîte BUG-112** que la flèche et le retour système ; l'écran retient laquelle des deux a ouvert la boîte (`leaveByClose`, `rememberSaveable`) pour sortir du bon côté : « Quitter » ferme le parcours si c'est la croix, revient d'un écran si c'est la flèche ; « Annuler » reste sur l'écran. La flèche garde son comportement.
- « Voir le plan » de l'accueil ouvre l'écran « Composer le ravito » (même route) : couvert.

### Hypothèses / hors périmètre
- **Résultat d'une séance** : l'écran résultat fait partie de la Nouvelle séance (`NewSessionRoute`, ticket 075 en cours) ; non touché ici. Une séance déjà enregistrée s'ouvre directement sur le ravito (`onOpenSaved`), donc le parcours plan → ravito → horaires est entièrement couvert. Si le 075 veut la croix sur le résultat, il suffit de passer `onClose` à son `SubScreen` et de brancher `closeFlow`.
- Horaires ouverts depuis la séance en cours (« Liste des prises ») : la croix ramène aussi à l'accueil (la séance continue, comme le retour de l'écran Séance en cours).
- Éditeur de produit ouvert depuis le ravito : pas de croix (hors parcours listé).
- Écran de la Nouvelle séance (075) sous le ravito : dépilé par « Fermer » sans sa propre confirmation (il est déjà enregistré quand on arrive au ravito).
- Aucun libellé renommé. Aucun test retiré.

### Tests
- `app/src/test/kotlin/app/fuel/ui/CloseFlowTest.kt` : CA2 (accueil → ravito → horaires → pile = accueil seul), CA4 (depuis l'onglet Historique → pile = accueil, historique), garde BUG-055 (écran plus au-dessus, second appui).
- `app/src/test/kotlin/app/fuel/ui/CloseFlowNavTest.kt` : appli réelle (`MainScaffold`) : accueil → « Voir le plan » → « Horaires des prises » → « Fermer » ⇒ boîte BUG-112 (horaires calculés non enregistrés), « Annuler » reste, « Quitter » ⇒ accueil ; le retour système ferme alors l'activité (CA2, CA3).
- `app/src/test/kotlin/app/fuel/feature/fueling/CloseFlowScreensTest.kt` : ravito et horaires : croix présente ≥ 48 dp (CA1), fermeture directe sans modification, boîte BUG-112 avec « Annuler » / « Quitter » (CA3), la flèche revient toujours d'un écran, pas de croix sans `onClose`.
- Captures (`CloseFlowCaptureTest`, avec `FUEL_CAPTURES_DIR`) : `docs/captures/BUG-138-{ravito,horaires}-{avant,apres}-{100,200}-{clair,sombre}.png` (non versionnées). La capture du ravito montre la barre du haut sur un état minimal (sans cibles).

### Build
`spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` : vert (02/12/2026).

### Comment tester (S25)
1. Accueil, séance avec plan enregistré : « Voir le plan » → « Horaires des prises » → croix en haut à droite ⇒ « Quitter sans enregistrer les horaires ? » si les horaires ne sont pas enregistrés ; « Annuler » reste, « Quitter » ramène à l'accueil. Retour système ⇒ l'appli se ferme.
2. Même parcours avec des horaires enregistrés ⇒ la croix ramène directement à l'accueil.
3. Onglet Historique, « + » → nouvelle séance → « Composer le ravito » → croix ⇒ onglet Historique (CA4).
4. Sur le ravito, ajouter un produit puis croix ⇒ boîte « modifications non enregistrées ».

## Revue + QA (02/12/2026)
**Verdict : vert, prêt à merger.** Aucun bug ouvert (BUG-142 et BUG-143 non utilisés).

- CA1 à CA4 : OK (détail dans `docs/tests.md` §68).
- Revue : kit factorisé proprement (`TopBarIconButton` partagé, aucun double), aucun ViewModel / moteur / donnée touché, garde-fou 061 vert, BUG-112 respecté (même boîte pour la flèche et la croix, « Quitter » sort du bon côté, retenu à la rotation).
- `closeFlow` : la déduction de l'onglet d'origine est juste pour toutes les piles produites aujourd'hui (accueil, semaine, Historique, Réglages, onglet quitté puis restauré, séance en cours, restauration d'état) et garde la protection BUG-055. Plus robuste si un jour nécessaire : argument de route `origin` (environ 7 appels à modifier) ; pas utile maintenant.
- Tests ajoutés (QA) : `app/src/test/kotlin/app/fuel/ui/CloseFlowPathsTest.kt` (7 cas : Réglages, onglets alternés, retour à l'accueil, semaine, séance en cours depuis l'accueil et depuis l'historique, restauration d'état) ; 2 cas dans `CloseFlowScreensTest` (boîte ouverte par la croix gardée à la restauration ; croix annulée puis flèche ⇒ un seul écran).
- Build : `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :engine:test :app:assembleDebug` vert (appli 1 605 tests, 107 ignorés ; données 158 ; moteur 439). Un échec isolé de `FuelingScreenTest` (hors périmètre, instable) puis vert à la relance, voir §68.1.
- À voir sur le S25 : parcours depuis l'onglet Historique ; croix depuis « Liste des prises » pendant une séance réelle (retour à l'accueil, la séance continue).
- 075 (en parallèle) : le résultat de la Nouvelle séance pourra recevoir la croix en passant `onClose` à son `SubScreen` et en branchant `closeFlow(entry)`.
