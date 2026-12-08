# BUG-202 — Site vitrine : titres coupés en plein mot avec le texte agrandi à 200 %

- **Statut** : ouvert (QA, 08/12/2026)
- **Gravité** : mineure (le texte reste lisible, aucun défilement horizontal ; seul le critère 16 de la spécification n'est pas tenu)
- **Ticket lié** : 117 (site vitrine Kerozen) — critère 16 de `docs/design/site-kerozen.md` partie 9
- **Trouvé sur** : branche `docs/site-kerozen`, commit `ec6c7ed`, Edge 158 headless

## Étapes
1. Servir `site/` en local, ouvrir les pages à 360 px de large.
2. Doubler la taille de police par défaut du navigateur (16 → 32 px ; le site est en `rem`, c'est l'équivalent d'un texte agrandi à 200 %).
3. Regarder les titres `h1`.

## Attendu
Critère 16 : « À 200 % de zoom du texte, à 360 px de large : aucun mot coupé, aucun défilement horizontal. »

## Obtenu
- Aucun défilement horizontal (`scrollWidth` = 360 sur les 5 pages) : conforme.
- Mais des mots longs des titres sont coupés sans trait d'union, par `overflow-wrap: break-word` (`body`, `css/site.css`) :
  - accueil, titre du héros : « d’endu / rance, » et « rappel / é. » (`h1` à 84 px : minimum de `--fs-t1` = 2,625 rem) ;
  - confidentialité, `h1` : « confidenti / alité » (`--fs-t2`, minimum 1,75 rem = 56 px).
- Les adresses (e-mail, URL) sont aussi coupées, mais c'est voulu (`overflow-wrap: anywhere`) et sans gravité.
- Cosmétique, même situation : dans le bloc « Trois repères », les unités « mL/h » et « mg/h » débordent des formes de 80 px (taille fixe en px, texte en rem).

Captures (dossier de vérification QA, hors dépôt) : `zoom200-index-360.png`, `zoom200-confidentialite-360.png`.

## Pistes (au développeur, avis du designer)
- Borner les grands titres par la largeur de l'écran, par exemple `.hero h1 { font-size: min(var(--fs-t1), 12vw); }` et `.page h1 { font-size: min(var(--fs-t2), 8vw); }` : à texte normal rien ne change à 360 px (12vw = 43 px ≥ 42 px ; 8vw = 29 px ≥ 28 px), à 200 % les titres restent entiers (à vérifier au rendu). Inconvénient : le titre du héros ne grossit plus au-delà de cette borne.
- Ou accepter une coupure propre : `hyphens: auto` sur les titres (`lang="fr"` est déclaré), ce qui ajoute un trait d'union, mais coupe toujours le mot. Le critère 16 serait alors à reformuler par le porteur.
- Formes des nutriments : taille en `rem` (5 rem au lieu de 80 px) ou unité sur deux lignes.
