# BUG-039 — Fiche d'historique : une séance en cours est affichée « Pas démarrée » et peut être supprimée

- **Statut** : corrigé (ticket 016, 29/11/2026). Trouvé en QA du ticket 016 le 29/11/2026, sur `feature/016-historique-ressenti` (18144a3).
- **Gravité** : majeure. Le parcours est peu fréquent, mais il est naturel. Il efface la séance **en cours** (prises, réalisé) alors que le contrôleur et le service tournent encore. Les autres actions de la fiche sont bien refusées par la base.
- **Lié à** : 016 (HIS-1 CA1 saisie a posteriori, HIS-1 CA3 suppression), 015 (séance en cours).

## Étapes
1. Une séance est prévue aujourd'hui de 6:00 à 7:00 et n'a pas été démarrée. À 9:00, elle apparaît dans Historique comme « Pas démarrée ». Elle reste aussi proposée sur l'accueil, qui liste les séances depuis minuit.
2. Ouvrir sa fiche dans Historique.
3. Aller sur l'onglet Accueil (la pile de l'onglet Historique est sauvegardée) et **démarrer** cette séance. `LiveSessionController.start` accepte une séance `PLANNED` sans condition d'heure.
4. Revenir sur l'onglet Historique : la fiche est restaurée.
5. Toucher « Supprimer la séance » puis « Supprimer ».

## Attendu
- La fiche ne présente jamais une séance `RUNNING`/`PAUSED` comme « Pas démarrée ». Elle indique « En cours » (ou se ferme), sans « Enregistrer comme faite » ni « Supprimer ».
- La suppression depuis l'historique est refusée pour une séance active, comme les corrections (`correctIntake`/`markAllTaken` exigent `DONE`/`ABANDONED`).

## Obtenu
- `HistoryModel.kindOf` range tout statut autre que `DONE`/`ABANDONED` dans `NOT_STARTED`. La fiche d'une séance `RUNNING` affiche donc « Pas démarrée » et le bouton « Enregistrer comme faite ». Ce bouton est sans effet (refusé par `recordAsDone`), sans aucun message.
- `SessionRecordViewModel.delete` appelle `SessionRepository.delete` → `DELETE FROM session WHERE id = :id`, **sans garde de statut**. La séance en cours est effacée en cascade, alors que le contrôleur garde son instantané (service, alarmes déjà programmées) jusqu'au prochain événement.

Test de reproduction (passe tant que le bug existe) : `HistoryQaTest` › `BUG-039 reproduction - a running session opened from history is not started and gets deleted`.

## Piste
- `HistoryModel.kindOf` : un statut `RUNNING`/`PAUSED` donne un état distinct (ou `SessionRecordUi` le traite comme introuvable / « en cours, à suivre sur l'accueil »).
- Suppression depuis l'historique gardée en base, comme `deleteIfEditable` : par exemple `deleteIfNotActive` qui refuse `RUNNING`/`PAUSED`. L'écran revient alors en arrière avec un message.
- Option produit, à trancher par le PO : ne plus proposer au démarrage une séance dont la fin prévue est passée, ou la retirer de l'historique dès qu'elle démarre (c'est déjà le cas dans la liste).

## Test
`app/src/test/kotlin/app/fuel/feature/history/HistoryQaTest.kt` : `the record of a running session is neither shown as not started nor deletable` (`@Ignore` BUG-039) est à réactiver. Il faut alors supprimer le test « reproduction » voisin.

## Correction (développeur, ticket 016, 29/11/2026)
- `HistoryModel.kindOf` : `RUNNING`/`PAUSED` donnent `RecordKind.IN_PROGRESS`. La fiche, qui suit la base en direct, affiche « Séance en cours » et un bouton « Ouvrir la séance en cours » vers l'écran de la séance. Elle n'offre plus « Enregistrer comme faite », ni les corrections, ni le ressenti, ni « Supprimer » (`SessionRecord.deletable`).
- La suppression est gardée en base : `SessionDao.deleteIfNotActive` est transactionnelle et refuse `RUNNING`/`PAUSED`. Elle passe par `SessionRepository.deleteIfNotActive` et renvoie un booléen. `SessionRecordViewModel.delete` transmet ce résultat, et la route n'appelle `onDeleted` (message + retour) que si la séance a bien été supprimée.
- Tests : le test QA `the record of a running session is neither shown as not started nor deletable` est réactivé (état `IN_PROGRESS`, suppression refusée, séance conservée) et le test de reproduction est retiré. S'y ajoutent `SessionHistoryTest` (suppression refusée en cours et en pause), `HistoryModelTest` et `HistoryScreensTest` (fiche en cours).
