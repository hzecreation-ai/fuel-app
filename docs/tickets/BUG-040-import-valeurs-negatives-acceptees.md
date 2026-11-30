# BUG-040 — Import : des valeurs négatives ou impossibles sont acceptées et remplacent la base

- **Statut** : corrigé (ticket 017, 30/11/2026). Trouvé en QA du ticket 017 le 30/11/2026, sur `feature/017-export-import` (c55f6bb).
- **Gravité** : mineure. Il faut un fichier modifié à la main ou produit par un autre outil : un export de l'appli ne contient jamais ces valeurs. Mais le fichier **remplace toute la base**, et ces valeurs ne peuvent ensuite être saisies ni corrigées depuis l'interface (glucides négatifs dans les totaux du réalisé, durée négative dans l'historique, poids négatif dans le profil utilisé par le moteur).
- **Lié à** : 017 (CA « Fichier invalide ⇒ message clair, aucune donnée modifiée »), HIS-5.

## Étapes
1. Exporter ses données (Réglages › Mes données › Exporter).
2. Dans le fichier, remplacer par exemple `"carbsG": 25.0` d'un produit par `"carbsG": -25.0` (ou `"durationMin": -60` d'une séance, `"quantity": -3.0` d'un produit emporté, `"carbsG": -25.0` d'une prise, `"weightKg": -70.0` du profil).
3. Importer ce fichier, puis « Remplacer ».

## Attendu
Le fichier est refusé comme abîmé (« Import impossible : ce fichier n'est pas une sauvegarde de l'appli, ou il est abîmé. Aucune donnée n'a été modifiée. »), et la base reste inchangée. Même règle que pour `NaN` / `Infinity`, déjà refusés.

## Obtenu
`BackupCodec.decode` renvoie `Valid` pour les cinq cas. La confirmation s'affiche, et l'import écrit les valeurs négatives en base (le produit `id 100` a `carbsG = -25.0`). `isConsistent` ne vérifie que les identifiants, les références et les notes du ressenti (1 à 5).

Test de reproduction (passe tant que le bug existe) : `data/src/test/kotlin/app/fuel/data/backup/BackupQaTest.kt` › `BUG-040 reproduction - negative values are accepted and written to the database`.

## Piste
Dans `BackupCodec.isConsistent` (ou à la conversion), refuser les nombres négatifs : glucides, sodium, volume, caféine, quantités (`> 0`), eau et sodium des prises, durées (`> 0`), `plannedOffsetSec`, `pausedTotalMs`, cibles du moteur, `fructoseRatio` hors 0–1, FTP et poids du profil (`> 0` s'ils sont présents). Reprendre les bornes des formulaires de saisie (produit, profil) pour rester cohérent.

## Test
`BackupQaTest` › `negative or impossible quantities are refused (BUG-040)` (`@Ignore` BUG-040) est à réactiver. Il faut alors supprimer le test « reproduction » voisin.

## Correction (développeur, ticket 017, 30/11/2026)
`BackupCodec.isPlausible` refuse un fichier qui contient des valeurs négatives (produits, quantités, prises, séances), une durée ≤ 0, un `plannedOffsetSec` < 0, une FTP ou un poids hors des bornes de l'écran Profil, ou un générique sans `builtInKey`. Le fichier est refusé comme « abîmé » et rien n'est modifié. Le test QA est réactivé et le test de reproduction retiré. Le cas est aussi couvert par `BackupFormatTest` › `negative or impossible values are refused (BUG-040)`.
