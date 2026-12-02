# Palette et principes (commun 022 / 015 / 024)

> **Remplacé pour les couleurs, la typographie et les composants par la direction J « Expressif » (refonte 024, clôture au ticket 080)** : la référence est `docs/design/024-j-specs.md` (§1 jetons, §2 kit, §3 règles par écran, §4 ce qui ne change pas) et le code `ui/theme/Theme.kt` (`FuelPalette`). Les valeurs ci-dessous (vert « sapin ») sont **historiques**. Restent valables : un état = couleur + icône + mot, l'ambre réservé au ravito et à la prochaine prise, contrastes AA, séance en cours sur fond noir, aucune reprise de Bike Fuel (ENF-12).

> Proposition designer-ux du 28/11/2026, **à valider par le porteur**. Base Material 3 (rôles de couleur M3), identité propre : vert « sapin » + ambre « ravito ». Aucune reprise de Bike Fuel (ENF-12).

## Couleurs (rôles M3) et contrastes vérifiés (WCAG 2.1, calcul relatif de luminance)

| Rôle | Clair | Sur fond | Ratio | Sombre | Sur fond | Ratio |
|---|---|---|---|---|---|---|
| background | `#F7F8F6` | — | — | `#0E1110` | — | — |
| surface (cartes) | `#FFFFFF` | — | — | `#1A1E1C` | — | — |
| onSurface (texte) | `#1A1D1B` | surface | 17,0 | `#ECEFED` | surface | 14,6 |
| onSurfaceVariant (texte secondaire) | `#4A524E` | surface | 8,1 | `#B5BDB8` | surface | 8,8 |
| primary (actions, liens) | `#1F5F4A` | background | 7,1 | `#7FD6B4` | background | 11,0 |
| onPrimary (texte sur bouton) | `#FFFFFF` | primary | 7,5 | `#00382A` | primary | 7,6 |
| tertiary « ravito » (prochaine prise) | `#9A4A00` | surface | 6,3 | `#FFB870` | surface | 9,9 |
| onTertiary | `#FFFFFF` | tertiary | ≥ 6,3 | `#2B1700` | tertiary | 10,1 |
| état « dans la cible » | `#1E6B3A` | surface | 6,5 | `#7DD99A` | surface | 9,8 |
| état « sous la cible » | `#7A5200` | surface | 6,9 | `#F2C14E` | surface | 10,0 |
| error / « au-dessus » / sécurité | `#B3261E` | surface | 6,5 | `#FFB4AB` | surface | 9,9 |

Toutes les paires texte/fond dépassent **4,5:1 (AA texte normal)** ; la plupart dépassent 7:1 (AAA). Mode **Séance en cours** : fond `#000000` pur (OLED, économie batterie, 21:1 avec le blanc).

### Couleurs d'accent des icônes de produits (tickets 032 et 035)

Quatre accents servent à distinguer deux produits du même type (`ProductAccent`). Ce sont des **teintes décoratives, sans signification d'état** : ni l'ambre « ravito », ni « sous la cible », ni « erreur » n'en font partie (décision du porteur du 30/11/2026, ticket 035, qui a remplacé l'ocre et le rouge du ticket 032). Le pictogramme est dessiné dans la teinte, sur une pastille de la même teinte à 14 % d'opacité.

| Accent | Clair | / carte | / fond | / pastille (carte · fond) | Sombre | / carte | / fond | / pastille (carte · fond) |
|---|---|---|---|---|---|---|---|---|
| Vert (défaut) = primary | `#1F5F4A` | 7,5 | 7,1 | 6,1 · 5,7 | `#7FD6B4` | 9,8 | 11,0 | 7,2 · 8,3 |
| **Bleu canard** (`TEAL`, ex-`OCHRE`) | `#00677F` | 6,5 | 6,1 | 5,2 · 4,9 | `#6FCFEA` | 9,5 | 10,7 | 7,0 · 8,1 |
| **Prune** (`PLUM`, ex-`RED`) | `#7B3A6E` | 7,9 | 7,4 | 6,3 · 5,9 | `#DDA6E0` | 8,5 | 9,6 | 6,4 · 7,5 |
| Ardoise = onSurfaceVariant | `#4A524E` | 8,1 | 7,6 | 6,5 · 6,1 | `#B5BDB8` | 8,8 | 9,9 | 6,6 · 7,7 |

Exigences : ≥ 3:1 pour le pictogramme sur la carte et sur le fond, ≥ 4,5:1 sur la pastille teintée ; toutes tenues (vérifiées par `ProductAccentColorTest`). Bleu canard (teinte ≈ 191° en clair, 193° en sombre) et prune (≈ 312° / 297°) restent à plus de 30° de teinte du vert, de l'ambre « ravito », de « sous la cible » et de « erreur ». Le nom du produit accompagne toujours la pastille.

### Statut « Terminée » des séances Intervals.icu (ticket 045)

Pastille d'une vignette dont la séance liée est terminée (statut `DONE`) : mot « Terminée » en **bleu indigo** sur une pastille indigo pâle (`FuelPalette.done` / `doneContainer`). Couleur propre, distincte de la pastille « Enregistrée » (vert sapin sur `primaryContainer`), de « À compléter » (ambre pâle), de l'ambre « ravito », de l'erreur et des teintes d'icônes (teinte ≈ 230°, à plus de 30° de toutes ; bleu canard le plus proche, ≈ 37°).

| Rôle | Clair | / pastille | / carte | / fond | Sombre | / pastille | / carte | / fond |
|---|---|---|---|---|---|---|---|---|
| done (texte) | `#3A4A9F` | 6,3 | 7,9 | 7,4 | `#B4C0FF` | 6,9 | 9,6 | 10,8 |
| doneContainer (pastille) | `#E1E5FF` | — | — | — | `#28316A` | — | — | — |

Toutes ≥ 4,5:1 (AA texte normal), vérifiées par `UpcomingDoneTest`. Le mot « Terminée » est toujours affiché et lu : la couleur ne porte jamais seule l'information.

**Règle couleur** : une couleur n'est jamais le seul porteur d'information — toujours doublée d'une icône et/ou d'un mot (« sous la cible », « OK », « au-dessus »).

## Typographie (Roboto / Roboto Flex, chiffres tabulaires `fontFeatureSettings = "tnum"`)

| Usage | Taille | Graisse |
|---|---|---|
| Chiffre géant (chrono, compte à rebours) | 64–72 sp | Bold |
| Chiffre clé (tuiles résultat, cumul) | 32–36 sp | Bold |
| Titre écran / section | 22 sp / 16 sp | Medium |
| Corps | 16 sp (jamais < 14 sp ; légendes 14 sp) | Regular |

Tout doit rester lisible sans troncature à **échelle de police 200 %** (sinon passage sur 2 lignes, jamais d'ellipse sur un nombre).

## Espacements et cibles
- Grille 4 dp ; marges écran 16 dp ; espacement entre cartes 12 dp ; rayon des cartes 16 dp.
- Cibles tactiles ≥ **48 × 48 dp** partout ; **≥ 72 dp de haut** et pleine demi-largeur pour Pris / Sauté ; 8 dp minimum entre deux cibles.

## Règles pour l'effort (écrans utilisés en mouvement)
1. **Une seule information principale par écran** : quoi prendre et quand. Le reste est secondaire.
2. Lecture en < 2 s : chiffres énormes, libellés courts, pas de paragraphe.
3. Actions en **bas d'écran** (zone du pouce), grandes, espacées ; actions destructives (Fin) protégées par appui long ou confirmation.
4. Fond noir + texte blanc/ambre par défaut, même si l'appli est en thème clair ; écran maintenu allumé en option.
5. Retour haptique à chaque action (Pris / Sauté / Pause), et un message d'annulation 5 s (« Annuler »).
6. Aucun texte informatif uniquement par couleur, aucun geste fin (glisser précis, double appui) obligatoire.

## Ton et rédaction

**Ton : tutoiement partout** (décision du porteur du 30/11/2026, ticket 041). Tous les textes visibles (écrans, dialogues, messages d'erreur, notifications, aides, avertissement santé, libellés lus par l'accessibilité) tutoient l'utilisateur.
- Pronoms et possessifs : « tu, te, ton, ta, tes » ; jamais « vous, votre, vos ».
- Consignes à l'impératif, 2ᵉ personne du singulier : « Choisis », « Vérifie », « Réessaie », « Saisis », « Appuie pour… », « Ajoutes-en une ».
- Boutons et titres d'actions : infinitif court (« Enregistrer », « Tester un rappel »). Les libellés à la 1ʳᵉ personne du point de vue de l'utilisateur (« Mes données », « Mes produits ») restent tels quels.
- Phrases courtes et naturelles ; notifications ≤ 40 caractères.
- Textes de santé et de sécurité : le tutoiement change la forme, jamais le fond (relecture par un professionnel qualifié toujours prévue, Q12).

## Validation du porteur (28/11/2026)
Les 4 décisions sont **validées** : identité vert sapin + ambre réservé au ravito ; séance en cours toujours sur fond noir (écran allumé en option, désactivé par défaut) ; « Terminer » par appui long 1 s, Pris/Sauté en grands boutons avec « Annuler » 5 s ; accueil en tableau de bord (séance en cours, séances Intervals groupées par jour, accès rapides ; *section « Accès rapides » retirée par le ticket 038, l'accueil se termine par le bouton « Nouvelle séance », produits et historique passent par les onglets*). Logo Intervals.icu : utilisé tel quel pour l'usage personnel, à revoir avant publication.

**Précision du porteur (29/11/2026)** : l'ambre peut aussi servir à l'invitation « Composer le ravito » de l'accueil (ticket 031).
