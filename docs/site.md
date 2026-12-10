# Site vitrine de Kerozen

Site statique (HTML et CSS, aucun JavaScript, aucun cookie, aucun appel à un autre site), prêt à déposer sur **Cloudflare Pages**.
Le site est dans le dossier `site/` du dépôt ; ce document est volontairement hors de ce dossier, pour ne pas être publié avec le site.
Spécification : `docs/design/site-kerozen.md` ; maquettes : `docs/design/site-kerozen-mobile.svg` et `site-kerozen-bureau.svg`.

## Contenu du dossier `site/`

| Fichier | Rôle |
|---|---|
| `index.html` | Page d'accueil (12 blocs) |
| `confidentialite.html` | Politique de confidentialité (même texte que la page Google Sites, source : `docs/publication/politique-de-confidentialite.md`, partie 1) |
| `mentions-legales.html` | Mentions légales |
| `aide.html` | Aide et contact |
| `404.html` | Page introuvable (servie automatiquement par Cloudflare Pages ; ses chemins sont absolus) |
| `css/site.css` | Feuille de style unique, appelée avec un numéro de version (`css/site.css?v=1`) pour que les navigateurs ne gardent pas une ancienne version en cache |
| `fonts/` | Google Sans Flex réduite aux caractères latins, axes graisse (400 à 800) et arrondi (`ROND`), 49 Ko ; licence SIL OFL 1.1 dans `OFL.txt` |
| `img/` | Captures 1 à 8 recadrées (sans barre d'état ni barre de navigation), en WebP 480, 720 et 960 px, avec un repli PNG 480 px ; icône 180 px |
| `favicon.svg` | Icône du site (tirée de `docs/design/store-icone.svg`) |
| `_headers` | En-têtes de sécurité pour Cloudflare Pages (politique de contenu limitée au site, pas d'intégration dans un cadre, pas de référent) |
| `_redirects` | Redirection `/google-play` vers la fiche Play Store (seul endroit où l'adresse de la fiche est écrite), en commentaire tant que la fiche n'est pas publique |
| `robots.txt` | Autorise l'indexation |

## Déposer le site sur Cloudflare Pages

Mettre le site en ligne est une action visible de l'extérieur : elle demande l'accord du porteur, qui crée lui-même son compte Cloudflare.

**Option 1, glisser-déposer (le plus simple)**
1. Tableau de bord Cloudflare : *Workers & Pages* > *Create* > *Pages* > *Upload assets* (« Direct Upload »).
2. Donner un nom au projet (il devient l'adresse gratuite `https://<nom>.pages.dev`).
3. Glisser le **contenu** du dossier `site/` (ou un zip de ce contenu), puis *Deploy site*.
4. Pour une mise à jour : *Create new deployment* sur le même projet, et redéposer le dossier.

**Option 2, lien avec le dépôt Git**
1. *Workers & Pages* > *Create* > *Pages* > *Connect to Git*, choisir le dépôt et la branche.
2. *Framework preset* : `None` ; *Build command* : vide ; *Build output directory* : `site`.
3. Chaque envoi sur la branche choisie redéploie le site.

C'est l'option 2 qui est en place (branche `develop`) : réglages, build watch paths `site/*` et contrôle automatique de la publication dans `docs/deploiement.md`, section « Site Kerozen » (ticket 122).

**Après le premier dépôt**
- Ne pas activer *Web Analytics* ni aucune option de mesure d'audience : le site promet « ni cookie, ni traceur, ni mesure d'audience ».
- Domaine personnel facultatif : *Custom domains* dans le projet.
- Vérifier dans le navigateur (outils de développement) : onglet Réseau, aucune requête vers un autre domaine ; onglet Application, aucun cookie ni stockage ; une adresse inconnue affiche la page 404.
- Cloudflare Pages sert `confidentialite.html` aussi à l'adresse `/confidentialite` (il redirige `.html` vers l'adresse sans extension) : les liens internes restent valables.

## Le jour où la fiche Google Play est publique

Tant que la fiche n'est pas publique, tous les boutons affichent « Bientôt sur Google Play » et ne sont pas des liens ; le lien « Kerozen sur Google Play » du pied de page est masqué.

La redirection `/google-play` est elle aussi en commentaire : tant que la fiche n'existe pas, l'adresse mènerait à une page introuvable de Google.

Pour basculer, **trois réglages**, à faire dans le même dépôt :

1. `site/_redirects` : vérifier l'adresse de la fiche, puis **décommenter** la ligne `/google-play` (enlever le `# ` du début) :
   ```
   /google-play  https://play.google.com/store/apps/details?id=com.hze.kerozen  302
   ```
2. `site/css/site.css`, tout en haut : **basculer** les deux règles :
   ```css
   .gp-live { display: none !important; }      /* mettre cette ligne en commentaire */
   /* .gp-soon { display: none !important; } */ /* et activer celle-ci */
   ```
3. Dans les 5 pages (`index.html`, `confidentialite.html`, `mentions-legales.html`, `aide.html`, `404.html`) : **incrémenter** le numéro de version de la feuille de style (`css/site.css?v=1` devient `css/site.css?v=2`), sinon un visiteur déjà venu peut garder l'ancienne feuille en cache jusqu'à 24 h et voir encore « Bientôt ».

Tous les boutons deviennent alors « Télécharger sur Google Play » (« Télécharger » dans la barre du haut sur téléphone) et pointent vers `/google-play`.
L'adresse de la fiche n'est écrite qu'à un seul endroit, `_redirects` (à confirmer le jour de la publication). Après le dépôt, vérifier que `/google-play` ouvre bien la fiche.

## Reste à compléter (repères « À COMPLÉTER » dans le source)

- `mentions-legales.html` : éditeur publié sous « hze creation » (décision du porteur du 08/12/2026) ; reste à vérifier sur Légifrance la base légale (LCEN, article 1-1), voir le commentaire HTML de la section « Éditeur du site ».
- `confidentialite.html` : paragraphe sur le site lui-même, à ajouter par le PO **aux deux versions** (site et Google Sites) le même jour.
- `index.html` : `canonical`, `og:url` et `og:image` (image de partage 1200 × 630 à produire) une fois l'adresse du site connue.
- `robots.txt` : ligne `Sitemap:` et fichier `sitemap.xml` une fois l'adresse du site connue.

## Règles d'entretien

- Toute modification de la politique de confidentialité est reportée le même jour sur la page Google Sites (l'appli y renvoie), et inversement.
- Aucune ressource externe (police, script, image, vidéo, mesure d'audience) : la politique de contenu de `_headers` les bloquerait de toute façon.
- Ne rien mettre dans `site/` qui ne doive être publié : tout le dossier est servi tel quel (ce document est dans `docs/` pour cette raison).
- Toute modification de `css/site.css` : incrémenter le numéro de version (`?v=`) dans les 5 pages.
- Pas d'attribut `style="…"` ni de balise `<style>` dans les pages : la politique de contenu n'autorise que `css/site.css`.
- Une capture qui change : la recadrer (enlever 120 px en haut et 168 px en bas d'une capture 1440 × 3120), produire les tailles 480, 720 et 960 px, et ajuster son texte alternatif (`docs/design/site-kerozen.md`, partie 7.2).
