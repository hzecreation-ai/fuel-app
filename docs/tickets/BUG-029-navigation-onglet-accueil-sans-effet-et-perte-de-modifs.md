# BUG-029 — L'onglet « Accueil » ne ramène pas à l'accueil depuis une séance ; pas d'avertissement de perte des modifications

- **Statut** : terminé (fusionné, PR #6, 28–29/11/2026) ; était en revue (branche `fix/BUG-029-navigation`) — signalé par le porteur en test sur S25 (28/11/2026)
- **Gravité** : majeure (navigation)
- **Lié à** : 010, 013, 014, 023 (routes `home/...`)

## Constat
Depuis une séance ouverte (résultat, composition, horaires, édition), appuyer sur l'onglet « Accueil » de la barre du bas ne fait rien : on reste sur l'écran.

## Attendu
- Appui sur « Accueil » ⇒ retour à la racine de l'onglet Accueil (vider la pile `home/...`).
- Si l'écran courant a des modifications non enregistrées (formulaire de séance/édition, composition, horaires, fiche produit), afficher d'abord un dialogue : « Quitter sans enregistrer ? Vos modifications seront perdues. » — **Continuer** (quitter) / **Annuler** (rester). Même règle pour les autres onglets.
- Test Compose : onglet Accueil depuis un sous-écran ⇒ accueil ; avec modifications ⇒ dialogue, Annuler garde l'écran, Continuer navigue.

## Correction
- Cause : l'onglet courant retouché depuis un sous-écran naviguait avec `saveState`/`restoreState`, ce qui restaurait aussitôt la pile qu'on venait de quitter.
- `FuelApp.kt` : `openTab` revient à la racine de l'onglet courant (`popBackStack`), sinon change d'onglet. Mécanisme commun : chaque sous-écran signale `hasUnsavedChanges` (`TrackUnsaved`) ; onglet touché avec des modifications ⇒ dialogue « Quitter sans enregistrer ? » Continuer / Annuler ; Continuer abandonne la pile quittée (pas restaurée ensuite).
- Écrans couverts : séance (nouvelle / modification — `NewSessionUiState.hasUnsavedChanges`, saisie de référence `pristineForm`), composition, horaires, fiche produit, profil. L'ancien `leaveRequests` de l'éditeur produit est remplacé par ce mécanisme.
- Tests : `FuelAppTest` (onglet Accueil depuis un sous-écran ; éditeur modifié ⇒ dialogue, Annuler reste, Continuer navigue ; onglet Produits depuis l'éditeur modifié) ; `NewSessionViewModelTest` (modifications non enregistrées).
- Tester : ouvrir une séance ou « Nouvelle séance », toucher « Accueil » ⇒ accueil ; modifier un champ puis toucher un onglet ⇒ dialogue.
