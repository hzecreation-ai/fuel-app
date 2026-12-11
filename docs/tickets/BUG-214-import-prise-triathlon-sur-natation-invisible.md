# BUG-214 — Import : une prise d'un triathlon rattachée à la natation est acceptée mais invisible dans les horaires

- **Statut** : en revue (11/12/2026) — ouvert le 10/12/2026 (revue + QA du 085-f)
- **Gravité** : mineure — **latente** (fichier retouché à la main seulement : l'appli n'écrit `segmentPosition` que sur le vélo ou la course ; aucun triathlon en production avant le 085-d4). À corriger **avant le 085-d4**.
- **Lié à** : 085-f (`BackupCodec.hasConsistentSegments`), 085-d3 (`TriathlonScheduleModel.rowsOf`, `SCHEDULED_LEGS` = vélo, course)

## Constat
`hasConsistentSegments` accepte tout `segmentPosition` qui désigne un segment **sportif**, natation (position 0) comprise. Or les horaires d'un triathlon ne lisent que les segments `SCHEDULED_LEGS` (vélo, course) et `rowsOf` ne garde, pour un segment, que les prises de **sa** position (le repli par l'heure ne vaut que pour `null`). Une prise en position 0 n'apparaît donc sous aucun segment, et un nouvel enregistrement des horaires (`replaceMultisportSchedule`) la ferait disparaître.

(Un produit emporté en position 0 reste visible : `fromSessionByLeg` le range dans le vélo par défaut. `null` est rattrapé : produit au vélo, prise placée selon son heure — acceptation gardée, décision du chef de projet.)

## Étapes
1. Exporter un triathlon avec des horaires.
2. Dans le fichier, passer le `segmentPosition` d'une prise à `0`.
3. Importer : le fichier est accepté ; ouvrir les horaires du triathlon.

## Attendu
Fichier refusé comme incohérent (`INVALID`) : le `segmentPosition` d'une **prise** doit désigner le vélo ou la course (positions 2 ou 4). Test prêt : `TriathlonBackupTest.an intake on the swim segment is refused`, marqué `@Ignore("BUG-214")` — à réactiver avec la correction.

## Obtenu
Fichier accepté ; la prise n'apparaît dans aucun segment des horaires.

## Correction (11/12/2026)
- `BackupCodec.hasConsistentSegments` (`data/.../backup/BackupFormat.kt`) : le `segmentPosition` d'un **produit** ou d'une **prise** d'un triathlon doit désigner un segment où l'appli place des prises, vélo (2) ou course (4) — mêmes segments que `TriathlonScheduleModel.SCHEDULED_LEGS`. Natation (0), transitions et hors bornes ⇒ `INVALID`. `null` reste accepté (décision inchangée).
- Produit en position 0 également refusé : l'appli n'en écrit jamais, un tel fichier est retouché à la main.
- Tests : `an intake on the swim segment is refused` réactivé ; dans `a segment position must designate a sport segment of a triathlon`, un produit en position 0 est attendu refusé. Contre-épreuve (contrôle neutralisé ⇒ 2 tests rouges) annulée. `docs/tests.md` § 145.

### Comment tester
`./gradlew :data:testDebugUnitTest --tests '*TriathlonBackupTest*'` ; à la main : exporter un triathlon, passer le `segmentPosition` d'une prise à `0`, importer ⇒ fichier refusé comme incohérent.

## Revue + QA (11/12/2026, chef de projet)

Correction de 4 lignes relue par le chef de projet (budget hebdomadaire serré) : `hasConsistentSegments` limite `segmentPosition` au vélo (2) et à la course (4), `null` toujours accepté, contrôle placé avant la recherche du segment. Test réactivé et contre-épreuve rouge constatés par le développeur ; suite complète JDK 21 et release vertes. Verdict : **vert**.
