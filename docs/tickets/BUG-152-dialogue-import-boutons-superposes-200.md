# BUG-152 — Confirmation d'import : « Annuler » posé par-dessus « Remplacer mes données » à 200 %

- **Statut** : à faire (décision : chef de projet / designer ; correctif hors du 079 possible)
- **Gravité** : mineure (lisibilité à 200 % ; aucune perte de données : la zone commune déclenche « Annuler », l'action sûre)
- **Trouvé** : revue + QA du ticket 079 (02/12/2026), `docs/tests.md` §73
- **Préexistant** : oui, depuis le 017 (même défaut avec les anciens `TextButton`, vérifié en remettant la version `develop` de `DataSettingsScreens.kt`) ; le 079 ne l'a ni causé ni corrigé
- **Lié à** : 017, 079 (CA3), `docs/design/024-j-specs.md` §3.14

## Étapes
1. Police du téléphone à 200 %, écran de 360 dp de large.
2. Réglages › Mes données › « Importer un fichier », choisir une sauvegarde valide.
3. Regarder le bas de la boîte « Remplacer tes données ? ».

## Attendu
« Remplacer mes données » (sur deux lignes) puis « Annuler » dessous (ou à côté), sans se toucher ; chaque libellé entièrement lisible.

## Obtenu
« Remplacer mes données » passe sur deux lignes ; « Annuler » est renvoyé à la ligne mais placé comme si le bouton n'en avait qu'une : il recouvre le bas du bouton (contour corail et « données »). Mesures sous Robolectric, rendu natif, `w360dp`, `fontScale = 2.0` (vraie configuration, la boîte en hérite) :

```
« Remplacer mes données » (Rect.fromLTRB(72.0, 1593.0, 1008.0, 1862.0))
et « Annuler » (Rect.fromLTRB(612.0, 1782.0, 1008.0, 1935.0)) se chevauchent
```

Les deux boîtes de la suppression (« Continuer », « Tout supprimer » : une ligne) ne sont pas touchées : à 200 %, « Tout supprimer » et « Annuler » s'empilent proprement.

Cause probable : la rangée de boutons de l'`AlertDialog` de Material 3 (`AlertDialogFlowRow`) calcule la hauteur de la première rangée sans tenir compte du passage à la ligne du libellé du bouton. Les autres boîtes de l'appli avec un libellé long sur deux lignes à 200 % sont peut-être concernées (non vérifié hors du 079).

## Pistes (à trancher)
- Poser soi-même les deux boutons dans `confirmButton` (colonne pleine largeur : action puis « Annuler »), `dismissButton` vide ; ou un petit composant « paire de boutons de dialogue » dans le kit, réutilisable par toutes les boîtes.
- Libellé plus court (« Remplacer ») : change un texte cherché par les tests et validé au 017, à éviter.

## Test
`SettingsDataTextJQaTest.dialog buttons never overlap at 200 percent` (ignoré, `@Ignore("BUG-152 …")`) : à réactiver avec le correctif. Capture du constat : `079-qa-dialogue-confirmation-d'import-200-true.png` (dessin de la boîte, voir §73).
