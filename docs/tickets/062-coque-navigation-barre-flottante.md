# Ticket 062 — Coque de navigation J : barre flottante, « + » contextuel, barre masquée sur les détails

- **Statut** : à faire
- **Taille** : M
- **Dépendances** : 056, 057 (058 souhaitable pour la barre du haut, sinon `FuelButton` repris au 080)
- **Réf.** : ticket 024 (Q2 et Q10 validées le 01/12/2026) ; ADR 009 (J4) ; `docs/design/024-j-specs.md` §2 ligne `FloatingNavBar`, §1.5, §3 (barre du haut des écrans de détail), §4 ; tickets 033, 038, BUG-029, BUG-055 ; architecture §7
- **Parallélisme** : en même temps que 058, 059, 060, 061. Doit être mergé **avant** 063, 071, 073, 078 (il touche les écrans racines).

## Objectif
Mettre en place la navigation de J : barre flottante à 4 onglets avec le « + » accolé, visible seulement sur les 4 écrans racines, et la nouvelle barre du haut des écrans de détail.

## Périmètre
- `ui/components/FloatingNavBar.kt` : 4 onglets (icône 24 dans un indicateur 56 × 32, libellé 12 sp ; actif : indicateur citron, libellé gras), « + » accolé (60 × 64), hauteur 64 à 12 dp du bas, élévation 6 ; échelle de police plafonnée à 130 %.
- `ui/FuelApp.kt` (`MainScaffold`) :
  - barre dessinée **par-dessus** le contenu, affichée seulement sur `home`, `history`, `products`, `settings` ; masquée partout ailleurs (sous-écrans, formulaires, séance en cours) ;
  - `LocalBottomBarClearance` : 96 dp + encart système sur un écran racine, 0 ailleurs ;
  - « + » : ouvre « Nouvelle séance » depuis Accueil, Historique et Réglages ; ouvre le choix du type de produit depuis Produits ;
  - la logique d'onglets (`openTab`, piles gardées, BUG-055) reste ; la boîte « modifications non enregistrées » au changement d'onglet (BUG-029) est retirée si elle devient inatteignable (à démontrer par les tests).
- `ui/components/SubScreen.kt` : barre du haut de J (bouton retour 44 dp dans une cible 48, titre `titleMedium`), contenu défilant, emplacement de l'action du bas (`FloatingBottomAction` de 058 si disponible).
- Écrans racines, modifications **minimales** : marge de fin de liste = `LocalBottomBarClearance` (`HomeScreen.kt`, `HistoryScreens.kt`, `ProductsScreens.kt`, `SettingsScreens.kt`) ; `HomeScreen.kt` : retrait du bouton « Nouvelle séance » et du « + » contextuel ; `HomeAddMenu.kt` supprimé ; `ProductsScreens.kt` : le choix du type s'ouvre aussi sur demande de la coque (paramètre ajouté avec valeur par défaut).
- Libellés : le « + » garde la description actuelle du « + » de l'accueil (`home_add`) sur les onglets Accueil, Historique, Réglages ; une description propre sur Produits (« Nouveau produit »).

## Hors périmètre
Restyle du contenu des écrans (063 et suivants).

## Critères d'acceptation
- [ ] CA1 : la barre est visible sur les 4 écrans racines et absente de tout autre écran (test Compose qui parcourt les routes).
- [ ] CA2 : le dernier élément de chaque écran racine n'est jamais caché par la barre en fin de défilement (test Compose sur une longue liste : dernier élément entièrement visible au-dessus de la barre).
- [ ] CA3 : « + » ouvre « Nouvelle séance » depuis Accueil, Historique et Réglages ; le retour ramène à l'onglet d'origine ; depuis Produits, il ouvre le choix du type puis l'éditeur (tests Compose).
- [ ] CA4 : onglet actif repérable sans la couleur (indicateur + libellé gras) ; cibles ≥ 48 dp ; libellés des onglets inchangés.
- [ ] CA5 : sur chaque formulaire qui suit les modifications non enregistrées (profil, nouvelle séance, modification, ravito, horaires, éditeur de produit, ressenti), le **retour** garde la protection actuelle (test par écran, existant ou ajouté).
- [ ] CA6 : séance en cours : toujours plein écran, sans barre (inchangé).
- [ ] CA7 : barre du haut de J sur tous les sous-écrans, flèche retour libellée « Retour » (texte actuel).

## Tests existants impactés (à adapter dans cette PR, liste à compléter au démarrage)
- Bouton « Nouvelle séance » et « + » contextuel de l'accueil (033, 038) : `HomeAddButtonTest`, `HomeAddButtonVisibilityTest`, `HomeAddButtonVisibilityQaTest`, `HomeAddMenuCaptureTest`, `HomeAddButtonVisibilityCaptureTest`, et les tests qui touchent « Nouvelle séance » pour ouvrir le formulaire (`FuelAppTest`, `ProductDuplicateNavigationTest`, `HomeUpcomingScreenTest`, `HomeLiveCardQaTest`, `HomePlannedCard*Test`, `AccessibilityAudit*Test`…) : ouverture par le « + » de la barre. Les tests de visibilité au défilement (038) sont **retirés** : fonction remplacée par décision du porteur (Q10) ; raison notée ici et dans `docs/tests.md`.
- Changement d'onglet depuis un sous-écran (BUG-029, BUG-055) : `TabStackQaTest`, `ProductDuplicateNavigationTest`, `FuelAppTest` : scénarios réécrits (barre absente du sous-écran, retour, puis changement d'onglet depuis la racine) ; garder la vérification des piles d'onglets.

## Captures et validation du porteur
- Captures avant / après, clair et sombre : les 4 écrans racines (barre), un sous-écran (barre du haut, pas de barre d'onglets) → `docs/captures/062-*.png`.
- Installation sur le S25 : navigation complète, « + » sur chaque onglet, retour système ; accord du porteur noté ici avant le merge.
