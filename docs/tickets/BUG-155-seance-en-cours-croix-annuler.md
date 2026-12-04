# BUG-155 — Séance en cours : croix pour annuler une séance démarrée

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — demandé par le porteur sur le S25 (02/12/2026)
- **Gravité** : moyenne (une séance démarrée par erreur ne peut pas être annulée)
- **Lié à** : 015 (séance en cours), 067/068 (écran J), BUG-138 (croix « Fermer » du parcours)

## Constat
Sur l'écran de la séance en cours, on ne peut que mettre en pause ou terminer (appui long). Une séance démarrée par erreur finit forcément dans l'historique.

## Décision du porteur (02/12/2026)
Une petite croix en haut à droite **annule la séance** : après confirmation, la séance redevient « prévue » comme avant le démarrage, rien n'est enregistré dans l'historique.

## Comportement attendu
- Croix (≥ 48 dp, description « Annuler la séance »), en haut à droite, sur fond noir, contraste ≥ 3:1, discrète pour ne pas être touchée par erreur en course (elle n'agit qu'après confirmation).
- Boîte : « Annuler la séance ? — Le chrono et les prises notées seront effacés ; la séance redevient prévue. » Boutons texte « Annuler la séance » / « Continuer », sans mise en avant de l'action destructrice (comme BUG-112).
- Confirmé : chrono arrêté, rappels et notifications de la séance annulés (service de premier plan arrêté), prises marquées « Pris » / « Sauté » remises en attente, statut remis à `PLANNED`, dates de démarrage et pauses effacées ; retour à l'accueil où la séance réapparaît prête à démarrer.
- Le plan de ravito et les horaires enregistrés sont **conservés**.

## Critères d'acceptation
- [ ] CA1 : croix présente pendant la séance (en cours et en pause), ≥ 48 dp.
- [ ] CA2 : « Continuer » ne change rien ; la séance continue.
- [ ] CA3 : « Annuler la séance » remet la séance « prévue » (même id), sans entrée dans l'historique, rappels et notification arrêtés.
- [ ] CA4 : plan et horaires conservés ; les prises reviennent « en attente ».
- [ ] CA5 : survit à la rotation et à la mort du processus (la boîte reste ouverte ou se referme proprement, jamais d'annulation sans confirmation).
- [ ] CA6 : tests dépôt (remise à `PLANNED` en une transaction), ViewModel et Compose.

## Note
Touche les données (transition `RUNNING`/`PAUSED` → `PLANNED`) : vérifier qu'aucune règle du dépôt (`updateCalculation`, BUG-…) ne l'interdit ; si une méthode de dépôt est ajoutée, elle est atomique et testée.

## Réalisation (développeur, 02/12/2026)

### Fait
- **Dépôt** : `SessionDao.cancelStart` / `SessionRepository.cancelStart(sessionId)`, une seule transaction Room, sans migration (aucune colonne ajoutée). Refusé (`false`, rien d'écrit) si la séance n'est ni `RUNNING` ni `PAUSED`. Sinon : statut `PLANNED` (même id), `startedAt`, `pausedAt`, `endedAt` effacés, `pausedTotalMs = 0`, `sipRemindersEnabled = null` (« non démarrée ») ; toutes les prises repassent `PENDING` (`firedAt*` et `actedAt` effacés) ; le stock retiré par une prise « Pris » est rendu (même règle que « Annuler », ticket 049). Plan (éléments) et horaires (prises, intervalle) inchangés. Aucune règle existante ne l'interdisait (`updateCalculation`, `replaceSchedule` ne concernent que `DRAFT`/`PLANNED`).
- **Contrôleur** : `LiveSessionActions.cancel()` / `LiveSessionController.cancel()`, sous le verrou des rappels : base d'abord, puis (hors annulation de coroutine) alarmes annulées (clés du plan, du dernier état publié et une par prise, comme `stopAllAndRun`), marqueur d'appareil effacé, notifications de prise retirées, état publié vidé et **service de premier plan arrêté** (`syncService(null)` → `LiveSessionService.stop`, notification permanente retirée). Une alarme ou une action de notification arrivée après ne trouve plus de séance active et est ignorée (comportement existant de `onAlarm` / `decide`).
- **ViewModel** : `LiveSessionViewModel.cancel(onCancelled)` (action « live-cancel », erreurs remontées au gestionnaire commun, ticket 044).
- **Écran** : croix 48 dp en haut à droite (à côté de la pastille d'état), en cours et en pause, absente en mode « prête » ; icône gris clair (`onSurfaceVariant` sur noir, contraste AA), description « Annuler la séance ». Boîte « Annuler la séance ? » avec deux boutons texte de même poids « Annuler la séance » / « Continuer » ; état de la boîte en `rememberSaveable` (rotation, mort du processus). Confirmé : retour à l'accueil (`popBackStack` jusqu'à l'accueil, sinon navigation vers l'accueil) dans `FuelApp.kt` (seul ajout hors `feature/live` : le paramètre `onCancelled` de la route).
- Nouveaux fichiers : `res/values/strings_live_cancel.xml`, `res/drawable/ic_live_close.xml` (icône propre à l'écran pour ne pas entrer en conflit avec BUG-138).

### Comment tester
- Auto : `SessionCancelStartTest` (data : transaction, stock rendu, statuts refusés), `LiveSessionControllerTest` (2 tests BUG-155 : alarmes, service, notifications, marqueur, alarme tardive ignorée, redémarrage possible), `LiveSessionViewModelTest` (2 tests), `LiveSessionCancelScreenTest` (CA1, CA2, CA3, CA5).
- Sur téléphone : démarrer une séance, noter une prise « Pris », mettre en pause, toucher la croix → « Continuer » ne change rien ; retoucher → tourner l'écran (la boîte reste) → « Annuler la séance » : retour à l'accueil, la séance est « prévue » et prête à démarrer, plus de notification « Séance en cours », aucune entrée dans l'historique, stock du produit rendu ; la redémarrer : chrono à 0, prises en attente.
- Captures (non versionnées) : `docs/captures/BUG-155-156-{avant,apres}-*.png` (clair, sombre, 200 %), dont `apres-confirmation-*`.

### Hypothèses
- Intervalle des prises et rythme d'hydratation figés au démarrage sont **conservés** (« horaires conservés ») ; seule l'option « gorgées » est remise à `null`. Conséquence mineure : si le rythme venait du profil, il reste figé à sa valeur du démarrage.
- Une séance annulée dont l'heure de fin **prévue** est déjà passée apparaît dans l'historique comme toute séance prévue non faite (« à enregistrer a posteriori », comportement existant du ticket 016) ; elle n'y figure pas comme séance faite.
- Les ajouts manuels de prise (`addManualIntake`) ne sont appelés nulle part dans l'appli : aucune prise n'est supprimée, toutes sont remises en attente.
- Libellés renommés : aucun.

## Revue + QA (02/12/2026)

**Verdict : vert, prêt à fusionner** (aucun bloquant). Détail : `docs/tests.md` §74.

- Revue : `cancelStart` atomique (une `@Transaction` Room), refus hors `RUNNING` / `PAUSED`, même id, dates effacées, prises `PENDING`, stock rendu par `syncStock` (049), plan et horaires intacts. Contrôleur : base d'abord, effets sous `NonCancellable` sous le verrou ; mêmes clés d'alarmes que `stopAllAndRun`. Écran : croix 48 dp, `rememberSaveable`, boîte à deux boutons texte de même poids. `FuelApp.kt` : ajout minimal (paramètre `onCancelled`) ; **conflit textuel attendu avec BUG-138** (`closeFlow`, même fichier), trivial.
- CA1 à CA6 : OK (tests du développeur + QA). Ajouts QA : `LiveSessionCancelQaTest` (contraste croix ≥ 3:1 et boîte ≥ 4,5, retour système sans annulation, 200 % sur 360 dp clair et sombre) ; `LiveSessionControllerTest` : séance terminée refusée, deux annulations simultanées (effets une seule fois), actions tardives de notification ignorées, mort du processus entre la transaction et les effets (service arrêté au relancement, alarme restée ignorée, redémarrage possible).
- À confirmer par le PO : intervalle et rythme d'hydratation figés au démarrage restent figés après l'annulation (hypothèse du développeur, conséquence mineure).
- Build : `spotlessCheck`, `lintDebug`, `assembleDebug` verts ; appli 1 608 tests (108 ignorés), données 161 (1), moteur 439, 0 échec.
- Reste à voir sur le S25 : notifications et service réellement retirés (`dumpsys activity services`), retour à l'accueil avec la séance « prévue », redémarrage immédiat, stock rendu, mort du processus réelle boîte ouverte.
