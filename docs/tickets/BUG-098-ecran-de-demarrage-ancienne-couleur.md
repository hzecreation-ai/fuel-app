# BUG-098 — Écran de démarrage : fond bleu de l'ancienne palette provisoire, hors de la palette J

- **Statut** : corrigé (chef de projet, 01/12/2026, délégation du porteur)
- **Gravité** : mineure (visuelle, quelques centaines de millisecondes au lancement ; aucun texte)
- **Lié à** : ticket 056 (CA1 « toutes les couleurs de l'appli viennent de `FuelPalette` »), ticket 009 (écran de démarrage), ADR 009 J1

## Étapes
1. Installer le build de la PR #69 (thème J).
2. Lancer l'appli à froid, téléphone en clair puis en sombre.

## Attendu
L'écran de démarrage enchaîne avec l'identité J (charbon / citron ; fond `#F4F5F0` ou `#0A0C0F`, ou un fond choisi par le designer pour l'icône).

## Obtenu
Le fond de l'écran de démarrage reste le bleu de l'ancienne palette provisoire : `res/values/colors_splash.xml` `#00658E` (clair) et `res/values-night/colors_splash.xml` `#00344C` (sombre), puis l'accueil s'affiche en charbon / citron. Ces deux valeurs sont les anciennes `primary` de `LightColors` / `DarkColors` supprimées par le 056.

`HardcodedColorsGuardTest` ne les voit pas (il cherche dans le Kotlin hors `ui/theme` et les mises en page XML, pas dans `values/`).

## Pourquoi pas corrigé ici
L'icône animée du démarrage est `ic_launcher_foreground` (pictogramme blanc `#FFFFFF` pensé pour un fond foncé) : passer le fond au `#F4F5F0` de J la rendrait peu visible en mode clair. Le choix (fond de J, fond fixe sombre, nouvelle icône) relève du designer et d'aucun ticket du 024 à ce jour. Piste simple : fond `#0A0C0F` dans les deux modes (icône claire lisible, cohérent avec le sombre de J).

## Décision et correction (chef de projet, 01/12/2026)
Piste de la QA retenue : fond de l'écran de démarrage `#0A0C0F` (fond sombre de J) dans les deux modes, l'icône blanche y reste bien visible. Changement limité aux deux `colors_splash.xml`. À vérifier sur le S25.
