# Étude d'opportunité — « Garmin Connect Personal API » (02/12/2026)

- **Demande** : porteur, 02/12/2026. Il veut savoir ce que l'accès API personnel de Garmin, ouvert aux particuliers le 21/10/2026, peut apporter à l'appli.
- **Rédaction** : Product Owner.
- **Statut** : proposition. Le porteur tranche (§6).
- **Périmètre** : recherche documentaire seulement. Aucun essai avec une vraie clé n'a été fait, et aucun code ni document n'a été modifié en dehors de ce fichier.

## 1. Synthèse en 5 lignes

1. Le produit existe bien. Garmin le présente sur ses pages développeur et l'appelle « Personal API ». La date du **21/10/2026** vient de la presse spécialisée : Garmin n'a publié ni communiqué ni date. La clé est **gratuite** d'après la presse, en **lecture seule**, limitée **à son propre compte**, et elle s'obtient **sans candidature**.
2. **On ne peut pas l'utiliser dans une appli publiée.** Garmin écrit qu'elle n'est « pas destinée aux applications commerciales servant plusieurs utilisateurs ». Selon les conditions rapportées, la clé ne sert qu'à des outils que l'on développe ou exploite « pour son propre usage ». Elle ne convient donc qu'à une version privée du porteur.
3. Elle **n'écrit rien** : ni séance, ni parcours, ni alerte vers la montre ou le compteur. Le canal officiel pour cela est la Training/Courses API, réservée aux offres Business. Une Business suppose une structure, une validation par Garmin et un serveur, car Garmin y envoie les données vers un serveur. C'est incompatible avec l'appli sans serveur (ENF-3).
4. **Alerte plus urgente que la clé personnelle** : Garmin restreint le partage de ses données par des services tiers (clause 5.2(o)). Intervals.icu prévoit de ne plus renvoyer par son API que des **« coquilles » des activités issues de Garmin** (l'identifiant, sans le détail). Nos séances planifiées ne sont pas concernées. Le ticket 048 (« CHO In ») et toute idée « prévu / réel via Intervals » le sont peut-être.
5. **Recommandation** : ne pas intégrer la Personal API dans l'appli publiée. Commencer par les gains qui ne demandent aucune API : alertes natives « manger / boire » de la montre et du compteur, calibrage de la sudation par pesée. Garder la Personal API pour un **essai court et privé**, après la V1 et seulement si le porteur veut le « prévu / réel ». Refuser toute bibliothèque non officielle qui se connecte avec le mot de passe Garmin.

## 2. La « Garmin Connect Personal API » : ce qui est établi

Légende : **[OFFICIEL]** = page Garmin lue le 02/12/2026 ; **[PRESSE]** = source secondaire datée ; **[INCERTAIN]** = non confirmé.

### 2.1 Annonce et date
- Les pages développeur de Garmin présentent désormais trois accès : **Personal**, **Starter** et **Enterprise** (les deux derniers forment l'offre « Business ») [OFFICIEL, S1]. Aucune page officielle consultée ne porte de date de lancement : on n'y trouve que « © 2026 ».
- **21/10/2026** : les pages ont changé ce jour-là, sans communiqué de Garmin [PRESSE, S5, S6, S7]. Une source dit n'avoir trouvé aucune annonce officielle confirmant la réouverture [PRESSE, S9]. **Conclusion : le produit est confirmé par Garmin, mais la date du 21/10 ne l'est que par la presse.**
- Contexte : le programme développeur de Garmin était fermé aux nouvelles candidatures depuis le printemps 2026. Les sources disent mars ou mai [PRESSE, S5, S8, S10].

### 2.2 Qui y a droit
- Tout utilisateur de Garmin Connect, pour **ses propres données** [OFFICIEL, S2, S3].
- La FAQ officielle la décrit comme destinée aux « développeurs, amateurs et particuliers qui construisent des applications personnelles », et précise : « *not intended for commercial applications serving multiple end users* » [OFFICIEL, S3].
- Conditions rapportées : la clé « ne peut être utilisée que par vous », avec des outils « que vous développez ou exploitez pour votre propre usage ». La vendre ou la partager est interdit [PRESSE, S6, d'après le texte du portail Garmin].
- **Pour nous** : demander à chaque utilisateur de l'appli publiée de coller sa propre clé sort de ce cadre. L'outil serait développé et diffusé par un tiers, pour plusieurs utilisateurs. **Ce n'est conforme que pour une version privée du porteur.**

### 2.3 Authentification
- La clé se crée sur Garmin Connect **Web**, dans Profil et compte > Paramètres > Clé API personnelle. Il faut accepter des conditions et choisir une durée : 30, 90 ou 180 jours, ou 1 an. **La clé ne s'affiche qu'une fois** [OFFICIEL, S2, S3].
- On échange la clé contre un **jeton d'accès OAuth2** : appel au point « Obtain Token » avec l'en-tête `Authorization: ApiKey …`. Le jeton vaut **24 h**, ou moins si la clé expire avant. **Il n'existe pas de jeton de renouvellement** : on redemande un jeton avec la clé [OFFICIEL, S3].
- Il n'y a **qu'une clé à la fois** [PRESSE, S6]. Supprimer la clé coupe aussi les jetons qui en dérivent [OFFICIEL, S3]. Garmin prévient par courriel environ une semaine avant l'expiration [OFFICIEL, S3].
- Ce n'est **pas** un OAuth « Se connecter avec Garmin » où l'utilisateur donne son accord : l'utilisateur doit **copier-coller une clé**, comme la clé Intervals.icu d'avant le ticket 054.
- Garmin publie un client Python officiel, sous licence Apache 2.0 [OFFICIEL, S4]. Il ne fait que des lectures (GET).

### 2.4 Données
- Selon la page officielle : **activités** (JSON et fichier .FIT), **santé** (JSON), **santé féminine** (JSON). **Lecture à la demande seulement** (« pull ») [OFFICIEL, S1].
- Détail d'après le client officiel [OFFICIEL, S4] et la presse [S6] :
  - **activités** : recherche, détail, tours, fichier d'origine (archive ZIP) ;
  - **santé** : pas, stress, FC, sommeil, VFC, Body Battery, SpO2, **hydratation**, **poids** et objectifs de poids, **journal alimentaire**, VO2max, âge fitness, cycle ;
  - **réglages** : **zones de FC**, types d'activité, profil.
- **Absents** : le **calendrier**, les **séances planifiées** et **Garmin Coach** ne figurent pas parmi les points d'accès personnels [PRESSE, S6 ; INCERTAIN, à vérifier dans la documentation Swagger].
- La presse signale aussi que les fichiers .FIT obtenus par l'API pourraient perdre certains champs propriétaires, comme le temps de récupération ou la condition de performance [PRESSE, S5, S8 ; INCERTAIN].
- **Perte hydrique estimée** (« sweat loss ») : Garmin la calcule **après** l'activité, avec un modèle non publié. Un utilisateur l'a trouvée environ **30 % sous** sa pesée [PRESSE, S11]. On ne sait pas si l'API la renvoie ni sous quel nom de champ [INCERTAIN].

### 2.5 Écriture, limites, coût
- **Écriture** : aucune dans l'offre Personal [OFFICIEL, S1 et S4 ; PRESSE, S5, S6]. Envoyer une séance ou un parcours vers la montre passe par la **Training API** ou la **Courses API**, qui n'existent que dans les offres Business.
- **Limites de débit** : aucun chiffre n'est publié. Garmin peut « limiter, retarder, rejeter ou suspendre » les requêtes sans préavis [PRESSE, S6, d'après le texte du portail].
- **Coût** : gratuit pour l'offre Personal [PRESSE, S6, S8 ; Garmin n'affiche aucun prix].

### 2.6 Comparaison avec l'offre Business et avec les bibliothèques non officielles

| | Personal | Business Starter | Business Enterprise | Bibliothèques non officielles (garminconnect / garth…) |
|---|---|---|---|---|
| Pour qui | soi-même | entreprises et organisations ; le formulaire vise les « entités commerciales » [S7, S8] | entreprises à grande échelle | n'importe qui |
| Accès | clé créée soi-même | candidature et validation ; mention « non vérifiée » tant que Garmin n'a pas fait sa revue [S5] | sur demande, conditions négociées | **identifiant et mot de passe Garmin** |
| Données | activités, santé, santé féminine : lecture | + **Training**, **Courses** (écriture vers la montre) | + golf, historique, utilisateurs illimités | tout ce que voit le site web, écriture comprise |
| Livraison | à la demande | **Garmin envoie vers notre serveur** (« push ») ⇒ **serveur obligatoire** | push ou ping/pull | à la demande |
| Utilisateurs | 1 | limité (~1 000 d'après la presse) | illimité | — |
| Coût | gratuit (presse) | gratuit (presse) | 1 000 $ d'entrée, puis un prix par utilisateur actif et par mois, facturé à partir du 01/04/2027 [S6, S8] | gratuit |
| Conformité pour notre appli publiée | **non** (usage personnel) | possible, mais il faut une structure et un serveur | disproportionné | **non** |

**Bibliothèques non officielles : risque majeur, à exclure.**
- Elles imitent la connexion du site web avec **l'identifiant et le mot de passe Garmin de l'utilisateur**. Il faudrait donc saisir ce mot de passe, voire le stocker, dans notre appli.
- Elles sortent des conditions d'utilisation de Garmin.
- Elles sont fragiles : en **mars 2026**, la connexion de `garth` / `python-garminconnect` a cessé de fonctionner (erreurs 401), ce qui est attribué à un filtrage TLS côté Garmin [S12, S13].
- Elles risquent un blocage du compte de l'utilisateur et un refus sur le Play Store, car l'appli collecterait les identifiants d'un service tiers.
- **À ne jamais retenir.** La Personal API rend d'ailleurs ce contournement inutile pour un usage personnel.

### 2.7 Ce qui change aussi du côté d'Intervals.icu (important pour notre backlog)
- La clause **5.2(o)** du contrat développeur Garmin (Rev. B, mars 2026) interdit de transmettre les données Garmin à des services que Garmin n'a pas approuvés par écrit [PRESSE, S8, S10].
- **09/10/2026** : le développeur d'Intervals.icu annonce qu'il devra « probablement bloquer » les données Garmin dans son API [PRESSE, S10, S14].
- **22 au 26/10** : il prévoit plutôt de renvoyer une **coquille** (l'identifiant Garmin, sans le détail), comme il le fait déjà pour Strava. Rien n'est arrêté. Le sort des données de bien-être et de l'envoi de séances est encore indécis [PRESSE, S10].
- Les **fichiers que l'utilisateur dépose lui-même** sur Intervals.icu ne devraient pas être concernés [PRESSE, S10, S15].
- **Effet sur nous** :
  - **séances planifiées** (018, 022, 036, 053, 054, 076, 096) : **non concernées**, ce ne sont pas des données Garmin ;
  - **048** (écrire « CHO In » sur l'activité réalisée) : **à risque**. Si l'activité vient de Garmin, l'API d'Intervals.icu pourrait n'en renvoyer qu'une coquille. Le rapprochement par date reste peut-être possible, mais on ne sait pas si l'on pourra **écrire** sur une coquille [INCERTAIN] ;
  - toute future idée « réalisé via Intervals.icu » (durée, puissance, FC réelles) risque de **ne plus marcher pour les activités issues de Garmin**.

## 3. Ce que Garmin apporterait de plus qu'Intervals.icu

| Besoin | Intervals.icu (ce qu'on a) | Personal API en plus |
|---|---|---|
| Séance planifiée (durée, intensité, FTP) | oui (lu aujourd'hui) | **non** : pas de calendrier dans l'offre Personal |
| Séance réalisée (durée, puissance, FC, température) | aujourd'hui oui, **demain peut-être en coquille** pour les activités issues de Garmin (§2.7) | **oui, en direct**, pour le porteur seul |
| Perte hydrique estimée par Garmin | non | peut-être [INCERTAIN] ; modèle opaque |
| Poids (balance connectée, saisie) | partiel (bien-être, sort incertain) | oui |
| Zones FC | oui | oui |
| Sommeil, Body Battery, VFC | oui (bien-être, sort incertain) | oui, mais **sans intérêt pour la nutrition pendant l'effort** |
| Écrire vers la montre ou le compteur | Intervals.icu envoie déjà les séances planifiées vers Garmin (sa propre connexion directe) | **non** |

En résumé, la Personal API n'apporte que du « **réalisé** » et du **poids**, à un seul utilisateur, et elle n'apporte **rien en écriture**.

## 4. Pistes classées (valeur pour l'athlète × faisabilité)

Règle appliquée : **prescrire, pas contrôler**. Aucune piste ne vérifie ce que l'athlète a mangé ou bu. Le « réalisé » sert seulement à **mieux prescrire la prochaine fois** : il donne les vraies conditions de la séance, à mettre en regard du ressenti et de la digestion.

| # | Piste | Valeur pour l'athlète | Données / API | Faisabilité | Effort | Risques |
|---|---|---|---|---|---|---|
| **A** | **Guide « alertes manger / boire » natives de la montre et du compteur** : à partir du plan, l'appli indique l'intervalle à régler (ex. « Manger toutes les 25 min, boire toutes les 15 min »). Les Forerunner et les Edge proposent ces alertes par temps. | **Haute** : les rappels arrivent même téléphone éteint ou hors de portée, ce qui complète RAP-2 | aucune API (texte d'aide + calcul de l'intervalle à partir de l'échéancier 007) | **Immédiate** | **S** | Alertes régulières seulement (pas de produit ni de quantité) ; menus propres à chaque appareil : rester générique, sans reprendre les textes ni les écrans Garmin |
| **B** | **Calibrer sa sudation par pesée** avant et après, en saisie manuelle : (poids avant − poids après + boisson bue − urines) / durée, puis proposer d'ajuster le profil de sudation | **Haute, et sécurité (R5)** : c'est la méthode de référence (ACSM 2007 ; Sawka ; Baker 2017, déjà cités dans `engine/SOURCES.md`) ; elle évite de trop boire par rapport à ce qu'on perd (hyponatrémie) | aucune API au départ ; plus tard, le poids Garmin (piste D) peut pré-remplir | Immédiate | **M** | Mesure bruitée : exiger ≥ 2 ou 3 séances comparables avant de proposer un changement ; garder les bornes du moteur (`SWEAT_LOSS_CAPPED`, eau ≤ perte estimée) ; **la perte estimée par Garmin ne doit jamais servir seule de calibrage** (modèle opaque, ~30 % d'écart rapporté) ; relecture par un professionnel qualifié (Q12) |
| **C** | **Prévu / réel dans l'historique** : rattacher l'activité Garmin réalisée à la séance (durée réelle, puissance moyenne et normalisée, FC, température), à côté du ressenti et de la digestion | **Moyenne à haute** : aide à comprendre un trouble digestif (« c'était à 85 % de FTP par 30 °C »), sans contrôler la prise | Personal API (activités) ; **usage privé du porteur seulement** | **Conforme seulement en version privée** ; pour l'appli publiée, il faudrait l'offre Starter (structure + serveur) | **M** (clé dans le coffre comme 018, jeton 24 h, rapprochement par date et sport, écran) ; **+ fonction réservée à la version privée** | Conditions Garmin (§2.2) ; attribution Garmin obligatoire si l'on affiche ses données [S8] ; clé à renouveler (30 j à 1 an) ; données de santé (ENF-3) |
| **D** | **Poids à jour** pour les calculs (sudation, plafond eau) | Faible à moyenne : le poids est facultatif et pèse peu dans le moteur | Personal API (poids) | Même limite que C | **S** une fois C en place | Changement de poids qui modifie les cibles sans prévenir : afficher et demander confirmation |
| **E** | **Surveiller l'effet Garmin → Intervals.icu sur le 048** | Évite de développer pour rien | API Intervals.icu | Veille + vérification au lot 0 du 048 | **S** | Si l'activité n'est plus qu'une coquille, 048 doit gérer « activité introuvable ou non modifiable » |
| **F** | **Ravitos sur le parcours** (RAP-3) : export d'un parcours FIT ou GPX avec des points « Manger / Boire » | Haute pour le trail et les cyclosportives | aucune API (fichier à importer soi-même dans Garmin Connect) | Faisable | **M à L** | Dépend de l'import GPX (hors V1) ; affichage variable selon les appareils |
| **G** | **Champ de données ou appli Connect IQ** (RAP-4) : compte à rebours de la prochaine prise, sans téléphone | **Haute** pour les utilisateurs Garmin | Connect IQ SDK, **indépendant de la Personal API** et ouvert [S5] ; plan transmis par le SDK mobile Connect IQ | Faisable, mais c'est un second produit (Monkey C, store Connect IQ) | **L** | Coût de maintenance par modèle d'appareil ; textes et design propres (ENF-12) |
| **H** | Envoyer une séance ou un parcours vers Garmin par la Training/Courses API | Moyenne : Intervals.icu le fait déjà pour les séances | offre Business Starter | **Non faisable aujourd'hui** (structure + serveur) | **L** | Contraire à ENF-3 ; dépend de l'accord de Garmin |
| **I** | Sommeil, Body Battery, VFC, journal alimentaire Garmin | **Faible**, voire contre-productive : pas de lien établi avec la prescription pendant l'effort ; lire le journal alimentaire reviendrait à « contrôler » | Personal API | — | — | Pseudo-personnalisation ; données sensibles. **À ne pas faire.** |
| **X** | Connexion par identifiant et mot de passe Garmin (bibliothèques non officielles) | — | — | — | — | **Risque majeur** (§2.6) : **exclu** |

**Ordre proposé** : A, B et E tout de suite (aucune dépendance externe), puis F et G selon la feuille de route (V2/V3). C et D en essai privé, en option. H et I sont écartés.

## 5. Recommandation

1. **Faut-il y aller ?** **Pas pour l'appli publiée.** La Personal API est réservée à son propre usage, ne permet aucune écriture et ne donne pas le calendrier. Elle ne lève aucun blocage de notre produit. La décision du 25/11/2026 (INT-3 = Won't) reste valable pour la version publiée.
2. **Ce qui apporte de la valeur sans Garmin** :
   - **A** (guide des alertes natives, S), qui corrige la principale limite de RAP-2 : la dépendance au téléphone ;
   - **B** (calibrage par pesée, M), qui fait gagner en sécurité sur l'eau et le sodium.
   Les deux sont à planifier **après les tickets de priorité 1** de la revue de conception (083 à 098) et **avant** les intégrations.
3. **E tout de suite** : ajouter au ticket 048 la note « activités issues de Garmin peut-être réduites à une coquille via l'API Intervals.icu ». Revérifier au moment de le planifier.
4. **Personal API, en option** : si le porteur tient au « prévu / réel » pour lui-même, faire **après la V1** un **essai privé limité dans le temps** (S, architecte). Avec sa propre clé, il s'agit de vérifier les vraies réponses : présence de la perte hydrique et de la température, champs de puissance, texte exact des conditions acceptées. Ensuite seulement, décider d'une fonction C ou D **réservée à une version privée** (option de compilation, absente de la version Play Store).
5. **Diffusion publique avec Garmin** : seule l'offre **Business Starter** le permet. Elle demande une structure (le formulaire vise les « entités commerciales »), une politique de confidentialité publiée et **un serveur** qui reçoit les envois de Garmin. C'est à rouvrir seulement si le porteur décide un jour d'avoir un serveur (question Q1/ENF-3).
6. **Connect IQ** (G) reste la vraie réponse aux « rappels sans téléphone » enrichis. Ce programme est indépendant de la Personal API et ouvert. Il reste prévu en V3.

**Ce que le porteur doit faire lui-même** (comptes et secrets : lui seul)
- Seulement s'il retient l'essai privé (point 4) :
  - créer sa clé sur Garmin Connect Web, avec la durée la plus courte (30 jours) le temps de l'essai ;
  - accepter lui-même les conditions et en garder une copie datée ;
  - ne jamais la coller dans un ticket, un commit ou un message ;
  - la supprimer à la fin de l'essai.
- Aucune demande Business n'est à faire aujourd'hui.

## 6. Décisions à prendre par le porteur

| # | Décision | Proposition du PO |
|---|---|---|
| D-G1 | Maintenir INT-3 (Garmin Connect) en **Won't** pour l'appli publiée ? | **Oui** |
| D-G2 | Créer un ticket **A** « guide des alertes natives manger / boire » (S) ? | **Oui**, après les tickets de priorité 1 |
| D-G3 | Créer un ticket **B** « calibrer sa sudation par pesée » (M), avec relecture par un professionnel qualifié (Q12) ? | **Oui** |
| D-G4 | Ajouter au **048** la note sur le risque « coquille Garmin » côté Intervals.icu ? | **Oui** (modification de doc, faite par le chef de projet) |
| D-G5 | Essai privé de la Personal API pour le « prévu / réel » (C, D) après la V1 ? | **Facultatif** : seulement si le porteur veut cette fonction pour lui-même |
| D-G6 | Exclure définitivement toute connexion par mot de passe Garmin ? | **Oui** |
| D-G7 | Accepter un serveur un jour (condition de l'offre Business, de Strava, etc.) ? | Pas maintenant, à rediscuter avec Q1 |

## 7. Sources (consultées le 02/12/2026)

Officielles (Garmin)
- S1 — Garmin, « Connect Developer Program — Overview » (offres Personal, Starter, Enterprise) : https://developer.garmin.com/gc-developer-program/overview/
- S2 — Garmin, « Personal API » : https://developer.garmin.com/gc-developer-program/personal/personal-api/
- S3 — Garmin, « Personal API FAQ » (usage personnel, non commercial ; clé de 30 j à 1 an ; jeton OAuth2 de 24 h sans renouvellement) : https://developer.garmin.com/gc-developer-program/personal/personal-faq/
- S4 — Garmin, client Python officiel `connect-personal-api-python` (points d'accès en lecture) : https://github.com/garmin/connect-personal-api-python
- Pages d'aide « Using Garmin Connect Personal API » (support.garmin.com), non lisibles par l'outil (erreur 403) : https://support.garmin.com/en-US/?faq=HfTwLfw1Gn2A7WS1GdAMH8

Presse et analyses (datées)
- S5 — the5krunner, « Garmin Personal API Key 2026 », 22/10/2026, mis à jour le 30/10 : https://the5krunner.com/2026/10/22/garmin-personal-api/
- S6 — Apps for Strava, « Garmin's Personal API Key: The Connect Developer Program Opens to Individuals » (renvois vers les pages Garmin, texte du portail) : https://appsforstrava.com/blog/garmin-connect-developer-program-personal-api-key
- S7 — Garmin Rumors, 21/10/2026 : https://garminrumors.com/garmin-connect-developer-program-personal-starter-enterprise/
- S8 — Sahha, « Garmin API Access in 2026: New Tiers, Fees and Terms » (clauses 5.2(e), 5.2(o), 6.4 et 9.2 du contrat Rev. B) : https://sahha.ai/blog/garmin-connect-api-reopened-fees/
- S9 — Reendure, « Garmin Reportedly Reopens Developer Access With a Personal Data Option » : https://www.reendure.com/post/garmin-personal-api-access-training-data
- S10 — Paincave, « Garmin's API Shake-Up » (chronologie de mars à octobre 2026) : https://www.paincave.io/blog/garmin-api-changes-training-data-2026
- S11 — the5krunner, « Garmin Sweat Loss » : https://the5krunner.com/garmin-features/physiology/sweat-loss/
- S12 — python-garminconnect, ticket n° 332 (connexion cassée, mars 2026) : https://github.com/cyberjunky/python-garminconnect/issues/332
- S13 — Forum Garmin, « TLS fingerprinting blocks third-party clients » : https://forums.garmin.com/apps-software/mobile-apps-web/f/garmin-connect-web/433892/tls-fingerprinting-blocks-third-party-clients/2031296
- S14 — the5krunner, « Garmin API Terms Close Intervals Pro, Hit Intervals.icu Apps », 14/10/2026 : https://the5krunner.com/2026/10/14/garmin-api-intervals-third-party-apps/
- S15 — Forum Intervals.icu, « API access to Intervals.icu » (fil officiel à suivre) : https://forum.intervals.icu/t/api-access-to-intervals-icu/609

Références métier (déjà dans `engine/SOURCES.md`) : ACSM 2007 (remplacement des liquides) ; Baker 2017 ; Barnes 2019 (taux de sudation et sodium).

---

## Suite (02/12/2026)

Étude notée pour mémoire, à la demande du porteur : **aucune décision, aucun ticket**. Les décisions D-G1 à D-G7 restent ouvertes.
