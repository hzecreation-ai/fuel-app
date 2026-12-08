# Ticket 117 — Site vitrine de Kerozen (site statique pour Cloudflare Pages)

- **Statut** : en revue — corrections finales faites (08/12/2026) après revue et QA vertes avec réserves ; mise en ligne à faire par le porteur (compte Cloudflare à créer, action visible de l'extérieur)
- **Taille** : M
- **Agents** : designer-ux (conception), developpeur (construction), qa (revue + QA)
- **Dépendances** : 021 (publication, fiche Play Store), politique de confidentialité publiée (`docs/publication/politique-de-confidentialite.md`)
- **Branche** : `docs/site-kerozen` (construction : commit `79d759c`)

## Objectif
Un site vitrine pour Kerozen, une page d'accueil et trois pages annexes (confidentialité, mentions légales, aide et contact) plus une page 404 : statique (HTML + CSS), sans JavaScript, sans cookie, sans ressource tierce, sombre, tutoyant, prêt à déposer sur Cloudflare Pages. Spécification qui fait foi : `docs/design/site-kerozen.md` (dont « Réponses du porteur (08/12/2026) » : natation jamais mentionnée, bloc Intervals.icu sans logo, bouton « Bientôt sur Google Play » non cliquable, hébergement Cloudflare Pages, contact hzecreation@gmail.com, éditeur publié sous « hze creation »).

## Critères d'acceptation (spécification, partie 9)

**Contenu**
- [x] 1. La page d'accueil a les 12 blocs de la partie 3, dans cet ordre, avec les textes exacts (pastille « Natation » retirée, décision du porteur).
- [x] 2. Aucun texte ne promet un résultat de santé ou de performance ; le bloc « À savoir » est sur l'accueil, texte de la partie 3 (bloc 9), en couleur `texte`.
- [x] 3. Intervals.icu n'apparaît que par son nom ; aucun logo, aucune couleur de sa marque ; mention d'indépendance dans le bloc 7 et le pied de page.
- [x] 4. Toutes les captures sont de vrais écrans de l'appli, sans donnée personnelle ni marque tierce.
- [x] 5. Le site tutoie partout ; aucun « vous », « votre », « vos ».

**Vie privée et légèreté**
- [x] 6. Toutes les requêtes vont vers le site lui-même.
- [x] 7. Aucun cookie, aucun stockage.
- [x] 8. Chaque page s'affiche et se lit entièrement sans JavaScript.
- [x] 9. Accueil ≤ 700 Ko au premier chargement à 390 px.

**Lisibilité et accès**
- [x] 10. Paires texte / fond du tableau 5.1, aucune sous 4,5.
- [x] 11. Aucun texte sous 14 px ; texte courant ≥ 16 px sur téléphone.
- [x] 12. Zones cliquables ≥ 48 × 48 px sur téléphone, 8 px d'écart. Exception acceptée (chef de projet, 08/12/2026, R2) : les liens placés dans une phrase du texte courant (adresse e-mail, URL, « texte de la licence ») gardent la hauteur de la ligne, comme le permettent les règles d'accessibilité (exception WCAG des liens dans le texte).
- [x] 13. Textes alternatifs de la partie 7.2 ; décors ignorés.
- [x] 14. Un seul `h1` par page, titres dans l'ordre, `lang="fr"`, lien « Aller au contenu ».
- [x] 15. Tout se parcourt au clavier, contour de focus visible (2 px, `texte`).
- [x] 16. À 200 % de texte, à 360 px : aucun défilement horizontal, aucun mot de titre coupé (BUG-202 corrigé ; seules les adresses des liens se coupent, volontairement).

**Comportement**
- [x] 17. Pas de défilement horizontal à 360, 390, 768, 1024, 1440 px.
- [x] 18. Adresse du Play Store à un seul endroit ; tous les boutons à l'état « Bientôt », non cliquables ; redirection `/google-play` en commentaire jusqu'à la publication (R4).
- [x] 19. Barre du haut collée, ne cache pas le titre d'un bloc atteint par une ancre.
- [x] 20. Aucune animation continue ; « réduire les animations » : aucune transition.
- [x] 21. Page 404 pour une adresse inconnue, avec retour à l'accueil.

## Réalisation (08/12/2026)
- Dossier `site/` : `index.html`, `confidentialite.html`, `mentions-legales.html`, `aide.html`, `404.html`, `css/site.css`, police Google Sans Flex auto-hébergée (`fonts/`, 49 Ko, licence `OFL.txt`), captures 1 à 8 recadrées en WebP 480/720/960 + repli PNG, `favicon.svg`, `img/icone-180.png`, `_headers` (CSP limitée au site, en-têtes de sécurité, cache), `_redirects` (`/google-play` → fiche Play Store, seul endroit où l'adresse figure), `robots.txt` ; procédure de dépôt et de bascule dans `docs/site.md` (hors du dossier publié, voir corrections finales).
- Mentions légales : éditeur « hze creation », à titre non professionnel, directeur de la publication « hze creation » (décision du porteur du 08/12/2026, commit `5e8355f`) ; hébergeur Cloudflare, Inc.
- Repères « À COMPLÉTER » restants, tous en commentaires (non affichés) : base légale de l'anonymat de l'éditeur à vérifier sur Légifrance (LCEN, art. 1-1) ; paragraphe « ce site » de la politique de confidentialité (PO, aux deux versions le même jour) ; `canonical`, `og:url`, `og:image` et `Sitemap:` quand l'adresse du site sera connue.

## Revue + QA (qa, 08/12/2026)

**Verdict : vert avec réserves.** Un critère n'est pas tenu (16, BUG-202, gravité mineure). Le reste est vérifié, avec preuve.

### Méthode
- Serveur local qui imite Cloudflare Pages (en-têtes de `_headers` appliqués, sauf `upgrade-insecure-requests` et HSTS en HTTP local ; `404.html` pour une adresse inconnue ; `.html` facultatif), Edge 158 headless piloté par le protocole DevTools (profil neuf, sans extension, profil couleur sRGB forcé).
- 5 pages × 5 largeurs (360, 390, 768, 1024, 1440) : capture pleine page, mesure du défilement horizontal, des textes sous 14 px, des cibles sous 48 px, des images non chargées, des requêtes, des cookies et du stockage, des messages de la console (aucune violation de CSP).
- Scripts de contrôle du texte : politique de confidentialité comparée mot à mot à la partie 1 de `politique-de-confidentialite.md` (identique, à la typographie près) ; textes de la spécification (partie 3, 4.3, 4.4) et textes alternatifs (partie 7.2) retrouvés dans les pages ; liens internes et ancres (tous valides) ; équilibre des balises et imbrications (0 erreur) ; titres (un seul `h1`, aucun saut de niveau).
- Le validateur HTML en ligne de commande n'a pas pu être installé (téléchargement refusé) : validation faite par l'analyse structurelle ci-dessus et la relecture.

### Preuves par critère
1. 12 blocs dans l'ordre (relecture de `index.html`) ; tous les textes cités de la partie 3 présents à l'identique (script) ; « natation », « nage », « piscine » : 0 occurrence dans `site/`.
2. « performance », « fringale », « optimal », « garanti » : 0 ; « santé » seulement dans des renvois à un professionnel de santé. Bloc « À savoir » en `#F5F7F5` (`.a-savoir p { color: var(--texte) }`).
3. Aucun logo ni rouge Intervals.icu ; pictogramme calendrier maison ; mention d'indépendance dans le bloc 7 et le pied de page de chaque page.
4. Captures 1 à 8 regardées : écrans réels, produits génériques (« Barre amande », « Gel citron »…), aucune donnée personnelle ni marque. Voir réserve R8.
5. `vous|votre|vos` : 0 occurrence dans les pages, `README.md` (devenu `docs/site.md`), `_headers`, `_redirects`, `robots.txt`.
6. Requêtes relevées : uniquement `127.0.0.1:8140` (HTML, CSS, police, images, favicon) ; aucun `http(s)://` en `src`, `srcset` ou `url()` ; les liens sortants (open-meteo.com, intervals.icu, cnil.fr, cloudflare.com) sont de simples liens.
7. `document.cookie` vide, `localStorage` et `sessionStorage` vides, `Network.getCookies` = 0, sur les 5 pages.
8. Aucun `<script>`, aucun attribut `on…=` ; captures JavaScript désactivé identiques (`sansjs-*.png`) ; la FAQ utilise `details`.
9. Accueil à 390 px, premier chargement sans cache : 4 requêtes, 134 420 octets (HTML, CSS, police 49 Ko, capture 1 en WebP 480) ; les autres captures en `loading="lazy"`.
10. Paires recalculées (WCAG 2.1) : minimum 6,4 (`texte-2` sur `#1F252A`) ; la seule paire sous 4,5 de la palette (`texte-2` sur `tonal`, 4,3) n'est employée nulle part.
11. Aucun texte rendu sous 14 px (mesure sur les 25 combinaisons page × largeur) ; texte courant 16 px.
12. Accueil à 360, 390 et 768 px : toutes les cibles ≥ 48 px. Pages annexes : liens placés dans le texte courant (adresse e-mail, URL, « politique de confidentialité ») de 20 à 22 px de haut : voir R2.
13. Les 8 textes alternatifs sont ceux de la partie 7.2 (script) ; formes, onde, pictogrammes en `aria-hidden` ; marque : `aria-label` « Kerozen, retour à l’accueil ».
14. Un `h1` par page, aucun saut de niveau, `lang="fr"`, lien « Aller au contenu » premier élément focalisable, visible au focus (`clavier-skip-index-390.png`).
15. Parcours au Tab (index à 390 et 1440, aide à 390) : barre, contenu, FAQ, pied ; contour `solid 2px rgb(245, 247, 245)`, décalage 3 px, sur chaque élément.
16. `scrollWidth` = 360 sur les 5 pages avec la police par défaut doublée ; **mots coupés dans les titres** (« d’endu/rance », « rappel/é », « confidenti/alité ») : BUG-202.
17. `scrollWidth` = largeur de la fenêtre sur les 25 combinaisons.
18. 3 boutons « Bientôt sur Google Play » (`span`, sans lien), les 4 liens `/google-play` en `display: none` (hors rendu, hors clavier, hors arbre d'accessibilité) ; lien « Kerozen sur Google Play » du pied masqué. Adresse écrite une fois (`_redirects`). Voir R4.
19. Ancres `#preparer`, `#effort`, `#donnees`, `#questions` à 390 et 1440 px : titre entre 160 et 375 px du haut, barre de 65 / 81 px : jamais caché.
20. Aucune animation (`document.getAnimations()` = 0) ; avec `prefers-reduced-motion: reduce` : transitions à 0 s, défilement `auto` ; sinon 150 ms et défilement doux.
21. `/page-inconnue` : statut 404, page « Cette page n’existe pas, ou plus. » et bouton « Revenir à l’accueil » vers `/` (chemins absolus, valables à toute profondeur).

### Défauts corrigés par la QA
- **Pied de page écrasé entre 1024 et 1199 px** (toutes les pages) : la colonne de la marque ne gardait que 88 px (`1fr` contre 260 + 280 + 220 px fixes) ; la fleur disparaissait, « Kerozen » débordait sur la colonne voisine, la phrase passait un mot par ligne (« d’endurance / . Gratuite »). Correction : `grid-template-columns: minmax(220px, 1fr) minmax(0, 260px) minmax(0, 280px) minmax(0, 220px)`. Vérifié à 1024, 1100, 1199, 1200 et 1440 px : marque entière, aucun lien qui déborde, rendu à 1440 inchangé. Commit `ec6c7ed`.
- Indentation irrégulière de deux paragraphes de `mentions-legales.html` (même commit).

### Réserves (non corrigées)
- **R1 — BUG-202** (critère 16) : titres coupés en plein mot à 200 % de texte, 360 px. Mineur.
- **R2 — Critère 12, liens dans le texte** : sur les pages annexes, les liens insérés dans une phrase (adresse e-mail de l'encadré « Aide et contact », URL de la politique, « texte de la licence ») font 20 à 22 px de haut. Le critère ne prévoit pas d'exception ; les règles d'accessibilité usuelles en font une pour les liens dans le texte. À trancher par le designer ou le porteur (accepter l'exception, ou faire de l'adresse de contact de la page Aide un bouton).
- **R3 — Liens d'ancre de la barre** : masqués entre 1024 et 1199 px (affichés à partir de 1200 px), alors que la partie 0 les prévoit « sur ordinateur » (≥ 1024 px). Choix de place probable ; les mêmes liens sont dans le pied de page. À confirmer par le designer.
- **R4 — Google Play avant publication** : les liens `/google-play` existent dans le HTML (masqués par CSS) et `_redirects` envoie déjà `/google-play` vers une fiche qui n'est pas publique (une page introuvable de Google pour qui tape l'adresse, ou un lecteur sans CSS). Proposition : mettre la ligne de `_redirects` en commentaire jusqu'à la publication (la bascule touche alors deux fichiers, à écrire dans le README). Décision : tech lead ou porteur.
- **R5 — `README.md` servi en ligne** : il ne contient rien de confidentiel (vérifié : ni secret, ni adresse personnelle ; seulement des chemins du dépôt et la procédure de dépôt). Avec le lien Git (sortie `site`), il sera public à `/README.md`. Proposition : le déplacer hors de `site/` (par exemple `docs/deploiement-site.md`) ; sinon le laisser, sans risque.
- **R6 — Cache** : `/css/*` en cache 1 jour et `/img/*` 7 jours, sous des noms fixes. Le jour de la bascule Google Play (qui se fait dans `css/site.css`), un visiteur déjà venu peut voir « Bientôt » jusqu'à 24 h. Proposition : ajouter un numéro de version au lien de la feuille de style (`css/site.css?v=2`) à chaque changement, ou réduire la durée.
- **R7 — Poids des styles** : `site.css` fait 27,5 Ko non compressé (cible de la partie 8.1 : 25 Ko). Sans effet réel (environ 6 Ko transférés compressés, accueil à 134 Ko au total).
- **R8 — Captures, avis PO/porteur** : la capture 6 montre une séance arrêtée après 21 min (« 79 g de moins », « Glucides réalisés : 132 g/h (besoin calculé 50 g/h) ») et, dans la gemme du sodium, « / 600 mg » est en partie masqué par la ligne de remplissage (rendu de l'appli, à vérifier sur le téléphone) ; la capture 4 garde une ligne coupée en haut (déjà signalée en 7.1 de la spécification).
- **R9 — Mentions légales** : l'adresse et le téléphone de Cloudflare viennent de la page publique de Cloudflare (non revérifiés en ligne par la QA) ; la base légale de l'anonymat de l'éditeur reste à vérifier sur Légifrance (repère en commentaire).

### Non vérifié
- Le comportement réel de Cloudflare Pages (application de `_headers` et `_redirects`, adresses sans `.html`, 404) : à contrôler après le premier dépôt, avec la liste de `docs/site.md`.
- Firefox, Safari, et un vrai téléphone Android (seul Edge/Chromium headless a été utilisé).
- Validation W3C formelle du HTML (outil non installable ici).

## Corrections finales (developpeur, 08/12/2026, décisions du chef de projet sur les réserves)
- **R1 — BUG-202 : corrigé.** Tailles des titres bornées par la largeur de l'écran dans `site/css/site.css` (`min(clamp(…), Nvw)`) ; à 200 % et 360 px, plus aucun mot de titre coupé ; rendu à 390 et 1440 px en taille normale identique au pixel près. Détail et preuves dans `BUG-202-site-titres-coupes-texte-200.md`.
- **R2 — accepté** : exception des liens dans une phrase, notée au critère 12.
- **R3 — accepté** : liens d'ancre de la barre à partir de 1200 px ; écart noté dans `docs/design/site-kerozen.md` (partie 3, bloc 0, barre du haut).
- **R4 — fait** : ligne `/google-play` de `site/_redirects` mise en commentaire jusqu'à la publication de la fiche ; la procédure de bascule (`docs/site.md`) dit de décommenter cette ligne, de basculer le CSS et d'incrémenter la version.
- **R5 — fait** : `site/README.md` déplacé vers `docs/site.md` (n'est plus publié) ; renvois mis à jour (`site/_redirects`, commentaire de `site/css/site.css`, ce ticket).
- **R6 — fait** : feuille de style appelée en `css/site.css?v=1` sur les 5 pages (`/css/site.css?v=1` pour `404.html`) ; « incrémenter `v` » ajouté à la procédure de bascule et aux règles d'entretien.
- **R7, R8, R9** : rien à faire ; R8 (captures 4 et 6, avis PO/porteur) et R9 (Cloudflare et Légifrance à revérifier) restent ouvertes.

### Comment tester
1. Servir `site/` en local, Edge ou Chrome, 360 px de large, police par défaut doublée (Paramètres > Apparence > Taille de police « Très grande », ou `Page.setFontSizes` à 32 px) : aucun mot de titre coupé sur les 5 pages, pas de défilement horizontal.
2. Taille normale, 390 et 1440 px : rendu inchangé.
3. `/google-play` en local : page 404 (redirection en commentaire). Onglet Réseau : la feuille est chargée en `css/site.css?v=1`, sans erreur de CSP.
4. `site/` ne contient plus de `README.md`.
