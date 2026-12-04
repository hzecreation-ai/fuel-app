# Nom définitif de l'appli (décision D4)

- **Statut** : proposition du designer UX, **à trancher par le porteur**
- **Date** : 04/12/2026
- **Liens** : `docs/architecture.md` (D4), ticket 021 (publication), ticket 054 (le nom apparaît sur l'écran d'accord d'Intervals.icu), `docs/design/024-directions.md` (icône en attente du nom), ENF-12 (originalité vis-à-vis de Bike Fuel)

> **Avertissement** : ce document repose sur une recherche web rapide (Play Store, App Store, presse, quelques registres de marques visibles sur le web). **Ce n'est pas une recherche d'antériorité juridique.** Avant la publication, le porteur peut faire vérifier le nom retenu dans les bases INPI (France), EUIPO (Union européenne) et, s'il vise d'autres marchés, WIPO Global Brand Database, en classes 9 (logiciels) et 42 (services en ligne), et en classe 5/29/30 si une confusion avec une marque de nutrition est possible.

Pourquoi le choix est important : l'`applicationId` est **définitif dès la première publication** sur le Play Store. Le nom affiché pourra changer, l'identifiant non.

---

## 1. Faut-il garder « Fuel » ? Verdict : **non**

### Ce qu'on trouve
- **Sur les stores, la catégorie est saturée de « Fuel »**, et en plein dans notre domaine : Fuel Coach (nutrition d'endurance), Exact Fuel (glucides et sudation, vélo et course), FuelFlow (ravito en temps réel), FuelCast (plans glucides et hydratation, sur Google Play), Fuelin (nutrition de performance), ReFuel (endurance), Fuel Perfect (glucides et hydratation), Fuelstate (marathon), « Marathon Nutrition & Fuel Plan », NutriFuel (trail et course), Mavr « Running & Race Fuel ». Il existe aussi une appli nommée simplement « Fuel: Modern Calorie Tracking » sur l'App Store.
- **Marques** : de nombreux dépôts contiennent FUEL pour la nutrition ou les applis (Fuel Nutrition LLC aux États-Unis, SMART FUEL enregistrée à l'EUIPO pour la nutrition sportive, « Fuel For Fitness » déposée au Royaume-Uni en 2026, FUELBETTER pour une appli mobile de nutrition, PRECISION FUEL & HYDRATION, marque bien connue des sportifs d'endurance).
- **Bike Fuel** : nous partageons avec lui le seul mot qui porte le sens. Même si les textes et le design sont originaux, garder « Fuel » va à l'encontre de l'esprit d'ENF-12 et de CLAUDE.md (ne rien reprendre du nom).

### Analyse
| Critère | Évaluation |
|---|---|
| Homonymes | Très nombreux, dans le même usage (nutrition d'endurance) |
| Confusion | Forte : un utilisateur qui cherche « Fuel » tombera sur une dizaine d'applis voisines, dont celle dont on s'inspire |
| Risque de marque | « Fuel » est un mot descriptif en nutrition sportive : faible protection pour nous, et risque d'opposition par un titulaire d'une marque « …FUEL » |
| Trouvabilité | Mauvaise : mot générique en anglais, noyé parmi les applis de prix des carburants et les nombreuses applis « Fuel » |
| Français | « Fuel » se lit « fioul » en français, ce qui évoque le chauffage plutôt que le sport |

**Verdict : ne pas publier sous « Fuel ».** On peut garder `app.fuel` et le mot « Fuel » dans le code (noms de classes comme `FuelPalette`) : c'est interne et invisible. Seuls le nom affiché et l'`applicationId` changent.

---

## 2. Propositions

Critères : court (2 à 3 syllabes), se prononce sans hésiter en français et en anglais, évoque le ravito, le carburant, l'énergie ou l'endurance, n'est pas un mot générique de la catégorie, et peut porter un sous-titre descriptif dans le titre du Play Store (30 caractères au maximum), par exemple « Kerozen – ravito vélo, trail » (28 caractères).

### 2.1 Kerozen
- **Sens** : de « kérosène », le carburant des avions long-courriers. Le « z » final le rend unique et fait lire « zen » à la fin.
- **Pourquoi il convient** : une image forte de carburant pour durer longtemps (long-courrier = endurance). Il sonne bien en français (« ké-ro-zène ») comme en anglais (« KEH-ro-zen »). Avec « zen », il rappelle aussi la séance préparée au calme. Il a du caractère, comme la direction « J Expressif ».
- **Homonymes trouvés** : aucune appli ni marque de sport sous ce nom dans la recherche. Il reste le mot courant « kérosène », mais l'orthographe diffère.
- **Point d'attention** : il évoque un carburant fossile, ce que certains sportifs peuvent trouver décalé. Dans la recherche du store, il peut aussi faire remonter des applis de prix des carburants, mais moins que « Carbur ».
- **applicationId** : `com.hze.kerozen`

### 2.2 Braise
- **Sens** : la braise, qu'on garde vivante en l'alimentant un peu et souvent.
- **Pourquoi il convient** : c'est exactement le principe de l'appli, qui dit quoi prendre et à quelle heure, par petites prises régulières pour ne jamais s'éteindre. Le mot est court et chaleureux, et il se prête bien à une icône (flamme ou point incandescent). Il se prononce sans difficulté en anglais (« brayz »).
- **Homonymes trouvés** : aucune appli de sport ou de nutrition sous ce nom.
- **Point d'attention** : en anglais, « braise » veut dire « braiser », un terme de cuisine. C'est un sens voisin (la nourriture) et non gênant, mais l'image de la braise est perdue pour un anglophone.
- **applicationId** : `com.hze.braise`

### 2.3 Carbur
- **Sens** : de « carburant » et de l'expression « ça carbure ! » (ça avance bien). Il contient aussi « carb », le mot des sportifs anglophones pour les glucides.
- **Pourquoi il convient** : c'est le seul candidat qui relie le carburant aux glucides, et donc au cœur du calcul de l'appli. Il est court et énergique.
- **Homonymes trouvés** : aucune appli ni marque de nutrition « Carbur ». En revanche, **CARBU.COM** est une appli et un site connus de prix des carburants (France, Belgique, Luxembourg), et « Carbs Protocol » est une appli française de micronutrition.
- **Point d'attention** : dans la recherche du store, « carbur » fera surtout remonter des applis de prix à la pompe. Il faudra un sous-titre très descriptif. En français, « carbure » est aussi un nom de matériau (carbure de tungstène).
- **applicationId** : `com.hze.carbur`

### 2.4 Avitail
- **Sens** : mot inventé, tiré d'« avitaillement », le ravitaillement des bateaux et des avions, utilisé dans la course au large.
- **Pourquoi il convient** : le sens est exactement celui de l'appli (préparer et fournir les vivres d'une longue traversée), avec une note d'aventure. C'est un mot inventé, donc très bien placé dans la recherche du store et facile à protéger.
- **Homonymes trouvés** : aucun (ni appli ni marque).
- **Point d'attention** : peu de gens connaissent le mot « avitaillement ». En anglais, on entend « tail » (queue). Le nom demande un sous-titre pour être compris.
- **applicationId** : `com.hze.avitail`

### 2.5 Kolibri
- **Sens** : le colibri, l'oiseau au métabolisme le plus rapide, qui se nourrit toutes les quelques minutes.
- **Pourquoi il convient** : l'image des prises fréquentes et régulières est jolie, l'oiseau fait une icône facile à reconnaître, et le nom se dit pareil en français et en anglais.
- **Homonymes trouvés** : **Kolibri – Singularity Club**, un tableau de bord santé sur l'App Store (catégorie Santé et forme) ; Kolibri, une plateforme éducative connue sur Google Play ; beaucoup de « Colibri » (associations, entreprises).
- **Point d'attention** : risque de confusion moyen, et le colibri n'évoque pas l'endurance.
- **applicationId** : `com.hze.kolibri`

### 2.6 Glyko
- **Sens** : de « glycogène », la réserve d'énergie que le ravito sert à préserver.
- **Pourquoi il convient** : le terme est juste pour des sportifs informés, il est court et se prononce bien dans les deux langues.
- **Homonymes trouvés** : **Glycogo**, une appli de nutrition sportive qui ajuste les glucides à la charge d'entraînement (Product Hunt) : nom très proche, dans le même domaine. On trouve aussi de nombreux produits « Glyco- » (compléments, médical).
- **Point d'attention** : il a une connotation médicale (glycémie, diabète) et un concurrent au nom proche.
- **applicationId** : `com.hze.glyko`

### 2.7 Fringale
- **Sens** : le coup de fringale (l'hypoglycémie du cycliste, « le mur » du marathonien), que l'appli aide à éviter.
- **Pourquoi il convient** : le mot est très parlant pour un cycliste ou un traileur francophone, notre public prioritaire, et il a un ton familier qui va bien avec le tutoiement.
- **Homonymes trouvés** : « Fringale », une communauté de cyclistes gourmands sur Komoot. Aucune appli ni marque de nutrition trouvée.
- **Point d'attention** : le nom désigne le problème et non la solution, et un anglophone aura du mal à le prononcer et à le comprendre.
- **applicationId** : `com.hze.fringale`

### Écartés après recherche
| Nom | Raison |
|---|---|
| **Musette** (la musette de ravito des cyclistes) | Une appli iOS **Musette** de nutrition vélo existe déjà, en français et en anglais, reliée au calendrier d'entraînement : c'est notre domaine exact |
| **Ravito** | **myRavito** (LNT Nutrition) existe sur l'App Store pour la course et le trail, et **Ravitaille** est une appli de prix des carburants (2026) |
| Bidon | Mot familier en français pour « faux, raté » |
| Endura | Marque de vêtements de cyclisme |
| Tout nom en « Fuel… » | Voir le verdict de la section 1 |

---

## Décision du porteur (04/12/2026)
**Kerozen**, `applicationId` `com.hze.kerozen`.

## 3. Top 3 classé

1. **Kerozen** (`com.hze.kerozen`) : aucun homonyme trouvé, image forte de carburant longue distance, se dit bien dans les deux langues, caractère cohérent avec « J Expressif ». C'est le meilleur compromis entre originalité, trouvabilité et sens. Réserve : l'image du carburant fossile.
2. **Braise** (`com.hze.braise`) : le nom qui raconte le mieux le principe de l'appli (alimenter un peu et souvent), sans homonyme dans le domaine, avec une icône évidente. Il perd un peu de son sens en anglais, ce qui est acceptable puisque le public est francophone d'abord.
3. **Carbur** (`com.hze.carbur`) : le meilleur sens (carburant et glucides), mais une trouvabilité plus faible à cause de CARBU.COM et des applis de prix des carburants.

Une fois le nom choisi :
- Vérification de marque par le porteur (INPI, EUIPO), s'il le souhaite.
- Vérifier que le nom de domaine et le nom du développeur sur le Play Store sont disponibles, si le porteur en veut.
- Le designer finalise l'icône adaptative et la revue d'originalité (`024-directions.md`, section « Icône d'appli »).
- L'architecte met à jour D4 et l'`applicationId` (ticket 021). Le porteur enregistre l'appli chez Intervals.icu sous ce nom (ticket 054).

## Sources consultées (04/12/2026)
- Applis « Fuel » : [Fuel Coach](https://apps.apple.com/bj/app/fuel-coach/id6449788427), [Exact Fuel](https://apps.apple.com/us/app/exact-fuel-fuel-smarter/id6502668197), [FuelFlow](https://apps.apple.com/lb/app/fuelflow/id6755150914), [FuelCast (Android)](https://chrome-stats.com/d/uk.mountainfold.fuelcast), [Fuelin](https://apps.apple.com/us/app/-/id1579806995), [ReFuel](https://apps.apple.com/app/id6762364172), [Fuel Perfect](https://apps.apple.com/fr/app/id6778462293), [Fuelstate](https://apps.apple.com/app/id6763126317), [Fuel: Modern Calorie Tracking](https://apps.apple.com/app/id1562577085), [NutriFuel](https://apps.apple.com/app/id6759067226)
- Marques « Fuel » : [SMART FUEL (EUIPO)](https://trademarkelite.com/europe/trademark/trademark-detail/018096783/SMART-FUEL), [Fuel Nutrition LLC](https://trademarks.justia.com/owners/fuel-nutrition-llc-5388853), [Fuel Better Limited](https://trademarks.justia.com/owners/fuel-better-limited-4310207), [UK Trade Mark Journal 2026/033](https://www.ipo.gov.uk/t-tmj/tm-journals/2026-033/UK00004424458.html), [PRECISION FUEL & HYDRATION](https://trademark.justia.com/794/20/precision-fuel-79420688.html)
- Candidats : [Musette (appli iOS)](https://appstore-discounts.com/en/app/6770241640), [message du créateur de Musette](https://forum.slowtwitch.com/t/i-got-tired-of-fueling-math-so-i-built-this/1295910), [myRavito](https://apps.apple.com/ch/app/myravito/id6753705345), [Ravitaille](https://iphonesoft.fr/2026/11/07/ravitaille-app-gratuite-comparer-vrai-cout-plein), [CARBU.COM](https://carbu.com/france), [Carbs Protocol](https://apps.apple.com/us/app/-/id6503137164), [Glycogo](https://www.producthunt.com/p/glycogo), [Kolibri – Singularity Club](https://apps.apple.com/ar/app/id6780953628), [Fringale sur Komoot](https://www.komoot.com/user/3877360993471)
