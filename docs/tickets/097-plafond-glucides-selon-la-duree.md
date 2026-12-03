# Ticket 097 — Plafond des glucides selon la durée et option « intestin entraîné »

- **Statut** : terminé (03/12/2026, fusionné dans develop) — statut précédent : en revue — décision du porteur (02/12/2026, P2)
- **Taille** : M
- **Dépendances** : 003 (calcul vélo CAL-1), profil (DataStore, export 017), designer (textes)

## Contexte
Source : étude métier du PO, `docs/revues/2026-12-02-etude-calcul-glucides.md`, §1.4 et P2.
Le plafond doux est de 120 g/h pour tout le monde : valeur d'athlètes à l'intestin entraîné (Podlogar 2022, Viribay 2020). À forte intensité ou forte FTP, le moteur vélo monte à 60–115 g/h dès 1 h 30, au-dessus du consensus (risque digestif, R5).

## User story
En tant que cycliste, je veux que la cible ne dépasse pas ce que mon intestin peut absorber pour la durée de ma sortie, afin d'éviter les troubles digestifs ; et si j'ai entraîné mon intestin, je veux pouvoir l'indiquer pour aller plus haut.

## Critères d'acceptation
- [ ] CA1 : plafond par défaut interpolé selon la durée : 60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h à partir de 2 h 30 (table paramétrable dans `EngineParameters`, sources en KDoc et `engine/SOURCES.md`).
- [ ] CA2 : réglage du profil « intestin entraîné » (désactivé par défaut, DataStore, export / import 017) ⇒ plafond 120 g/h à partir de 2 h 30.
- [ ] CA3 : cible plafonnée ⇒ `CAPPED_AT_SOFT_CAP` avec un texte qui explique la raison, au tutoiement (designer).
- [ ] CA4 : matrice course / trail inchangée (déjà plafonnée à 90 g/h).
- [ ] CA5 : cas du porteur et cas de référence CAL-1 CA2 (35 g/h) inchangés ; tests du plafond adaptés.
- [ ] CA6 : `ENGINE_VERSION` incrémentée ; séances déjà enregistrées gardent leurs paramètres (PRO-3 CA2) ; D1 vélo mise à jour et revalidée par le porteur.

## Notes
- Tables de calibration inchangées (option A du porteur) ; VI par défaut 1,0 conservé.
- Paliers exacts = choix du projet ; relecture par un diététicien ou médecin du sport avant publication (Q12).

## Réalisation (développeur, 02/12/2026)

### Fait
- **Moteur (v7)** : `CyclingParameters` gagne `softCapByDurationHours` (1 h 15 → 60, 2 h → 80, 2 h 30 → 90 g/h) et
  `trainedGutSoftCapByDurationHours` (1 h 15 → 60, 2 h → 80, 2 h 30 → 120 g/h), interpolation linéaire bornée ;
  `softCapGramsPerHour` (120 g/h) devient le plafond **absolu** ; plafond appliqué = `CyclingParameters.softCapAt(durée,
  trainedGut)` = min(absolu, table). Entrée `CyclingInput.trainedGut` (faux par défaut). L'étape `SOFT_CAP` du détail
  affiche le plafond de la durée. Sources en KDoc et `engine/SOURCES.md` (Jeukendrup 2014, ACSM 2016, Smith 2013,
  Pfeiffer 2012, Podlogar 2022, Viribay 2020). `ENGINE_VERSION` 6 → 7 (historique dans `EngineInfo.kt`).
- **Séances enregistrées (PRO-3 CA2)** : les tables valent `null` au constructeur (donc dans un bloc `cycling`
  enregistré en v6 qui ne les contient pas) ⇒ plafond fixe 120 g/h d'origine. Seul `CyclingParameters.DEFAULT` (valeur
  par défaut de `EngineParameters.cycling`) porte les tables.
- **Profil** : `UserProfile.trainedGut` (DataStore, clé `trainedGut`, faux si absente), export / import 017
  (`BackupProfile.trainedGut`, champ facultatif, format inchangé), `ProfileForm.trainedGut`.
- **Calcul de séance** : `SessionRequest.trainedGut` (faux si absent d'une entrée enregistrée), rempli par
  `SessionForm.toRequest` seulement en vélo avec puissance (course, trail, vélo sans capteur : inchangés, CA4).
- **Écran Profil** (Réglages › Profil) : nouvelle section « Glucides pendant l'effort », case « Intestin entraîné »
  (`CheckRow` du formulaire, ligne entière cliquable ≥ 56 dp) avec aide courte ; valeurs lues dans le moteur
  (`TrainedGutFacts`). Pas ajoutée à l'accueil (onboarding) : réglage avancé.
- **Textes** : `engine_warning_capped_at_soft_cap` réécrit (raison : absorption selon la durée), page « Comment c'est
  calculé » (`method_cycling_replacement`) décrit le plafond selon la durée (elle citait « plafonnée à 120 g/h »).
- **Docs** : `docs/architecture.md` §6.1 étape 7 (hors périmètre strict, signalé), rapport
  `engine/build/reports/reference-tables.md` (table du plafond + grilles FTP 210 / 300 W, intestin entraîné) pour la
  revalidation D1.

### Libellés (au tutoiement, à relire par le designer)
- Section : « Glucides pendant l'effort » ; case : « Intestin entraîné ».
- Aide : « Coche si tu t'es habitué à prendre beaucoup de glucides à l'effort sans troubles digestifs. À vélo avec
  capteur de puissance, ta cible peut alors monter jusqu'à 120 g/h à partir de 2 h 30, au lieu de 90 g/h. Désactivé
  par défaut. » (nombres lus dans le moteur, espaces insécables).
- Avertissement `CAPPED_AT_SOFT_CAP` (commun vélo et course) : « Ta cible est ramenée au plafond conseillé pour une
  sortie de cette durée : au-delà, ton intestin risque de ne pas suivre et tu t'exposes à des troubles digestifs. Un
  intestin entraîné à de forts apports en absorbe davantage. »
- Méthode : « … La cible horaire est plafonnée selon la durée, pour rester dans ce que ton intestin absorbe : 60 g/h
  jusqu'à 1 h 15, puis jusqu'à 90 g/h à partir de 2 h 30, ou 120 g/h si tu indiques un intestin entraîné dans ton
  profil. »

### Hypothèses
- Intestin entraîné : paliers communs jusqu'à 2 h, puis montée linéaire 80 → 120 g/h entre 2 h et 2 h 30 (lecture
  littérale du tableau P2 de l'étude). À confirmer par le PO.
- Le plafond de la proposition de ravito (`composition.carbsSoftCapGramsPerHour`, 120 g/h) et l'avertissement
  `PLANNED_CARBS_ABOVE_SOFT_CAP` restent inchangés (hors ticket) : la cible étant déjà plafonnée, la proposition suit.
- Le réglage n'est pas montré pendant l'accueil (onboarding), seulement dans Réglages › Profil.

### Tests
- Nouveaux : `engine/…/cycling/SoftCapByDurationTest.kt` (paliers, interpolation, intestin entraîné, plafond absolu,
  paramètres sans tables, validation, cas du porteur 28,4 g/h et CA2 35 g/h inchangés, cas de l'étude 81 → 80, 102 →
  90, 89,5 → 66,7 g/h, propriétés cible ≤ plafond / monotonie sur une grille) ; `app/…/session/TrainedGutTest.kt`
  (calcul, course inchangée, entrée moteur, ancienne entrée, paramètres v6, formulaire, aide) ; ajouts dans
  `EngineParametersSerializationTest`, `BackupFormatTest`, `ProfileRepositoryTest`, `ProfileScreenTest` (case
  décochée par défaut, ≥ 48 dp, bascule), capture `TrainedGutCaptureTest`.
- **Tests modifiés (raison : nouveau plafond voulu par le ticket)** : `CyclingCarbCalculatorTest` (CA2 : étape
  `SOFT_CAP` 64,44 au lieu de 120, cible inchangée ; 5 h IF 0,85 FTP 300 W : 120 → 90 g/h ; propriété du plafond sur
  `softCapAt`), `CyclingCarbCalculatorQaTest` (V-L10 120 → 80, V-L11 120 → 90, V-P02 120 → 90 g/h),
  `EngineParametersSerializationTest` (`{"cycling":{}}` se relit désormais avec le plafond fixe, plus `DEFAULT`),
  `MethodFactsTest` (version 7 + valeurs du plafond), `AboutMethodScreensTest` (phrase du plafond). Aucun test retiré.

### Comment tester
1. `./gradlew :engine:test :data:testDebugUnitTest :app:testDebugUnitTest`.
2. Appli : Réglages › Profil, FTP 300 W ; nouvelle séance vélo IF 0,76, 3 h ⇒ 90 g/h, avertissement « plafond » ;
   cocher « Intestin entraîné », enregistrer, refaire la séance ⇒ ≈ 102 g/h sans avertissement. 1 h 30 à IF 0,90 ⇒
   ≈ 67 g/h. Course 5 h niveau course ⇒ inchangé (90 g/h).
3. Export puis import : la case est conservée ; un ancien fichier sans la clé ⇒ décochée.
4. Captures : `FUEL_CAPTURES_DIR=… FUEL_CAPTURES_SUFFIX=apres ./gradlew :app:testDebugUnitTest --tests
   "*TrainedGutCaptureTest"` ⇒ `docs/captures/097-profil-bas-{clair,sombre}[-200]-{avant,apres}.png` (non versionnées).

### Reste à faire hors développeur
- CA6 : revalidation D1 vélo par le porteur (rapport `engine/build/reports/reference-tables.md`).
- CA3 : relecture des textes par le designer ; Q12 : relecture des paliers par un diététicien ou médecin du sport.

## Revue + QA (02/12/2026)

Tête relue : `e502b85` (PR #126). Détail des cas : `docs/tests.md` §83.

**Verdict : favorable**, sous réserve de la revalidation D1 vélo par le porteur (CA6) et de la relecture des textes par le designer (CA3). Un défaut mineur fiché pour décision : **BUG-172**.

- CA1 : OK. Paliers, interpolation et bornes conformes ; grille de l'étude (FTP 210 / 300 W × IF 0,60 / 0,76 / 0,90 × 45 min à 5 h) recalculée case par case : toutes les valeurs annoncées par P2 sont retrouvées. Sources en KDoc et `SOURCES.md`.
- CA2 : OK. DataStore, export / import (format inchangé, clé absente = désactivé), réglage transmis seulement en vélo avec puissance. Hypothèse 1 (montée 80 → 120 entre 2 h et 2 h 30) : lecture littérale de P2, acceptable ; à confirmer par le PO (rien ne change à 2 h).
- CA3 : OK techniquement (avertissement ⇔ cible ramenée, étape « Plafond » = plafond de la durée). Textes au tutoiement et exacts ; remarques au designer en §83.1.
- CA4 : OK (course / trail inchangés). CA5 : OK (28,4 et 35 g/h ; tests modifiés justifiés, aucun retiré).
- CA6 : `ENGINE_VERSION` 7 ; un bloc `cycling` v6 se relit avec son plafond fixe de 120 g/h (vérifié avec la configuration de `PersistenceJson`) ; un bloc v7 reste lisible par un lecteur qui ignore les nouvelles clés. Revalidation D1 : à faire par le porteur.
- Hypothèse 2 (plafond du ravito à 120 g/h) : la proposition automatique reste proche de la cible (dépassement < 1 unité), mais l'alerte « plus que le plafond conseillé » n'apparaît plus quand un plan dépasse le plafond de la durée → **BUG-172** (mineur, décision PO ; écart déjà présent en course).
- Hypothèse 3 (réglage absent de l'accueil) : cohérent (réglage avancé).
- Écran : cibles ≥ 48 dp, 200 % sur 360 dp sans texte coupé ni rogné (clair / sombre), aucune couleur ni valeur visuelle nouvelle (`CheckRow` existant).
- Hors périmètre signalé : `docs/architecture.md` §6.1 (une ligne, justifiée).
- Conflits de la vague : 086, 089, 096 (textuels, voir §83.1).

Tests ajoutés : `engine/…/cycling/SoftCapByDurationQaTest.kt` (8), `app/…/settings/TrainedGutQaTest.kt` (2). Suite complète verte (voir §83).

## Suite : décisions du porteur (02/12/2026, sur avis du PO)

Réalisée avec BUG-172 (branche `fix/BUG-172-plafond-seance`, PR vers `integration/vague1`). `ENGINE_VERSION` reste 7 (la v7 n'est pas publiée).

1. **Courbe « intestin entraîné » corrigée** (remplace l'hypothèse 1 du développeur) : montée linéaire directe de 60 g/h à 1 h 15 jusqu'à 120 g/h à 2 h 30, sans palier à 2 h ; 60 g/h jusqu'à 1 h 15, 120 g/h au-delà de 2 h 30. Repères : 1 h 30 → 72 g/h, 2 h → 96 g/h, 2 h 15 → 108 g/h. La courbe entraînée reste au-dessus de la courbe par défaut et non décroissante (test sur une grille de 0 à 6 h). `DEFAULT_TRAINED_GUT_SOFT_CAP_BY_DURATION` = (1,25 h → 60 ; 2,5 h → 120). Sources en KDoc et `engine/SOURCES.md` : Cox 2010 ; Costa 2017 ; Podlogar 2022 ; Viribay 2020 ; Jeukendrup 2014 ; paliers intermédiaires = choix du projet [INCERTAIN] (Q12).
2. **Alerte du plan au-dessus du plafond de la séance** : voir BUG-172.
3. **Texte « plafonné » (`CAPPED_AT_SOFT_CAP`) en 4 variantes** (A effort court, B la case changerait le plafond, C intestin entraîné, D course / trail) ; voir BUG-172.

Tests du 097 modifiés (raison : nouvelle courbe voulue par le porteur) : `SoftCapByDurationTest` (table entraînée 1 h 30 → 72, 2 h → 96, 2 h 15 → 108 ; « l'intestin entraîné ne change rien » ramené à ≤ 1 h 15 ; nouveau test « au-dessus de la courbe par défaut et monotone »), `SoftCapByDurationQaTest` (grille FTP 300 W intestin entraîné : IF 0,76 à 2 h 80 → 81 g/h ; IF 0,90 à 1 h 30 67 → 72 et à 2 h 80 → 96 g/h ; 2 h 15 → 108 g/h). Aucun test retiré.

Revue + QA de la suite (02/12/2026, avec BUG-172, `docs/tests.md` §85) : courbe entraînée conforme (droite vérifiée minute par minute entre 1 h 15 et 2 h 30, ≥ défaut, monotone) ; modifications des tests justifiées ; favorable.
