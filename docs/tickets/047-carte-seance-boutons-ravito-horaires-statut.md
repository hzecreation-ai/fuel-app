# Ticket 047 — Carte de séance prévue : boutons « Ravito » et « Horaires » au même style, avec un état fait / en attente

- **Statut** : terminé — fusionné dans develop (30/11/2026)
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

## Revue et QA (30/11/2026, sur 59d3267)

**Verdict : à corriger avant merge (BUG-076)**. Le code est propre et la règle fait / en attente est juste. Un seul défaut bloquant : la lisibilité quand la police est agrandie.

### Revue de code
- **Règles fait / en attente** : justes. `hasPlan` = au moins un élément dans le plan (`HomeScreen.kt:174`). Un plan de boissons seules compte donc comme « Ravito » fait. Il passe « Horaires » fait dès que le rythme d'hydratation est enregistré (`hasSavedSchedule`). Avec des horaires « à recalculer » (023) ⇒ sablier. Plan vidé ⇒ sablier sur les deux, « Horaires » désactivé. Les séances en cours ou terminées ne sont pas dans la liste (filtre `PLANNED`). Une séance du jour à l'heure passée garde ses coches et le ▶ (règle 040 inchangée).
- **Règle partagée avec le ▶** : `canStart` délègue à `PlannedSessionSteps.schedule` (`PlannedSessionStart.kt:19`). La condition est identique à l'ancienne (`hasPlan && hasSchedule && !scheduleOutdated`), donc le comportement du 040 ne change pas. Les 8 combinaisons sont vérifiées par `PlannedSessionStepsTest`, et en base réelle par `PlannedStepsQaTest`.
- **Chaînes supprimées** (`home_edit_plan(_for)`, `home_schedule(_for)`, `home_compose_for`) : plus aucune référence dans `app/src` (il n'y a que `values/`). `home_compose` reste utilisé ailleurs. Les tests sont adaptés.
- **Couleur `inTarget`** : `#1E6B3A` / `#7DD99A`, les valeurs de `principes.md`. Contraste sur la carte (`surface`) : 6,5 / 9,8. Il est vérifié par un test.
- **Icônes** : tracés Material « check_circle » et « hourglass_empty » (Apache 2.0, mention dans le XML). C'est conforme.
- **Accessibilité** : l'état est dans le libellé du bouton (« Ravito : fait. … »), donc la couleur n'est jamais seule. Les cibles font ≥ 48 dp. Les textes ne tutoient ni ne vouvoient (pas de verbe). Le diff et les commits ne contiennent aucune mention d'IA.
- **Remarques non bloquantes** :
  - `PlannedStepButtons.kt:32` : la clé `ShownStepState` est publique et sert seulement aux tests. Elle pourrait être `internal`.
  - `PlannedStepButtons.kt:83-84` : quand « Horaires » est désactivé, le libellé passe au gris M3 (38 %) mais le sablier reste orange. C'est voulu (l'état reste lisible), mais l'appli n'explique pas pourquoi le bouton est inactif. À trancher par le porteur avec CA4.
  - `PlannedStepButtons.kt:97` : l'ambre `tertiary` sert désormais aussi au sablier de « Horaires ». `principes.md:15` le réserve à la « prochaine prise » et à l'invitation 031. Le designer doit mettre la doc à jour si le porteur valide.
  - L'icône reste à 20 dp quand la police est à 200 % : elle est petite à côté du texte, mais lisible.

### QA
- `./gradlew spotlessCheck lint test assembleDebug` : BUILD SUCCESSFUL. 893 tests, 0 échec, 50 ignorés (48 captures + 2 `@Ignore` BUG-076).
- CA1 : OK à 100 % (même taille, même ligne, ≥ 48 dp, 360 dp). **KO à 130 % et 200 %** : les libellés sont coupés au milieu du mot (« Horaire|s », « Ravit|o », « Horai|res ») ⇒ **BUG-076**.
- CA2 : OK (couleurs, contrastes AA clair et sombre, état lu).
- CA3 : OK (logique pure + vraie base Room : plan vidé, recalcul, boissons seules).
- CA4 : OK sur le fonctionnement (« Ravito » ouvre la composition, « Horaires » désactivé). Le choix reste à confirmer par le porteur sur les captures.
- CA5 : OK (▶, icônes et quantités du plan, « à recalculer », « Modifier la séance / Supprimer »).
- CA6 : tests présents. Les captures `PlannedStepsCaptureTest` ont été générées et relues (clair, sombre, 360 dp). Elles ne sont pas versionnées et sont à fournir au porteur.
- Tests ajoutés :
  - `PlannedStepsQaTest` (vraie base) : ravito enregistré puis vidé ⇒ sabliers ; horaires à recalculer puis recalculés ⇒ coche ; boissons seules ; accord avec le ▶ à chaque étape.
  - `PlannedStepButtonsWrapQaTest` (rendu natif, 360 dp, police 100 / 130 / 200 %) : mots entiers, même taille, icône entière dans son bouton.
- Hors périmètre : « Supprime|r » est coupé à 200 % (ligne 023, antérieure au 047) ⇒ **BUG-077** (mineur).
- Non vérifié : aucun essai sur appareil (S25), ni en plein soleil ni avec des gants.

## Corrections après revue et QA (développeur, 30/11/2026)
Le porteur a validé les captures, le sablier ambre et le comportement sans plan (CA4).
- **BUG-076** (bloquant) corrigé : disposition adaptative des boutons « Ravito » / « Horaires » (`CardButtonLayout.kt`), marge intérieure de 12 dp, `LineBreak.Heading`. À 360 dp : côte à côte avec l'icône devant à 100 % et 130 %, icône au-dessus à 200 % ; l'un sous l'autre seulement si le mot ne tient toujours pas.
- **BUG-077** corrigé : « Modifier la séance / Supprimer » passent l'un sous l'autre quand « Supprimer » ne tient pas (200 % à 360 dp), via `PlannedSessionActions`.
- `ShownStepState` passé en `internal`.
- « Horaires » désactivé : la description lue devient « Horaires : en attente. Ajoute d'abord des produits au ravito. <séance> ».
- Tests : `@Ignore` BUG-076 retirés de `PlannedStepButtonsWrapQaTest` (qui contrôle aussi « Supprimer ») ; ajout de `CardButtonLayoutTest` (JVM) ; `PlannedStepButtonsTest` vérifie la raison lue sur « Horaires » désactivé (et son absence quand le bouton est actif).
- Captures régénérées : `047-carte-etapes-clair.png`, `047-carte-etapes-sombre.png`, `047-carte-etapes-360dp.png`, et la nouvelle `047-carte-etapes-360dp-police-200.png`.
- `./gradlew spotlessCheck lint test assembleDebug` : BUILD SUCCESSFUL.

## Décision du porteur (30/11/2026, après le merge)
Quand le ravito n'est pas fait, le bouton « Horaires » est grisé **et sans icône**. On n'affiche donc jamais deux sabliers en même temps. Le CA4 est modifié en conséquence.
