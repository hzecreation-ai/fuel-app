# Ticket 125 — Site Kerozen et fiche Play Store : ajouter le triathlon

- **Statut** : Revue + QA verte (11/12/2026) — capture 8 et rendus à montrer au porteur avant fusion
- **Taille** : S
- **Agents** : designer-ux (textes, choix et recadrage des captures : cette fiche), developpeur (site, fichiers de la fiche, images), qa (revue + QA)
- **Dépendances** : 085-d4 (triathlon visible, fusionné), 123 et 124 (perte cumulée, marge d'eau partagée), BUG-214 ; 121 (site natation, modèle de ce ticket) ; 021 (fiche Play Store)
- **Version visée** : 1.1.0
- **Hors périmètre** : la publication de la fiche (le porteur la fait lui-même dans la Play Console) ; le code de l'appli ; la politique de confidentialité (voir CA9)

> **Décisions du porteur du 11/12/2026** (elles priment sur le reste du ticket) :
> 1. **Le 085-e (séance en cours du triathlon) est fait avant la 1.1.0.** Ce ticket 125 dépend donc du 085-e : la 4e puce « Pour l'instant, pas d'écran de séance en cours ni de rappels pendant un triathlon… », la phrase de l'aide (CA5) et la ligne « 085-e À faire » de la table de vérité **ne sont pas écrites** ; les textes décrivent le triathlon suivi en séance tel que le 085-e le livre (relire ses chaînes avant d'écrire). Recompter la longueur de la fiche sans cette puce.
> 2. **Capture 8 de la fiche : les horaires** (`04-horaires-triathlon.png`), comme recommandé.
> 3. **Barre d'état de la capture de la fiche** : pas de nouvelle prise en mode démo ; **retoucher la capture existante** en remplaçant sa barre d'état (mode silencieux, batterie en charge à 46 %) par la barre propre des anciennes captures de la fiche (même hauteur, même rendu), par exemple avec ffmpeg (overlay de la bande du haut d'une ancienne capture). Résultat à montrer au porteur avant fusion.

## Contexte
Le triathlon est livré dans `develop` (085-a à 085-d4, 085-f, 123, 124, BUG-214). Le site (`site/`, publié sur https://kerozen.pages.dev depuis `develop`) et la fiche Play Store (`docs/design/store-fiche.md`, `docs/design/store-captures.md`) disent encore « Triathlon non livré : non cité ».

Ce que fait l'appli aujourd'hui (vérifié dans le code et les fiches, 11/12/2026), et donc ce que les textes peuvent dire :
- tuile « Triathlon » (« Natation, vélo, course ») sous les 4 sports, à la création d'une séance seulement (pas comme sport principal du profil) ; formats **S, M, L, XXL** préremplis et **Libre** (`strings_triathlon.xml`) ;
- **rien pendant la natation ni pendant T1 et T2** (`result_tri_nothing_in_swim`, `schedule_tri_section_nothing`) ;
- glucides de la nage **reportés sur le vélo**, sans dépasser son plafond, jamais sur la course ; eau et sodium jamais reportés (`result_tri_catch_up`, `result_tri_surplus_text`, `detail_tri_catch_up_water`) ;
- ravito et horaires **par segment** (vélo, course), chacun avec ses règles (fenêtres sans glucides, plafond de la course) ;
- **une seule marge de perte d'eau (2 % du poids) sur tout le triathlon** (124) ; si elle est dépassée, un seul avertissement qui dit « Ne te force pas à boire plus pour compenser : bois selon ta soif. » (`engine_warning_expected_loss_above_target_triathlon`) ;
- **pas de séance en cours pour un triathlon** : le 085-e est « À faire », `SessionCapabilities.canStart` est faux pour une séance `MULTISPORT` (pas de « Démarrer », pas de rappels) ;
- pas d'import d'un triathlon depuis Intervals.icu (085-g « Plus tard »).

Les textes ci-dessous en tiennent compte : **aucun chiffre de dose**, aucun « Ironman », « 70.3 », « Half », aucune promesse de rappel pendant un triathlon (revue du PO du 10/12/2026, `docs/revues/2026-12-10-085d-po.md` § 3), aucune reprise de Bike Fuel.

## Captures (choix du designer)

Source : captures brutes du S25 du porteur (1440 × 3120, 11/12/2026), triathlon M, départ 17:15, hors du dépôt :
`C:\Users\zerda\AppData\Local\Claude-Data\claude_pzs8sxrjxfjjc\side-session-notes\local_cd8cdd6b-da2f-47fd-8de2-20c854f1d3d3\captures-triathlon-s25\`

| Brute | Écran | Retenue pour | Pourquoi |
|---|---|---|---|
| `01-saisie-triathlon.png` | Nouvelle séance : 4 tuiles de sport + tuile « Triathlon », formats S / M / L / XXL / Libre, M choisi | **Site**, carte B (remplace la capture 8 à 4 tuiles) | Montre les cinq choix d'un coup et les formats ; aucun chiffre de dose (seulement distances et « environ 2 h 45 ») |
| `02-resultat-triathlon.png` | Résultat : 70 g, 1 065 mL, 906 mg sur tout le triathlon, segment par segment | **Non retenue** | Ressemble à la capture 2 (même fleur, arche, gemme) ; trois chiffres de dose en gros, à relire par le diététicien. Gardée en réserve (voir questions) |
| `03-ravito-triathlon.png` | Composer le ravito (course) : bloc « La proposition n'atteint pas tout », jauges sous la cible | **Écartée** | Montre un plan incomplet et un avertissement ; cite « 120 g/h » (voir « Points d'attention », point 4) |
| `04-horaires-triathlon.png` | Horaires : frise Nat. / Vélo, « Natation · rien pendant », « T1 · rien pendant », « Vélo · toutes les 20 min », premiers glucides 15 min après le départ du vélo | **Site** (nouveau bloc Triathlon) **et fiche** (capture 8) | L'écran le plus propre au triathlon : la règle se lit d'un coup d'œil, même en vignette ; aucun chiffre de dose (seulement des heures et des minutes) |

**Recadrage pour le site** (même rapport que les autres captures du site, 480 × 944) : à partir de la brute 1440 × 3120, garder x = 0, y = 120, largeur 1440, hauteur 2832 (retire la barre d'état, 120 px, et la barre de navigation Android, 168 px). Exporter en PNG 480 × 944 et WebP 480 × 944, 720 × 1416, 960 × 1888 (ffmpeg, WebP qualité 80, Lanczos, comme au 121). Contrôle à l'œil : l'en-tête (« Nouvelle séance » / « Horaires des prises ») est entier en haut, le bouton citron (« Calculer » / « Enregistrer les horaires ») entier en bas, aucune icône de la barre d'état visible.

**Capture de la fiche** : brute `04` entière (barre d'état comprise, règle de `store-captures.md`), posée dans `store-cadre-capture.svg` en 648 × 1404 centrée (y = 458), règle déjà écrite pour un écran 19,5:9.

**Capture à refaire (souhaitable, pas bloquant)** : `04-horaires-triathlon.png` **pour la fiche seulement**, avec une barre d'état propre (mode démo Android, voir `store-captures.md` § « Préparation commune ») : la brute montre « Mode silencieux », le réseau et la batterie à 46 % en charge. Même séance, même écran, rien d'autre ne change (heures identiques). À défaut, le porteur peut accepter la brute, comme pour les captures 7 et 8 actuelles (écart 5 du 121). Le site n'est pas concerné (barre recadrée).

Pour garder les sources : copier `01-saisie-triathlon.png` et `04-horaires-triathlon.png` dans `docs/design/store-captures/brutes/` (nouveau dossier ; les seules brutes du dépôt).

## Critères d'acceptation

### Site (`site/`)
- [x] **CA1 — Puce « Triathlon »** dans le héros, après « Natation », même classe `puce`. Icône : symbole `i-tri` ajouté au sprite, tracé repris de `ic_sport_triathlon.xml` (icône originale du projet), au trait de 2 px comme les autres :
  ```html
  <symbol id="i-tri" viewBox="0 0 24 24"><g fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M2 19.5Q3.75 17.7 5.5 19.5T9 19.5"/><circle cx="12" cy="12.5" r="3.6"/><path d="M16.5 7.5 21 3M16.8 3H21v4.2"/></g><circle cx="12" cy="12.5" r="1.1" fill="currentColor"/></symbol>
  ```
  Puce : `<li class="puce"><svg aria-hidden="true"><use href="#i-tri"/></svg>Triathlon</li>`. À 390 px, les 5 puces passent sur 2 lignes sans couper un mot.
- [x] **CA2 — Bloc « 5 ter. Triathlon »**, inséré juste après le bloc Natation (`#natation`) et avant « Tes produits, tes sports ». Classes `wrap apres` **sans** la classe `natation` : la capture est à droite sur ordinateur (Après à droite, Natation à gauche, Triathlon à droite), aucune règle CSS nouvelle. Texte exact :
  ```html
  <!-- 5 ter. Triathlon (texte repris de la fiche Play Store, paragraphe TRIATHLON ; aucun chiffre de dose) -->
  <section class="wrap apres" id="triathlon" aria-labelledby="t-triathlon">
    <div class="apres__texte">
      <p class="etiquette">Triathlon</p>
      <h2 id="t-triathlon"><span class="ac-l">Ton triathlon,</span> segment par segment.</h2>
      <p class="lead">Kerozen prépare aussi tes triathlons&nbsp;: natation, T1, vélo, T2 et course à pied, dans une seule séance.</p>
      <ul class="coches apres__liste">
        <li><svg aria-hidden="true"><use href="#i-check"/></svg><span>Choisis un format (S, M, L, XXL) ou saisis librement chaque segment.</span></li>
        <li><svg aria-hidden="true"><use href="#i-check"/></svg><span>Rien n’est prévu en nageant ni dans les transitions&nbsp;: les glucides de la nage sont reportés sur le vélo, sans dépasser son plafond.</span></li>
        <li><svg aria-hidden="true"><use href="#i-check"/></svg><span>Une seule limite de perte d’eau pour tout le triathlon, pas une par segment. Si elle risque d’être dépassée, Kerozen te prévient&nbsp;: bois selon ta soif, sans te forcer.</span></li>
        <li><svg aria-hidden="true"><use href="#i-check"/></svg><span>Pour l’instant, pas d’écran de séance en cours ni de rappels pendant un triathlon&nbsp;: il se prépare au calme.</span></li>
      </ul>
    </div>
    <div class="apres__visuel">
      <svg class="deco deco--gemme" aria-hidden="true"><use href="#s-gemme"/></svg>
      <picture class="capture">
        <source type="image/webp" srcset="img/capture-triathlon-480.webp 480w, img/capture-triathlon-720.webp 720w, img/capture-triathlon-960.webp 960w" sizes="(min-width: 1024px) 316px, 250px">
        <img src="img/capture-triathlon-480.png" width="480" height="944" loading="lazy" decoding="async" alt="Écran Horaires des prises d’un triathlon M, départ à 17:15&nbsp;: rien pendant la natation ni pendant T1, puis une prise toutes les 20 minutes sur le vélo, premiers glucides à 18:06.">
      </picture>
    </div>
  </section>
  ```
  Image : `site/img/capture-triathlon-*` tirée de `04-horaires-triathlon.png` (recadrage ci-dessus).
- [x] **CA3 — Carte B** (« Tes produits, tes sports ») :
  - titre : `Vélo, course, trail, natation ou triathlon&nbsp;: à toi de jouer.`
  - texte : `Choisis ton sport principal au premier lancement, et ajoute les autres si tu en pratiques plusieurs. Le triathlon se choisit à chaque nouvelle séance.`
  - image : `site/img/capture-sports-*` tirée de `01-saisie-triathlon.png` (recadrage ci-dessus), mêmes `srcset` / `sizes="240px"` que l'actuelle ; `alt` : `Écran Nouvelle séance&nbsp;: choix entre vélo, course à pied, trail, natation et triathlon. Le triathlon est choisi, au format M, environ 2&nbsp;h&nbsp;45.`
  - les fichiers `site/img/capture-8-*` (premier lancement à 4 tuiles), qui ne servent plus, sont supprimés ; plus aucune référence à `capture-8` dans `site/`.
- [x] **CA4 — Descriptions** `meta name="description"` et `og:description` de `index.html`, et `meta name="description"` de `404.html` : remplacer la fin `pour vélo, course, trail et natation.` par `pour vélo, course, trail, natation et triathlon.` Texte complet : `Glucides, eau, sodium : ton plan de ravito et des rappels pendant l’effort. Appli Android gratuite, sans pub ni compte, pour vélo, course, trail, natation et triathlon.` (169 caractères ; la fin sera tronquée dans les résultats de recherche, accepté).
- [x] ~~**CA5 — Aide** (`site/aide.html`, réponse « Les rappels n’arrivent pas, ou en retard ») : ajouter à la fin, après « …pendant la nage. » : ` Un triathlon, lui, se prépare mais ne se démarre pas pour l’instant&nbsp;: aucun rappel non plus.`~~ **Sans objet** (décision du porteur du 11/12/2026, point 1) : aucune phrase ajoutée à l'aide.
- [x] **CA6 — Mêmes règles que les 117 et 121** : HTML + CSS statiques, sans JavaScript, sans cookie, sans ressource tierce ; tutoiement ; couleurs existantes seulement (aucune paire nouvelle : contrastes AA déjà vérifiés) ; `alt` sur chaque image (CA2, CA3), décors en `aria-hidden` ; aucune cible tactile nouvelle (puce et bloc non cliquables) ; à 360 px, police doublée : aucun défilement horizontal, aucun mot coupé.
- [x] **CA7 — `docs/design/site-kerozen.md`** : la note du 11/12/2026 (déjà écrite par le designer en tête du document) reste ; table des `alt` (§ 7.2) mise à jour (capture sports, capture triathlon ; capture 8 retirée) ; ligne d'historique « 3 | date | developpeur | Ticket 125 : triathlon ajouté ».

### Fiche Play Store (`docs/design/`)
- [x] **CA8 — `store-fiche.md`, description longue** :
  - 1re ligne : remplacer `Il prépare aussi tes séances de natation, en piscine ou en eau libre.` par `Il prépare aussi tes séances de natation, en piscine ou en eau libre, et tes triathlons.` (+ 19 caractères) ;
  - nouveau paragraphe, **entre « NATATION » et « INTERVALS.ICU, SI TU VEUX »**, précédé d'une ligne vide (texte brut, puces « • » comme les autres) :
    ```
    TRIATHLON
    • Choisis un format (S, M, L, XXL) ou saisis librement chaque segment.
    • Rien n’est prévu en nageant ni dans les transitions : les glucides de la nage sont reportés sur le vélo, sans dépasser son plafond.
    • Une seule limite de perte d’eau pour tout le triathlon, pas une par segment. Si elle risque d’être dépassée, Kerozen te prévient : bois selon ta soif, sans te forcer.
    • Pour l’instant, pas d’écran de séance en cours ni de rappels pendant un triathlon : il se prépare au calme.
    ```
  - **Compte (designer, à la main)** : TRIATHLON 9, puces 70, 133, 168, 109 = 489 caractères + 6 sauts de ligne (ligne vide comprise) = 495 ; + 19 sur la 1re ligne = **+ 514**, soit **3 896** sur la base de 3 382 du § 3 (le document annonce aussi 3 376 : la base est à recompter). Le développeur **recompte par script** tout le bloc (espaces et sauts de ligne compris) et écrit le résultat et le détail par ligne au § 3 ; exigé : **≤ 4 000**. Si le compte dépasse : retirer d'abord `, et tes triathlons` de la 1re ligne, puis signaler au designer (ne pas raccourcir les puces soi-même).
  - Titre (« Kerozen : ravito d’endurance », 28) et description courte (75) **inchangés** : ils ne citent aucun sport et restent vrais. Le noter au § 1 et au § 2 (« Gardé tel quel avec le triathlon, 11/12/2026 »).
  - En-tête du document : note « Mise à jour du 11/12/2026 (triathlon, ticket 125) » ; la phrase « Le triathlon n'est pas livré : il n'est cité nulle part. » est barrée ou remplacée.
  - § 3, tableau « Vérification des affirmations » : la ligne « Vélo, course à pied, trail, natation » ne dit plus « Triathlon (085) non livré : non cité » ; ajouter les 4 lignes suivantes :

    | Affirmation | Vrai parce que |
    |---|---|
    | Formats S, M, L, XXL ou saisie libre de chaque segment | `strings_triathlon.xml` (`session_tri_format_*`), 085-d1 ; « Libre » = durée de chaque segment saisie, transitions préremplies |
    | Rien pendant la nage ni les transitions ; glucides de la nage reportés sur le vélo, sans dépasser son plafond | 085-c (moteur), `result_tri_nothing_in_swim`, `result_tri_catch_up`, `result_tri_surplus_text` ; eau et sodium jamais reportés (`detail_tri_catch_up_water`) |
    | Une seule limite de perte d’eau pour tout le triathlon ; avertissement « bois selon ta soif, sans te forcer » | tickets 123 (perte cumulée) et 124 (marge de 2 % partagée, moteur v12) ; `engine_warning_expected_loss_above_target_triathlon`. Valeur (2 %) non citée : relecture diététicien en cours |
    | Pas de séance en cours ni de rappels pour un triathlon | 085-e « À faire » ; `SessionCapabilities.canStart` faux pour une séance `MULTISPORT`. **À retirer de la fiche et du site quand le 085-e sera livré** |
  - § 4 (tags) : ajouter « si la liste de Google propose « triathlon », le préférer à « entraînement » (5 tags au plus) ».
- [x] **CA9 — Politique de confidentialité inchangée** (source et site) : le triathlon enchaîne des sports déjà cités (« vélo, course à pied, trail, natation ») et n'ajoute aucune donnée. Le noter en une ligne dans `store-fiche.md` § 6.
- [x] **CA10 — `store-captures.md`** :
  - en-tête : note « Mise à jour du 11/12/2026 (triathlon, ticket 125) : capture 8 remplacée par les horaires d'un triathlon. Captures 1 à 7 inchangées. »
  - ligne 8 du tableau remplacée par : **8 (facultatif) — nouvelle, 11/12 · Triathlon : horaires des prises** · État : triathlon M saisi à la main, « Triathlon M », départ 17:15, ravito du vélo composé, horaires laissés par défaut (vélo toutes les 20 min), vue « Frise », sans prise sélectionnée ; en haut « 4 prises sur 2 h 45 », sections « Natation · rien pendant », « T1 · rien pendant », « Vélo · toutes les 20 min » visibles sans défiler · Accroche : **« Ton triathlon, » / « segment par segment. »** (14 et 20 caractères, ≤ 26) · Thème : sombre ;
  - paragraphe sur l'ancienne capture 8 : « Ancienne capture 8 (premier lancement, 4 tuiles, accroche « Ton sport, à terre / comme dans l’eau. ») : **retirée** le 11/12/2026. Les cinq choix restent visibles sur le site (carte B) et la description longue nomme chaque sport. » ;
  - critère 8 remplacé par : « Capture 8 : écran Horaires d'un triathlon, sections Natation et T1 « rien pendant » et Vélo visibles, aucun avertissement à l'écran, aucun chiffre retouché. » ;
  - contrôle des accroches : la plus longue ligne reste « même en plein effort. » (21).
- [x] **CA11 — Fichier de la capture 8** : `docs/design/store-captures/kerozen-capture-8.png` refait à partir de `04-horaires-triathlon.png` (ou de sa version en mode démo si le porteur la fournit) dans le gabarit `store-cadre-capture.svg` : 1080 × 1920, PNG 24 bits sans transparence, capture entière 648 × 1404 centrée, bandeau 2 lignes (citron « Ton triathlon, », blanc « segment par segment. »). Rendu regardé.

### Clôture
- [x] **CA12 — Revue + QA verte** (11/12/2026, voir « Revue + QA ») : rendus du site avant / après joints (390 et 1280 px : héros avec les puces, blocs Natation et Triathlon, cartes), sous `docs/design/rendus/125-{avant,apres}-{390,1280}-{heros,sports}.png` ; texte du bloc Triathlon comparé par script au paragraphe TRIATHLON de `store-fiche.md` (identique, espaces insécables mis à part) ; recherche de chiffres de dose dans les textes ajoutés (`g`, `mL`, `mg`, `%`) : aucun ; recherche de `Ironman`, `70.3`, `Half` dans `site/` et `store-*.md` : aucun.

## Points d'attention
1. **Pousser sur `develop` publie le site** : la PR demande l'accord du porteur. La fiche n'est pas publiée par ce ticket.
2. **Relecture du diététicien** (dossier `docs/publication/dossier-dieteticien.md`) : les textes ne citent aucune valeur ; si elle change une **règle** (report de la nage sur le vélo, marge unique, rien pendant les transitions), relire le paragraphe TRIATHLON (fiche et site). La capture 04 ne montre que des heures et des minutes (« toutes les 20 min », « 15 min après le départ du vélo ») : seule l'heure de premiers glucides dépend d'un paramètre [P].
3. **085-e** : le jour où la séance en cours du triathlon est livrée, retirer la 4e puce (« Pour l’instant… ») de la fiche et du site et la phrase ajoutée à l'aide (CA5) ; ce sera un ticket à part.
4. **Capture 03 écartée, constat à transmettre au PO** (hors périmètre) : sur le ravito de la course d'un triathlon, le bloc « La proposition n'atteint pas tout » cite « plafond atteint (120 g/h, eau, sodium) », alors que la course d'un triathlon a son propre plafond, plus bas (`result_tri_run_cap`). Le texte semble reprendre le plafond d'une séance simple (profil « intestin entraîné ») : à vérifier.
5. Écarts gardés du 121 : la carte A (« Produits ») reste ; les phrases générales du bloc « Pendant » (« Kerozen te rappelle chaque prise ») ne valent ni pour la natation ni pour le triathlon, chacun ayant son bloc qui le précise.
6. Les maquettes SVG du site ne sont pas mises à jour (les rendus 125 font foi, comme au 121).

## Réalisation (11/12/2026, développeur)
Branche `feature/125-site-fiche-triathlon` (partie de `develop` à `71d95e7`, 085-e compris). Aucun code de l'appli touché.

### Écarts au texte du ticket (décisions du porteur du 11/12/2026)
- **4e puce** (site et fiche, texte identique) : « Pendant la séance, un appui par sport (« Je pars à vélo », « Je pars courir ») : Kerozen te rappelle les prises du vélo et de la course, jamais pendant la natation ni les transitions. » (185 caractères ; vérifiée contre `strings_live_triathlon.xml` et la fiche 085-e). Remplace « Pour l’instant, pas d’écran de séance en cours… ». Une 1re version plus longue (227) faisait passer la fiche à 4 008 : raccourcie par moi (c'est mon texte, pas celui du designer), « , et tes triathlons » est gardé sur la 1re ligne.
- **CA5** sans objet : l'aide n'a pas de phrase sur le triathlon.
- Table de vérité de `store-fiche.md` : la ligne « 085-e À faire » est remplacée par une ligne « Triathlon en séance » (085-e, PR #182).
- Note du designer en tête de `site-kerozen.md` : la phrase « Tant que le 085-e n'est pas livré… » est barrée et complétée.

### Site (`site/`)
- `index.html` : symbole `i-tri`, puce « Triathlon », bloc « 5 ter. Triathlon » (`#triathlon`, classes `wrap apres`), carte B retitrée et nouveau texte, image `capture-sports-*`, descriptions `meta` / `og:description` ; `404.html` : description.
- Images : `img/capture-triathlon-*` (brute 04) et `img/capture-sports-*` (brute 01), recadrage x 0, y 120, 1440 × 2832, ffmpeg Lanczos, PNG 480 × 944 (rgb24) et WebP qualité 80 en 480 × 944, 720 × 1416, 960 × 1888. Contrôle à l'œil : en-tête entier en haut, bouton citron entier en bas, pas de barre d'état. `img/capture-8-*` supprimés ; plus aucune référence. Noms nouveaux : pas de `?v=` nécessaire (le cache de 7 jours ne connaît pas ces adresses).
- Aucune règle CSS nouvelle, aucune couleur nouvelle, aucun script.

### Fiche Play Store (`docs/design/`)
- `store-fiche.md` : en-tête (note du 11/12, phrase « non livré » barrée), § 1 et § 2 « Gardé tel quel avec le triathlon », 1re ligne + « , et tes triathlons », paragraphe TRIATHLON, § 3 recompté, table des affirmations (4 lignes triathlon), § 4 tags et mot-clé, § 6 points 12 à 15 (confidentialité inchangée = CA9), réponses du porteur du 11/12.
- **Comptage par script** (Node, points de code Unicode, fins de ligne LF) : titre **28 / 30**, description courte **75 / 80**, description longue **3 966 / 4 000** (3 922 caractères + 44 sauts de ligne ; marge 34). Par ligne : 344, 0, 17, 121, 96, 142, 70, 77, 0, 16, 79, 69, 70, 125, 0, 15, 52, 83, 76, 0, 8, 145, 179, 86, 102, 0, 9, 70, 133, 168, 185, 0, 25, 216, 0, 37, 42, 174, 150, 72, 0, 8, 587, 0, 74. Base d'avant : 3 376 (le script confirme 3 376, pas 3 382).
- `store-captures.md` : en-tête, ligne 8, ancienne capture 8 retirée, fabrication de la capture 8, contrôle des accroches (« Ton triathlon, » 14, « segment par segment. » 20 ; la plus longue reste 21), critère 8.
- `store-captures/kerozen-capture-8.png` : 1080 × 1920, PNG rgb24 sans transparence ; brute 04 réduite à 648 × 1404 à x = 216, y = 458 (mêmes mesures que les anciennes : liseré 208 / 450, 664 × 1420) ; cadre et bandeau rendus par Chrome sans interface depuis le SVG du gabarit avec la police locale du site, rendu contrôlé identique sur le bandeau de la capture 1. **Barre d'état** : bande x 208 à 872, y 450 à 512 (liseré + 54 px de barre = 120 px de la brute à 45 %) remplacée par ffmpeg (`overlay`) par la même bande de `kerozen-capture-1.png` (18:27, sans notification, thème sombre) ; fond identique (#0A0C0F) sous la bande, jonction invisible.
- `store-captures/brutes/` : `01-saisie-triathlon.png`, `04-horaires-triathlon.png` (sources).

### Rendus et docs
- `docs/design/rendus/125-{avant,apres}-{390,1280}-{heros,sports}.png` (Chrome sans interface piloté par le protocole DevTools, émulation mobile à 390 px).
- `docs/design/site-kerozen.md` : note du 11/12 complétée, table des `alt` (§ 7.2), historique (ligne 3).
- `docs/tests.md` § 148.

### Comment tester
1. Ouvrir `site/index.html` dans Chrome à 390 et 1280 px : 5 puces (2 lignes à 390), bloc « Triathlon » après « Natation » (capture à droite sur ordinateur), carte B « Vélo, course, trail, natation ou triathlon : à toi de jouer. » avec l'écran Nouvelle séance.
2. Comparer le bloc du site au paragraphe TRIATHLON de `store-fiche.md` (identique aux espaces insécables près) ; `grep -rn "capture-8\|Pour l’instant" site/` : rien.
3. Recompter la description longue (bloc entre ``` du § 3) : 3 966.
4. Regarder `docs/design/store-captures/kerozen-capture-8.png` (barre d'état, bandeau, écran entier).

### Points à valider (porteur / designer)
1. **Barre d'état de la capture 8** : la « barre propre » des anciennes captures garde l'icône « son coupé » et la batterie en charge (80 %) — toutes les anciennes captures l'ont ; pas de barre en mode démo dans le dépôt. Heure affichée 18:27 (départ prévu 17:15 sur l'écran : sans incohérence, la séance est planifiée).
2. **Texte de la 4e puce** (le mien, à relire par le designer / PO) ; aucun chiffre, ne dit rien du passage automatique à + 50 % ni des fenêtres sans glucides de la course.
3. **Marge de la fiche** : 34 caractères ; l'ajout « hydratation / ravitaillement » (§ 6, point 8) ne tient plus sans retirer « , et tes triathlons ».
4. Phrase générale du bloc « Pendant » (« Démarre la séance et pars : Kerozen te rappelle chaque prise. ») : désormais vraie aussi pour un triathlon, sauf pendant natation et transitions (précisé dans le bloc Triathlon).

## Revue + QA (11/12/2026, passe unique)
Commits relus : `361355f`, `1f95b4f` (partie de `develop` à `71d95e7`). Contrôles refaits avec mes propres scripts (Node, ffprobe / ffmpeg, Chrome sans interface piloté par le protocole DevTools), pas ceux du développeur (absents du worktree).

**Verdict : vert.** Aucun défaut trouvé, rien corrigé dans le site ni dans les textes. Reste à montrer au porteur la capture 8 et les rendus avant fusion (décision 3), puis à obtenir son accord pour pousser (publication du site).

| CA | Vérification | Résultat |
|---|---|---|
| CA1 | Symbole `i-tri` identique au ticket ; puce après « Natation », classe `puce` ; à 390 px les 5 puces sur 2 lignes, à 360 px police doublée sur 4 lignes, aucun mot coupé | OK |
| CA2 | Bloc `#triathlon`, classes `wrap apres` sans `natation`, après `#natation` et avant « Tes produits » ; capture à droite à 1280 px, sous le texte à 360 / 390 px ; texte = fiche (voir CA12) ; `alt` et `srcset` conformes | OK (4e puce remplacée, décision 1 du porteur) |
| CA3 | Titre, texte, `alt`, `srcset` et `sizes="240px"` de la carte B conformes ; `site/img/capture-8-*` supprimés ; `grep capture-8 site/` : 0 | OK |
| CA4 | `description` et `og:description` de `index.html`, `description` de `404.html` : texte exact | OK |
| CA5 | Sans objet (décision 1) : `aide.html` ne cite pas le triathlon | OK |
| CA6 | 5 pages : aucun `<script>`, aucune ressource externe (CSS sans `@import` ni `url(http…)` ; seuls les liens sortants existants) ; `id` uniques, `aria-labelledby` résolus, `alt` sur chaque `img`, fichiers référencés présents (`srcset` compris) ; `scrollWidth` = largeur de la fenêtre à 360 (police 200 %), 390 et 1280 px sur les 5 pages | OK |
| CA7 | `site-kerozen.md` : note du 11/12, table des `alt` § 7.2, historique ligne 3 | OK |
| CA8 | Script : titre **28**, courte **75**, longue **3 966** / 4 000 (détail par ligne identique à celui du § 3, aucun espace insécable) ; 1re ligne et paragraphe TRIATHLON à leur place ; § 1, § 2, en-tête, table des affirmations, § 4 | OK |
| CA9 | `store-fiche.md` § 6 point 12 ; politique non modifiée par la branche | OK |
| CA10 | `store-captures.md` : en-tête, ligne 8, ancienne capture 8 retirée, critère 8, accroches (14 / 20, la plus longue reste 21) | OK |
| CA11 | `kerozen-capture-8.png` 1080 × 1920 rgb24 ; écran entier, bandeau citron / blanc, aucun avertissement visible ; barre d'état : lignes y = 509 à 514 identiques au pixel dans l'écran, liseré gauche / droit identique au-dessus et au-dessous de la bande, jonction invisible à l'agrandissement × 2 | OK |
| CA12 | Rendus `125-{avant,apres}-{390,1280}-{heros,sports}.png` présents et regardés ; bloc du site = paragraphe TRIATHLON (4 puces identiques, `&nbsp;` ramené à une espace) ; aucun chiffre de dose (motif « nombre + g, mL, mg, %, g/h » : 0) ; « Ironman », « 70.3 », « Half », « Bike Fuel » : 0 | OK |

Images du site (ffprobe) : `capture-sports-*` et `capture-triathlon-*` en PNG 480 × 944 (rgb24), WebP 480 × 944, 720 × 1416, 960 × 1888 ; recadrage regardé (en-tête et bouton citron entiers, pas de barre d'état).

Fidélité à l'appli (relu contre `strings_live_triathlon.xml`, `strings_triathlon.xml`, `strings_engine.xml` et la fiche 085-e) : formats S / M / L / XXL / Libre ; rien pendant la natation, T1 et T2 (`result_tri_nothing_in_swim`, `live_tri_quiet_*`) ; glucides de la nage reportés sur le vélo sans dépasser son plafond (`result_tri_surplus_text`) ; une seule limite de perte, avertissement « bois selon ta soif » (`engine_warning_expected_loss_above_target_triathlon`) ; un appui par sport, « Je pars à vélo », « Je pars courir » (`live_tri_start_*`) ; rappels seulement à vélo et en course (`remindersDuringEffort`). Tutoiement partout.

Remarques (non bloquantes, pas des défauts) :
1. « jamais pendant la natation » : vrai pour l'usage normal ; seul cas limite, une natation qui dépasse de plus de 50 % sa durée prévue sans appui passe seule au vélo, dont les rappels peuvent alors sonner pendant que l'athlète nage encore (remarque PO déjà notée au 085-e).
2. Les § « Contexte » et « Points d'attention » 3 de ce ticket décrivent encore l'état d'avant le 085-e (« pas de séance en cours ») ; l'encadré des décisions du porteur prime et rien de ce texte n'est passé dans le site ni dans la fiche.
3. `confidentialite.html` à 360 px, police 200 % : son tableau déborde de son conteneur (défilement interne), sans défilement horizontal de la page ; antérieur au ticket, non touché.
4. À valider par le porteur : barre d'état collée (icône « son coupé », batterie en charge 80 %, comme les anciennes captures) ; texte de la 4e puce à relire par le designer / PO.
