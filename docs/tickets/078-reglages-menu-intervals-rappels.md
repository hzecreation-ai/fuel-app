# Ticket 078 — Réglages J (1/2) : menu, profil, Intervals.icu, rappels et montre

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue
- **Taille** : M
- **Dépendances** : 058, 060, 062
- **Réf.** : ticket 024 ; `docs/design/024-j-specs.md` §3.14 ; tickets 009, 015, 018, 054 (si mergé avant), RAP-2 ; ENF-4, ENF-5
- **Parallélisme** : en même temps que 077 et 079 (ce ticket possède `SettingsScreens.kt`, `IntervalsSettings.kt`, `RemindersSettings.kt`) et que les autres écrans.

## Objectif
Le menu des réglages en listes segmentées par thème, et ses sous-écrans principaux en formulaires de J.

## Périmètre
- `SettingsScreens.kt` : menu en `SegmentedGroup` par thème (icône au trait, titre, valeur actuelle, chevron) ; écran « Profil » (cadre ; les champs viennent de 077).
- `IntervalsSettings.kt` : champs habillés, test de connexion (bouton en chargement, `StatusPill` verte si réussi, `ErrorBanner` avec la cause si échoué), « Déconnecter » en `Danger` avec confirmation.
- `RemindersSettings.kt` (dont « Rappels sur ma montre ») : diagnostic en `StatusPill`, liens vers les écrans système, « Tester un rappel dans 1 min ».

## Critères d'acceptation
- [ ] CA1 : aucune clé ni identifiant affiché en clair.
- [ ] CA2 : chaque ligne du menu ≥ 56 dp ; la dernière n'est pas cachée par la barre flottante.
- [ ] CA3 : une action destructrice n'est jamais citron et demande confirmation.
- [ ] CA4 : diagnostic des rappels : chaque état = couleur + icône + mot.
- [ ] CA5 : textes inchangés ; parcours de connexion, de test et de déconnexion inchangés (tests verts).

## Tests existants impactés
`IntervalsSettingsQaTest`, `IntervalsSettingsViewModelTest` (inchangé), `RemindersSettingsTest`, `ProfileScreenTest`, `SecretBackupRulesQaTest` (inchangé) : textes conservés.

## Captures et validation du porteur
Captures avant / après, clair et sombre, 100 % et 200 % : menu, profil, Intervals.icu (connecté, échec), rappels (tout bon, alarmes refusées), montre → `docs/captures/078-*.png`. Installation sur le S25 ; accord du porteur noté ici avant le merge.

## Réalisation (développeur, 02/12/2026)

### Fait
- **Menu** (`SettingsScreens.kt`, modèle pur `SettingsMenuModel.kt`) : trois thèmes en `SectionHeader` + `SegmentedGroup` (« Toi » : profil, unités ; « Séances et rappels » : Intervals.icu, rappels & batterie, montre ; « Tes données et l'appli » : mes données, méthode, à propos). Chaque ligne : icône au trait (6 dessins originaux `ic_settings_*`, « À propos » reprend `ic_kit_info`), titre, résumé inchangé, chevron ; « Unités » reste une ligne d'information (pas de chevron, pas d'appui). Lignes ≥ 56 dp (`SegmentedItem`), marge basse = dégagement de la barre flottante.
- **Valeur actuelle** en `StatusPill` sous le résumé : Intervals.icu « Connecté » / « Non connecté », rappels « Prêts » / « Fiabilité réduite » / « Bloqués ». Lue par `rememberSettingsMenuValues` (coffre + diagnostic relu au retour sur l'onglet) ; `FuelApp.kt` : seul l'appel de `SettingsScreen` reçoit le nouveau paramètre `values` (valeur par défaut = aucune pastille).
- **Place du ticket 081** : `SettingsMenu.groups` porte un commentaire à l'endroit où insérer le thème « Affichage » (entre « Séances et rappels » et « Tes données et l'appli ») ; les positions des lignes (coins) sont calculées automatiquement. Il restera à ajouter une ligne à interrupteur dans `SettingsScreen`.
- **Profil** : cadre de J, « Enregistrer » en action flottante (`FuelButton`), phrase d'erreur en `bodyLarge`, dialogue « modifications non enregistrées » en boutons du kit. Champs du 077 **non modifiés** (`ProfileFormFields.kt` intact).
- **Intervals.icu** (`IntervalsSettings.kt`, ViewModel inchangé) : compte connecté dans un groupe connecté (pastille « Connecté » ou « Clé refusée », phrase), « Tester la connexion » (`Tonal`, passe en chargement pendant son test), « Déconnecter » (`Danger`, dialogue de confirmation avec action `Danger` et « Annuler »). Champs `FuelTextField`. « Enregistrer et tester » en chargement pendant son test. Résultat : pastille verte (réussi), `ErrorBanner` avec la cause (refus, saisie invalide, coffre indisponible), `InfoBlock` d'avertissement (clé gardée sans test), pastille neutre (test en cours, déconnecté).
- **CA1** : la clé reste en points ; l'identifiant athlète enregistré n'apparaît que masqué (`maskAthleteId` : « i1•••56 », « 0 » reste lisible), dans la phrase du compte et en aide sous le champ, qui démarre vide (BUG-150).
- **Rappels** (`RemindersSettings.kt`) : en-tête avec pastille globale + phrase ; autorisations en liste segmentée, chacune avec pastille (« OK » vert, « À régler » jaune, « Bloquant » corail pour les notifications), phrase d'état inchangée et bouton « Régler » (`Tonal`, ≥ 48 dp, lu « Régler : … ») ; guide batterie et test en `SectionHeader` + `bodyLarge` ; lien montre en ligne segmentée à chevron. **Aide montre** : `SectionHeader`, `bodyLarge`, bouton `Outline`, astuce en `InfoBlock`.
- **Kit** (petites modifications) : `StatusPillState.Warning` (jaune, triangle) et `Problem` (corail, pictogramme d'erreur), couverts par le test AA / icône unique existant (`KitRulesTest`) ; `FuelTextField(visualTransformation = …)`.

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.settings.*"` : `SettingsMenuTest` (JVM : thèmes, positions, valeurs, état des rappels, masque de l'identifiant), `SettingsJScreensTest` (lignes ≥ 56 dp et navigation, pastilles, dernière ligne au-dessus de la barre, identifiant jamais en clair, confirmation de déconnexion, chargement, cause d'échec, mots du diagnostic), plus les tests existants (`RemindersSettingsTest`, `ProfileScreenTest`, `IntervalsSettingsQaTest`, `IntervalsSettingsViewModelTest`, `SecretBackupRulesQaTest`) inchangés et verts.
- Captures : `FUEL_CAPTURES_DIR=<chemin absolu>/docs/captures FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests "app.fuel.feature.settings.SettingsJCaptureTest"` → `docs/captures/078-{menu,profil,intervals-connecte,intervals-test,intervals-echec,intervals-non-connecte,rappels-ok,rappels-alarmes-refusees,montre}-{clair,sombre,clair-200,sombre-200}-{avant,apres}.png` (identifiant inventé, champ de clé vide).
- Sur le S25 : Réglages → pastilles du menu ; Intervals.icu → tester, déconnecter (confirmation) ; Rappels → refuser « Alarmes et rappels » dans le système et revenir (pastille « À régler », menu « Fiabilité réduite »).

### Hypothèses
- « Identifiant » du CA1 = identifiant athlète (stocké au coffre avec la clé, ticket 018) : masqué partout à l'affichage ; « 0 » (le compte de la clé) n'identifie personne et reste lisible.
- Valeur actuelle montrée seulement pour Intervals.icu et les rappels (les autres entrées n'ont pas d'état simple ; le profil garderait sinon un résumé chargé). Nouveaux mots de pastilles et titres de thèmes dans `strings_settings_menu.xml`.
- La pastille « Test de la connexion… » est gardée en plus du bouton en chargement (texte existant, annonce).

### Libellés
Aucun libellé existant renommé ; aucun test retiré. Après revue : `reminders_status_degraded` retiré au profit de `reminders_status_reduced` et `reminders_status_blocked` (BUG-151, décision du chef de projet), `RemindersSettingsTest` mis à jour. BUG-150 : le champ « Identifiant athlète » démarre vide, identifiant masqué en aide (voir la fiche du bug).

### Test existant adapté
- `AccessibilityAuditTest.visit` : clic par action sémantique (`OnClick`, comme `FuelAppTest.clickInList`) au lieu d'un appui simulé. Les lignes du menu, plus hautes, font que `performScrollTo` pose « Mes données » au bas de la zone visible, sous la barre flottante qui recevait l'appui. Sur le téléphone, on fait défiler soi-même : la dernière ligne finit au-dessus de la barre (testé par `SettingsJScreensTest`).

## Revue + QA (02/12/2026)

**Verdict : favorable au merge**, avec un bug mineur de confidentialité à trancher (BUG-150) et un bug de texte pour le PO (BUG-151). Détail : `docs/tests.md` §72.

### Revue
- Kit utilisé (`SegmentedGroup`/`SegmentedItem`, `StatusPill`, `FuelButton`, `FuelTextField`, `ErrorBanner`, `InfoBlock`, `SubScreen`) ; rien refait en double. Ajouts au kit justes et couverts (`StatusPillState.Warning`/`Problem` par `KitRulesTest` : AA clair/sombre, icônes distinctes ; `visualTransformation` passé tel quel à `BasicTextField`).
- Aucun ViewModel, moteur ni donnée modifié ; `SettingsMenuModel.kt` est un modèle pur nouveau, testé en JVM. `FuelApp.kt` : une seule ligne utile. Garde-fou 061 vert. Intents des écrans système identiques à develop.
- Sécurité : clé en points, jamais dans l'état ni l'état sauvegardé (`remember`) ; identifiant masqué dans la phrase, le champ et sa valeur sémantique ; aucun journal ; captures sur identifiant inventé. « Déconnecter » vide le coffre (018 inchangé). Faille résiduelle : **BUG-150**.
- `AccessibilityAuditTest.visit` en clic sémantique : légitime (la barre flottante couvre la ligne posée par `performScrollTo` ; l'utilisateur fait défiler plus loin, testé par `SettingsJScreensTest`).
- **Conflit à prévoir avec le 075** dans `FuelTextField.kt` (deux paramètres ajoutés en fin de signature) : résolution triviale, garder les deux.
- Place du 081 préparée (commentaire dans `SettingsMenu.groups`) ; une ligne à interrupteur restera à ajouter dans `SettingsRow`.

### QA
- CA1 : OK sauf BUG-150. CA2 : OK. CA3 : OK. CA4 : OK (BUG-151 sur la phrase sous la pastille « Bloqués »). CA5 : OK.
- 200 % sur 360 dp, clair et sombre, rendu natif : 7 scènes sans texte coupé ni rogné, cibles ≥ 48 dp (`SettingsJQaTest`).
- Suite : appli 1 614 tests (115 ignorés), données 158 (1), moteur 439 ; spotless, lint, assemblage verts.

### Reste à vérifier sur le S25
Retour des écrans système (pastilles mises à jour), « Régler » notifications après deux refus, remplissage automatique sur « Clé API », lisibilité des pastilles jaunes au soleil ; accord du porteur sur les captures.
