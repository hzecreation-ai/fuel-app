# Design 126 — Rappel de départ

> designer-ux, 27/12/2026. **Validé par le porteur le 27/12/2026 (« Oui, défauts OK ») : libellés A, repli C.** Ticket : `docs/tickets/126-rappel-de-depart.md`. ADR : `docs/decisions/015-rappel-de-depart.md` (Proposée). Charte : `024-j-specs.md` (jetons, kit), `principes.md` (ton, règles d'effort), `015-seance-en-cours.md` (notifications existantes).
> Planche : `126-rappel-de-depart.svg` (7 écrans de 360 × 780). Rendu : `rendus/126-rappel-de-depart.png` et zooms `-ecran1` à `-ecran7`, produits par `bash scripts/render-maquettes.sh once 126-rappel-de-depart`.
> Exemple partout : « Sortie longue », vélo 4 h, prévue lundi 28/12 à 8:00, une prise toutes les 20 min (1re à 8:20, 12 prises).

Arbitrages du chef de projet appliqués (27/12/2026) : pas de rappel pour la natation (piscine et eau libre) ni le triathlon ; le balayage (téléphone) ou « Effacer » (montre) n'arrête pas les relances, il vaut la 2e action ; seule la 3e action les arrête ; relances arrêtées d'elles-mêmes 1 h après l'heure prévue (à valider, question 2).

## 1. Usage visé
Le matin d'une sortie, l'athlète gonfle ses pneus, s'habille, met ses gants ; le téléphone est déjà dans la poche du maillot, la montre au poignet, le compteur sur le cintre. À 8:00, il ne doit **rien avoir à se rappeler** : quelque chose vibre, il lit « Départ prévu à 8:00 » d'un coup d'œil, et il démarre d'un seul appui, de préférence sans sortir le téléphone. S'il n'est pas prêt, il repousse sans réfléchir ; si la sortie tombe à l'eau, il coupe le rappel sans craindre de perdre sa séance.

Conséquences de design :
- un titre qui se suffit à lui-même (montre, compteur, écran verrouillé) : l'heure prévue, pas le nom de la séance ;
- « Démarrer » toujours en premier (même place sur le téléphone et, si la montre la respecte, sur la montre) ;
- des libellés qui disent **exactement** ce qui se passe, parce qu'on appuie avec des gants, sans relire ;
- un retour au poignet après « Démarrer », puisque la notification « Séance en cours » n'est pas relayée.

## 2. Écrans de la planche

### Écran 1 — Écran verrouillé, 8:00
- **Problème constaté** : rien ne se passe à l'heure de départ ; il faut penser à ouvrir l'appli et à trouver ▶ (retour terrain du 27/12).
- **Proposition** : notification du canal « Départ », haute importance, son + vibration, visible écran verrouillé (`VISIBILITY_PUBLIC`), catégorie rappel. En-tête système : nom de l'appli, sous-texte « Départ » (facultatif), heure. Trois actions texte (gabarit standard d'Android : pas d'icône dans les boutons du téléphone), mais chaque action a une icône réelle pour les montres : Démarrer = triangle « lecture », 2e action = réveil « snooze », 3e action = cloche barrée (icônes au trait Material Symbols `play_arrow`, `snooze`, `notifications_off`, en vecteurs de l'appli).
- **Justification** : pas de nouvel écran ; tout se fait depuis la notification. Le titre porte l'heure parce que c'est la seule ligne sûre sur la montre et le compteur. Aucun chiffre de dose (CA5).
- **Carte repliée** : sur l'écran verrouillé, One UI peut n'afficher que le titre et le texte ; un appui ou un glissé vers le bas fait voir les trois actions. C'est le comportement du système, pas un choix ; l'essai G5 dit si One UI demande le déverrouillage malgré `setAuthenticationRequired(false)`. La phrase « appuie sur Démarrer » du texte guide la personne qui ne voit que la carte repliée.

### Écran 2 — Volet déplié : les libellés à trancher
Trois notifications identiques, seuls les libellés changent, dessinées à la **largeur réelle du S25** (411 dp ramenés à 360 px). Les pointillés montrent la place prise par chaque bouton.

| Jeu | 1re | 2e | 3e | Place estimée (sur 355 dp) | Lecture |
|---|---|---|---|---|---|
| **A · PO (défaut)** | Démarrer (8) | Dans 5 min (10) | Ne plus rappeler (16) | 322 dp : tient en police par défaut | dit exactement ce qui se passe ; **risque de coupe** (« Ne plus rappel… ») si la police du téléphone est agrandie (≈ 360 dp à +15 %) ou sur un téléphone de 360 dp de large (304 dp disponibles) |
| **B · tes mots** | Démarrer (8) | Relancer (8) | Annuler (7) | 244 dp : large marge | court, mais « Relancer » peut se lire « relancer la séance » (redémarrer) et « Annuler » « annuler la séance », ce qu'il ne fait pas |
| **C · repli de A** | Démarrer (8) | Dans 5 min (10) | Stop rappels (12) | 293 dp : tient, même à +15 % (≈ 326 dp) | aussi clair que A sur ce qui s'arrête, plus sec |

Méthode d'estimation (à remplacer par la capture du S25, CA15) : bouton d'action texte en 14 sp gras, environ 7,5 dp par caractère, 12 dp de marge de chaque côté ; carte à 12 dp des bords de l'écran, 16 dp de marge intérieure, soit 355 dp disponibles sur 411. Quand la place manque, Android coupe le libellé le plus long par une ellipse : c'est ce qu'il faut éviter.

**Recommandation du designer** : **A**, avec **C** comme repli automatique décidé à la capture si « Ne plus rappeler » est coupé sur le S25. B est le plus court mais le seul ambigu, et l'ambiguïté coûte cher ici (peur de perdre sa séance en appuyant sur « Annuler » avec des gants).

### Écran 3 — Relances, puis fin
- **Proposition** :
  - à 8:00, puis toutes les 5 min jusqu'à 9:00 inclus : la **même** notification revient (son + vibration), sans empilement. Le titre ajoute le temps écoulé, qui sert de compteur : « Départ prévu à 8:00 · il y a 5 min », « … il y a 10 min », …, « … il y a 1 h ». Le texte reste « Sortie longue · appuie sur Démarrer » ;
  - la 2e action (ou un balayage, ou « Effacer » sur la montre) retire la notification tout de suite et la fait revenir 5 min après l'appui, jamais après 9:00 ;
  - à 9:00, **dernier rappel** : le texte devient « Dernier rappel · démarre depuis l'appli », pour que l'athlète sache que ça s'arrête et où retrouver sa séance ;
  - à 9:05, la notification est retirée seule (5 min après le dernier rappel, pour laisser le temps d'appuyer). Rien ne change sur la séance.
- **Accueil** : **inchangé** (ticket 040). La séance garde son bloc avec « Prête » et ▶ Démarrer jusqu'à la fin de la journée, puis passe « Pas démarrée » le lendemain comme aujourd'hui. Pas de bandeau « rappel manqué » : la séance visible avec ▶ suffit.
- **Justification** : « il y a 10 min » dit au poignet pourquoi ça revibre et depuis quand, sans compteur abstrait (« relance 2/12 ») qui n'aide pas à décider. Le dernier rappel annoncé évite de croire à une panne quand ça s'arrête.

### Écran 4 — Montre Forerunner 265S (écran rond)
**À confirmer par l'essai 126-a : l'affichage des actions d'une appli tierce n'est pas documenté par Garmin.**
- ① La notification arrive : vibration, nom de l'appli, titre, début du texte, sur 2 lignes chacun. Le titre de 19 caractères tient sur deux lignes au centre de l'écran rond.
- ② Avec START, la montre propose ses options : si elle relaie nos actions, on attend « Démarrer » en premier, puis la 2e et la 3e, puis « Effacer » (ajouté par Garmin). Le citron marque l'option choisie, comme la sélection de la montre.
- « Effacer » = balayage : les relances continuent (arbitrage du chef de projet).
- Si la montre n'affiche pas les actions : la notification reste utile (vibration et heure au poignet) et on démarre sur le téléphone. L'aide le dit (RAP-2 CA3).
- À relever pendant l'essai : nombre et ordre des actions, libellés coupés ou non (photo), nombre d'appuis pour atteindre « Démarrer », revibration à chaque relance (G2).

### Écran 5 — Compteur Edge 1030
**À confirmer par l'essai 126-a : probablement texte seul, sans action** (le manuel ne cite que les SMS).
- Bandeau en haut de l'écran de quelques secondes : nom de l'appli, « Départ prévu à 8:00 », texte sur 2 lignes. Aucun bouton.
- On démarre depuis la montre ou le téléphone. À relever aussi pendant une activité déjà lancée (bandeau, durée, revibration à 8:05).
- Phrase de l'aide : « Sur le compteur, la notification s'affiche sans bouton. »

### Écran 6 — Après « Démarrer »
- **Problème** : celui qui démarre depuis sa montre n'a aucun retour, puisque « Séance en cours » est silencieuse et non relayée (CA9).
- **Proposition** : la notification de départ est **remplacée** par une confirmation sur le même canal, une seule vibration, retirée seule après 2 min, sans action : titre « C'est parti », texte « 1re prise à 8:20 » (heure réelle de la 1re prise, calculée depuis l'appui : un départ à 8:12 donne « 1re prise à 8:32 »). Sur le téléphone, la notification existante « Séance en cours » (design 015) apparaît en dessous, inchangée.
- **Erreur** (CA8 ; séance modifiée entre-temps, ou une autre séance en cours) : la notification de départ est remplacée par « Séance non démarrée » / « Ouvre Kerozen pour voir pourquoi », sans son ni action ; un appui sur la notification ouvre l'appli. Pour une autre séance en cours, CA4 empêche déjà le rappel : ce cas ne survient que si une séance a été démarrée dans la même minute.
- **Justification** : « 1re prise à 8:20 » confirme le départ **et** donne la seule information utile pour la suite, sans dose.

### Écran 7 — Réglages
- **Problème** : le rappel est actif par défaut ; il faut pouvoir le couper sans chercher.
- **Proposition** : une ligne à interrupteur **dans le menu Réglages**, groupe « Séances et rappels », entre « Rappels & batterie » et « Rappels sur ma montre / mon compteur ». Titre « Rappel de départ », résumé « Une notification à l'heure prévue pour démarrer. », icône au trait (cloche). Même motif que la ligne du ticket 081 (« Afficher les produits du ravito… », `SettingsEntry.isToggle`) : toute la ligne bascule, l'interrupteur n'est qu'un affichage (pas de double cible), ligne ≥ 56 dp. Actif par défaut.
- **Pourquoi pas dans « Rappels & batterie »** (proposé par l'ADR) : cet écran est un diagnostic (autorisations, batterie, test) sans aucun interrupteur ; un réglage de préférence y serait caché à deux niveaux. Dans le menu, il est visible d'un coup d'œil et réutilise un composant existant.
- **« Rappels & batterie »** (CA10) : seule la phrase des notifications bloquées change : « Bloquées : aucun rappel de prise ni de départ » (au lieu de « Bloquées : aucun rappel ne s'affichera »). Le reste est inchangé (« Refusées : rappels jusqu'à 10 min en retard » vaut aussi pour le départ).
- **Autorisation des notifications** (ADR Q5, proposition) : sans écran de plus. Quand l'athlète enregistre les horaires d'une séance qui a droit au rappel, que l'interrupteur est actif et que l'autorisation manque (Android 13+), la demande système s'affiche juste après l'enregistrement (le contexte est évident : il vient de caler ses prises). Si elle est refusée : message bref « Sans notifications, pas de rappel de départ ni de prise. » avec « Régler » vers « Rappels & batterie ». Même demande quand on rallume l'interrupteur.

## 3. Textes exacts

| Où | Texte | Caractères |
|---|---|---|
| Canal (nom) | Départ | 6 |
| Canal (description système) | Rappel à l'heure de départ d'une séance | 39 |
| Titre, 1er rappel | Départ prévu à 8:00 | 19 |
| Titre, relance | Départ prévu à 8:00 · il y a 5 min | 34 (35 avec « 10 min », 32 avec « 1 h ») |
| Texte | Sortie longue · appuie sur Démarrer | 35 ; le nom est coupé à 18 caractères au plus (« … » en fin de nom), jamais le reste |
| Texte, dernier rappel (9:00) | Dernier rappel · démarre depuis l'appli | 39 |
| Action 1 | Démarrer | 8 |
| Action 2 (A, défaut) | Dans 5 min | 10 |
| Action 3 (A, défaut) | Ne plus rappeler | 16 |
| Action 3 (repli C) | Stop rappels | 12 |
| Actions 2 et 3 (B, tes mots) | Relancer · Annuler | 8 · 7 |
| Confirmation (titre · texte) | C'est parti · 1re prise à 8:20 | 11 · 16 |
| Erreur (titre · texte) | Séance non démarrée · Ouvre Kerozen pour voir pourquoi | 19 · 32 |
| Réglage (titre) | Rappel de départ | 16 |
| Réglage (résumé) | Une notification à l'heure prévue pour démarrer. | 48 |
| Rappels & batterie, notifications bloquées | Bloquées : aucun rappel de prise ni de départ | 45 |
| Refus de l'autorisation | Sans notifications, pas de rappel de départ ni de prise. | 56 |

Heures au format du téléphone (`DateFormat` court, comme les rappels de prise). Les titres et textes ne citent que « Démarrer » : ils restent valables quel que soit le jeu de libellés retenu.

**Aide de l'appli et du site** (CA13, à relire par le PO) :
> À l'heure prévue d'une séance prête (vélo, course à pied, trail), une notification te propose de la démarrer : appuie sur « Démarrer », sur le téléphone ou sur ta montre si elle affiche les boutons. Pas prêt ? « Dans 5 min » la fait revenir plus tard ; sans réponse, elle revient toutes les 5 min pendant 1 h. « Ne plus rappeler » arrête le rappel sans toucher à ta séance. Pour ne plus en recevoir : Réglages › Rappel de départ. Pas de rappel pour la natation ni le triathlon. Sur une montre Garmin, active aussi les notifications en dehors des activités pour la voir avant de lancer la tienne ; sur un compteur Edge, elle s'affiche sans bouton.

(Libellés à ajuster selon le choix du porteur.)

## 4. Critères d'acceptation UI (pour le développeur et la QA)
- [ ] D126-1 : à l'heure prévue, une notification du canal « Départ » (son + vibration, écran verrouillé) affiche le titre et le texte du § 3, sans dose ; titre et texte ≤ 40 caractères (test unitaire du formateur : nom court, nom de 30 caractères coupé à 18, relance à 5 min, 10 min, 1 h, dernier rappel).
- [ ] D126-2 : exactement trois actions, dans l'ordre Démarrer, 2e, 3e, libellés choisis par le porteur ; chacune a une icône non nulle (lecture, snooze, cloche barrée) ; capture du S25 en police par défaut **sans ellipse** sur aucun libellé (sinon repli C).
- [ ] D126-3 : à chaque relance, la notification est remplacée (même identifiant, pas d'empilement) et le titre donne le temps écoulé ; à 9:00, texte « Dernier rappel · … » ; retirée à 9:05 ; aucune relance après 9:00.
- [ ] D126-4 : après « Démarrer », la notification de départ est remplacée par « C'est parti » / « 1re prise à HH:MM » (heure de la 1re prise de l'échéancier réel), une vibration, sans action, retirée après 2 min.
- [ ] D126-5 : en cas d'échec du démarrage, « Séance non démarrée » / « Ouvre Kerozen pour voir pourquoi », sans action ; l'appui sur la notification ouvre l'appli.
- [ ] D126-6 : l'accueil n'a aucun élément nouveau : avant, pendant et après les relances, la séance garde son bloc et ▶.
- [ ] D126-7 : Réglages : ligne « Rappel de départ » dans « Séances et rappels », entre « Rappels & batterie » et l'aide montre ; toute la ligne bascule ; ≥ 56 dp ; actif à l'installation et après mise à jour ; libellé lu par les tests (`contentDescription` de la ligne = titre + état).
- [ ] D126-8 : « Rappels & batterie », notifications bloquées : phrase du § 3.
- [ ] D126-9 : tutoiement ; aucune emoji ni caractère spécial en début de titre ; chaînes dans un fichier dédié (`strings_departure.xml`).
- [ ] D126-10 : captures clair et sombre du réglage ; captures de la notification (verrouillé, volet, relance, confirmation) ; photo de la montre et du compteur, ou « non vérifié sur appareil » écrit dans le ticket.

## 5. Questions au porteur
Défaut entre crochets ; tu peux tout accepter d'un coup.
1. **Libellés des 2e et 3e actions** : [A : « Dans 5 min » · « Ne plus rappeler », repli « Stop rappels » si la capture du S25 montre une coupe]. Sinon B (tes mots « Relancer » · « Annuler ») ou C d'office.
2. **Fin des relances** : [1 h après l'heure prévue, dernier rappel à 9:00 qui le dit, retiré à 9:05 ; la 2e action ne repousse pas cette limite]. Sinon 30 min.
3. **Confirmation après « Démarrer »** : [oui, « C'est parti · 1re prise à 8:20 », une vibration, retirée après 2 min]. Sinon rien.
4. **Natation et triathlon** : [pas de rappel de départ]. Sinon rappel sans relance.
5. **Réglage** : [un seul interrupteur global, dans le menu Réglages, groupe « Séances et rappels »]. Sinon dans « Rappels & batterie », ou en plus un interrupteur par séance plus tard.
