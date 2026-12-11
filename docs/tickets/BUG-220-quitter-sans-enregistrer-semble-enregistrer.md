# BUG-220 — « Quitter sans enregistrer le plan ? » → « Quitter » semble avoir enregistré

- **Statut** : En revue — **pas un défaut reproductible** : aucun code changé (vérifié le 11/12/2026 sur la branche `fix/217-220-triathlon-petits-defauts`)
- **Gravité** : —
- **Ticket lié** : 085-d2

## Constat (essai sur le S25, develop 74d553a)
Triathlon XXL aux plans vides (« À composer ») : « Composer le ravito », « Proposer un plan » sur le vélo, Retour → « Quitter sans enregistrer le plan ? » → « Quitter ». Plus tard, l'accueil montrait « Voir le plan / Caler les horaires » et les deux segments « Dans la cible », course comprise, jamais touchée.

## Analyse
- **Seul `FuelingViewModel.savePlan()` écrit un plan** depuis « Composer le ravito » (`SessionRepository.replacePlan`). `propose()`, `selectLeg()`, `reset()`, `addProduct()` ne modifient que l'état en mémoire et le `SavedStateHandle` (mort du processus). Les autres écritures d'éléments (`replaceSchedule`, `replaceMultisportSchedule`) ne viennent que de l'écran « Horaires des prises », lui-même atteint par « Horaires des prises », proposé seulement une fois un plan enregistré.
- « Quitter » appelle `onBack` (`popBackStack`) sans `onSave` ; le `FuelingViewModel` est lié à l'entrée de navigation (`viewModel()` dans `FuelingGraph`) : il est détruit avec elle, son `SavedStateHandle` aussi. Aucune saisie ne survit à une nouvelle ouverture.
- « Proposer un plan » ne touche que le segment affiché : la course reste vide tant qu'on ne la propose pas.
- Les pastilles « Dans la cible » des deux segments et « Voir le plan / Caler les horaires » supposent donc un plan des **deux** segments enregistré (« Enregistrer le plan »), donc une composition complète de la course puis un enregistrement, faits plus tard. Sur un XXL, la proposition tombe dans toutes les cibles (vérifié en test), d'où « Dans la cible » partout.

## Correction
Aucune. Tests ajoutés pour verrouiller le comportement.

## Tests
- `TriathlonFuelingDefectsTest` « BUG-220 - propose on the bike, switch segments, leave without saving… » (ViewModel, Room en mémoire) : XXL, proposition sur le vélo, va-et-vient Course / Vélo, ViewModel détruit sans enregistrer ⇒ aucun élément en base ; réouverture : aucun plan enregistré, deux segments « À composer ».
- `TriathlonFuelingScreenTest` « BUG-220 - Proposer un plan on the bike… » (écran réel) : clic « Proposer un plan », clic Course, flèche Retour, dialogue, clic « Quitter » ⇒ sortie, aucun élément en base, réouverture « À composer » × 2.
- Les deux passent sur le code de `develop` (aucun défaut).

## Comment tester
- `./gradlew :app:testDebugUnitTest --tests '*TriathlonFuelingDefectsTest' --tests '*TriathlonFuelingScreenTest'`
- Sur le S25 : refaire le parcours sur un triathlon neuf, puis rouvrir « Composer le ravito » tout de suite : les deux cartes doivent rester « À composer » et l'accueil proposer « Composer le ravito ». Si l'on revoit le contraire, noter l'enchaînement exact (écran d'origine, retour système ou flèche, rotation, appli mise en arrière-plan) et rouvrir la fiche.

## Fichiers modifiés
- Tests seulement : `app/src/test/kotlin/app/fuel/feature/fueling/TriathlonFuelingDefectsTest.kt`, `TriathlonFuelingScreenTest.kt`

## Revue + QA (11/12/2026)
**Verdict : la démonstration « pas un défaut reproductible » tient ; fiche à clore côté code, à revoir sur le S25 si le porteur le revoit.**
- Écritures d'éléments de plan dans l'appli (`grep` de `SessionRepository`) : `replacePlan` seulement depuis `FuelingViewModel.savePlan` (2 appels : séance simple, triathlon) ; `replaceSchedule` / `replaceMultisportSchedule` seulement depuis `ScheduleViewModel` (écran « Horaires des prises ») ; `create` / `createMultisport` / `updateMultisportCalculation` / `updateCalculation` n'écrivent aucun élément. Aucun `onCleared` dans `FuelingViewModel`, aucune sauvegarde automatique : `propose`, `selectLeg`, `reset`, `addProduct` et les modèles ne touchent que l'état et le `SavedStateHandle`.
- « Quitter » du dialogue appelle `onBack` / `onClose` sans `onSave` ; le ViewModel est lié à l'entrée de navigation (`viewModel()` dans `FuelingGraph`), détruit avec elle. Un changement d'onglet peut garder l'entrée et sa saisie en mémoire, mais n'écrit rien en base : l'accueil (« Voir le plan / Caler les horaires ») ne lit que la base.
- Tests du développeur (ViewModel sur Room en mémoire et écran réel) relancés : OK.
