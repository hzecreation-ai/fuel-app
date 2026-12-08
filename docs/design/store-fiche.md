# Fiche Play Store — textes

> designer-ux, 08/12/2026, ticket 021. **À valider par le porteur** (et relecture métier conseillée par le PO pour la partie santé). Textes originaux, au tutoiement, sans reprise d'une autre appli. Vérifiés contre `docs/besoins.md`, `docs/architecture.md` et les textes de l'appli (`strings_onboarding.xml`, `strings_method.xml`).
>
> Visuels : `store-icone.svg` (512 × 512), `store-banniere.svg` (1024 × 500), `store-cadre-capture.svg` (1080 × 1920) et `store-captures.md`. Rendus PNG dans `docs/design/rendus/`. Contrôle de l'icône aux petites tailles : `store-icone-tailles.svg`.

## 1. Titre (≤ 30 caractères)

| Proposition | Caractères |
|---|---|
| **Kerozen : ravito d’endurance** (recommandé) | 28 |
| Kerozen : ravito vélo, course | 29 |
| Kerozen – ravito vélo, trail | 28 |

Recommandation : la 1re. Elle couvre les trois sports sans en oublier un, et « ravito » est le mot que cherchent les sportifs francophones. Le nom seul (« Kerozen », 7) reste possible, mais il ne dit pas ce que fait l'appli.

## 2. Description courte (≤ 80 caractères)

```
Glucides, eau, sodium : ton plan de ravito et des rappels pendant l’effort.
```
**75 caractères**, espaces compris.

## 3. Description longue (≤ 4 000 caractères)

**2 766 caractères**, espaces et sauts de ligne compris (32 sauts de ligne). Compté ligne par ligne ; la marge (1 234) couvre une petite erreur de compte. Le texte est en texte brut (la Play Console n'interprète pas le Markdown) ; les titres en capitales servent d'intertitres. Dans « « Pris » et « Sauté » », utiliser de préférence des espaces insécables autour des mots entre guillemets (même nombre de caractères).

```
Kerozen calcule ce que tu dois prendre pendant tes sorties de vélo, de course à pied et de trail : glucides, eau et sodium, heure par heure. Il compose ton ravito avec tes propres produits, cale les horaires des prises et te les rappelle pendant l’effort.

PRÉPARER AU CALME
• Indique ton sport, la durée et l’intensité de ta séance : Kerozen estime tes besoins par heure et pour toute la sortie.
• La chaleur compte : la météo du jour peut être récupérée automatiquement, ou saisie à la main.
• Compose ton ravito avec tes gels, barres, boissons et pastilles, ou laisse l’appli proposer un plan à partir de tes favoris et de ton stock.
• Des jauges montrent si tu es dans la cible, en dessous ou au-dessus.
• Les prises sont réparties dans le temps, sur une frise que tu peux ajuster.

PENDANT L’EFFORT
• Un écran noir à gros chiffres, lisible d’un coup d’œil, même en plein soleil.
• Le compte à rebours de la prochaine prise et ce qu’il faut prendre.
• De grands boutons « Pris » et « Sauté », utilisables avec des gants.
• Des rappels par notification, que ta montre ou ton compteur peut aussi afficher s’il reçoit les notifications du téléphone.

APRÈS LA SÉANCE
• Compare le réalisé au prévu pour chaque nutriment.
• Note ton ressenti (effort, forme, digestion) pour ajuster les prochaines sorties.
• Retrouve tes séances dans l’historique, filtrées par sport ou par période.

INTERVALS.ICU, SI TU VEUX
Si tu planifies tes séances sur Intervals.icu, connecte ton compte (facultatif) : Kerozen lit tes séances prévues et pré-remplit sport, date, durée et intensité. L’appli fonctionne très bien sans.

TES DONNÉES RESTENT SUR TON TÉLÉPHONE
• Pas de compte à créer, pas de publicité.
• Tes données sont enregistrées sur ton téléphone (et dans la sauvegarde Android, si tu l’as activée). Tu peux les exporter dans un fichier, les réimporter ou tout supprimer.
• Les seuls échanges réseau : la météo (Open-Meteo, avec une position arrondie à environ 1 km, jamais conservée) et Intervals.icu si tu l’as connecté.
• Calculs, ravito, horaires, rappels et historique marchent sans réseau.

À SAVOIR
Les quantités proposées sont des estimations générales, calculées à partir de méthodes publiées et de tes réglages. Ce sont des repères, pas des prescriptions : elles ne remplacent pas l’avis d’un médecin ou d’un diététicien. Kerozen s’adresse aux adultes. Demande un avis médical si tu as une maladie ou un traitement qui agit sur la glycémie, les reins, le cœur ou la tension, si tu es enceinte ou si tu as des troubles du comportement alimentaire. Boire bien plus que nécessaire peut être dangereux. Teste toujours une nouvelle stratégie à l’entraînement, jamais le jour d’une course.

Kerozen n’est pas affilié à Intervals.icu. Données météo : Open-Meteo.com.
```

Détail du compte (caractères par ligne, lignes vides à 0) : 257, 0, 17, 121, 96, 142, 71, 77, 0, 16, 79, 69, 70, 124, 0, 15, 52, 84, 76, 0, 25, 198, 0, 37, 42, 174, 150, 72, 0, 8, 588, 0, 74 = 2 734, plus 32 sauts de ligne = **2 766**. À recontrôler par le compteur de la Play Console au moment de coller.

### Vérification des affirmations (sources)
| Affirmation | Vrai parce que |
|---|---|
| Vélo, course à pied, trail | catalogue `Sport` : `CYCLING`, `RUNNING`, `TRAIL` (natation et triathlon : tickets 084 et 085, plus tard) |
| Météo automatique ou à la main ; position arrondie ~1 km, jamais conservée | architecture § 8.2, ticket 011, permission approximative seulement |
| « Proposer un plan » à partir des favoris et du stock | `strings_method.xml` (`method_proposal_rules`), tickets 046, 049, 050 |
| Rappels relayés sur la montre ou le compteur | RAP-2 : relais des notifications du téléphone, sans intégration ; formulé au conditionnel (« s'il reçoit les notifications ») |
| Ressenti effort, forme, digestion | tickets 034, 042, 072 |
| Pas de compte, pas de publicité | H1, H2, ENF-3 (à confirmer par le porteur : voir § 6) |
| Données locales, sauvegarde Android, export / import / suppression | architecture § 5.4 et R10 (sauvegarde automatique activée, coffre à secrets exclu), ticket 017 |
| Seuls appels réseau : Open-Meteo et Intervals.icu | architecture : « Aucun serveur » |
| Hors ligne | ENF-2 |
| Avertissement santé | reprend le fond de l'avertissement de l'appli (`disclaimer_*`), en plus court ; aucune promesse de performance ni de santé |
| Attribution Open-Meteo | licence CC BY 4.0 (architecture § 8.2) |

## 4. Catégorie, tags, mots-clés
- **Catégorie** : Santé et remise en forme (*Health & Fitness*). Type : application.
- **Tags de la Play Console** (à choisir dans la liste de Google, 5 au plus) : cyclisme, course à pied, nutrition, entraînement, suivi de la forme (selon ce que la liste propose).
- **Mots-clés** : le Play Store n'a pas de champ de mots-clés ; il indexe le titre et les descriptions. Mots déjà présents dans le texte : ravito, ravitaillement (à ajouter si on veut : voir § 6), glucides, eau, sodium, hydratation (absent : idem), vélo, course à pied, trail, endurance, gels, barres, boissons, rappels, horaires, météo, Intervals.icu. Ne jamais citer une autre appli ni une marque de nutrition.
- **Classification du contenu** : aucun contenu sensible ; public cible **18 ans et plus** (l'avertissement de l'appli l'exige).
- **Coordonnées** : adresse e-mail de contact et lien de la politique de confidentialité, fournis par le porteur.

## 5. Visuels (récapitulatif)
| Élément Play | Fichier | Format à déposer | Contrôles faits |
|---|---|---|---|
| Icône | `store-icone.svg` → `rendus/store-icone.png` | 512 × 512, PNG 32 bits, carré plein (Google arrondit lui-même les coins) | fleur citron `#C8F03C` sur encre `#0A0C0F` : 14,9:1 ; cœur ambre `#FFB870` sur l'anneau encre : 11,5:1 ; lisible à 48 et 36 px (`rendus/store-icone-tailles.png`), en masque carré arrondi ou rond, sur fond clair ou sombre |
| Bannière | `store-banniere.svg` → `rendus/store-banniere.png` | 1024 × 500, PNG 24 bits sans transparence ou JPEG | nom `#F5F7F5` sur `#0A0C0F` à `#15191D` : ≥ 16:1 ; accroche citron ≥ 13:1, blanche ≥ 16:1 ; tout l'important à ≥ 165 px des bords latéraux et ≥ 80 px du haut et du bas ; formes de décor (coupables) dans les coins |
| Captures | `store-cadre-capture.svg` + `store-captures.md` | 1080 × 1920, PNG 24 bits ou JPEG, 2 à 8 | voir `store-captures.md` |

Accroche de la bannière : « Ton ravito d’endurance, calculé et rappelé. » (44 caractères).

## 6. Points à valider par le porteur
1. **Icône** : l'icône du lanceur dans le code est encore la goutte provisoire bleue (`ic_launcher_foreground.xml`, fond `#00658E`). La fiche utilise l'icône proposée par la direction J (fleur citron, cœur ambre, question 9 de `024-j-specs.md`). Google demande que l'icône de la fiche corresponde à celle de l'appli installée : **il faut un ticket pour remplacer l'icône adaptative** (avant-plan dans la zone sûre de 66 dp, version monochrome, écran de démarrage, BUG-098) avant la publication. Revue d'originalité de la fleur faite à vue seulement, pas de recherche de marque.
2. **Titre** : « Kerozen : ravito d’endurance » ou une autre des propositions.
3. **Gratuit, sans publicité, sans compte** : confirmer que c'est le modèle retenu (H1, H2) avant de l'écrire sur la fiche.
4. **Intervals.icu** : la release n'a que la connexion OAuth (clé API hors release) et la demande d'accès Kerozen auprès d'Intervals.icu est en attente (ticket 054). Si l'accès n'est pas accordé à la date de publication, retirer le paragraphe « INTERVALS.ICU, SI TU VEUX », la mention « et Intervals.icu si tu l’as connecté » et la phrase « Kerozen n’est pas affilié à Intervals.icu. » (environ − 310 caractères).
5. **Relais montre / compteur** : formulé au conditionnel ; à garder seulement si le porteur l'a vu fonctionner sur son matériel.
6. **Ordre et accroches des captures**, choix des captures facultatives 7 et 8, cadre sombre pour toutes (ou variante claire).
7. **Avertissement santé** : relecture par le PO du paragraphe « À SAVOIR » (version courte de l'avertissement de l'appli).
8. Ajouter « hydratation » et « ravitaillement » dans la description longue si le porteur veut mieux ressortir sur ces recherches (par exemple « glucides, eau (hydratation) et sodium »).

## Réponses du porteur (08/12/2026)
- « Gratuit, sans pub, sans compte » : **oui**, la mention peut être écrite.
- Rappels sur montre ou compteur : **vérifiés par le porteur**, ils fonctionnent ; le passage peut rester.
- Passages sur Intervals.icu : **gardés**, même tant que Kerozen n'y est pas visible par tous.
- Ordre des captures et cadre sombre : en attente (le porteur a demandé à revoir l'ordre).
