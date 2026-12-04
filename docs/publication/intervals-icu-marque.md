# Intervals.icu : utilisation de la marque et du logo avant publication

> Ticket 021 (note héritée du porteur, 28/11/2026). Vérifications du 04/12/2026 par le PO. Rien n'a été envoyé à Intervals.icu.

## 1. Où le logo est utilisé dans l'appli

- Ressource : `app/src/main/res/drawable/ic_intervals_icu.xml` — **logo officiel** (carré rouge `#DD0447` et tracé blanc), converti sans modification depuis `https://intervals.icu/assets/icon-sfWokx_g.svg` (ticket 022, CA8).
- Utilisations : `app/src/main/kotlin/app/fuel/feature/home/HomeScreen.kt`
  - `IntervalsLogo` (l. 296) : marqueur d'origine d'une séance venue d'Intervals.icu ;
  - `IntervalsMark` (l. 312) : logo seul sur l'accueil (liste et bloc héros), **sans le mot « Intervals.icu »** (retiré au ticket 064 à la demande du porteur).
- Exception connue : `app/src/test/kotlin/app/fuel/ui/theme/HardcodedColorsGuardTest.kt` (l. 72) liste ce fichier.
- Le **nom** « Intervals.icu » apparaît aussi dans les textes (réglages, nouvelle séance, historique, À propos, méthode) : usage descriptif, non concerné par la question du logo.

## 2. Ce que disent les sources

| Source | Ce qu'elle dit | Statut |
|---|---|---|
| **Conditions de l'API Intervals.icu** (https://www.intervals.icu/api-terms/, date d'effet **31/12/2026**) | § 11.1 : on peut afficher « le nom et le logo Intervals.icu publiés » **pour identifier une intégration authentique et autorisée** ; permission limitée, non exclusive, révocable ; « tout autre co-marquage ou usage d'approbation exige notre autorisation écrite ». § 11.2 et 5.1 : ne pas laisser croire que l'appli est parrainée, certifiée ou approuvée par Intervals.icu. § 10.2 : ne pas créer de client « faussement officiel ». § 11.3 : description véridique de l'interopérabilité permise. | Texte officiel, lu le 04/12/2026 |
| Mêmes conditions, § 3.1 et annexe 1 point 1 | « Les applications tierces conçues pour plusieurs utilisateurs **doivent utiliser OAuth** ou un autre processus d'autorisation approuvé » ; clés API personnelles réservées à l'accès à ses propres données. | Texte officiel |
| Fil « API access to Intervals.icu » (https://forum.intervals.icu/t/api-access-to-intervals-icu/609) | « Les applis destinées à plus d'une personne doivent utiliser OAuth. » Rien sur le logo. | Forum officiel |
| Forum, fil « External Projects Confusing Names » (https://forum.intervals.icu/t/external-projects-confusing-names/125501, 24/03/2026) | La communauté reproche à des projets tiers d'utiliser le nom **et l'identité visuelle** d'Intervals.icu ; un développeur tiers dit avoir obtenu l'accord de l'auteur pour son nom et ajoute la mention « appli indépendante, sans lien officiel avec Intervals.icu ». | Avis de la communauté, pas une règle |
| Registre des marques (Justia) | Intervals.icu LTD a déposé une **marque figurative** (déc. 2024, services de coaching et d'analyse sportive) et une demande pour la marque verbale INTERVALS.ICU. | Le logo est une marque déposée ou en cours de dépôt |

## 3. Analyse

1. **Le logo n'est autorisé que pour une « intégration autorisée ».** Kerozen utilise aujourd'hui la **clé API personnelle** de chaque utilisateur, pas un client OAuth enregistré. Une fois publiée, même en test fermé avec une douzaine de testeurs, c'est une appli « conçue pour plusieurs utilisateurs » : au sens du § 3.1, elle n'est pas une intégration autorisée tant qu'elle n'a pas de client OAuth (ADR 008 réservé, décision D6 de l'architecture).
2. **L'usage actuel aggrave le risque** : le logo **seul**, sans texte, en marqueur visuel, ressemble davantage à un « co-marquage » qu'à une description véridique, et ne dit pas que l'appli est indépendante.
3. **Le nom reste utilisable** sans accord : « Choisir une séance Intervals.icu », « séance importée d'Intervals.icu » décrivent l'interopérabilité de façon véridique (§ 11.3).
4. **Point plus important que le logo, à signaler au porteur** : à partir du **31/12/2026**, la connexion par clé API personnelle pour une appli distribuée à plusieurs personnes **n'est plus conforme** aux conditions de l'API. Le test fermé est concerné si l'accès Intervals.icu y est ouvert. Le logo se règle en une heure ; l'authentification demande OAuth (ADR 008) ou un accord explicite d'Intervals.icu.

## 4. Conclusion et recommandation

**Remplacer le logo par un pictogramme original accompagné du texte « Intervals.icu »**, avant toute publication, **et** demander en parallèle l'accord d'Intervals.icu (pour l'authentification, et pour le logo plus tard).

- **Maintenant (avant le test fermé)** : retirer `ic_intervals_icu.xml` ; le remplacer par un pictogramme **original** et neutre (ex. calendrier avec flèche d'import, dans la palette de Kerozen, sans reprendre le rouge `#DD0447` ni le tracé en dents de scie) **accompagné du mot « Intervals.icu »** là où le logo était seul (cela revient sur le choix du ticket 064, à valider par le porteur et le designer : le texte peut être court, ex. une étiquette « Intervals.icu » à côté du nom de la séance). Ajouter dans « À propos » : « Kerozen est une appli indépendante, sans lien officiel avec Intervals.icu. Intervals.icu est une marque d'Intervals.icu LTD. »
- **Plus tard** : une fois un client OAuth enregistré (intégration autorisée) ou après accord écrit, le logo officiel pourra revenir, sans modification et toujours avec la mention d'indépendance.
- **Garder le logo tel quel** : **déconseillé** (non conforme au § 11.1 sans intégration autorisée ; risque de rejet ou de demande de retrait, et image auprès de la communauté Intervals.icu).

Tickets à créer (proposition) :
1. **Remplacer le logo Intervals.icu** par un pictogramme original + texte, mention d'indépendance dans À propos (designer puis développeur). Critères : aucun fichier dérivé du logo officiel dans `res/` ; chaque séance venue d'Intervals.icu affiche le mot « Intervals.icu » ; À propos contient la mention d'indépendance ; contraste AA et cible ≥ 48 dp inchangés.
2. **Conformité API Intervals.icu au 31/12/2026** : OAuth (ADR 008) avant une diffusion à plusieurs utilisateurs, ou accord écrit d'Intervals.icu pour le test fermé avec clés personnelles ; à défaut, masquer la connexion Intervals.icu dans la version publiée. Décision du porteur.

## 5. Message proposé à Intervals.icu (à envoyer par le porteur s'il le souhaite)

Contact indiqué dans les conditions de l'API : **support@intervals.icu** (ou message privé à l'auteur sur le forum https://forum.intervals.icu). En anglais, langue de l'éditeur.

> Subject: Third-party app Kerozen — API access and use of the Intervals.icu name/logo
>
> Hi,
>
> I'm developing Kerozen, a free Android app (no ads, no account, no server) that helps endurance athletes plan and time their fueling (carbs, fluids, sodium) during workouts. With the user's permission, it reads the user's planned workouts for the next 7 days (`GET /api/v1/athlete/{id}/events`, read-only) to pre-fill the fueling calculation. Nothing is written back to Intervals.icu and no data leaves the phone except the API calls themselves.
>
> Today each user enters their own personal API key, stored encrypted on their device. I'm about to start a closed test on Google Play with around 15 testers, and I've read the API Terms effective 31 December 2026.
>
> 1. Is it acceptable to keep personal API keys for this small closed test, or would you prefer that I register an OAuth client right away? I plan to move to OAuth before any public release.
> 2. May I display the Intervals.icu logo next to workouts imported from Intervals.icu, with the notice "Kerozen is an independent app, not affiliated with or endorsed by Intervals.icu"? Until I hear from you, I'll use a generic icon with the text "Intervals.icu".
>
> Thanks for Intervals.icu and for the open API.
>
> [Nom du porteur] — [e-mail de contact]

## Sources

- Conditions de l'API Intervals.icu : https://www.intervals.icu/api-terms/
- Conditions d'utilisation Intervals.icu : https://www.intervals.icu/terms-of-service/
- Forum, accès API : https://forum.intervals.icu/t/api-access-to-intervals-icu/609
- Forum, noms de projets tiers : https://forum.intervals.icu/t/external-projects-confusing-names/125501
- Marques Intervals.icu LTD : https://trademarks.justia.com/owners/intervals-icu-ltd-6135292

## Décision du porteur (04/12/2026)
Le logo officiel est **gardé** : avec la connexion OAuth (ticket 054, ADR 008), Kerozen devient une intégration « authentique et autorisée » au sens du § 11.1. La conclusion ci-dessus (remplacer le logo) est donc dépassée. Si l'enregistrement OAuth n'aboutit pas, la question revient avant la publication.
