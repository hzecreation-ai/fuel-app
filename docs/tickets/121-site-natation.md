# Ticket 121 — Site Kerozen : ajouter la natation

- **Statut** : À faire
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
- [ ] CA1 — Puces de sports : ajout de « Natation » avec une icône originale cohérente avec celle de l'appli (084-j), même style que les trois autres.
- [ ] CA2 — Captures : la capture 8 du site reprend la nouvelle capture 8 de la fiche (choix du sport à 4 tuiles, accroche « Ton sport, à terre / comme dans l’eau. ») ; la capture 7 natation (carte accompagnateur) est ajoutée si le designer le juge utile. Formats et tailles comme les autres (`-480.png`, `.webp` 480 / 720 / 960), textes `alt` à jour.
- [ ] CA3 — Un court texte natation, repris de la fiche Play Store (`docs/design/store-fiche.md`, paragraphe « NATATION ») : piscine ou eau libre, prises à l'arrêt seulement en eau libre avec ravitaillement, carte pour l'accompagnateur. **Aucun chiffre de dose** (60 g, 300 mL…) tant que le diététicien n'a pas relu (CA20 du 084). Aucun mot sur le triathlon (pas livré).
- [ ] CA4 — Descriptions `meta` et `og:description` relues ; mises à jour seulement si elles citent les sports.
- [ ] CA5 — `docs/design/site-kerozen.md` : note datée qui lève la consigne « natation jamais mentionnée » (décision du porteur du 09/12/2026).
- [ ] CA6 — Mêmes règles que le 117 : HTML + CSS statiques, sans JavaScript, sans cookie, sans ressource tierce, tutoiement, contrastes AA, cibles ≥ 48 dp, page lisible à 200 %.
- [ ] CA7 — Revue + QA verte ; captures du site avant / après jointes.

## Points d'attention
- Pousser sur `develop` **publie** le site : la PR demande l'accord du porteur, comme toute action visible de l'extérieur.
