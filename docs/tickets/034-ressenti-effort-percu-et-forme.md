# Ticket 034 — Ressenti de fin de séance : effort perçu et forme, avec émoticônes

- **Statut** : en revue — branche `feature/034-ressenti-effort-forme` ; captures à valider par le porteur avant merge
- **Taille** : M
- **Dépendances** : 016 (formulaire de ressenti, historique)
- **Réf.** : HIS-2, docs/design/principes.md

## Besoin (porteur)
Revoir le formulaire de ressenti de fin de séance (016) sur le modèle de ce que proposent les montres de sport en fin d'activité (Garmin cité en exemple). Le porteur veut deux questions principales :
1. **Intensité ressentie de la séance** : de « très facile » à « très difficile ».
2. **Forme à la fin de la séance** : par exemple de « très faible » à « très fort », en passant par « normal ».

Chaque niveau est illustré par une **émoticône**.

L'inspiration est fonctionnelle seulement. Les libellés, les émoticônes et le style sont **propres à l'appli** : aucun texte, pictogramme ni visuel repris de Garmin (règle « ne pas copier » de CLAUDE.md, ENF-12).

## Critères d'acceptation
- [ ] CA1 : question « Comment as-tu trouvé la séance ? », échelle d'effort perçu de très facile à très difficile. Le nombre de niveaux (5, ou 10 avec regroupements) est à choisir par le PO, avec justification (échelle d'effort perçu reconnue en endurance).
- [ ] CA2 : question « Comment te sens-tu à la fin ? », 5 niveaux de très faible à très fort, « normal » au milieu.
- [ ] CA3 : une émoticône originale par niveau (vectorielle, palette validée, lisible en clair et en sombre), plus un libellé texte. La couleur ne porte jamais seule l'information.
- [ ] CA4 : le confort digestif reste disponible : c'est la donnée clé d'une appli de nutrition. Il peut devenir une 3ᵉ question compacte ou rester parmi les symptômes ; le PO tranche. Symptômes et note libre restent facultatifs.
- [ ] CA5 : remplissable en 2 à 3 appuis, en moins de 30 s, sans clavier. « Plus tard » est conservé.
- [ ] CA6 : persistance avec une migration Room automatique (schéma exporté, test). Les ressentis déjà saisis (énergie 1–5, confort 1–5) restent lisibles et affichés dans l'historique, avec une correspondance documentée (par exemple énergie → forme).
- [ ] CA7 : la fiche de séance de l'historique (016) et l'export/import (017) suivent le nouveau modèle.
- [ ] CA8 : cibles ≥ 48 dp, accessibilité minimale (libellés). Captures `docs/captures/034-*.png` en clair et en sombre, validées par le porteur.

## Décision PO (30/11/2026)

Ce sont des propositions du PO. Le porteur tranche, en particulier sur les points marqués **[à valider porteur]**.

Sources :
- Borg 1982 (échelle CR-10) ;
- Foster et al. 2001, *J Strength Cond Res* (sRPE : effort de séance × durée) ;
- Haddad et al. 2017, *Front Neurosci* (revue de validité du sRPE) ;
- Pfeiffer et al. 2012, *Med Sci Sports Exerc* (troubles digestifs en endurance : un trouble est « sévère » quand il gêne la performance) ;
- Costa et al. 2017, *Aliment Pharmacol Ther* (évaluation des symptômes digestifs à l'effort).

### 1. Effort perçu : échelle de 1 à 10, avec 5 regroupements illustrés
- **Choix : 10 niveaux, stockés de 1 à 10** (`rpe`, entier, nullable). C'est l'adaptation CR-10 utilisée pour le sRPE, l'échelle d'effort de séance la plus validée en endurance (consensus, Foster 2001, Haddad 2017). Une échelle à 5 niveaux interdirait plus tard une charge de séance comparable aux outils des entraîneurs. Le 0 (« repos ») de Foster est retiré : une séance enregistrée a forcément demandé un effort (choix du projet).
- **Usage futur, hors 034** : charge de séance = `rpe` × durée réelle en minutes, hors pauses. Ne rien afficher en 034, mais garder la donnée exploitable.
- **Saisie en 1 appui** : une grille de 2 rangées de 5 boutons numérotés (1 à 5, puis 6 à 10), d'au moins 56 dp. Au-dessus, **5 émoticônes**, une par paire de niveaux. Sous la grille, le libellé et le repère du niveau choisi. Sur 360 dp, une rangée de 10 ne tient pas à 48 dp.
- **Consigne** sous la question, une ligne : « Note la séance dans son ensemble, pas seulement la fin. » Foster recommande de noter la séance dans sa globalité. La noter tout de suite à la fin, et non 30 min après, reste un écart acceptable (fourchette publiée).
- **Libellés** (choix du projet, textes originaux). Le repère « parole » s'appuie sur le test de la parole, un usage courant en endurance.

| Niveau | Groupe (émoticône) | Libellé | Repère affiché |
|---|---|---|---|
| 1 | Très facile | Très facile | Récupération, aucun effort ressenti |
| 2 | Très facile | Facile | Tu parles sans gêne |
| 3 | Modéré | Modéré | Tu parles encore en phrases |
| 4 | Modéré | Assez soutenu | Le souffle commence à se faire sentir |
| 5 | Soutenu | Soutenu | Phrases courtes seulement |
| 6 | Soutenu | Difficile | Il faut s'appliquer pour tenir |
| 7 | Très difficile | Très difficile | Quelques mots à la fois |
| 8 | Très difficile | Très dur à tenir | Tu as dû t'accrocher |
| 9 | Maximal | Extrêmement difficile | Presque rien en réserve |
| 10 | Maximal | Maximal | Impossible d'en faire plus |

- Question : « Comment as-tu trouvé la séance ? » (CA1, inchangée).

### 2. Forme à la fin : 5 niveaux
- Question : « Ta forme à la fin de la séance ? ». Les libellés s'accordent avec « forme » : aucun accord selon le genre de la personne (P2 est une traileuse).
- Stockage `form`, de 1 à 5 (nullable).

| Niveau | Libellé | Repère affiché |
|---|---|---|
| 1 | Très faible | Plus rien dans les jambes |
| 2 | Faible | Fatigue marquée |
| 3 | Normale | Comme d'habitude après ce type de séance |
| 4 | Forte | De la réserve |
| 5 | Très forte | Encore beaucoup de réserve |

- Les deux questions mesurent deux choses différentes. On peut finir une séance « Très difficile » avec une forme « Forte », et c'est ce croisement qui intéresse une appli de nutrition. Une forme « Très faible » après une séance modérée est un signal possible de sous-alimentation, à exploiter dans HIS-4 (V2). Aucun conseil n'est donné en 034.

### 3. Confort digestif : 3ᵉ question compacte, à 4 niveaux
- **Choix : une vraie question, pas une simple case parmi les symptômes.** C'est la donnée qui permet de juger un plan glucidique : la tolérance digestive est le premier facteur limitant au-delà de 60 g/h (consensus). Une case à cocher ne distingue pas « rien » de « pas répondu ».
- **4 niveaux, sans milieu neutre.** La digestion se mesure de « aucun trouble » à « trouble sévère », pas entre deux pôles. Le haut de l'échelle est défini par l'**impact sur l'effort**, comme le critère « sévère » de Pfeiffer 2012 : c'est plus fiable et plus utile qu'un « mauvais » abstrait. Choix du projet, fondé sur une fourchette publiée.
- Question : « Ta digestion pendant la séance ? ». Stockage `digestion`, de 1 à 4 (nullable).

| Niveau | Libellé |
|---|---|
| 1 | Rien à signaler |
| 2 | Gêne légère |
| 3 | Gêne marquée |
| 4 | J'ai dû ralentir ou m'arrêter |

- **Symptômes** : ils restent facultatifs et visibles sous la question. Le PO propose deux changements **[à valider porteur]** :
  - remplacer « Crampes » par **« Crampes musculaires »** : ce mot est ambigu en français, entre crampe musculaire et crampe d'estomac ;
  - ajouter **« Maux de ventre »**.

  Le reste est inchangé : Nausée, Ballonnements, Fringale, Envie pressante.
- **Nombre d'appuis (correction de CA5) [à valider porteur]** : 3 choix + « Enregistrer », soit **4 appuis**, toujours en moins de 30 s et sans clavier. « Enregistrer » s'active quand les 3 questions ont une réponse. **Aucune présélection** : une digestion présélectionnée à « Rien à signaler » enregistrerait des « aucun trouble » qui n'ont jamais été déclarés. « Plus tard » est conservé.

### 4. Correspondance des anciens ressentis (CA6)
- **Énergie 1–5 → forme 1–5, valeur pour valeur** : Très faible → Très faible, Faible → Faible, Correcte → Normale, Bonne → Forte, Excellente → Très forte. L'échelle et le sens sont les mêmes, la migration peut donc copier les valeurs. Le libellé « Correcte » devient « Normale ».
- **Confort digestif 1–5 : aucune conversion.** L'ancienne échelle n'avait pas de repère « impact sur l'effort ». Convertir vers 4 niveaux inventerait une précision qu'on n'a pas (« Bon » peut vouloir dire « rien » ou « gêne légère »). L'ancienne valeur est conservée telle quelle, en lecture seule. La fiche l'affiche « Digestion (ancienne échelle) : Bon, 4 sur 5 », et `digestion` reste vide. Si l'utilisateur modifie ce ressenti, la nouvelle question s'affiche sans réponse, et la valeur ancienne est gardée tant qu'aucune nouvelle réponse ne la remplace.
- **Effort perçu** : il reste vide pour les anciennes séances (« Effort non noté »). Aucune valeur n'est inventée.
- **Export/import (017)** : il porte `rpe`, `form`, `digestion` et le champ ancien `digestiveComfortLegacy`. Un ancien export importé suit la même correspondance. Les noms de colonnes sont laissés à l'architecte et au développeur.
- **Liste de l'historique** : afficher « Effort 7/10 · Forme Forte · Digestion : Gêne légère ». La digestion est toujours écrite en clair et jamais en note chiffrée, pour qu'on ne lise pas « 1/4 » comme une mauvaise note.

### 5. Émoticônes (indications pour le designer, à valider par le porteur)
- **Style propre à l'appli** : un trait vectoriel dans le style des icônes de l'appli, sur la palette validée. Pas de visage jaune façon emoji standard. On ne reprend ni la forme, ni la couleur, ni la disposition des visages d'une montre ou d'une appli existante (ENF-12). Le libellé texte est toujours présent et la couleur ne porte jamais seule l'information (CA3).
- **Effort (5 groupes)** : les visages expriment l'**intensité, pas un jugement**. Une séance très dure n'est pas une mauvaise séance : ne pas utiliser de rouge « danger » ni de visage triste.
  1. Très facile : visage détendu, yeux mi-clos, léger sourire.
  2. Modéré : yeux ouverts, sourire discret.
  3. Soutenu : bouche droite, sourcils un peu froncés, l'air concentré.
  4. Très difficile : dents serrées, yeux plissés, une goutte de sueur.
  5. Maximal : yeux fermés serrés, bouche grande ouverte (souffle court), deux gouttes.
- **Forme (5 niveaux)** : les visages expriment l'énergie restante.
  1. Très faible : paupières tombantes, bouche ondulée, tête un peu penchée.
  2. Faible : yeux fatigués, coins de la bouche vers le bas.
  3. Normale : visage neutre, bouche droite.
  4. Forte : sourire franc.
  5. Très forte : grand sourire, sourcils levés, yeux bien ouverts.
- **Digestion (4 niveaux)** : utiliser un **pictogramme de ventre ou d'estomac**, pas un visage, pour ne pas confondre cette question avec les deux autres :
  1. ventre calme ;
  2. une petite onde ;
  3. deux ondes ;
  4. trois ondes avec un signe d'arrêt.
- Toutes les émoticônes doivent être lisibles à 32 dp, en clair et en sombre, en plein soleil (contraste AA).

### Santé (R5)
- Rien de prescriptif en 034. Par la suite, des troubles digestifs « Gêne marquée » ou pires, répétés, ou une forme « Très faible » fréquente pourraient déclencher un message suggérant un entraînement de l'intestin ou l'avis d'un professionnel. Tout texte de ce type devra être relu par un professionnel de santé qualifié avant publication (Q12).

## Décision du porteur (30/11/2026)
Réponses du porteur aux points marqués « à valider » par le PO :
- **Effort perçu sur 5 niveaux simples**, et non 1 à 10 : très facile, facile, modéré, difficile, très difficile. La charge de séance future se calculera sur cette échelle à 5 niveaux.
- **3 questions** : effort, forme à la fin et digestion (4 niveaux, proposition du PO). L'écart avec CA5 est accepté : 4 appuis avec « Enregistrer », toujours en moins de 30 s.
- **Symptômes** : liste inchangée (pas de « Crampes musculaires » ni de « Maux de ventre »).
- **Remarque du porteur** : « il faut revoir le système de note de la séance, surtout l'affichage ». Le ticket revoit donc aussi l'affichage du ressenti dans la fiche de séance de l'historique (016) et dans la liste : émoticônes et libellés plutôt que des notes chiffrées.

## Réalisation (développeur, 30/11/2026)

### Ce qui a été fait
- **Modèle (`data`)** : `FeedbackEntity` passe à `effort` (1–5), `form` (1–5), `digestion` (1–4) et `digestiveComfortLegacy` (1–5, lecture seule), tous nullables, avec leurs bornes (`EFFORT_RANGE`…) et `isWithinScales`. Nom `effort` plutôt que `rpe` : l'échelle n'est plus le CR-10 (décision du porteur).
- **Migration Room v6 → v7 automatique** (`FeedbackScalesMigration`, `@RenameColumn`) : `energy` → `form` (valeur pour valeur), `digestiveComfort` → `digestiveComfortLegacy` ; `effort` et `digestion` vides. Schéma `data/schemas/…/7.json` exporté.
- **Export/import (017)** : `BACKUP_FORMAT_VERSION` = 2, ressenti `{ effort, form, digestion, digestiveComfortLegacy, symptoms, comment, createdAt }`. Un fichier au format 1 est converti avant lecture (`energy` → `form`, `digestiveComfort` → `digestiveComfortLegacy`), puis contrôlé comme les autres. Chaque note est vérifiée dans son échelle, sinon le fichier est refusé.
- **Formulaire** : 3 questions (« Comment as-tu trouvé la séance ? » avec la consigne Foster, « Ta forme à la fin de la séance ? », « Ta digestion pendant la séance ? »). Chaque question est une rangée de tuiles avec une émoticône de 32 dp et un libellé, de 56 dp de haut au moins et espacées de 8 dp. Aucune présélection. Le repère du niveau choisi s'affiche dessous (effort et forme). Symptômes inchangés. « Enregistrer » s'active quand les 3 questions ont une réponse (4 appuis). « Plus tard » est conservé.
- **Ancien ressenti modifié** : la forme est pré-remplie, l'effort et la digestion restent à choisir, et l'ancienne note s'affiche (« Ancienne échelle : Bon. Ta réponse la remplacera. »). À l'enregistrement, la nouvelle digestion remplace l'ancienne valeur.
- **Historique** : il n'y a plus de note chiffrée.
  - Liste : 3 colonnes « Effort / émoticône / Difficile ».
  - Fiche : une ligne par question (émoticône, nom, libellé).
  - Ancien ressenti : « Effort : Non noté » et « Forme : Normale ». La digestion s'affiche « Bon (ancienne échelle) » dans la liste et « Digestion (ancienne échelle) : Bon » dans la fiche, sans émoticône.
- **Émoticônes** : 14 dessins vectoriels originaux au trait (`res/drawable/ic_feeling_*.xml`), teintés vert sapin (`primary`), ou `onPrimary` sur la tuile choisie.
  - Tête en « galet » (carré très arrondi), sans visage jaune ni rouge, à 7,5:1 de contraste en clair comme en sombre.
  - Visages d'effort et de forme selon les indications du PO, ramenées à 5 niveaux d'effort : la goutte apparaît à « Difficile », 2 gouttes à « Très difficile ».
  - Digestion : estomac avec 0 à 3 ondes et un signe d'arrêt au niveau 4.
- **Repères d'effort (5 niveaux, choix du projet à valider)** : à partir du test de la parole proposé par le PO :
  - Très facile : aucun effort ressenti ;
  - Facile : tu parles sans gêne ;
  - Modéré : tu parles encore en phrases ;
  - Difficile : phrases courtes seulement ;
  - Très difficile : quelques mots à la fois, rien en réserve.

### Comment tester
- `./gradlew spotlessCheck lint test assembleDebug`.
- Tests ajoutés ou modifiés :
  - `FeedbackMigrationTest` (v6 → v7, cascade conservée) ;
  - `BackupFormatTest` (format 2, import d'un fichier au format 1, bornes) ;
  - `FeedbackScalesTest`, `HistoryModelTest` (ancien ressenti) ;
  - `HistoryScreensTest` (3 choix + enregistrer, aucune présélection, tuiles ≥ 56 × 48 dp, fiche ancien et nouveau ressenti) ;
  - `HistoryQaScreensTest`, `HistoryQaTest`, `HistoryViewModelTest`.
- À la main : terminer une séance, remplir les 3 questions en moins de 30 s, puis vérifier la liste et la fiche. Avec une base créée avant ce ticket, les anciens ressentis doivent s'afficher « Effort : Non noté », avec la forme et la digestion en « ancienne échelle ». Exporter, puis réimporter : rien ne doit changer. Importer un ancien export (format 1) : il doit être accepté.
- Captures (clair et sombre), générées par `HistoryCaptureTest` avec `FUEL_CAPTURES_DIR` : `docs/captures/034-ressenti-*`, `034-ressenti-rempli-*`, `034-liste-*`, `034-fiche-*`, `034-fiche-ancien-*`.

### Points à surveiller
- Tutoiement : tranché par le porteur le 30/11 (tutoiement partout) ; le formulaire le garde, le reste de l'appli passe au tutoiement au ticket 041.
- Libellés coupés au milieu des mots dès 130 % de police : BUG-050, corrigé (disposition adaptative, voir la fiche du bug).
- `docs/architecture.md` (§ 5.2, § 5.4, tableau des écrans) a été mis à jour pour le nouveau modèle : à relire par l'architecte.
- Les captures 016 ne sont plus régénérées (le test produit désormais les captures 034).

## Revue et QA (30/11/2026)

Une seule passe, revue de code et QA (décision du porteur), sur d1be6ec avec `develop` intégré. Détail dans `docs/tests.md` § 26.

**Verdict : à corriger avant merge**, pour un seul défaut, BUG-050 (majeur, lisibilité). Le reste est conforme. La suite `spotlessCheck lint test assembleDebug` est verte : 1 215 tests, 36 ignorés.

| CA | Résultat |
|---|---|
| CA1 | conforme à la décision du porteur : effort sur 5 niveaux, avec la consigne Foster |
| CA2 | conforme : 5 niveaux, « Normale » au milieu |
| CA3 | partiel : 14 émoticônes originales, lisibles à 32 dp en clair et en sombre, libellé toujours écrit. En revanche, les libellés sont **coupés au milieu des mots dès 130 % de police** (BUG-050) |
| CA4 | conforme : digestion en 3ᵉ question à 4 niveaux, symptômes et note facultatifs |
| CA5 | conforme : 4 appuis (écart accepté par le porteur), aucune présélection, « Plus tard » n'enregistre rien (Q-RS07, Q-RS08) |
| CA6 | conforme : migration v6 → v7 automatique et sans perte sur une base réaliste, cascade conservée, correspondance documentée (Q-RS01, Q-RS02) |
| CA7 | conforme : fiche et liste sans note chiffrée ; vrai export au format 1 importé ; aller-retour au format 2 ; ancien ressenti modifié puis exporté et importé (Q-RS03 à Q-RS06) |
| CA8 | cibles ≥ 56 dp, y compris à 200 % (Q-RS10) ; libellés d'accessibilité présents. **Captures à valider par le porteur** |

Bug ouvert :
- BUG-050 : libellés des tuiles coupés au milieu des mots dès 130 % de police.

Remarques à trancher (pas de bug) :
- le pictogramme « Rien à signaler » ressemble à une flèche « actualiser » ;
- import plus permissif : format 1 sans `energy`, ressenti au format 2 entièrement vide ;
- tutoiement du formulaire, alors que le reste de l'appli vouvoie.

### Corrections après revue et QA (développeur, 30/11/2026)
- **BUG-050** corrigé : les tuiles passent sur une rangée, puis deux rangées équilibrées, puis en liste verticale selon la place, et aucun mot n'est coupé à 100, 130 et 200 % à 360 dp. Les tests QA sont réactivés.
- **Pictogramme de digestion** redessiné : l'estomac est désormais une silhouette fermée (deux parois d'œsophage, petite courbure), sans bout enroulé, donc il ne ressemble plus à une flèche « actualiser ». « Rien à signaler » est un ventre calme sans onde. Les niveaux 2 à 4 gardent leurs ondes et le signe d'arrêt, sur la même silhouette.
- **Import** : au format 2, un ressenti dont les 4 notes sont absentes est refusé comme incohérent (`FeedbackEntity.hasAnyRating`). Test : `BackupFormatTest > a format 2 feedback without any rating is refused`.
- Captures 034 régénérées.
