# BUG-041 — Import : un fichier valide commençant par un BOM UTF-8 est refusé comme « abîmé »

- **Statut** : corrigé (ticket 017, 30/11/2026). Trouvé en QA du ticket 017 le 30/11/2026, sur `feature/017-export-import` (c55f6bb).
- **Gravité** : mineure. Le cas se produit si l'utilisateur ouvre son export dans un éditeur qui l'enregistre en « UTF-8 avec BOM » (Bloc-notes Windows avec cette option, certains éditeurs ou outils de synchronisation), puis le réimporte. Le refus est propre (aucune donnée modifiée), mais le message est faux et la fiche 017 annonce que le BOM est ignoré.
- **Lié à** : 017 (HIS-5 CA2).

## Étapes
1. Exporter ses données.
2. Ajouter les trois octets `EF BB BF` au début du fichier (ou l'enregistrer en « UTF-8 avec BOM »).
3. Importer ce fichier.

## Attendu
Le BOM est ignoré : la confirmation « Remplacer vos données ? » s'affiche, comme pour le fichier d'origine.

## Obtenu
Message « Import impossible : ce fichier n'est pas une sauvegarde de l'appli, ou il est abîmé. »

Cause : dans `app/src/main/kotlin/app/fuel/feature/settings/DataSettings.kt`, `ContentResolverFiles`, la constante est une **chaîne vide** (vérifié à l'octet près, `od -c`), donc `removePrefix(BOM)` ne retire rien :

```kotlin
const val BOM = ""
```

Le caractère U+FEFF a dû être perdu à l'écriture du fichier. Le JSON commence alors par U+FEFF et `parseToJsonElement` échoue.

Test de reproduction (passe tant que le bug existe) : `app/src/test/kotlin/app/fuel/feature/settings/DataSettingsQaTest.kt` › `BUG-041 reproduction - a valid file with a UTF-8 BOM is refused as invalid` (vrai fichier `file://` lu par `ContentResolverFiles`).

## Piste
`const val BOM = "\uFEFF"`, écrit avec l'échappement pour qu'il reste visible et ne puisse plus disparaître.

## Test
`DataSettingsQaTest` › `a valid file starting with a UTF-8 BOM is accepted` (`@Ignore` BUG-041) est à réactiver. Il faut alors supprimer le test « reproduction » voisin.

## Correction (développeur, ticket 017, 30/11/2026)
La constante est maintenant écrite `"\uFEFF"`, sous forme d'échappement. Le test QA est réactivé et le test de reproduction retiré. Le cas est aussi couvert par `ContentResolverFilesTest` › `a leading UTF-8 BOM is removed (BUG-041)`.
