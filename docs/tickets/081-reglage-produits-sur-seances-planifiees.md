# Ticket 081 — Réglage : afficher les produits du ravito sur les séances planifiées

- **Statut** : en revue — demandé par le porteur (02/12/2026), pendant la recette du 064
- **Taille** : S
- **Dépendances** : 064 (lignes « Cette semaine » et « Tout voir » de l'accueil), 078 (écran Réglages), 031 (rangée de produits validée à l'époque)

## Contexte
Avant la refonte 024, la carte d'une séance prévue montrait les produits du plan en petites pastilles (ticket 031 : « gel ×4 »…). Le 064 les a remplacées par une pastille d'étape (« Ravito prêt », « À composer », « Horaires à caler »). Le porteur ne veut pas trancher pour tout le monde : il veut **un réglage**.

## Besoin (porteur, 02/12/2026)
« On va créer une option dans les réglages : afficher les produits du ravito dans les cartes des séances planifiées. Si activé, ils seront affichés. »

## Critères d'acceptation
- [ ] CA1 : dans Réglages, un interrupteur « Afficher les produits du ravito sur les séances planifiées » (tutoiement dans l'aide éventuelle), cible ≥ 48 dp, libellé lu.
- [ ] CA2 : **désactivé par défaut** (la liste reste épurée comme dans la direction J) ; le choix est mémorisé (DataStore du profil, comme `sipRemindersEnabled`), survit au redémarrage et à l'export / import des données (017) s'il couvre les préférences.
- [ ] CA3 : activé, chaque séance planifiée qui a un plan de ravito affiche, sous son nom et en plus de sa pastille d'étape, les pastilles des produits prévus (forme du nutriment principal, kit 059) avec leur quantité (« ×4 »), sur une ligne ; au-delà de la place, « +N ». Concerne les lignes « Cette semaine », « Tout voir » et le bloc héros de l'accueil.
- [ ] CA4 : désactivé, rien ne change par rapport au 064.
- [ ] CA5 : une séance sans plan n'affiche aucune pastille de produit, réglage activé ou non.
- [ ] CA6 : police 200 % sur 360 dp : rien de coupé, la rangée passe à la ligne ou se termine par « +N ».
- [ ] CA7 : le changement du réglage s'applique à l'accueil sans redémarrer l'appli.

## Notes
- La donnée existe déjà : `PlannedSession.plan` est toujours calculé par le ViewModel de l'accueil (noté par le 064).
- À faire après la fusion du 064, par le développeur du 078 (même écran Réglages) ou juste après lui, pour éviter un conflit sur `SettingsScreens.kt`.
- Décision du chef de projet : désactivé par défaut (le porteur a dit « si activé »). À confirmer par le porteur à la recette.

## Réalisation (développeur, 02/12/2026)

### Fait
- **Donnée** : `UserProfile.showPlanProducts` (faux par défaut), clé `showPlanProducts` du DataStore du profil (`ProfilePreferences`), comme `sipRemindersEnabled`. L'écran Profil ne la touche pas (`ProfileForm.applyTo` copie le profil existant).
- **Export / import (017)** : les préférences du profil y sont, le réglage aussi (`BackupProfile.showPlanProducts`, facultatif : un fichier plus ancien s'importe « désactivé »), sans changement de version du format.
- **Réglages** : thème « Affichage » entre « Séances et rappels » et « Tes données et l'appli » (`SettingsMenu.groups`), entrée `SettingsEntry.PlanProducts` (`isToggle`) : icône œil (dessin original `ic_settings_display.xml`), titre, aide au tutoiement, interrupteur à droite ; toute la ligne (≥ 56 dp) est la cible et porte l'état (`ToggleableState`). L'écriture passe par `appScope` (quitter l'onglet juste après l'appui ne l'annule pas).
- **Accueil** : `HomeViewModel.showPlanProducts` suit le profil en direct (CA7) ; `HomeScreen(showPlanProducts)` le passe au bloc héros (sous les pastilles d'étape) et aux lignes de séances de l'appli (`AppRow` : Liste et séances du jour sous le calendrier), sous la pastille d'étape, seulement si la séance a un plan (CA5).
- **Rangée** `PlanProductsRow.kt` : pastilles produit (forme du nutriment principal via `ProductIconBadge` du kit, icône et teinte du produit) + quantité « ×4 » / « 750 mL » (espace insécable) ; au plus 5, moins si la largeur manque, puis « +N » (`PlanPreviews.fittingCount`, BUG-035). Mise en page maison (la ligne segmentée mesure ses enfants en intrinsèque, `BoxWithConstraints` y est interdit) ; largeur intrinsèque minimale = une pastille, pour ne pas envoyer le menu « ⋮ » sous le titre. Lue d'un tenant : « Plan de ravito : Gel citron ×4, Boisson iso 750 mL, … ».
- Kit non modifié.

### Comment tester
- Réglages › Affichage : interrupteur désactivé au premier lancement ; l'activer, revenir à l'accueil : les pastilles apparaissent sur le bloc héros et sur les lignes des séances qui ont un plan, sans redémarrer ; une séance sans plan n'en a pas. Le désactiver : l'accueil redevient celui du 082.
- Redémarrer l'appli : le choix est gardé. Exporter puis importer les données : le choix suit.
- Police 200 % : une pastille au moins, puis « +N » ; rien de coupé.
- Tests : `PlanProductsSettingTest` (CA3 à CA7, 200 %), `PlanProductsViewModelTest`, `PlanPreviewTest` (chiffres des pastilles), `SettingsMenuTest`, `SettingsJScreensTest` (interrupteur), `ProfileRepositoryTest` et `BackupFormatTest` (module data). Captures : `PlanProductsCaptureTest` avec `FUEL_CAPTURES_DIR` → `docs/captures/081-{avant,apres}-{accueil,reglages}-{clair,sombre,200}.png` (« avant » = réglage désactivé).

### Hypothèses et points à trancher (PO / porteur)
- **Lignes étroites** : sur 360 dp, une ligne a « lecture » et « ⋮ » à droite ; il reste ~135 dp au texte, donc en général **une ou deux pastilles puis « +N »** sur les lignes (le bloc héros, pleine largeur, en montre plus). C'est conforme au CA3 (« au-delà de la place, +N ») ; si le porteur veut plus de produits visibles, il faudrait passer la rangée sous toute la ligne (changement de la ligne segmentée du kit).
- Le réglage s'applique aussi aux séances prévues d'un jour passé (« Pas démarrée ») qui ont un plan : ce sont des séances planifiées.
- Ordre des pastilles = ordre d'ajout au plan (comme le 031), pas de tri par quantité.
- Pas de pastille de valeur dans le menu pour cette ligne : l'interrupteur dit l'état.

### Tests modifiés (aucun retiré)
- `SettingsMenuTest` : « trois thèmes » devient « quatre thèmes » (ajout d'« Affichage ») ; « seule Unités est une ligne d'information » exclut désormais aussi les lignes à interrupteur.

### Libellés
Aucun libellé existant renommé. Nouveaux : `res/values/strings_plan_products.xml`.

### Note pour le 080
`PlanPreview.kt` (« à revoir au 080 ») est de nouveau utilisé : ne pas le retirer. Chaînes neuves `home_plan_*` utilisées.
