# BUG-191 — Deux tests de l'accueil échouent quand la machine est en Asie (fuseau de Paris codé en dur, affichage au fuseau du JVM)

- **Statut** : en revue — constaté en revue + QA du ticket 100 (03/12/2026), en vérifiant BUG-186 ; corrigé le 03/12 (branche `fix/BUG-190-191-fuseau`)
- **Gravité** : faible (tests seulement ; ni la CI, en UTC, ni le poste de développement, à Paris, ne sont touchés ; à n'importe quelle heure)
- **Lié à** : BUG-186 (ces échecs y étaient comptés avec ceux de l'heure réelle, mais leur cause est différente), BUG-190

## Étapes
Sur `develop` (930c4b0) comme sur la branche du ticket 100 (4c27d03) :
`JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Tokyo" ./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.HomeWeekListTest' --tests 'app.fuel.feature.home.HomeWeekRowMenuQaTest' --rerun`
(même résultat avec `Asia/Shanghai` ou `Pacific/Kiritimati`, et à toute heure : l'horloge de ces tests est fixe).

## Attendu
Tests verts quel que soit le fuseau de la machine.

## Obtenu
3 échecs (sortie à Tokyo) : `HomeWeekListTest` « CA2 an app row opens its plan… » et `HomeWeekRowMenuQaTest` (fichier `HomeWeekQaTest.kt`) « without a ravito the row menu… », « delete from a row menu asks first… » :
```
Expected exactly '1' node but found '2' nodes that satisfy: ((ContentDescription contains 'Autres actions :') && (ContentDescription contains '3 déc.'))
1) ContentDescription = '[Autres actions : Vélo · jeu. 3 déc. 02:00 · 1 h 30]'
2) ContentDescription = '[Autres actions : Vélo · jeu. 3 déc. 15:00 · 1 h 30]'
```

## Cause
Les tests placent les séances et l'horloge dans le fuseau `Europe/Paris` (mercredi 2 décembre 18 h, jeudi 7 h), mais l'appli écrit les dates dans le fuseau du JVM (`ZoneId.systemDefault()`). À UTC+8 ou plus, la séance de mercredi 18 h (Paris) s'affiche « jeu. 3 déc. 02:00 » : deux menus contiennent « 3 déc. ». Aucune lecture de l'heure réelle.

## Proposition
Dans ces deux classes, prendre le fuseau du JVM (`ZoneId.systemDefault()`) pour l'horloge et les séances, comme `CommonClockQaTest` (QA 100) ; ou régler BUG-190 par la seconde option (affichage au fuseau de l'horloge).

## Réalisation (developpeur, 03/12/2026)

Branche `fix/BUG-190-191-fuseau` (avec BUG-190), partie de `integration/vague3` (e30412c). Première option de la proposition.

### Fait (tests seulement)
- `HomeWeekListTest`, `HomeWeekRowMenuQaTest` et, par cohérence, `HomeWeekQaTest` (même fichier, même fuseau en dur, non touché par l'échec mais exposé de la même façon) : `zone = ZoneId.systemDefault()` au lieu de `Europe/Paris`, pour l'horloge fixe comme pour les heures des séances. Les jours et heures des séances sont ainsi ceux qu'affiche l'appli, quel que soit le fuseau de la machine. Aucune assertion changée, aucun test retiré.

### Comment tester
- `JAVA_TOOL_OPTIONS="-Duser.timezone=Asia/Tokyo" ./gradlew :app:testDebugUnitTest --tests 'app.fuel.feature.home.HomeWeekListTest' --tests 'app.fuel.feature.home.HomeWeekQaTest' --tests 'app.fuel.feature.home.HomeWeekRowMenuQaTest' --rerun` : 14 tests verts. Vérifié aussi en `UTC`, `Pacific/Kiritimati`, `America/Los_Angeles` et au fuseau du poste (Paris).
- Script de la QA 100 (`q100-zones.sh`, accueil, `ui.*`, parcours hors ligne) en `Asia/Tokyo` et `UTC` : 357 tests, aucun échec.
