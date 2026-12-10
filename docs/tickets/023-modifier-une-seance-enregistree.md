# Ticket 023 — Modifier une séance enregistrée

- **Statut** : terminé (fusionné, PR #3, 28–29/11/2026) ; était en revue (développeur, 28/11/2026, branche `feature/023-modifier-seance`) — **prioritaire** (remarque du porteur en test sur son S25, 28/11/2026), à traiter avec / juste après le 022, avant le 015
- **Taille** : M
- **Dépendances** : 010 (saisie/résultat, instantané), 013 (ravito), 014 (horaires), 008 (`SessionRepository`)
- **Réf.** : CAL-1/2, HYD-1, RAV-2/4

## Constat
Une fois une séance enregistrée, on ne peut plus changer ses paramètres (durée, heure/jour de départ, sport, intensité, météo…). Il faut pouvoir la corriger.

## User story
En tant que sportif, je veux modifier une séance prévue (durée, départ, intensité, météo…), afin de garder mes besoins, mon ravito et mes horaires à jour sans recréer la séance.

## Critères d'acceptation
- [x] CA1 : depuis l'accueil (séance prévue) et depuis le résultat d'une séance enregistrée, une action « Modifier la séance » ouvre le formulaire pré-rempli avec **toutes** les valeurs de la séance (sport, jour et heure de départ, durée, mode et intensité, parcours trail, température/humidité, origine Intervals conservée).
- [x] CA2 : « Calculer » recalcule ; « Mettre à jour la séance » remplace l'instantané (entrées, paramètres moteur, détail, cibles, version moteur) **sur la même séance** (pas de doublon, même id).
- [x] CA3 : impact sur le ravito et les horaires :
  - changement de l'heure/du jour de départ seulement : plan et horaires conservés (heures relatives inchangées, heures réelles recalculées) ;
  - changement de durée/intensité/sport/météo : les cibles changent → le plan est conservé mais réévalué (jauges/avertissements à jour) et l'utilisateur est prévenu que **les horaires doivent être recalculés** (prises PENDING régénérées à la demande ; message clair avant d'écraser des ajustements manuels).
- [x] CA4 : seules les séances `DRAFT`/`PLANNED` sont modifiables ; une séance en cours ou terminée reste en lecture seule (le ressenti/historique relève du 016).
- [x] CA5 : une séance venant d'Intervals.icu garde son origine et son id externe ; le travail prévu est effacé si durée/IF changent (règle BUG-024).
- [x] CA6 : supprimer une séance prévue (avec confirmation) — utile si l'entraînement est annulé.
- [x] CA7 (porteur, 28/11/2026, en test sur S25) : supprimer une séance prévue **directement depuis son bloc sur l'accueil** (action « Supprimer » sur la carte, avec confirmation), en plus du bouton du formulaire d'édition.
- [x] Survie à la rotation / mort du processus, accessibilité, textes FR ; tests ViewModel/dépôt (mise à jour sans doublon, conservation du plan, régénération des horaires) et Compose.

## Hors périmètre
Modifier une séance terminée (016), historique des versions d'une séance.

## Réalisation (développeur, 28/11/2026)

### Ce qui a été fait
- **Données** (`:data`) : `SessionRepository.updateCalculation(id, instantané, resetSchedule)` — transaction Room (`SessionDao.updateCalculation`) qui remplace l'instantané **sur la même ligne** (paramètres de séance, `inputsJson`, `paramsJson`, `calcDetailsJson`, cibles, version moteur) en conservant id, statut, dates de déroulement, pauses et `intakeIntervalMin` ; le plan (éléments) n'est jamais touché ; `resetSchedule` supprime seulement les prises `PENDING`. Refus (`NOT_EDITABLE`) pour une séance `RUNNING`/`PAUSED`/`DONE`/`ABANDONED`, `NOT_FOUND` sinon. `deletePlanned(id)` supprime une séance `DRAFT`/`PLANNED` seulement (cascade : plan, prises, ressenti). Aucune migration.
- **Pré-remplissage** (`SessionEditing`, pur) : `formOf(séance)` reconstruit le formulaire depuis l'entrée moteur figée (`inputsJson`, repli sur les colonnes si illisible) : sport, jour/heure (date précise si ni aujourd'hui ni demain, y compris passée), durée, mode et intensité, parcours trail, température/humidité avec la source (`AUTO` reste lié au départ : le déplacer la rend manuelle, BUG-019), travail prévu lié à la durée/intensité (BUG-024) et origine Intervals.icu (CA5). `changeOf` classe la modification : `NONE`, `START_ONLY`, `TARGETS`.
- **ViewModel** (`NewSessionViewModel`, paramètre `editSessionId`) : lit la séance, la prend comme référence (`savedRecord`) ⇒ « Séance enregistrée » tant que rien ne change, « Mettre à jour la séance » sinon. À la mise à jour : départ seul ⇒ plan et horaires gardés (décalages relatifs inchangés, heures réelles recalculées par l'écran Horaires) ; besoins modifiés **et** prises enregistrées ⇒ dialogue « Recalculer les horaires ? » avant d'effacer les prises `PENDING` (ajustements manuels compris), puis message « horaires à recalculer » sur le résultat. Séance démarrée/terminée/introuvable ⇒ écran en lecture seule. « Supprimer la séance » avec confirmation. Survie à la mort du processus : saisie, étape, référence et confirmations dans le `SavedStateHandle`. Le parcours « Nouvelle séance » (BUG-014) passe aussi par `updateCalculation` (statut et intervalle conservés).
- **Écrans** : route `home/session/{id}/edit` ; carte « Séances prévues » de l'accueil : bouton « Modifier la séance » (libellé TalkBack « Modifier la séance : vélo… ») et mention « Horaires des prises à recalculer » (plan présent, horaires déjà calculés une fois puis effacés) ; formulaire titré « Modifier la séance », sans « Choisir une séance Intervals.icu », bouton « Supprimer la séance » (rouge, 48 dp) ; résultat d'une séance enregistrée : « Composer le ravito » + « Modifier la séance » (saisie manuelle comme Intervals.icu ; « Modifier les paramètres » reste tant que le résultat n'est pas enregistré). Textes dans `strings_session_edit.xml`.
- Le plan est **réévalué** sans code supplémentaire : « Composer le ravito » relit les cibles de la séance mise à jour (jauges et avertissements à jour).

### Comment tester
- Auto : `./gradlew :data:testDebugUnitTest --tests "*SessionUpdateTest"` (dépôt : même id, plan/horaires/statut conservés, effacement des seules prises `PENDING`, refus hors `DRAFT`/`PLANNED`, suppression) ; `./gradlew :app:testDebugUnitTest --tests "*SessionEdit*"` (`SessionEditingTest` pur : pré-remplissage complet aller-retour, dates, BUG-019/024, repli FTP, nature du changement ; `SessionEditViewModelTest` : CA1–CA6, confirmation annulée/acceptée, mort du processus ; `SessionEditScreenTest` Compose : carte de l'accueil, dialogue, message du résultat, suppression, lecture seule).
- Manuel : accueil › séance prévue avec ravito et horaires › « Modifier la séance » › changer l'heure › Calculer › « Mettre à jour la séance » : aucun dialogue, horaires inchangés (heures réelles décalées). Puis changer la durée › Calculer › « Mettre à jour » : dialogue « Recalculer les horaires ? » ; confirmer : message sur le résultat, accueil « Horaires des prises à recalculer », « Horaires des prises » propose un nouveau calcul à enregistrer, « Composer le ravito » montre le plan face aux nouvelles cibles. « Supprimer la séance » › confirmer : retour à l'accueil, message « Séance supprimée ».

### Hypothèses / limites
- Jour de départ : choix « Aujourd'hui » / « Demain » ou date d'origine conservée (pas de sélecteur de date : hors périmètre, comme au 018).
- « Besoins modifiés » = toute différence de l'entrée moteur (durée, intensité, sport, météo, parcours, **ou profil** : FTP/poids/transpiration modifiés depuis l'enregistrement).
- Dialogue de recalcul seulement s'il existe des prises `PENDING` enregistrées ; sans horaires, la mise à jour est directe.
- La carte Intervals.icu d'une séance déjà enregistrée (022, CA4) ouvre toujours la composition ; l'action « Modifier la séance » est sur la carte « Séances prévues ».
- Choisir une autre séance Intervals.icu n'est pas proposé en modification (cela remplacerait la séance ; créer une nouvelle séance à la place).

## Revue + QA + corrections (28/11/2026)
- **CA7 codé** : carte « Séances prévues » de l'accueil, boutons « Modifier la séance » | « Supprimer » (rouge, 48 dp, TalkBack « Supprimer la séance : vélo… ») ; confirmation commune avec le formulaire (`DeleteSessionDialog`, état conservé à la rotation) ; `HomeViewModel.deletePlanned` (refus hors `DRAFT`/`PLANNED`) ; message « Séance supprimée ».
- **Revue** : diff sain (transaction Room, pas de doublon, CA4 vérifié côté DAO). Point corrigé : une suppression qui échoue parce que la séance n'existe plus (supprimée depuis l'accueil) affichait « en lecture seule » ; elle affiche désormais « Cette séance n'existe plus ».
- **QA** : test Compose `SessionEditScreenTest` « CA7 » (annuler conserve la séance ; confirmer supprime séance, plan et horaires, la carte disparaît). `spotlessCheck :app:lintDebug :app:testDebugUnitTest :data:testDebugUnitTest :app:assembleDebug` : **BUILD SUCCESSFUL**, 366 tests, 0 échec, 4 ignorés. Pas d'essai sur appareil.
