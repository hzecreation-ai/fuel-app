# Ticket 097 — Plafond des glucides selon la durée et option « intestin entraîné »

- **Statut** : en revue — décision du porteur (02/12/2026, P2)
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
