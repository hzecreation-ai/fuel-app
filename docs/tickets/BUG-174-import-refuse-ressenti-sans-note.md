# BUG-174 — Import : une sauvegarde contenant un ressenti fait seulement de symptômes ou d'une note est refusée en entier

- **Statut** : corrigé en revue + QA du ticket 099 (PR #127, 02/12/2026)
- **Gravité** : majeure (l'export réussit, mais le fichier ne peut plus être réimporté : **toute** la sauvegarde est refusée, pas seulement le ressenti ; la perte n'apparaît qu'au moment de restaurer, sur un nouveau téléphone par exemple)
- **Lié à** : 099 (CA2), 034 (contrôle « au moins une note » de l'import), 017 (export / import), `docs/tests.md` §84

## Constat
Le ticket 099 permet d'enregistrer un ressenti dès qu'une information est donnée : une note, **un symptôme coché ou une note libre**. Le contrôle de l'import (ticket 034) exigeait toujours au moins une **note** (`FeedbackEntity.hasAnyRating` : effort, forme, digestion ou ancien confort). Un ressenti « Crampes » seul, ou « Chaud » seul, s'exportait donc normalement, mais `DataBackup.check` jugeait le fichier incohérent (`BackupError.INVALID`) et refusait l'import entier.

## Étapes
1. Fin de séance → « Séance terminée » : cocher seulement « Crampes » (ou écrire seulement une note) → « Enregistrer le ressenti ».
2. Réglages → exporter les données.
3. Importer ce fichier (même téléphone ou un autre).

## Attendu
L'import est accepté ; le ressenti revient à l'identique (CA2 : « un ressenti partiel s'exporte et se réimporte à l'identique »).

## Obtenu
« Fichier refusé » (`Invalid(error=INVALID)`) : aucune donnée importée. Sortie du test QA avant correction :

```
FeedbackBackupQaTest > partial feedbacks are exported and reimported unchanged FAILED
    java.lang.AssertionError: fichier refusé : Invalid(error=INVALID)
        at app.fuel.data.backup.FeedbackBackupQaTest$Device.import(FeedbackBackupQaTest.kt:85)
        at app.fuel.data.backup.FeedbackBackupQaTest.partial feedbacks are exported and reimported unchanged(FeedbackBackupQaTest.kt:203)
```

## Correction (revue + QA, 02/12/2026)
- `FeedbackEntity.hasAnyRating` devient `hasAnyInformation` : une note, **ou** un symptôme, **ou** une note libre non blanche (même définition que `FeedbackForm.hasAnswer` côté saisie). Un ressenti entièrement vide reste refusé.
- `BackupFormat` (contrôle de cohérence) utilise `hasAnyInformation`. Aucune version de format ni de schéma ne change : les fichiers déjà acceptés le restent.
- Tests : `FeedbackBackupQaTest` « partial feedbacks are exported and reimported unchanged » (note seule, symptômes seuls, note libre seule, ancien confort gardé, digestion seule ; une question absente n'est jamais écrite 0) ; `BackupFormatTest` « a format 2 feedback without any information is refused » (vide et note libre blanche refusés ; symptômes seuls et note libre seule acceptés).

## Comment tester
`./gradlew :data:testDebugUnitTest --tests "*FeedbackBackupQaTest" --tests "*BackupFormatTest"`. Sur le téléphone : étapes ci-dessus, l'import doit passer.
