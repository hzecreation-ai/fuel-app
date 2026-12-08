# BUG-203 — Import : une séance d'un lieu de nage inconnu avec ravitaillement fait refuser tout le fichier

- **Statut** : corrigé (08/12/2026, dans le 084-d avant fusion)
- **Gravité** : mineure **latente** — refus en bloc (« fichier abîmé », `BackupError.INVALID`) d'un export légitime ; **inatteignable aujourd'hui** : la seule source d'un lieu inconnu est une version plus récente de l'appli qui ajouterait une variante d'eau **sans** monter le schéma Room (une nouvelle constante d'énumération ne change pas le schéma), ou un fichier retouché à la main.
- **Lié à** : 084-d (CA1 « convertisseur tolérant : nom inconnu ⇒ `null` », `BackupCodec.isPlausible` / `hasPlausibleWater`)

## Constat
Le 084-d rend le lieu de nage **tolérant** (nom inconnu ⇒ `null`, comme l'icône d'un produit) dans la base et à l'import (`waterVenueOf`). Mais le contrôle de cohérence ajouté à l'import (`BackupFormat.kt`, `hasPlausibleWater`) s'applique **après** cette conversion :

```kotlin
(waterVenue == null || waterVenue in sport.waterVenues) &&
    (feedSupport != true || waterVenue?.feedSupportPossible == true)
```

Un lieu inconnu devenu `null` avec `feedSupport = true` ne passe pas la seconde condition : tout le fichier est refusé, alors que le même lieu inconnu **sans** ravitaillement est accepté (test `an unknown water venue name is imported as no venue…`). La tolérance annoncée ne vaut donc que pour les lieux sans ravitaillement — or une nouvelle variante d'eau libre (mer, lac avec ravitaillement…) est justement le cas le plus probable.

Même refus quand la clé `waterVenue` est **absente** et `feedSupport = true` (fichier retouché).

## Étapes (sonde temporaire de la QA, non commitée)
Test JUnit dans `:data` (`app.fuel.data.backup`) : exporter une séance `SWIMMING` / `OPEN_WATER` / `feedSupport = true` avec `BackupCodec.encode(…, 9, …)`, remplacer `"waterVenue": "OPEN_WATER"` par `"SEA_FROM_THE_FUTURE"` (puis, second cas, supprimer la clé), décoder avec `BackupCodec.decode(text, 9)`.

## Attendu
Le fichier est importé ; la séance a `waterVenue = null` (lieu inconnu toléré), `feedSupport = true` conservé, comme pour un lieu inconnu sans ravitaillement. Le contrôle « ravitaillement en piscine » reste refusé pour un lieu **connu** qui ne le permet pas (`POOL`).

## Obtenu
```
PROBE unknown venue + feed => Invalid(error=INVALID)
PROBE absent venue + feed => Invalid(error=INVALID)
```

## Piste
Ne refuser le ravitaillement que pour un lieu **connu** qui ne le permet pas :
`feedSupport != true || waterVenue == null || waterVenue.feedSupportPossible`.
(Un ravitaillement sans lieu n'est pas dangereux : l'entrée moteur `inputsJson` reste la référence du calcul.) Ajouter le cas dans `WaterBackupTest` (lieu inconnu + ravitaillement ⇒ importé ; `POOL` + ravitaillement ⇒ toujours `INVALID`).

## Correction (développeur, 08/12/2026)
- `BackupFormat.kt`, `hasPlausibleWater` : le ravitaillement n'est plus refusé que pour un lieu **connu** qui ne le permet pas : `feedSupport != true || waterVenue == null || waterVenue.feedSupportPossible`.
- Test `WaterBackupTest` « an unknown or absent water venue keeps its declared feed support and is imported (BUG-203) » : lieu inconnu (`SEA_FROM_THE_FUTURE`) + ravitaillement ⇒ importé, lieu `null`, ravitaillement, eau et combinaison conservés ; clé `waterVenue` absente + ravitaillement ⇒ importé ; `POOL` + ravitaillement ⇒ toujours `INVALID` (comme le test existant « water fields inconsistent with the sport… »).
