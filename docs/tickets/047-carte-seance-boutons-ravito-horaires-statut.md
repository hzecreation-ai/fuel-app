# Ticket 047 — Carte de séance prévue : boutons « Ravito » et « Horaires » au même style, avec un état fait / en attente

- **Statut** : en revue — demande du porteur (30/11/2026) ; captures à valider par le porteur avant le merge
- **Taille** : S
- **Dépendances** : 031 (cartes « Séances prévues »), 040 (▶ si plan et horaires), 043 (icônes du plan)

## Besoin (porteur)
Sur la carte d'une séance prévue, les deux boutons **« Modifier le ravito »** et **« Horaires des prises »** doivent avoir **le même style**.
- Le premier s'appelle simplement **« Ravito »**, le second **« Horaires »**.
- Chaque bouton affiche une icône d'état :
  - **coche verte** quand l'étape est faite (plan de ravito défini ; horaires enregistrés) ;
  - **sablier orange** quand elle est en attente.

## Critères d'acceptation
- [x] CA1 : deux boutons de même style et de même taille, côte à côte, libellés « Ravito » et « Horaires », cible ≥ 48 dp.
- [x] CA2 : état « fait » = coche verte (vert de la palette, « dans la cible ») ; état « en attente » = sablier orange (ambre « ravito » de la palette, ou une teinte orange dédiée si l'ambre gêne). Contrastes AA. Le libellé lu à voix haute dit l'état (« Ravito : fait », « Horaires : en attente ») : la couleur n'est jamais seule.
- [x] CA3 : « Ravito » est fait quand le plan contient au moins un produit. « Horaires » est fait quand les horaires sont enregistrés et à jour, avec la même règle que le ▶ du 040 (`hasSavedSchedule`, pas « à recalculer »).
- [x] CA4 : sans plan, les deux boutons s'affichent quand même, à la place du bouton ambre « Composer le ravito » du 031 : « Ravito » ouvre la composition, « Horaires » est désactivé tant qu'il n'y a pas de plan. Ce choix est à confirmer par le porteur sur les captures.
- [x] CA5 : le ▶ du 040, les icônes du plan (031/043) et la ligne « Modifier la séance / Supprimer » ne changent pas.
- [x] CA6 : tests (états fait / en attente, plan vide, horaires à recalculer) ; captures `docs/captures/047-*.png` (carte sans plan, avec plan sans horaires, complète ; clair et sombre).

## Réalisation (développeur, 30/11/2026)

### Ce qui a été fait
- **CA1, CA2** (`feature/home/PlannedStepButtons.kt`) : deux `OutlinedButton` identiques (bord et texte vert sapin, `weight(1f)`, même hauteur par `IntrinsicSize.Min`, ≥ 48 dp), libellés « Ravito » et « Horaires ». Icône d'état 20 dp devant le libellé : coche (`ic_step_done`, Material « check_circle ») en vert « dans la cible » (nouveau rôle `FuelPalette.inTarget` : `#1E6B3A` clair, `#7DD99A` sombre, valeurs de `principes.md`) ; sablier (`ic_step_pending`, Material « hourglass_empty ») en ambre « ravito » (`tertiary`). Contrastes sur la carte : 6,5 / 6,3 (clair), 9,8 / 9,9 (sombre). Libellé lu : « Ravito : fait. <séance> », « Horaires : en attente. <séance> » (`strings_home_steps.xml`) ; l'icône n'est pas lue (l'état est dans le libellé).
- **CA3** (`PlannedSessionSteps.kt`, logique pure) : « Ravito » fait si `hasPlan` (au moins un produit) ; « Horaires » fait si plan, `hasSchedule` (`hasSavedSchedule`) et pas `scheduleOutdated`. `PlannedSessionStart.canStart` (040) s'appuie désormais sur cette même règle (comportement inchangé).
- **CA4** : sans plan, les deux boutons remplacent l'invitation ambre « Composer le ravito » ; « Ravito » ouvre la composition, « Horaires » est désactivé (bord gris, sablier gardé en couleur). Le texte « Pas encore de plan de ravito » reste au-dessus. **À confirmer par le porteur sur les captures.**
- **CA5** : ▶, icônes du plan, ligne « Horaires des prises à recalculer » et « Modifier la séance / Supprimer » inchangés.
- Chaînes devenues inutiles retirées : `home_edit_plan(_for)`, `home_schedule(_for)`, `home_compose_for` (`home_compose` reste utilisé par le résultat de séance).

### Comment tester
- `./gradlew :app:testDebugUnitTest --tests "*PlannedSessionStepsTest"` (JVM : sans plan, plan sans horaires, complet, « à recalculer », plan vidé, même règle que ▶ du 040).
- `--tests "*PlannedStepButtonsTest"` (Compose, 360 dp : libellés, même taille et même ligne, états affichés par carte, libellés lus avec l'état, « Horaires » désactivé sans plan, « Ravito » ouvre la composition, contrastes AA clair et sombre).
- Tests existants adaptés : `HomePlannedCardTest`, `HomePlannedCardQaTest`, `HomeStartButtonTest`, `FuelingScreenTest`.
- Captures : `FUEL_CAPTURES_DIR=docs/captures ./gradlew :app:testDebugUnitTest --tests "*PlannedStepsCaptureTest"` ⇒ `047-carte-etapes-clair.png`, `047-carte-etapes-sombre.png`, `047-carte-etapes-360dp.png` (trois cartes : complète avec ▶, plan sans horaires, sans plan). Non versionnées (`captures/` ignoré) : à fournir au porteur.
- `./gradlew spotlessCheck lint test assembleDebug` : BUILD SUCCESSFUL.
- Sur appareil : séance sans plan ⇒ deux sabliers, « Horaires » grisé ; composer un plan ⇒ coche sur « Ravito » ; enregistrer les horaires ⇒ coche sur « Horaires » et ▶ ; modifier la durée de la séance (horaires effacés) ⇒ sablier sur « Horaires ».

### Points à valider
- CA4 : deux boutons sans plan (à la place de l'invitation ambre) et « Horaires » désactivé.
- Sablier en ambre « ravito » (`tertiary`) plutôt qu'une teinte orange dédiée.
- `principes.md` ne mentionne pas encore le rôle `inTarget` comme couleur de coche d'étape (hors périmètre, à ajouter par le designer si souhaité).
