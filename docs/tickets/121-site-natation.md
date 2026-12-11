# Ticket 121 — Site Kerozen : ajouter la natation

- **Statut** : Revue + QA verte (10/12/2026) ; pousser et ouvrir la PR demande l’accord du porteur (publication du site)
- **Taille** : S
- **Agents** : designer-ux (textes et visuels), developpeur (pages), qa (revue + QA)
- **Dépendances** : 117 (site vitrine), 084 (natation, fusionnée le 09/12/2026, PR #161), 021 (fiche Play Store avec la natation, PR #164)
- **Demande du porteur** : 09/12/2026 (« faut ajouter un ticket pour mettre à jour le site si besoin avec la natation »)

## Contexte
Le site (`site/`, publié sur https://kerozen.pages.dev depuis la branche `develop` par Cloudflare Pages) a été construit au ticket 117 avec la consigne du porteur du 08/12/2026 « natation jamais mentionnée » : la natation n'était pas encore dans l'appli. Elle y est depuis le 09/12/2026, et la fiche Play Store la présente (titre « Kerozen : ravito d’endurance », paragraphe « NATATION », captures 7 et 8 refaites). Le site doit dire la même chose que la fiche.

Constat sur `develop` (09/12/2026) :
- `site/index.html` : puces de sports « Vélo », « Course à pied », « Trail » (pas de natation) ; carte « Vélo, course ou trail : à toi de jouer. » avec `img/capture-8-*` (ancien choix du sport à 3 tuiles, périmé) ;
- descriptions `meta` / `og:description` de `index.html` et `404.html` : à relire ;
- `site/aide.html`, `site/confidentialite.html` : à relire (la confidentialité ne devrait pas changer : aucune donnée nouvelle).

## Critères d'acceptation
- [x] CA1 — Puces de sports : ajout de « Natation » avec une icône originale cohérente avec celle de l'appli (084-j), même style que les trois autres.
- [x] CA2 — Captures : la capture 8 du site reprend la nouvelle capture 8 de la fiche (choix du sport à 4 tuiles, accroche « Ton sport, à terre / comme dans l’eau. ») ; la capture 7 natation (carte accompagnateur) est ajoutée si le designer le juge utile. Formats et tailles comme les autres (`-480.png`, `.webp` 480 / 720 / 960), textes `alt` à jour.
- [x] CA3 — Un court texte natation, repris de la fiche Play Store (`docs/design/store-fiche.md`, paragraphe « NATATION ») : piscine ou eau libre, prises à l'arrêt seulement en eau libre avec ravitaillement, carte pour l'accompagnateur. **Aucun chiffre de dose** (60 g, 300 mL…) tant que le diététicien n'a pas relu (CA20 du 084). Aucun mot sur le triathlon (pas livré).
- [x] CA4 — Descriptions `meta` et `og:description` relues ; mises à jour seulement si elles citent les sports.
- [x] CA5 — `docs/design/site-kerozen.md` : note datée qui lève la consigne « natation jamais mentionnée » (décision du porteur du 09/12/2026).
- [x] CA6 — Mêmes règles que le 117 : HTML + CSS statiques, sans JavaScript, sans cookie, sans ressource tierce, tutoiement, contrastes AA, cibles ≥ 48 dp, page lisible à 200 %.
- [x] CA7 — Revue + QA verte ; captures du site avant / après jointes.

## Points d'attention
- Pousser sur `develop` **publie** le site : la PR demande l'accord du porteur, comme toute action visible de l'extérieur.

## Réalisation (developpeur, 10/12/2026)

Branche `docs/121-site-natation` (non poussée : pousser puis fusionner publie le site, accord du porteur requis).

### Ce qui a été fait
- **CA1** — `site/index.html` : symbole `i-swim` (tête pleine, bras en arc, deux vagues, trait de 2 px, `currentColor`), redessiné à partir de `ic_sport_swimming.xml` (icône originale du projet, 084-a/084-j) dans le style des trois autres ; puce « Natation » après « Trail ».
- **CA2** — `site/img/capture-8-*` remplacée par la nouvelle capture 8 de la fiche (4 tuiles) ; capture 7 de la fiche (carte accompagnateur) ajoutée sous `site/img/capture-natation-*` (la carte A du site garde `capture-7-*` « Produits », toujours vraie dans l'appli). Mêmes déclinaisons et dimensions que les autres : PNG 480 × 944, WebP 480 × 944, 720 × 1416, 960 × 1888. Source : `docs/design/store-captures/kerozen-capture-{7,8}.png` (seules versions dans le dépôt), écran extrait du cadre puis recadré sans barre d'état ni barre de navigation (646 × 1270 à partir de x = 217, y = 516, même rapport que les autres captures du site), mis à l'échelle en Lanczos. **Outil : ffmpeg** (build gpl avec libwebp, WebP qualité 80) ; ni sharp, ni cwebp, ni ImageMagick, ni Pillow ne sont installés. `?v=2` ajouté aux URL de la capture 8 (cache `/img/*` de 7 jours). Textes `alt` à jour. Carte B retitrée « Vélo, course, trail ou natation : à toi de jouer. ».
- **CA3** — Nouveau bloc « 5 bis. Natation » (`#natation`) entre « Après » et « Tes produits, tes sports » : étiquette « Natation », titre = accroche de la capture 7 de la fiche (« Ton accompagnateur / sait quoi te tendre. »), phrase « Kerozen prépare aussi tes séances de natation, en piscine ou en eau libre. » et les 4 puces du paragraphe NATATION de `store-fiche.md`, mot pour mot. Aucun chiffre de dose (seul « 1 h 30 », seuil de règle déjà dans la fiche) ; aucun mot sur le triathlon. Mise en page de « Après » (capture à gauche sur ordinateur, pour le rythme) : 6 règles CSS ajoutées dans `site/css/site.css` (version `?v=2` sur les 5 pages).
- **CA4** — `meta description` et `og:description` de `index.html` et `404.html` citaient « Vélo, course, trail » : remplacées par la description courte de la fiche suivie des sports et de « gratuite, sans pub, sans compte » : « Glucides, eau, sodium : ton plan de ravito et des rappels pendant l’effort. Appli Android gratuite, sans pub, sans compte, pour le vélo, la course à pied, le trail et la natation. ». Les autres pages ne citent pas les sports (inchangées).
- `site/aide.html` : l'aide ne détaille pas les sports ; une phrase ajoutée à « Les rappels n’arrivent pas » : « En natation, c’est normal : aucun rappel n’est prévu pendant la nage. » (évite une question de support, fait 084-g).
- `site/confidentialite.html` : seule la version de la feuille de style change. Texte comparé mot à mot (script) avec la partie 1 de `docs/publication/politique-de-confidentialite.md` : **identique**. Il cite « (vélo, course à pied, trail) » sans la natation, comme la source : voir écarts.
- **CA5** — `docs/design/site-kerozen.md` : note datée en tête (consigne levée, porteur 09 et 10/12/2026), point 7 des réponses du porteur marqué levé, table des `alt` et historique à jour.
- **CA6** — Pas de JavaScript, pas de cookie, aucune ressource tierce (tout en `'self'`, CSP inchangée) ; tutoiement ; couleurs existantes seulement (contrastes AA déjà vérifiés au 117) ; aucune nouvelle cible tactile (puce non cliquable) ; à 200 % (police doublée, 360 px) : pas de défilement horizontal (`scrollWidth` = 360), titre et puces sans coupure.
- **CA7** — Rendus avant / après (Chrome headless piloté par le protocole DevTools, émulation 390 px mobile et 1280 px) : `docs/design/rendus/121-{avant,apres}-{390,1280}-{heros,sports}.png` (héros = puces ; sports = « Après », bloc natation, cartes). Regardés : rendu conforme. Revue + QA à faire.

### Comment tester
1. Ouvrir `site/index.html` dans Chrome ou Edge (fichier local suffit), largeurs 390 et 1280 : puce « Natation » avec son icône ; bloc « Natation » après « Après » (capture de la carte accompagnateur sous le texte sur mobile, à gauche sur ordinateur) ; carte B retitrée, capture à 4 tuiles.
2. Police doublée (Paramètres > Apparence > Taille de police « Très grande »), 360 px : pas de défilement horizontal.
3. Rechercher « triathlon », `<script`, `http` dans `site/*.html` : aucune occurrence nouvelle (seuls `mailto`, `/google-play` et l'espace de noms SVG).
4. Comparer le bloc natation au paragraphe NATATION de `docs/design/store-fiche.md` : même texte, aucun chiffre de dose.
5. DevTools > Réseau : aucune requête hors du site ; `capture-natation-*.webp` chargée à l'approche (lazy).

### Écarts restants site ↔ fiche ↔ appli (à trancher, hors périmètre)
1. **Politique de confidentialité** (source `docs/publication/politique-de-confidentialite.md` et site, identiques) : « séances d'endurance (vélo, course à pied, trail) » sans la natation ; la déclaration du service de premier plan (partie 2, Play Console) dit aussi « vélo, course, trail ». Aucune donnée nouvelle (conditions de l'eau = données de séance, locales). À corriger d'abord dans la source (ticket 021 / publication), puis recopier sur le site.
2. **Netteté** : les WebP 720 et 960 des captures 8 et natation sont agrandis depuis 646 px (seules les captures encadrées 1080 × 1920 sont dans le dépôt ; les autres captures du site viennent d'originaux 1440 px). Un peu moins nettes sur écran haute densité. Pour les refaire : fournir les captures brutes du S25 et relancer la même découpe.
3. **Chiffres sur la capture natation** : l'image montre les valeurs de l'appli (125 mL, 32,5 g par arrêt), comme la capture 7 de la fiche ; le texte et le `alt` n'en donnent aucun. Valeurs à relire par le diététicien (CA20 du 084) : si elles changent, refaire la capture (fiche et site).
4. **Intervals.icu** : la fiche dit « natation comprise » ; le site non (prudence, point 9 de `store-fiche.md` : non vu sur un vrai compte). À ajouter au site si l'essai réussit.
5. **Barre d'état des captures 7 et 8 de la fiche** : icônes de notification et heure réelle visibles, alors que `store-captures.md` demande une barre propre (mode démo). Sans effet sur le site (barre recadrée).
6. `store-captures.md` prévoit le titre « Tour du lac » pour la capture 7 ; la capture réelle affiche « Natation ». Le `alt` du site suit l'image.
7. Le site garde la capture « Produits » (carte A), retirée de la fiche le 09/12 : contenu toujours vrai, pas une contradiction.
8. Les phrases générales « Kerozen te rappelle chaque prise » (Pendant) et « Compare le réalisé au prévu » (Après) ne valent pas pour la natation ; même choix que la fiche, et le bloc natation le précise (« Aucun rappel pendant la nage »).
9. Maquettes `site-kerozen-mobile.svg` / `-bureau.svg` non mises à jour (les rendus 121 font foi).
10. Nom, accroche (« Ton ravito d’endurance, calculé et rappelé. »), « Gratuit, sans pub, sans compte », avertissement « À savoir » : concordants avec la fiche.

## Revue + QA (10/12/2026, qa) — verdict : **vert**

Commit relu : `7daf6e7` (branche `docs/121-site-natation`, non poussée). Détail des contrôles : `docs/tests.md` § 137.

| CA | Résultat | Preuve |
|---|---|---|
| CA1 | OK | symbole `i-swim` en trait de 2 px, `currentColor`, même classe `puce` ; rendus 390 (puce en 2e ligne, sans coupure) et 1280 (4 puces sur une ligne) |
| CA2 | OK | 8 fichiers mesurés (ffprobe) : PNG et WebP 480 × 944, 720 × 1416, 960 × 1888, cohérents avec `width="480" height="944"` et les `srcset` 480w / 720w / 960w ; `alt` à jour ; capture 8 à 4 tuiles visible au rendu |
| CA3 | OK | 4 puces comparées par script au paragraphe NATATION de `store-fiche.md` : identiques (espaces insécables mis à part) ; phrase d’intro = 1re ligne de la fiche (« Il » → « Kerozen ») ; seul chiffre : « 1 h 30 » (seuil) ; `grep -i "triathl\|multisport" site/` : 0 |
| CA4 | OK | `meta` / `og:description` de `index.html` et `404.html` = description courte de la fiche + sports ; les autres pages ne citent pas les sports |
| CA5 | OK | note datée en tête de `site-kerozen.md`, point 7 marqué levé, table des `alt`, historique v2 |
| CA6 | OK | aucun `<script`, `on*=`, `javascript:`, cookie, `@import` ; seule `@font-face` locale ; les seuls `https://` sont des liens sortants déjà présents (confidentialité, mentions, `_redirects`), aucune ressource chargée ailleurs ; tutoiement ; contrastes des éléments du bloc (calculés) : étiquette citron / tonal 7,90:1, texte-2 / fond 8,13:1, titre 18,19:1, coches citron / fond 14,91:1, puce texte / carte-haute 14,69:1, icône 12,04:1 ; les 6 règles CSS ajoutées ne touchent aucune couleur ; `main { overflow-x: clip }` couvre la fleur à `left: -50px` ; aucune cible tactile nouvelle |
| CA7 | OK | rendus `docs/design/rendus/121-{avant,apres}-{390,1280}-{heros,sports}.png` regardés : bloc natation bien placé (sous le texte sur mobile, à gauche sur ordinateur), carte B retitrée, rien ne déborde |

Autres contrôles :
- HTML des 5 pages (script) : balises équilibrées, aucun `id` en double, tous les `aria-labelledby` et `href="#…"` résolus (sauf `#top`, valeur réservée du HTML, déjà là au 117), toutes les `<img>` ont un `alt`, tous les fichiers référencés existent.
- `confidentialite.html` comparé mot à mot à la partie 1 de `docs/publication/politique-de-confidentialite.md` : identique (seul ajout : le lien « Revenir à l’accueil »).
- Phrase ajoutée dans `aide.html` (« En natation, c’est normal : aucun rappel n’est prévu pendant la nage. ») : **juste**. Dans l’appli, `LiveReminders` renvoie une liste vide quand `Sport.remindersDuringEffort` est faux (natation), `LiveSessionService.needed` ne lance pas le service, `StartSession` ne demande pas l’autorisation des notifications ; l’écran affiche « Aucun rappel » (`live_silent_no_reminder`).
- Lisibilité à 200 % : non refaite au navigateur par la QA ; la mise en page du bloc reprend celle de « Après » (vérifiée au 117) et le développeur a mesuré `scrollWidth` = 360 à 360 px police doublée. Accepté.

Défauts trouvés : aucun bloquant, rien à corriger dans le code. Remarques mineures (non bloquantes) :
- Sur la capture natation, la dernière ligne « Heures calculées depuis le départ prévu. » est coupée à mi-hauteur ; c’est déjà le cas sur la capture 7 de la fiche (même source). À reprendre avec l’écart 2 (captures brutes du S25), en faisant défiler un peu la carte.
- Les descriptions `meta` font 179 caractères : Google en affiche environ 155 à 160, la fin (« …le trail et la natation. ») sera tronquée dans les résultats. Pas grave ; à raccourcir si on veut voir la natation dans l’extrait.

Écarts listés par le développeur (1 à 9) : **aucun ne bloque le 121.**
- **1 (politique sans la natation)** : le plus important des écarts. Le site recopie fidèlement la source, c’est le bon choix ; mais « (vélo, course à pied, trail) » est désormais incomplet. Aucune donnée nouvelle, donc pas de risque de conformité. À corriger d’abord dans la source (partie 1 et partie 2, déclaration du service de premier plan), puis recopier sur le site : **ticket à ouvrir avant la publication de la fiche**.
- 2 (netteté 720 / 960), 3 (chiffres visibles sur la capture, à relire par le diététicien, CA20 du 084), 4 (Intervals.icu « natation comprise » absent du site, prudence voulue) : à suivre, non bloquants ; 3 est à reprendre en même temps sur la fiche.
- 5, 6 (barre d’état et titre « Tour du lac » de la capture 7 de la fiche) : concernent la fiche, sans effet sur le site.
- 7 (capture « Produits » gardée), 8 (phrases générales « rappelle chaque prise » / « compare le réalisé » sans exception natation, compensées par le bloc natation), 9 (maquettes SVG non mises à jour, les rendus font foi) : acceptables tels quels.

