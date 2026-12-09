# Besoins — appli Android de nutrition pour sportifs d'endurance

> **Statut : ✅ VALIDÉ v1.1 (25/11/2026) par le porteur de projet** — seule intégration : Intervals.icu.
> Rédigé par l'agent `analyste`. Le porteur a validé les **propositions par défaut** de toutes les questions du §10 (y compris 8b et 13) : elles valent décisions. Les mentions **[HYPOTHÈSE]** restantes couvertes par ces questions sont donc actées ; les autres restent à confirmer par l'architecte.
> Nom de l'appli : **à trouver** (désigné ci-dessous par « l'appli »).

---

## 1. Vision

Aider les sportifs d'endurance francophones à **savoir quoi manger et boire, combien, et quand**, avant, pendant et après une séance ou une course, puis à **apprendre de leurs sorties** pour affiner leur stratégie.

L'appli s'inspire *fonctionnellement* de l'appli web Bike Fuel (calcul des glucides à partir de la durée et de l'intensité, composition du ravitaillement, réglages personnels, données locales). Elle s'en distingue par :

- le **français** et le **multi-sports** (vélo, course à pied, trail, triathlon) ;
- l'**hydratation et le sodium** ajustés à la **météo** ;
- des **rappels pendant l'effort** (téléphone, puis montre / compteur Garmin) ;
- des **intégrations** (Intervals.icu, Strava, Garmin, TrainingPeaks) et l'**import GPX** pour placer les ravitos sur le parcours ;
- un **historique** avec ressenti et problèmes digestifs ;
- une **vraie appli Android installable**, utilisable sans réseau.

Règle de projet : pas de reprise du nom, du design ni des textes de Bike Fuel. Les formules de calcul publiées (méthode d'Adam Pulford, CTS) servent de base fonctionnelle ; leur réutilisation doit être citée et vérifiée (cf. §9, R7).

---

## 2. Personas

**P1 — Julien, cycliste route « data » (cœur de cible) [HYPOTHÈSE]**
38 ans, roule 8–12 h/semaine, capteur de puissance, FTP connue, compteur Garmin Edge, planifie sur Intervals.icu. Veut une cible g/h fiable pour ses sorties longues et ses cyclosportives, et ne plus « exploser » à 3 h de selle.

**P2 — Claire, traileuse / coureuse sur route**
32 ans, prépare un trail de 60 km. Pas de capteur de puissance : raisonne en temps, dénivelé, allure ou ressenti. Montre Garmin. A déjà eu des troubles digestifs en course ; veut tester sa stratégie à l'entraînement et savoir où se ravitailler sur le parcours.

**P3 — Marc, triathlète longue distance**
45 ans, vise un Ironman 70.3. Doit gérer trois segments enchaînés, la chaleur, le sodium. Utilise TrainingPeaks avec son coach.

**P4 — Sophie, pratiquante occasionnelle**
27 ans, sorties de 1 h 30 à 3 h le week-end, aucune donnée technique (pas de FTP). Veut une réponse simple : « emporte 2 barres et 1 bidon de boisson ».

---

## 3. Glossaire

| Terme | Définition |
|---|---|
| FTP | Puissance seuil fonctionnelle (W), cyclisme. |
| IF | Intensity Factor = NP / FTP. |
| NP | Puissance normalisée ≈ puissance moyenne × indice de variabilité. |
| g/h | Grammes de glucides par heure d'effort. |
| Ravito | Un produit consommé (barre, gel, boisson…) ou un point de ravitaillement sur un parcours. |
| Plan de ravito | Liste des produits emportés + horaires / positions de prise, pour une séance donnée. |
| Profil de transpiration | Léger / moyen / fort ; sert à estimer pertes en eau et en sodium. |
| RPE | Effort perçu (échelle 1–10). |

---

## 4. User stories par domaine

Format : *En tant que…, je veux…, afin de…* — puis critères d'acceptation (CA) vérifiables. Priorité MoSCoW et version proposée entre crochets (cf. §7).

### 4.1 Profil et réglages (PRO)

**PRO-1 — Créer mon profil sportif** [Must, MVP]
En tant que sportif, je veux saisir mes données (sports pratiqués, FTP si vélo, poids optionnel, profil de transpiration), afin d'obtenir des calculs personnalisés.
- CA1 : au premier lancement, un parcours d'accueil demande au minimum le sport principal ; la FTP n'est obligatoire que pour le calcul vélo basé sur la puissance.
- CA2 : FTP acceptée entre 50 et 600 W, poids entre 30 et 200 kg ; une valeur hors bornes affiche un message d'erreur et n'est pas enregistrée.
- CA3 : le profil de transpiration propose 3 niveaux (léger / moyen / fort), « moyen » par défaut.
- CA4 : toutes les valeurs restent modifiables dans les Réglages et sont conservées après redémarrage de l'appli.

**PRO-2 — Choisir mon ratio de gels maison** [Should, MVP]
En tant que sportif qui fabrique ses gels, je veux régler le ratio maltodextrine:fructose, afin que l'appli calcule les quantités.
- CA1 : ratio par défaut 1:0.8 ; bornes [HYPOTHÈSE] 1:0 à 1:1.
- CA2 : le changement de ratio met à jour immédiatement les recettes de gels maison affichées.

**PRO-3 — Calibrer le calcul** [Could, V2]
En tant qu'utilisateur avancé, je veux ajuster les paramètres du calcul (part glucidique selon intensité, plafond g/h, facteur d'absorption), afin de l'adapter à mon expérience.
- CA1 : chaque paramètre a une valeur par défaut documentée et un bouton « Réinitialiser ».
- CA2 : une modification est appliquée aux nouveaux calculs, pas aux séances déjà enregistrées dans l'historique.

**PRO-4 — Unités** [Must, MVP]
- CA1 : unités métriques par défaut (km, m, °C, kg, mL, mg, g). [HYPOTHÈSE : pas d'unités impériales au MVP, cf. Q10]

### 4.2 Calcul des besoins glucidiques (CAL)

**CAL-1 — Calculer les glucides d'une sortie vélo** [Must, MVP]
En tant que cycliste (P1), je veux saisir la durée et l'intensité (IF, ou puissance moyenne + indice de variabilité), afin d'obtenir mes glucides totaux et ma cible en g/h.
- CA1 : méthode de base reprise de Bike Fuel / Pulford : puissance → kJ/h ; NP = moyenne × VI ; IF = NP / FTP ; part de l'énergie à couvrir en glucides selon IF ; facteur d'absorption selon la durée ; plafond doux ~120 g/h.
- CA2 (cas de référence) : 85 min à IF 0.70 → **≈ 35 g/h, ≈ 50 g au total** (tolérance ± 2 g/h, ± 3 g) avec les paramètres par défaut.
- CA3 : la cible g/h n'excède jamais le plafond configuré ; si le calcul brut le dépasse, un message l'indique.
- CA4 : un écran « Détail du calcul » affiche chaque étape intermédiaire (kJ/h, NP, IF, % glucides, facteur d'absorption).
- CA5 : le calcul fonctionne sans réseau.

**CAL-2 — Calculer les glucides sans capteur de puissance (course, trail, vélo sans capteur)** [Must, MVP]
En tant que coureuse (P2) ou pratiquante sans données (P4), je veux saisir la durée et une intensité simple (zone, RPE ou type de séance : facile / tempo / course), afin d'obtenir une cible g/h.
- CA1 : l'utilisateur peut choisir le mode d'intensité : RPE 1–10, ou 3 à 5 niveaux nommés.
- CA2 : pour le trail, le dénivelé positif peut être saisi et allonge la durée estimée si la durée n'est pas connue. [HYPOTHÈSE : la durée saisie prime]
- CA3 : la correspondance intensité → g/h est un tableau paramétrable, documenté et sourcé ; **la méthode exacte reste à définir** (cf. R6, Q5).
- CA4 : sur un même effort, le résultat est cohérent avec CAL-1 (écart documenté) pour le vélo sans capteur.

**CAL-3 — Conseil de récupération** [Should, MVP]
- CA1 : à la fin d'un calcul, l'appli affiche une recommandation de récupération (base Bike Fuel : 24–30 g de glucides dans les 15 min), avec texte original.

**CAL-4 — Calcul triathlon multi-segments** [Should, V2]
En tant que triathlète (P3), je veux décrire natation / vélo / course avec durée et intensité par segment, afin d'avoir un plan par segment et un total.
- CA1 : la natation est marquée « pas de prise possible » ; les besoins sont reportés sur T1 / vélo.
- CA2 : le résultat affiche g/h et total par segment, plus un total course.

*Règles du triathlon (apport du PO du 07/12/2026, valeurs du PO et décisions du porteur du 09/12/2026 ; ticket 085, ADR 014 ; [F] source publiée, [P] choix du projet à relire par le diététicien). Elles précisent CA1 : rien n'est reporté sur T1.*
- CA3 : séance en ordre fixe natation, T1, vélo, T2, course ; formats préremplis Sprint, M, 70.3, Ironman (durées types de la fiche 085-a), tout modifiable, ou saisie libre.
- CA4 : natation en **eau libre imposée, sans ravitaillement** : aucune prise, aucun rappel, ni message ni carte « accompagnateur » ; température de l'eau et combinaison non demandées.
- CA5 : le besoin théorique de glucides de la natation est **rattrapé sur tout le vélo**, réparti uniformément, sans dépasser le plafond horaire du vélo ; l'excédent est abandonné, signalé au-delà de 10 g. **L'eau et le sodium ne sont jamais rattrapés** (risque d'hyponatrémie) [F eau / P].
- CA6 : premiers glucides **15 min** après le début du vélo (l'eau reste possible dès le départ) ; aucune fenêtre sans prise à la fin du vélo ; course : rien les 10 premières ni les 15 dernières minutes [P].
- CA7 : course : pas de rattrapage du vélo, ses propres plafonds. T1 et T2 : aucune prise.
- CA8 : plafonds vérifiés par segment et sur la durée totale (transitions comprises) ; eau plafonnée par segment.
- CA9 : **format court** = durée totale prévue **≤ 150 min**, natation et transitions comprises : vélo et course entre 30 et 60 g/h (30 imposé si la durée totale dépasse 75 min) ; durée totale ≤ 75 min : aucun glucide pendant ; segment vélo ou course ≤ 30 min : aucun glucide sur ce segment [F fourchette / P seuils].
- CA10 : conseils avant / après et récupération donnés une fois, sur la durée totale ; collation avant au plus tard 15 min avant le départ.
- CA11 : les tables qui dépendent de la durée (vélo, ressenti) lisent la durée du segment, sauf le seuil du format court et le plafond total (durée totale) [P].
- CA12 : séance en cours : passage automatique au segment suivant à l'heure prévue, bouton pour recaler sur l'heure réelle ; l'appli prescrit, ne contrôle pas.
- Hors de cette version : « Triathlon » comme sport principal du profil ; regroupement de séances Intervals.icu (085-g).

### 4.3 Hydratation et sodium selon la météo (HYD)

**HYD-1 — Estimer eau et sodium** [Must, MVP]
En tant que sportif, je veux connaître mes besoins en eau (mL/h) et en sodium (mg/h) pour la séance, afin d'éviter déshydratation et crampes.
- CA1 : l'estimation dépend de la durée, de l'intensité, du profil de transpiration, de la température et de l'humidité (et du poids s'il est renseigné).
- CA2 : les valeurs sont bornées par des garde-fous [HYPOTHÈSE à valider avec une source : eau 300–1 200 mL/h, sodium 200–1 500 mg/h] et ne conseillent jamais de boire au-delà de ce qui est raisonnable (risque d'hyponatrémie, cf. R5).
- CA3 : le résultat cite ses hypothèses (« 25 °C, 60 % d'humidité, profil moyen »).

**HYD-2 — Récupérer la météo automatiquement** [Must, MVP]
En tant que sportif, je veux que l'appli récupère la prévision du lieu et de l'heure de départ, afin de ne rien saisir.
- CA1 : avec réseau et autorisation de localisation, la température et l'humidité prévues sont pré-remplies pour l'heure de départ choisie.
- CA2 : sans réseau ou sans autorisation, la saisie manuelle de la température (et optionnellement de l'humidité) est proposée ; le calcul reste possible.
- CA3 : la localisation n'est utilisée que pour la requête météo et n'est pas conservée au-delà de la séance. [HYPOTHÈSE]
- CA4 (V2, avec GPX) : la météo est estimée sur la durée du parcours (température de début, max, fin).

### 4.4 Plan de ravitaillement (RAV)

**RAV-1 — Gérer ma bibliothèque de produits** [Must, MVP]
En tant que sportif, je veux enregistrer mes produits (barres, gels, boissons, aliments perso) avec leurs glucides, sodium et volume, afin de composer mes plans.
- CA1 : un produit a au minimum : nom, type, glucides (g) par unité ; optionnels : sodium (mg), volume (mL), caféine (mg).
- CA2 : quelques produits génériques sont fournis (« gel 25 g », « barre 40 g », « bidon 500 mL boisson 60 g/L ») — **aucune marque** au MVP. [HYPOTHÈSE]
- CA3 : création, modification, suppression ; un produit utilisé dans l'historique reste lisible après suppression.

**RAV-2 — Composer mon ravito jusqu'à la cible** [Must, MVP]
En tant que sportif, je veux ajouter / retirer des produits et voir en direct si j'atteins la cible glucides, eau et sodium, afin de savoir quoi emporter.
- CA1 : une jauge par nutriment (glucides, eau, sodium) indique : sous la cible / dans la cible / au-dessus ; seuil « dans la cible » = ± 10 % [HYPOTHÈSE].
- CA2 : un bouton « Proposer un plan » génère automatiquement une composition à partir des produits favoris.
- CA3 : le plan est enregistrable et réutilisable comme modèle (« Sortie longue 3 h »).

**RAV-3 — Gels maison** [Should, MVP]
- CA1 : pour une quantité de glucides voulue, l'appli donne les grammes de maltodextrine et de fructose selon le ratio réglé (PRO-2), plus l'eau suggérée.

**RAV-4 — Horaires de prise** [Must, MVP]
En tant que sportif, je veux un échéancier (« 0:20 gel, 0:40 boire 150 mL… »), afin de répartir mes prises.
- CA1 : l'échéancier répartit les produits du plan sur la durée, avec un intervalle réglable (par défaut 20 min [HYPOTHÈSE]).
- CA2 : aucune prise de glucides n'est planifiée dans les 10 premières minutes ni dans les 15 dernières [HYPOTHÈSE], sauf modification manuelle.
- CA3 : l'échéancier est modifiable à la main (déplacer, supprimer, ajouter une prise).

**RAV-5 — Ravitos placés sur le parcours (GPX)** [Should, V2]
En tant que traileuse (P2), je veux importer la trace GPX de ma course et voir où prendre chaque ravito (km, altitude), afin de caler ma stratégie sur le terrain et sur les ravitaillements officiels.
- CA1 : import d'un fichier GPX depuis le stockage du téléphone ou via « Partager vers l'appli ».
- CA2 : l'appli affiche distance totale, D+, profil altimétrique, et une durée estimée (modifiable).
- CA3 : chaque prise est positionnée par km ; l'utilisateur peut ajouter les ravitaillements officiels (km, ce qui y est disponible) et l'appli recalcule ce qu'il faut porter entre deux ravitos.
- CA4 : un GPX invalide ou sans données d'altitude produit un message clair, sans plantage.

### 4.5 Rappels pendant l'effort (RAP)

**RAP-1 — Rappels sur le téléphone** [Must, MVP]
En tant que sportif, je veux être alerté au moment de chaque prise (son, vibration, notification), afin de ne pas oublier de manger et boire.
- CA1 : un mode « Séance en cours » démarre l'échéancier ; chaque prise déclenche une notification avec le produit et la quantité.
- CA2 : les rappels se déclenchent **écran verrouillé et appli en arrière-plan**, avec une dérive ≤ 1 min sur une séance de 6 h (à tester sur au moins 3 modèles / versions Android, cf. R4).
- CA3 : pause / reprise / arrêt de la séance ; la pause décale les rappels suivants.
- CA4 : depuis la notification, actions « Pris » / « Sauté » ; le choix est enregistré dans l'historique (HIS-1).
- CA5 : fonctionne sans réseau.

**RAP-2 — Rappels relayés sur montre / compteur Garmin via les notifications du téléphone** [Should, MVP]
En tant que cycliste (P1) ou coureuse (P2), je veux voir les rappels sur ma montre ou mon compteur, afin de ne pas sortir mon téléphone.
- CA1 : [HYPOTHÈSE à tester] les notifications de RAP-1 sont relayées par la fonction « notifications intelligentes » de Garmin Connect sur les appareils compatibles, sans développement spécifique Garmin.
- CA2 : le texte de la notification est court (≤ 40 caractères utiles) pour être lisible sur un petit écran.
- CA3 : une page d'aide explique comment activer le relais dans Garmin Connect.

**RAP-3 — Ravitos sur le compteur via un parcours exporté** [Could, V2]
En tant que cycliste, je veux exporter mon parcours GPX/FIT enrichi de points « Manger / Boire », afin que mon Edge m'alerte à l'approche de chaque prise, même téléphone éteint.
- CA1 : l'export contient un point de parcours par prise, nommé de façon courte.
- CA2 : le fichier s'importe dans Garmin Connect et s'affiche sur au moins un modèle Edge de test. [dépend des appareils du porteur, Q6]

**RAP-4 — Appli / champ de données natif Garmin (Connect IQ)** [Could, V3]
En tant qu'utilisateur Garmin, je veux un écran dédié sur ma montre / mon compteur (compte à rebours jusqu'à la prochaine prise, total consommé), afin d'avoir les rappels sans dépendre du téléphone.
- CA1 : le plan de la séance est transféré à l'appareil avant le départ ; l'écran fonctionne sans téléphone.
- CA2 : appuyer « Pris » sur l'appareil se retrouve dans l'historique après synchronisation.
- Note : chantier séparé (autre plateforme, autre langage, publication sur le store Garmin) — cf. §7.

**RAP-5 — Wear OS** [Won't pour l'instant]
Non demandé par le porteur ; à rouvrir si besoin.

### 4.6 Intégrations (INT)

**INT-1 — Importer une séance planifiée depuis Intervals.icu** [Should, MVP]
En tant que cycliste (P1), je veux importer ma séance du jour depuis Intervals.icu, afin de ne pas ressaisir durée et intensité (comme le fait Bike Fuel).
- CA1 : l'utilisateur renseigne son identifiant athlète et sa clé API personnelle Intervals.icu ; la clé est stockée chiffrée sur l'appareil.
- CA2 : la liste des séances planifiées des 7 prochains jours s'affiche ; la sélection pré-remplit durée et IF (ou intensité équivalente).
- CA3 : clé invalide ou absence de réseau → message clair ; la saisie manuelle reste possible.

**INT-2 — Importer mes activités réalisées depuis Strava** [Won't — retiré par le porteur le 25/11/2026 : abonnement payant + serveur requis]
En tant que sportif, je veux rattacher une activité Strava réalisée à une séance de l'historique, afin d'avoir les vraies durée, puissance, FC et météo.
- CA1 : connexion OAuth Strava ; l'utilisateur peut révoquer l'accès depuis l'appli.
- CA2 : l'appli propose l'activité Strava la plus proche en date / heure de la séance enregistrée.
- CA3 : respect des conditions de l'API Strava (affichage « Powered by Strava », pas de réutilisation hors usage personnel — à vérifier, R1).

**INT-3 — Garmin Connect (activités réalisées)** [Won't — retiré par le porteur le 25/11/2026 : on garde uniquement Intervals.icu]
- CA1 : même logique qu'INT-2 pour les activités Garmin (Forerunner 265S, Edge 1030).
- CA2 : au MVP, via la **clé API personnelle Garmin** (lecture seule, sans candidature) ou, à défaut, via Intervals.icu qui reçoit déjà les activités Garmin — choix de l'architecte après vérification (R2).
- Hors MVP : écrire vers Garmin (séances, parcours) — non couvert par l'accès personnel ; cf. RAP-3 et RAP-4.

**INT-4 — TrainingPeaks** [Could, V3]
- CA1 : import des séances planifiées par le coach (P3).
- Prérequis : accès partenaire à l'API TrainingPeaks, accordé sur dossier (R3). Contournement possible : TrainingPeaks → Intervals.icu (synchronisation existante côté Intervals.icu, à vérifier) → INT-1.

**INT-5 — Import de fichiers (GPX, FIT)** [Should, V2]
- Couvert par RAV-5 (GPX parcours) ; import FIT d'une activité réalisée en V2 pour enrichir l'historique sans API.

### 4.7 Historique et apprentissage (HIS)

**HIS-1 — Enregistrer une séance** [Must, MVP]
En tant que sportif, je veux que chaque séance garde : date, sport, durée, intensité, météo, plan prévu, prises réellement faites, afin de comparer prévu / réalisé.
- CA1 : une séance terminée (RAP-1) ou saisie a posteriori est enregistrée automatiquement.
- CA2 : glucides, eau et sodium réellement consommés sont calculés à partir des prises « Pris ».
- CA3 : une séance peut être modifiée ou supprimée (avec confirmation).

**HIS-2 — Noter mon ressenti** [Must, MVP]
En tant que traileuse (P2), je veux noter après la séance mon énergie, mes problèmes digestifs et un commentaire, afin de savoir ce qui a marché.
- CA1 : formulaire post-séance proposé à la fin du mode « Séance en cours » (ignorable) : énergie (1–5), confort digestif (1–5), cases à cocher (nausée, ballonnements, crampes, fringale, envie pressante…), texte libre.
- CA2 : le formulaire se remplit en ≤ 30 s.

**HIS-3 — Consulter et filtrer l'historique** [Must, MVP]
- CA1 : liste chronologique, filtrable par sport et par période.
- CA2 : chaque fiche montre prévu vs réalisé et le ressenti.

**HIS-4 — Apprendre de mes sorties** [Should, V2]
En tant que sportif, je veux voir quels produits et quels g/h sont associés à un bon ou mauvais ressenti, afin d'ajuster ma stratégie.
- CA1 : vue « Ce qui marche » : par produit, nombre d'utilisations et confort digestif moyen.
- CA2 : graphe g/h réalisé vs énergie ressentie sur les N dernières séances.
- CA3 : aucune recommandation médicale ; formulation descriptive (« tu as noté des nausées 3 fois sur 4 avec ce gel »).

**HIS-5 — Exporter / sauvegarder mes données** [Must, MVP]
En tant qu'utilisateur sans compte, je veux exporter mes données dans un fichier et les réimporter, afin de ne rien perdre en changeant de téléphone.
- CA1 : export d'un fichier unique (format ouvert, lisible) contenant profil, produits, plans, historique.
- CA2 : réimport sur un autre appareil restituant les mêmes données.

### 4.8 Information et sécurité de l'utilisateur (INF)

**INF-1 — Avertissement santé** [Must, MVP]
- CA1 : au premier lancement, un avertissement indique que l'appli fournit des estimations générales, ne remplace pas un avis médical ou diététique, et déconseille l'usage sans avis médical en cas de pathologie (diabète, insuffisance rénale, hypertension…), de grossesse ou pour les mineurs. Acceptation requise pour continuer.
- CA2 : l'avertissement reste consultable dans « À propos ».

**INF-2 — Sources et méthode** [Should, MVP]
- CA1 : une page « Comment c'est calculé » décrit, en texte original, les méthodes et cite leurs sources.

---

## 5. Exigences non fonctionnelles

| ID | Exigence | Critère vérifiable |
|---|---|---|
| ENF-1 Plateforme | Appli Android native installable. | [HYPOTHÈSE, cf. Q9] Android 9 (API 28) minimum, cible = dernière version exigée par le Play Store ; tests sur au moins Android 10, 13 et la dernière version. |
| ENF-2 Hors-ligne | Toutes les fonctions hors intégrations et météo marchent sans réseau. | Mode avion : calcul, composition, échéancier, rappels, historique, export fonctionnent. |
| ENF-3 Vie privée | Données de santé (poids, ressenti digestif, activités) = données sensibles. | Stockage local par défaut ; aucune donnée envoyée à un serveur de l'appli au MVP [HYPOTHÈSE, Q1] ; pas de traqueur publicitaire ; analytics uniquement avec consentement explicite (ou aucun). |
| ENF-4 RGPD | Conformité RGPD (utilisateurs UE). | Politique de confidentialité publiée avant mise en ligne ; suppression totale des données en un geste dans les Réglages ; section « Sécurité des données » du Play Store renseignée. |
| ENF-5 Secrets | Jetons d'intégration (Intervals.icu, OAuth) protégés. | Stockés chiffrés via le coffre de clés du système ; jamais dans les logs ni dans l'export en clair. |
| ENF-6 Langue | Français au MVP. | 100 % des textes en français ; textes externalisés pour permettre une traduction (anglais en V2/V3 [HYPOTHÈSE]). |
| ENF-7 Fiabilité des rappels | Rappels à l'heure en arrière-plan. | Cf. RAP-1 CA2 ; l'appli guide l'utilisateur pour exclure l'appli de l'optimisation batterie si nécessaire. |
| ENF-8 Batterie | Séance de 6 h en mode « Séance en cours ». | Consommation imputable à l'appli ≤ 5 % de batterie sur 6 h (GPS non utilisé par l'appli au MVP). |
| ENF-9 Performance | Réactivité. | Démarrage à froid ≤ 2 s sur un téléphone milieu de gamme récent ; recalcul de la jauge ≤ 100 ms. |
| ENF-10 Usage en mouvement | Lisible et utilisable à l'effort. | Boutons des notifications et de l'écran séance ≥ 48 dp ; contraste conforme WCAG AA ; mode sombre. |
| ENF-11 Accessibilité | **Niveau minimal (décision du porteur, 28/11/2026)** | Libellés sur icônes et boutons (aussi utilisés par les tests UI), cibles ≥ 48 dp, contrastes AA. Pas de vérification TalkBack. |
| ENF-12 Originalité | Pas de copie de Bike Fuel. | Nom, design, textes, icônes originaux ; revue avant publication. |
| ENF-13 Traçabilité du calcul | Résultats reproductibles. | Les calculs de référence (ex. CAL-1 CA2) sont couverts par des tests automatiques. |

---

## 6. Hypothèses générales

- H1 : un seul utilisateur par appareil, pas de compte au MVP (comme Bike Fuel).
- H2 : appli gratuite au MVP, sans publicité.
- H3 : distribution via le Play Store (fiche, politique de confidentialité, compte développeur au nom du porteur).
- H4 : le porteur possède au moins un appareil Garmin pour tester (modèle à préciser).
- H5 : la météo vient d'un service gratuit sans clé utilisateur (choix technique laissé à l'architecte).
- H6 : public adulte (≥ 18 ans).

---

## 7. Proposition de priorisation MVP / V2 / V3

Principe : livrer vite une appli **utile seule, hors-ligne, sans dépendance à l'accord d'un tiers**, puis ajouter les intégrations qui demandent des validations externes (Strava, Garmin, TrainingPeaks) ou une deuxième plateforme (Connect IQ).

### MVP — « Je sais quoi emporter et on me le rappelle »
| Domaine | Contenu |
|---|---|
| Profil | PRO-1, PRO-2, PRO-4 |
| Calcul | CAL-1 (vélo puissance), CAL-2 (course / trail / vélo sans capteur), CAL-3 |
| Hydratation | HYD-1, HYD-2 (météo auto + saisie manuelle) |
| Ravito | RAV-1, RAV-2, RAV-3, RAV-4 |
| Rappels | RAP-1 (téléphone), RAP-2 (relais montre/compteur via notifications — sans dev Garmin) |
| Intégrations | **INT-1 Intervals.icu uniquement** (clé API personnelle) : au moment du calcul, choisir une séance planifiée importée d'Intervals.icu pour pré-remplir durée et intensité. Pas de Strava ni de Garmin (décision du porteur, 25/11/2026). |
| Historique | HIS-1, HIS-2, HIS-3, HIS-5 |
| Info | INF-1, INF-2 |

Justification :
- Couvre les 6 demandes du porteur sous une forme minimale : français + vélo/course/trail (a), météo (b), rappels téléphone **et déjà visibles sur la montre** via le relais de notifications (c), Intervals.icu (d), historique + ressenti (e), appli installable (f).
- **Triathlon** repoussé en V2 : il demande un modèle multi-segments ; vélo et course seuls servent déjà le triathlète à l'entraînement.
- **GPX** repoussé en V2 : lecture de trace, profil, estimation de temps et ravitaillements officiels = gros morceau d'interface.
- **Strava / Garmin / TrainingPeaks** exigent OAuth, revue d'appli ou accord partenaire, avec des délais hors de notre contrôle.
- **Connect IQ** (vraie appli montre / compteur) est un second produit : autre langage, autre store, tests par modèle d'appareil.

### V2 — « Je prépare ma course sur le parcours et j'apprends de mes sorties »
- CAL-4 triathlon multi-segments ; PRO-3 calibration avancée.
- RAV-5 import GPX + ravitaillements officiels ; HYD-2 CA4 météo le long du parcours.
- RAP-3 export du parcours enrichi vers le compteur Garmin (points « Manger / Boire »).
- INT-5 import FIT (fichier, sans API).
- HIS-4 « Ce qui marche ».
- Anglais (si souhaité).

### V3 — « Garmin natif et écosystème coach »
- RAP-4 appli / champ de données Connect IQ (montre + Edge).
- (Strava, Garmin Connect, TrainingPeaks : retirés le 25/11/2026 ; à rouvrir seulement sur demande du porteur.)
- Éventuellement : compte + synchronisation cloud, Wear OS, base de produits du commerce.

### Won't (pour l'instant)
Wear OS, iOS, version web, réseau social / partage public, conseils médicaux personnalisés.

---

## 8. Hors périmètre

- iOS et version web.
- Suivi de la nutrition quotidienne (repas, calories de la journée, macros hors effort).
- Plans d'entraînement, coaching sportif.
- Conseils médicaux ou diététiques individualisés ; gestion de pathologies.
- Vente de produits, liens d'affiliation [HYPOTHÈSE, cf. Q2].
- Enregistrement GPS de l'activité par l'appli (c'est le rôle de la montre / du compteur).
- Base de données exhaustive des produits du commerce au MVP.

---

## 9. Risques

| ID | Risque | Impact | Mitigation proposée |
|---|---|---|---|
| R1 | **Strava API** : toute nouvelle appli démarre en « Single Player Mode » (1 athlète, extensible à 10 sans revue) ; au-delà, revue par Strava, lente (plusieurs mois rapportés) et sans garantie. Règles d'affichage et d'usage des données à respecter. | OK pour le porteur et quelques proches ; bloquant pour une diffusion publique. | MVP en mode personnel ; demande de revue seulement si diffusion publique (Q13) ; l'architecte relit l'API Agreement en vigueur. |
| R2 | **Garmin** : une **clé API personnelle** (lecture seule, sans candidature, sans Training/Courses API) est disponible depuis fin 2026 ; l'accès « business » demande une candidature (programme fermé plusieurs mois puis rouvert). Connect IQ = autre langage, autre store. | Écriture vers la montre/le compteur impossible via l'accès personnel ; diffusion publique dépendante de Garmin. | MVP : lecture via clé personnelle ou via Intervals.icu ; rappels par relais de notifications ; Connect IQ en V3. L'architecte vérifie la doc officielle. |
| R3 | **TrainingPeaks** : API réservée aux partenaires approuvés. | Probable refus pour un projet personnel. | Passer par Intervals.icu si une synchro TrainingPeaks → Intervals.icu convient ; V3 seulement. |
| R4 | **Rappels en arrière-plan** : Android et certains constructeurs (économie d'énergie agressive) retardent ou tuent les tâches en fond ; règles du Play Store sur les alarmes exactes et services de premier plan. | Rappels manqués → fonction cœur défaillante. | Tests sur plusieurs marques ; guide d'exclusion de l'optimisation batterie ; ticket de « preuve de concept » en début de MVP. |
| R5 | **Santé / responsabilité** : recommandations de glucides, d'eau et de sodium mal calibrées → troubles digestifs, hyponatrémie (excès d'eau), malaise. Données de santé = données sensibles RGPD. | Atteinte à l'utilisateur, juridique, réputation, refus Play Store. | INF-1 avertissement ; garde-fous HYD-1 CA2 ; formulations prudentes ; sources citées ; aucune donnée hors appareil au MVP ; relecture des formules par une personne compétente si possible (Q12). |
| R6 | **Méthode course / trail** : la méthode Pulford est pensée pour le vélo avec puissance ; pas d'équivalent direct pour la course sans puissance. | Résultats peu fiables pour P2 / P4. | Méthode simple par intensité perçue, sourcée et paramétrable, présentée comme estimation ; à valider avec le porteur (Q5). |
| R7 | **Propriété intellectuelle / ressemblance avec Bike Fuel** ; reprise de formules publiées. | Litige, retrait du store. | Textes et design originaux ; formules réimplémentées à partir des publications et citées ; revue avant publication. |
| R8 | **Fiabilité de la météo** et dépendance à un service tiers gratuit. | Valeurs absentes ou fausses. | Saisie manuelle toujours possible ; valeurs affichées et modifiables. |
| R9 | **Périmètre** : la liste demandée est large pour une première version. | Retard, MVP jamais livré. | Priorisation §7, jalons validés par le porteur. |
| R10 | **Perte de données sans compte** (changement / perte du téléphone). | Historique perdu. | HIS-5 export / import ; évaluer la sauvegarde Android automatique (choix de l'architecte). |

---

## 10. Questions ouvertes

Chaque question a une **proposition par défaut** retenue tant que le porteur n'a pas tranché.

1. **Compte utilisateur et cloud ?** Faut-il un compte (et donc un serveur) pour synchroniser entre appareils ?
   *Défaut : non — tout en local, export/import de fichier (HIS-5). Un compte se rajoute plus tard si besoin.*
2. **Modèle économique ?** Gratuit, payant, abonnement, gratuit + options payantes, dons ?
   *Défaut : gratuit, sans pub, sans affiliation au MVP ; décision reportée avant la V2.*
3. **Publication ?** Sur le Play Store (public), en test fermé seulement, ou usage perso (fichier APK) ?
   *Défaut : Play Store, d'abord en test fermé (porteur + quelques proches), puis public. Compte développeur Google au nom du porteur.*
4. **Sports prioritaires au MVP ?** Lesquels pratiques-tu, et dans quel ordre ?
   *Défaut : vélo (avec et sans capteur), course à pied, trail au MVP ; triathlon en V2.*
5. **Méthode pour la course / le trail ?** Accepter une méthode simplifiée (durée + effort perçu ou zones) ? As-tu une référence de confiance (méthode, nutritionniste, livre) ?
   *Défaut : méthode simplifiée par niveaux d'intensité, sourcée, paramétrable et présentée comme estimation.*
6. ✅ **Appareils** : Garmin Forerunner 265S, Garmin Edge 1030, Samsung Galaxy S25 Ultra (Android récent, One UI — attention à l'optimisation batterie Samsung pour R4). RAP-2 sera testé sur ces trois appareils.
7. **Le relais des notifications sur la montre suffit-il au départ ?** Ou une vraie appli Garmin (Connect IQ) est-elle indispensable dès la première version ?
   *Défaut : relais de notifications au MVP, export parcours en V2, Connect IQ en V3.*
8. ✅ **Intégrations** (révisé le 25/11/2026) : **Intervals.icu uniquement**, pour un seul usage : au moment du calcul, sélectionner une séance planifiée récupérée depuis Intervals.icu. Pas de Strava, pas de Garmin Connect, pas de TrainingPeaks, pas d'import d'activités réalisées. Les rappels restent relayés sur la montre / le compteur Garmin par les notifications du téléphone (RAP-2, sans intégration).
13. ✅ **Usage** : MVP pour le porteur + quelques testeurs (défaut validé).
9. **Versions Android à couvrir ?** Doit-on supporter de vieux téléphones ?
   *Défaut : Android 9 et plus.*
10. **Unités et langue ?** Uniquement métrique et français, ou anglais / unités impériales prévus ?
    *Défaut : métrique + français au MVP, textes prêts pour traduction ; anglais en V2 si diffusion large.*
11. **Produits du commerce ?** Veux-tu une liste de produits de marques pré-remplie, ou seulement tes produits perso + génériques ?
    *Défaut : produits génériques + saisie perso ; pas de marques (évite maintenance et questions juridiques).*
12. **Validation santé ?** Peux-tu faire relire les formules et les textes d'avertissement par un professionnel (médecin du sport, diététicien) ? Quel public vises-tu (toi seul, ton club, grand public) ?
    *Défaut : pas de relecture pro au MVP, avertissement santé renforcé, public adulte ; diffusion grand public seulement après relecture.*

---

## Historique du document

| Version | Date | Auteur | Changement |
|---|---|---|---|
| 0.1 | 24/11/2026 | analyste | Premier jet à partir de la demande du porteur et de l'analyse de Bike Fuel. |
| 0.2 | 24/11/2026 | chef de projet | Q6 et Q8 tranchées (appareils ; Garmin + Strava + Intervals.icu au MVP) ; R1/R2 mis à jour avec les conditions d'accès vérifiées ; ajout Q8b et Q13. |
| 1.0 | 24/11/2026 | porteur | Validation : propositions par défaut acceptées pour toutes les questions ouvertes. |
| 1.1 | 25/11/2026 | porteur | Simplification : seule intégration = Intervals.icu (sélection d'une séance planifiée au moment du calcul). Strava (INT-2) et Garmin Connect (INT-3) retirés. |
