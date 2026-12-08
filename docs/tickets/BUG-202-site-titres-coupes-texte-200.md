# BUG-202 — Site vitrine : titres coupés en plein mot avec le texte agrandi à 200 %

- **Statut** : corrigé (developpeur, 08/12/2026), à revérifier par la QA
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

## Correction (developpeur, 08/12/2026)
- `site/css/site.css`, jetons de taille des titres : chaque taille est aussi bornée par la largeur de l'écran, `min(clamp(…), Nvw)` : `--fs-t1` ≤ 13vw, `--fs-t2` ≤ 10vw, `--fs-t3` ≤ 8,5vw, `--fs-carte` ≤ 8vw. Tous les titres en profitent (héros, `h2` des blocs, `h1` des pages annexes, titres des cartes, dont « Intervals.icu, si tu veux. » et « Ta prochaine sortie, déjà préparée. », qui se coupaient aussi).
- À taille de texte normale, les bornes sont au-dessus des valeurs (à 360 px : 13vw = 46,8 px contre 42 ; 10vw = 36 contre 28 ; 8,5vw = 30,6 contre 24 ; 8vw = 28,8 contre 22) : rendu inchangé. À 200 % et 360 px, les titres grossissent encore (héros 42 → 46,8 px, `h1` des pages 28 → 36 px) sans couper de mot. Pas de `hyphens` ni d'`overflow-wrap: anywhere` sur les titres.
- Borne du héros réglée à 13vw : à 14vw (50,4 px), « d’endurance » tenait mais la virgule passait seule à la ligne.
- Non traité (hors critère 16, cosmétique, signalé ci-dessus) : unités « mL/h » et « mg/h » qui débordent des formes de 80 px à 200 %.

### Vérification
Même méthode que la QA : serveur local imitant Cloudflare Pages, Edge headless (profil neuf, sRGB), police par défaut 16 → 32 px, 360 px de large, 5 pages ; script qui repère tout mot dont les lettres ne sont pas sur une seule ligne.
- Avant : titres coupés « d’endurance », « rappelé », « Intervals.icu », « prochaine » (accueil), « confidentialité ».
- Après : **aucun mot de titre coupé** sur les 5 pages ; restent seulement des adresses dans des liens (e-mail, URL), coupées volontairement (`overflow-wrap: anywhere`). `scrollWidth` = 360 partout.
- Taille normale, 390 et 1440 px, 5 pages : captures pleine page **identiques octet pour octet** avant et après, tailles calculées des titres identiques.
