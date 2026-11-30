# Ticket 051 — Catalogue de vrais produits de marque, avec recherche

- **Statut** : **version future (V2)** — idée du porteur (30/11/2026), à ne pas planifier pour la V1
- **Taille** : L (données, licences, recherche, mises à jour)
- **Dépendances** : 012, 027 et 029 (produits, génériques et modèles), 032 (icônes), 049 (stock)

## Idée (porteur)
Un **vrai catalogue de produits d'effort**, avec de vraies marques et leurs vrais produits (gels, barres, boissons, pastilles…).
- Pour ajouter un produit, l'athlète **cherche dans le catalogue en tapant du texte**. La recherche porte sur **toutes les informations du produit** : marque, nom, parfum, dosage, glucides, sodium, caféine, type…
- Le produit choisi est copié dans ses produits personnels, avec ses valeurs nutritionnelles. Il reste modifiable, comme une copie de générique au ticket 027.
- **L'icône de la marque** s'affiche avec le produit.

## Points à instruire avant de planifier
1. **Source et fiabilité des données** : saisie par l'équipe, base ouverte (Open Food Facts ?), fichier fourni par les marques ? Il faut une date de vérification par produit, un signalement « valeurs à vérifier sur l'emballage », et une procédure de mise à jour du catalogue.
2. **Droits sur les marques et les logos** : les noms de marque sont factuels, mais **les logos sont des marques déposées**. Il faut l'autorisation des marques ou une licence avant d'afficher leurs icônes, ce que l'appli ne fait pas aujourd'hui (icônes originales, ticket 032). Rien n'est à reprendre d'une appli existante (règle de CLAUDE.md : ni nom, ni design, ni textes de Bike Fuel).
3. **Distribution** : catalogue embarqué dans l'appli (hors ligne, ENF-2) ou téléchargé, taille, fréquence de mise à jour, et ce qui se passe quand un produit change de recette.
4. **Recherche** : plein texte tolérante (accents, fautes de frappe, recherche par valeur comme « 40 g », « caféine »), rapide sur l'appareil.
5. **Rapport avec l'existant** : génériques (029), favoris, stock (049), proposition de plan (BUG-042, 050).
6. **Confidentialité** : aucune donnée de l'athlète envoyée pour chercher dans le catalogue, si celui-ci est embarqué.

## Critères d'acceptation (à préciser lors de la planification)
- [ ] Décisions sur la source des données, les droits des logos et la distribution (ADR).
- [ ] Recherche sur tous les champs du produit, en hors ligne.
- [ ] Ajout d'un produit du catalogue à ses produits personnels, modifiable.

## Étude PO (30/11/2026)

Statut inchangé : **version future (V2)**. Cette étude prépare la planification et les décisions du porteur, elle ne la déclenche pas.
Légende : **[consensus]** = règle établie ou texte officiel ; **[publié]** = fourchette ou constat publié ; **[INCERTAIN]** = choix ou estimation du projet, à confirmer.

Remarque préalable : `docs/besoins.md` §7 range encore « base de produits du commerce » en **V3**. Si le porteur garde ce ticket en V2, l'analyste devra mettre §7 à jour.

### Pourquoi c'est utile au sportif (valeur)
- C'est la saisie d'un produit qui coûte le plus au sportif : il faut retrouver l'emballage, lire le tableau « pour 100 g », convertir en « par unité » et passer du sel au sodium. C'est aussi là que naissent les erreurs qui faussent le plan : un gel de 25 g saisi à 40 g, du sel saisi comme sodium (facteur 2,5), une poudre saisie pour 100 g au lieu d'une dose.
- Un catalogue vérifié **réduit ces erreurs**. Mais il en crée une nouvelle : une donnée fausse dans le catalogue se répète chez tous les utilisateurs (R5). Toute l'étude part de ce compromis.

### 1. Source et fiabilité des données

**Constats**
- **Open Food Facts (OFF)** :
  - la base est sous licence **ODbL**, les contenus sous Database Contents License, les photos sous Creative Commons [consensus] ;
  - toute réutilisation publique doit être attribuée (« © contributeurs Open Food Facts »). Une base dérivée publiée doit à son tour être sous ODbL (**partage à l'identique**) ;
  - OFF annonce une qualité « au mieux » : plus de 200 types d'erreurs détectées automatiquement. Elle conseille de filtrer par complétude et de vérifier les valeurs critiques ;
  - on y trouve bien des gels et barres de grandes marques, mais certains sont mal classés (un gel range en « Boissons »). Le sodium est souvent dérivé du sel, et la **caféine** et le **ratio glucose:fructose** manquent en général.
  - La couverture n'a **pas pu être mesurée** (serveur OFF indisponible le 30/11/2026) : c'est à faire au lot 0.
- **Étiquettes et réalité** :
  - une étude de 2024 (*IJSNEM*) sur 8 gels du commerce montre un **biais vers moins d'énergie** que l'étiquette. Elle ne trouve pas d'écart moyen significatif sur les glucides. Un produit était très en dessous de son étiquette : environ 72 % de glucides en moins [publié] ;
  - les tolérances légales de l'UE (lignes directrices de la Commission, déc. 2012) sont, pour les glucides : ±2 g sous 10 g/100 g, ±20 % de 10 à 40 g/100 g, ±8 g au-delà ; pour le sodium : ±0,15 g sous 0,5 g/100 g, ±20 % au-delà [consensus] ;
  - même une donnée parfaitement recopiée n'est donc juste qu'à environ 20 % près. Le catalogue ne doit pas afficher plus de précision que l'étiquette.
- **Recettes différentes selon le pays** : un même produit peut avoir une recette différente d'un marché à l'autre (sodium, caféine) [INCERTAIN, fréquent en pratique]. Chaque fiche doit donc indiquer le **marché** de l'étiquette relevée.
- **Ce qu'on ne peut pas lire sur l'étiquette** :
  - le ratio glucose:fructose n'est pas une mention obligatoire. On ne peut pas le déduire des « sucres », car le saccharose est déjà 1:1 et la maltodextrine n'est pas un sucre [consensus] ;
  - il ne doit être renseigné que si la marque le publie, sinon il reste « inconnu », comme aujourd'hui (`fructoseRatio = null`).
- **Droit des bases de données** : une valeur nutritionnelle relevée sur un emballage est un fait. En revanche, **extraire en masse** la base d'un site de marchand, d'une marque ou d'une appli concurrente peut porter atteinte au droit *sui generis* du producteur de base (directive 96/9/CE) [consensus]. Pas d'aspiration de sites, et rien n'est repris de Bike Fuel (CLAUDE.md, ENF-12).

**Option recommandée : catalogue constitué par l'équipe à partir des sources primaires**
- Sources : l'étiquette photographiée, ou la fiche officielle de la marque avec son URL.
- **Double saisie** : deux relectures indépendantes pour glucides, sodium et caféine.
- Chaque fiche porte :
  - un `id` stable ;
  - `brand`, `name`, `flavours[]`, `type`, `market` ;
  - `unitSize` (g ou mL) ;
  - les valeurs **par unité** : glucides (g), sodium (mg), caféine (mg, avec **0 distinct de « inconnu »**) et ratio (seulement s'il est publié) ;
  - pour les poudres : `doseG` et `waterMlRecommended` ;
  - la source (étiquette ou URL), `verifiedOn` (date), `status` (commercialisé ou arrêté) et la `catalogVersion`.
- **Une fiche par recette**, pas par parfum : les parfums aux valeurs identiques sont des alias que la recherche trouve. Une variante caféinée ou salée est une fiche à part.
- **Garde-fous** :
  - le catalogue passe les **mêmes bornes** que l'éditeur (`ProductLimits`, ticket 012), plus des contrôles de cohérence : glucides par unité ≤ taille de l'unité, sodium ≤ 2 000 mg par unité hors pastilles, caféine ≤ 300 mg par unité [INCERTAIN] ;
  - une fiche **vérifiée il y a plus de 18 mois** [INCERTAIN] porte l'avertissement « Valeurs à revérifier sur ton emballage ».
- Open Food Facts sert, au plus, **d'outil de contrôle croisé** (repérer un code-barres ou un écart) et pas de source importée. C'est au porteur de trancher (D1).
- Un **fichier fourni par une marque** est accepté comme source primaire. Il passe la même vérification, et la marque n'obtient aucun traitement de faveur (voir D7).

**Procédure de mise à jour** (lot 1) :
1. revue périodique de chaque marque, au moins **une fois par an** ;
2. traitement des signalements des utilisateurs ;
3. une nouvelle recette crée une nouvelle `catalogVersion` de la fiche, jamais un écrasement silencieux ;
4. un produit arrêté passe en `status = arrêté` : il est masqué de la recherche par défaut, et les copies existantes ne bougent pas.

### 2. Droits sur les marques et les logos

**Constats**
- **Le nom de la marque, écrit en texte** pour désigner le produit de cette marque, est un **usage de référence**. Il est permis dans l'UE s'il respecte les « usages honnêtes » : règlement (UE) 2017/1001, art. 14(1)(c) et 14(2) [consensus].
- **Le logo** :
  - la CJUE (*Audi*, C-334/22, 25/01/2024) limite l'usage de référence à ce qui est nécessaire pour désigner les produits du titulaire. Reproduire le signe au-delà de ce besoin n'est plus couvert [consensus, lecture des commentaires] ;
  - le logo n'est jamais nécessaire pour désigner un gel : le nom écrit suffit. Afficher le logo sans autorisation est donc **risqué** ;
  - les logos sont aussi des œuvres protégées par le droit d'auteur.
- **Google Play** demande d'avoir **l'autorisation écrite ou une licence** pour utiliser une marque ou un logo de tiers, et peut suspendre une appli qui crée une confusion [consensus]. Les photos d'emballage montrent les logos : elles sont exclues pour la même raison.

**Option recommandée : V2 sans logo**
- La marque apparaît **en texte** à côté du nom du produit, avec la typographie de l'appli.
- L'icône reste celle du ticket 032 (icône du type, accent au choix).
- Pas de monogramme ni de couleurs qui imitent l'identité d'une marque.
- Ajouter une mention « Les marques citées appartiennent à leurs titulaires ; l'appli n'est ni affiliée ni sponsorisée » dans « À propos ».
- Afficher les logos devient un **lot facultatif** (lot 5), seulement avec une licence écrite de chaque marque, conservée hors du dépôt par le porteur. Les marques sans licence restent en texte. Ce point demande l'avis d'un juriste avant toute publication.

### 3. Distribution et mises à jour

**Constats**
- **Volume** :
  - un catalogue de départ réaliste pour le marché français compte **10 à 15 marques** (grandes marques de sport et marques distributeur des enseignes de sport), soit **150 à 300 fiches-recettes** [INCERTAIN, estimation PO] ;
  - à maturité : 25 à 40 marques, environ 800 à 1 500 fiches ;
  - une fiche en JSON fait environ 300 à 400 octets : **moins de 0,5 Mo** pour 1 500 fiches non compressées, beaucoup moins dans l'APK compressé. Ce poids est négligeable **tant qu'il n'y a pas d'images**.
- **Rythme** : les recettes changent rarement (de l'ordre d'une fois par an pour une gamme donnée [INCERTAIN]). Les nouveautés arrivent surtout au printemps, avant la saison.
- **Effort** : constituer 250 fiches en double saisie demande environ 30 à 40 h. L'entretien est ensuite **continu** [INCERTAIN]. C'est le vrai coût du ticket, plus que le code.

**Option recommandée : catalogue embarqué dans l'appli, mis à jour avec ses versions**
- Le catalogue est un fichier versionné, en lecture seule, séparé de la base de l'utilisateur, et entièrement **hors ligne** (ENF-2).
- Il est mis à jour avec les versions de l'appli publiées sur le Play Store, une fois par trimestre environ. Pas de serveur, pas de nouvelle permission, et la confidentialité est la plus simple possible (voir point 6).
- Le téléchargement indépendant de l'appli (fichier statique **signé** et vérifié avant usage) est un lot ultérieur, à ouvrir si le rythme des versions ne suffit plus.
- **Quand une recette change** :
  - la copie personnelle n'est **jamais** modifiée automatiquement, car le sportif a peut-être encore l'**ancien stock** dans son placard (ticket 049) ;
  - le produit copié affiche « Nouvelle recette au catalogue : glucides 22 → 25 g » avec trois choix : **mettre à jour ma copie**, **créer un nouveau produit** (si l'ancien stock reste à finir) et **ignorer** ;
  - les séances passées gardent leur instantané (`ProductSnapshot`) ;
  - pour les séances **prévues**, la mise à jour suit la règle de BUG-031 : les plans reprennent les nouvelles valeurs, et l'appli le dit.

### 4. Recherche

**Constats**
- **Plein texte de SQLite** :
  - Room gère FTS3/FTS4. Le tokenizer `unicode61` avec `remove_diacritics=2` n'existe qu'à partir de SQLite 3.27, embarqué depuis Android 11 (API 30), alors que l'appli vise `minSdk 28` ;
  - FTS5 (et son tokenizer trigramme) n'est pas garanti sur Android sans embarquer son propre SQLite ;
  - FTS4 ne tolère **pas les fautes de frappe**.
- Avec **au plus quelques milliers de fiches**, une recherche **en mémoire** suffit : le catalogue est chargé une fois, normalisé, puis parcouru en entier. Ce parcours prend quelques millisecondes et ne dépend pas de la version de SQLite [INCERTAIN, à mesurer au lot 2].

**Option recommandée : recherche en mémoire normalisée, avec des filtres**
- **Normalisation** :
  - minuscules ;
  - accents retirés (décomposition Unicode NFD) ;
  - tirets et apostrophes traités comme des espaces ;
  - « 40g » lu comme « 40 g ».
- **Correspondance** :
  - chaque mot tapé doit correspondre à un mot de la fiche (marque, nom, parfums, type, alias) : correspondance exacte, puis début de mot (« agr » trouve « agrumes »), puis **une faute tolérée** (distance d'édition ≤ 1 pour 4 à 7 lettres, ≤ 2 à partir de 8 lettres) ;
  - classement : exact, puis début de mot, puis approché ; ordre alphabétique à égalité ;
  - **jamais de classement payé**.
- **Recherche par valeur** :
  - un nombre suivi d'une unité est comparé à la valeur correspondante, à l'arrondi de l'étiquette près : « 40 g » cherche 40 g de glucides ou une unité de 40 g, « 200 mg » cherche le sodium ou la caféine, « 500 ml » cherche le volume ;
  - les mots-clés « caféine » ou « caf » trouvent les produits dont la caféine est > 0, et « sans caféine » ceux dont la caféine vaut **exactement 0**. Une caféine inconnue n'est **pas** « sans caféine » ;
  - « sel », « sodium » et « électrolytes » trouvent les pastilles et les produits salés (sodium ≥ 200 mg par unité [INCERTAIN]).
- **Filtres** en puces sous le champ : type (Gel, Barre, Boisson, Pastille de sel, Autre), « Avec caféine » et « Sans caféine ». Ils sont plus sûrs à l'effort qu'une syntaxe à retenir.
- **Synonymes** : une petite table versionnée avec le catalogue (iso ↔ isotonique, barre ↔ bar, boisson ↔ drink, pastille ↔ capsule ↔ comprimé).

### 5. Rapport avec l'existant

| Existant | Règle proposée |
|---|---|
| **Génériques et modèles (029)** | Ils restent des **modèles**. Une fiche du catalogue suit la même règle qu'un générique : elle n'entre **jamais** directement dans un plan, ne peut pas être mise en favori et n'est jamais proposée par « Proposer un plan ». Seule la **copie** personnelle s'utilise. |
| **Parcours d'ajout (027, 029)** | « Ajouter un produit » propose d'abord « **Chercher un produit du commerce** », puis le choix du type (inchangé). Choisir une fiche ouvre l'éditeur **pré-rempli**, titré « Nouveau produit à partir du catalogue ». Le nom proposé est « Marque Nom Parfum », sans « (copie) ». Le sportif voit et valide les valeurs avant d'enregistrer. |
| **Poudres de boisson (029)** | La fiche donne une dose et l'eau recommandée par la marque. L'éditeur demande la taille du bidon et convertit avec `DrinkConversion`. Si la concentration choisie diffère nettement de celle recommandée par la marque, le message « Dosage différent de celui recommandé par la marque » s'affiche, sans bloquer (tolérance digestive, R5). |
| **Doublons (027 CA3)** | Si une copie de la même fiche existe déjà, l'appli affiche « Tu as déjà ce produit » et propose de l'ouvrir. Le sportif peut quand même créer une seconde copie. |
| **Icônes (032)** | La copie prend l'icône de son type. Pas de logo (point 2). |
| **Favoris** | La copie n'est **pas** mise en favori automatiquement. Une case « Ajouter à mes favoris » figure dans l'éditeur. |
| **Stock (049)** | La copie démarre **sans stock**, comme les copies du 049. L'éditeur propose de saisir le stock, sauf pour une boisson. |
| **Proposition de plan (BUG-042, 050)** | **Aucun changement** : elle part des favoris personnels et de leur stock. Le catalogue n'est jamais parcouru pour « compléter » un plan, car ce serait un conseil d'achat déguisé, hors du périmètre et non neutre. |
| **Export et import (017)** | Le produit porte une référence facultative (`catalogId`, `catalogVersion`). Les anciens fichiers restent importables. Le catalogue lui-même n'est pas exporté. |
| **Instantané (`ProductSnapshot`)** | Inchangé, à part la référence facultative. Une séance passée ne dépend jamais du catalogue. |

**Point de santé (R5) lié à la caféine** :
- un catalogue rend les produits caféinés plus faciles à ajouter et à cumuler ;
- l'EFSA (2015) considère sans risque pour l'adulte en bonne santé des prises **jusqu'à 200 mg en une fois** et **400 mg par jour** [consensus] ;
- le code du moteur ne fait aujourd'hui **aucun cumul de la caféine** d'un plan. Je propose un ticket séparé, à faire **avant ou avec** ce catalogue : « total de caféine du plan et alerte au-delà de 400 mg par jour, ou de 200 mg en moins d'une heure » [seuils EFSA ; formulation à faire relire par un professionnel qualifié, Q12].

### 6. Confidentialité
- **Catalogue embarqué (option recommandée)** : la recherche est entièrement locale. **Aucune requête** n'est envoyée, aucune donnée n'est collectée, et la section « Sécurité des données » du Play Store (ENF-3, ENF-4) ne change pas.
- **Téléchargement (lot ultérieur)** :
  - un seul fichier statique, identique pour tous, sans paramètre, cookie ni identifiant ;
  - la recherche reste locale ;
  - l'hébergeur voit seulement l'adresse IP : à mentionner dans la politique de confidentialité ;
  - le fichier est **signé** et contrôlé (schéma et bornes) avant de remplacer le catalogue en place. Sinon, l'ancien est gardé.
- **Signalement d'une erreur** : il est fait **uniquement à l'initiative du sportif**. Le bouton « Signaler une erreur » ouvre un e-mail prérempli avec l'`id` de la fiche et les valeurs constatées, que le sportif relit avant de l'envoyer. Aucun envoi automatique et aucune télémétrie.
- **Scan de code-barres** (idée connexe, hors de ce ticket) : il demanderait la caméra et, s'il interroge OFF en ligne, il enverrait le code scanné à un tiers. Il fera l'objet d'un ticket à part, avec sa propre étude de confidentialité.

### Décisions à faire trancher par le porteur
| # | Décision | Recommandation PO |
|---|---|---|
| D1 | Source des données : catalogue fait par l'équipe, import d'Open Food Facts (attribution et partage à l'identique ODbL, qualité variable) ou fichiers des marques | Catalogue de l'équipe à partir des sources primaires, OFF en contrôle croisé seulement |
| D2 | Logos des marques | Aucun en V2 ; logos seulement sous licence écrite (lot 5), après avis d'un juriste |
| D3 | Distribution | Catalogue embarqué, mis à jour avec les versions de l'appli ; téléchargement plus tard |
| D4 | Périmètre de départ : marché (France ? UE ?), liste des 10 à 15 marques, types couverts | France, 10 à 15 marques, gels, barres, boissons et pastilles |
| D5 | Qui saisit et entretient le catalogue, avec quel temps ; qui fait la seconde lecture | Le porteur désigne deux relecteurs ; revue annuelle de chaque marque |
| D6 | Recette modifiée : mise à jour automatique des copies ou choix du sportif | Choix du sportif (mettre à jour, nouveau produit, ignorer) |
| D7 | Neutralité : partenariats, ordre des résultats | Aucun classement payé ; tout partenariat est affiché |
| D8 | Ticket « cumul de caféine » avant ou avec ce ticket | Oui, avant la publication du catalogue |
| D9 | Calendrier : V2 (ce ticket) ou V3 (`besoins.md` §7) | V2, après les intégrations les plus attendues ; à arbitrer |
| D10 | Canal de signalement des erreurs (adresse e-mail dédiée) | Une adresse e-mail dédiée, gérée par le porteur |

### Découpage proposé (V2)
1. **Lot 0, étude et ADR (S)** :
   - ADR sur la source, les logos et la distribution ;
   - schéma de la fiche et protocole de vérification (double saisie, sources, dates) ;
   - mesure de la couverture d'OFF sur les marques retenues (contrôle croisé) ;
   - liste des marques validée par le porteur.
2. **Lot 1, données du catalogue (M)** :
   - fichier embarqué versionné, de 150 à 300 fiches ;
   - **tests de validation au build** : ids uniques, champs obligatoires, bornes de `ProductLimits`, cohérence (glucides ≤ taille de l'unité, caféine 0 ≠ inconnue), date de vérification présente ;
   - chargement en lecture seule, hors ligne.
3. **Lot 2, recherche et ajout (M)** :
   - écran de recherche avec filtres ;
   - éditeur pré-rempli « à partir du catalogue » ;
   - bandeau de vérification et doublons ;
   - poudres de boisson.
4. **Lot 3, suivi des versions (S/M)** :
   - référence `catalogId` et `catalogVersion` sur le produit (migration Room) ;
   - « Nouvelle recette au catalogue » avec les trois choix ;
   - produits arrêtés ;
   - export et import (017).
5. **Lot 4, signalement (S)** : « Signaler une erreur » par e-mail prérempli.
6. **Lots ultérieurs, facultatifs** :
   - téléchargement signé du catalogue ;
   - logos sous licence ;
   - scan de code-barres (ticket à part).

Ticket lié, prérequis recommandé : **cumul de la caféine du plan** (D8).

### Critères d'acceptation proposés (remplacent la liste ci-dessus lors de la planification)

**Données et décisions**
- [ ] CA1 : un ADR décide de la source, des logos et de la distribution (D1 à D3), validé par le porteur.
- [ ] CA2 : chaque fiche du catalogue porte : `id` stable, marque, nom, parfums, type, marché, taille de l'unité, glucides, sodium et caféine **par unité** (caféine 0 distincte de « inconnue »), ratio glucose:fructose seulement s'il est publié par la marque, source, date de vérification, statut et version. Un test de build échoue si un champ obligatoire manque, si un `id` est dupliqué ou si une valeur sort des bornes de `ProductLimits` ou des contrôles de cohérence.
- [ ] CA3 : aucune donnée n'est importée en masse d'un site tiers ni d'une appli existante ; la source de chaque fiche est traçable (étiquette ou URL officielle).

**Recherche (hors ligne)**
- [ ] CA4 : en mode avion, la recherche fonctionne et ne fait **aucune requête réseau** (test instrumenté ou vérification par l'absence d'appel réseau dans le module).
- [ ] CA5 : la recherche porte sur la marque, le nom, les parfums, le type et les synonymes. Elle ignore la casse et les accents (« cafeine » trouve « caféine »), accepte un début de mot (3 lettres) et **une faute de frappe** dans un mot de 4 lettres ou plus.
- [ ] CA6 : recherche par valeur : « 40 g » et « 40g » trouvent les produits à 40 g de glucides ou de 40 g par unité ; « caféine » trouve les produits à caféine > 0 ; « sans caféine » ne trouve que la caféine = 0 (jamais une caféine inconnue).
- [ ] CA7 : les filtres de type et de caféine se combinent avec le texte ; les puces font au moins 48 dp et indiquent leur état autrement que par la couleur.
- [ ] CA8 : avec un catalogue de test de **2 000 fiches**, chaque frappe donne ses résultats en **≤ 100 ms** sur un téléphone milieu de gamme (ENF-9) ; l'ordre des résultats est déterministe (exact, puis début de mot, puis approché, puis alphabétique) et n'est jamais payé.
- [ ] CA9 : un produit arrêté n'apparaît pas par défaut ; un interrupteur « Inclure les produits arrêtés » les montre, avec la mention « Plus commercialisé ».

**Ajout à mes produits**
- [ ] CA10 : choisir une fiche ouvre l'éditeur titré « Nouveau produit à partir du catalogue », pré-rempli. Le nom proposé est « Marque Nom Parfum ». Toutes les valeurs restent modifiables. Le bandeau dit : « Valeurs relevées le JJ/MM/AAAA. Vérifie-les sur ton emballage : la recette peut changer selon le pays ou la date. »
- [ ] CA11 : une fiche vérifiée il y a plus de 18 mois affiche aussi « Valeurs à revérifier ».
- [ ] CA12 : la copie n'est ni favorite ni suivie en stock par défaut ; une boisson n'a jamais de stock (049).
- [ ] CA13 : pour une poudre de boisson, l'éditeur demande la taille du bidon, convertit par contenant (`DrinkConversion`) et affiche « Dosage différent de celui recommandé par la marque » (non bloquant) si la concentration s'en écarte de plus de 20 % [INCERTAIN].
- [ ] CA14 : si une copie de la même fiche existe déjà, le message « Tu as déjà ce produit » s'affiche avec « Ouvrir » ; la création reste possible.
- [ ] CA15 : une fiche du catalogue n'entre jamais directement dans un plan, ne peut pas être mise en favori et n'est jamais utilisée par « Proposer un plan » (même règle que 029 CA1). Tests de non-régression BUG-042 et 050 verts sans modification.

**Versions et données de l'athlète**
- [ ] CA16 : la copie garde `catalogId` et `catalogVersion` (migration Room automatique, schéma exporté, test). Si le catalogue embarqué a une version plus récente aux valeurs différentes, la fiche du produit affiche l'écart (ex. « glucides 22 → 25 g ») et trois choix : « Mettre à jour ma copie », « Créer un nouveau produit », « Ignorer ». Rien n'est jamais modifié sans action du sportif.
- [ ] CA17 : les séances passées restent identiques (instantanés) ; une mise à jour acceptée se répercute sur les séances prévues selon la règle de BUG-031, et l'appli le dit.
- [ ] CA18 : export et import (017) gardent la référence au catalogue ; les anciens fichiers restent importables.

**Droits, confidentialité, textes**
- [ ] CA19 : aucun logo ni photo d'emballage n'est affiché (sauf licence écrite, lot 5) ; la marque est écrite dans la police de l'appli ; « À propos » mentionne que les marques appartiennent à leurs titulaires et que l'appli n'est ni affiliée ni sponsorisée.
- [ ] CA20 : « Signaler une erreur » ouvre un e-mail prérempli (id de la fiche, valeurs) que le sportif relit et envoie lui-même ; aucun envoi automatique.
- [ ] CA21 : textes tutoyés, relus par le PO ; mode sombre ; cibles ≥ 48 dp ; aucune reprise de nom, de texte ou de design de Bike Fuel (ENF-12).
- [ ] CA22 (R5, Q12) : le protocole de vérification des données et les messages d'avertissement sont relus par un professionnel qualifié (diététicien ou médecin du sport) avant la publication.

### Sources
- Open Food Facts, licences et réutilisation : [License, be on the legal side](https://openfoodfacts.github.io/openfoodfacts-server/api/tutorials/license-be-on-the-legal-side), [ODbL License (wiki)](https://wiki.openfoodfacts.org/ODBL_License), [Conditions d'utilisation](https://world.openfoodfacts.org/terms-of-use).
- Open Food Facts, qualité : [Data quality](https://wiki.openfoodfacts.org/Quality), [List of data quality errors](https://wiki.openfoodfacts.org/List_of_data_quality_errors_(generated)), [Garanties de qualité (FAQ)](https://support.openfoodfacts.org/help/en-gb/21-gestire-i-miei-prodotti/2-come-possiamo-essere-sicuri-che-i-prodotti-presentati-su-open-food-facts-presentino-dati-originali-e-corretti) ; exemple de gel rangé en boisson : [fiche OFF](https://world.openfoodfacts.org/product/3700864300106/endurance-biogel-on-energy).
- Gels, étiquette et mesure (étude *IJSNEM* 2024) : [BikeRadar](https://www.bikeradar.com/news/energy-gels-could-have-fewer-carbs), [McGill OSS](https://www.mcgill.ca/oss/node/11839).
- Tolérances d'étiquetage UE (Commission, déc. 2012) : [Guidance on tolerances (gov.uk)](https://assets.publishing.service.gov.uk/media/5a7cc3eced915d63cc65cb79/EU-Guidance-on-Tolerance.pdf), [synthèse BDA, annexe 11](https://www.bda.uk.com/practice-and-education/resources-for-practice/the-nutrition-and-hydration-digest/appendices/appendix-11-tolerances.html).
- Droit des marques : [Règlement (UE) 2017/1001, version consolidée](https://eur-lex.europa.eu/eli/reg/2017/1001/2025-12-01/eng/pdf) ; CJUE C-334/22 *Audi* : [Fieldfisher](https://fieldfisher.com/en/services/intellectual-property/intellectual-property-blog/running-rings-around-referential-use-of-trade-marks-the-cjeus-decision-in-audi-v-gq), [Clifford Chance](https://cliffordchance.com/expertise/services/intellectual-property/global-ip-updates/2024/q2/the-court-of-justice-of-the-european-union-sheds-some-light-on-the-interpretation-of-the-referential-use-of-a-trademark.html), [CMS](https://cms.law/en/gbr/legal-updates/pre-branded-spare-parts-cjeu-has-its-say-in-audi-trade-mark-case).
- Google Play, propriété intellectuelle : [Politique IP](https://support.google.com/googleplay/android-developer/answer/9888072).
- Recherche hors ligne sur Android : [F-Droid, FTS4 et diacritiques](https://gitlab.com/fdroid/fdroidclient/-/merge_requests/1404), [Room `FtsOptions`](https://developer.android.com/reference/androidx/room/FtsOptions), [CommonsWare, Room et FTS](https://commonsware.com/Room/pages/chap-roomfts-001), [SQLite FTS5](https://sqlite.org/fts5.html).
- Caféine : EFSA NDA Panel, *Scientific Opinion on the safety of caffeine*, EFSA Journal 2015;13(5):4102 (pas recherché en ligne pour cette étude).
- Base de données (droit *sui generis*) : directive 96/9/CE (pas recherché en ligne pour cette étude).
