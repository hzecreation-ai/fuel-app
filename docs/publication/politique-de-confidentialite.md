# Politique de confidentialité de Kerozen

> **Document de travail** (ticket 021). La partie 1 est le texte à publier tel quel, une fois les champs entre crochets remplis par le porteur. La partie 2 (Play Console) et la partie 3 (publication) sont internes : **ne pas les publier**.
>
> **Ton choisi : tutoiement.** L'appli tutoie partout (décision du porteur du 30/11/2026, ticket 041) ; une politique au vouvoiement donnerait l'impression d'un autre auteur. Le RGPD (art. 12) demande une information « concise, transparente, compréhensible et aisément accessible, en des termes clairs et simples » : le tutoiement n'enlève rien à la valeur juridique du texte. Si le porteur préfère le vouvoiement, seul le ton change.
>
> **Base factuelle vérifiée le 04/12/2026** dans le code et les docs : `app/src/main/AndroidManifest.xml` (seul manifeste source, `data` et `network` n'en ont pas), `gradle/libs.versions.toml` et les `build.gradle.kts` (aucun SDK d'analytique, de publicité, de suivi des plantages, ni Firebase ni Google Play Services), `network/.../IntervalsClient.kt` (lecture seule des séances planifiées), `network/.../OpenMeteoClient.kt` (coordonnées arrondies à 2 décimales), `data/.../secrets/SecretStore.kt` (Tink AES-256-GCM + Android Keystore), `res/xml/data_extraction_rules.xml` et `backup_rules.xml`, `res/values/strings_data.xml` (export, import, suppression), `docs/architecture.md` §5 et §8. À revérifier si l'un de ces éléments change avant publication.

---

## Partie 1 — Texte à publier

# Politique de confidentialité — Kerozen

**Dernière mise à jour : 10 décembre 2026**

Kerozen est une appli Android qui t'aide à planifier ce que tu bois et manges pendant tes séances d'endurance (vélo, course à pied, trail, natation) et te le rappelle pendant l'effort.

**En bref**
- **Pas de compte, pas de serveur Kerozen, pas de publicité, pas de mesure d'audience, pas de traceur.**
- Tes données (profil, produits, séances, ressentis) **restent sur ton téléphone**. Nous n'y avons pas accès.
- L'appli ne se connecte à Internet que pour deux services, et seulement quand tu t'en sers : **Open-Meteo** (météo) et **Intervals.icu** (si tu connectes ton compte).
- Tu peux **exporter** tes données ou **tout supprimer** à tout moment depuis l'appli.

### 1. Qui est responsable ?

hze creation, éditeur de l'appli Kerozen.
Contact : hzecreation@gmail.com

Kerozen n'a pas de serveur : nous ne recevons, ne stockons et ne voyons aucune de tes données. Cette politique t'explique ce que fait l'appli sur ton téléphone et ce qu'elle envoie, à ta demande, à deux services tiers.

### 2. Les données gardées sur ton téléphone

L'appli enregistre, **uniquement dans sa mémoire sur ton téléphone** :

| Donnée | Pourquoi |
|---|---|
| Ton profil : sport principal, FTP, poids, niveau de transpiration (facultatifs sauf le sport), intervalle des rappels | Calculer tes besoins en glucides, en eau et en sodium |
| Tes produits (gels, boissons, barres…) et leur stock si tu le suis | Composer ton ravito |
| Tes modèles de ravito | Les réutiliser |
| Tes séances : date, durée, intensité, température et humidité, plan de prises, prises faites ou sautées | Le plan, les rappels et l'historique |
| Tes ressentis après la séance : effort, forme, confort digestif, symptômes, commentaire libre | Ton historique, pour ajuster tes prochains ravitos |
| Pour une séance venue d'Intervals.icu : son identifiant et son nom | Montrer d'où vient la séance |
| Ton identifiant et ton nom d'athlète Intervals.icu et ton **jeton de connexion Intervals.icu** (si tu connectes ton compte) | Lire tes séances planifiées |
| L'acceptation de l'avertissement santé | Ne pas te la redemander |

Certaines de ces données (poids, confort digestif, symptômes) concernent ta santé. **Elles ne quittent jamais ton téléphone** du fait de l'appli (voir § 5 pour la sauvegarde Android).

**Ton jeton de connexion Intervals.icu** est chiffré sur ton téléphone (chiffrement AES-256-GCM, clé de chiffrement protégée par le magasin de clés sécurisé d'Android). Il n'est jamais affiché, jamais écrit dans un journal, jamais inclus dans un export ni dans la sauvegarde Android.

### 3. Ce qui sort de ton téléphone, et vers qui

L'appli ne contacte que les deux services ci-dessous, en connexion chiffrée (HTTPS), directement depuis ton téléphone. Comme toute connexion Internet, chaque appel transmet aussi ton **adresse IP** et des informations techniques de connexion au service contacté.

**a) Open-Meteo — météo (facultatif)**
- **Quand** : seulement quand tu touches « Récupérer la météo » pour une séance.
- **Quoi** : ta **position approximative**, arrondie à environ 1 km avant l'envoi, et la plage d'heures de ta séance.
- **Comment** : l'appli te demande d'abord l'autorisation « position approximative » d'Android (jamais la position précise, jamais en arrière-plan). Elle lit ta position une fois, l'envoie arrondie, puis **l'oublie** : elle n'est ni enregistrée, ni journalisée, ni exportée. Seules la température, l'humidité et leur source sont gardées dans ta séance.
- **Sans ça** : tu peux toujours saisir la météo à la main.
- **Destinataire** : Open-Meteo (Suisse), service de prévisions météo. Ses conditions : https://open-meteo.com/en/terms

**b) Intervals.icu — séances planifiées (facultatif)**
- **Quand** : seulement si tu connectes ton compte dans les Réglages. Tu te connectes alors sur la page officielle d'Intervals.icu (Kerozen ne voit jamais ton mot de passe) et tu autorises Kerozen à **lire ton calendrier, et rien d'autre**. Ensuite, l'appli contacte Intervals.icu quand l'appli affiche ou rafraîchit tes séances à venir, ou quand tu testes la connexion.
- **Quoi** : le jeton de connexion remis par Intervals.icu (pour t'identifier), et la période demandée (aujourd'hui et les 6 jours suivants).
- **Ce que l'appli reçoit** : tes séances planifiées (nom, date, durée, intensité, structure de la séance…). Elles sont lues pour pré-remplir le calcul et ne sont pas enregistrées, sauf l'identifiant et le nom de la séance que tu choisis.
- **L'appli n'écrit jamais rien dans ton compte Intervals.icu.**
- **Destinataire** : Intervals.icu, où tu as ton propre compte, soumis à ses propres conditions et à sa propre politique de confidentialité (consultables sur https://intervals.icu). Kerozen est une appli indépendante, sans lien officiel avec Intervals.icu.
- **Pour arrêter** : Réglages › Intervals.icu › déconnecter : l'appli demande à Intervals.icu de retirer son accès et efface le jeton du téléphone. Tu peux aussi retirer l'accès de Kerozen depuis ton compte Intervals.icu.

**Rien d'autre.** Pas de publicité, pas de statistiques d'usage, pas d'outil de suivi des plantages, pas de partage ni de vente de données. Kerozen ne contient aucun kit de développement (SDK) de publicité, d'analytique ou de rapport de plantage.

### 4. Rappels et notifications

Pendant une séance, l'appli te rappelle tes prises (boire, manger) par des notifications, des vibrations et une notification permanente « Séance en cours ». Elle programme pour cela des alarmes sur ton téléphone et les reprogramme après un redémarrage. Tout se passe sur le téléphone, rien n'est envoyé.
À savoir : les notifications peuvent s'afficher sur l'écran de verrouillage et, si tu en as une, sur ta montre ou ton compteur connecté au téléphone, selon tes réglages Android.

### 5. Sauvegarde Android et export

- **Sauvegarde automatique d'Android** : si elle est activée sur ton téléphone, Android peut sauvegarder les données de l'appli dans ton compte Google pour les restaurer sur un nouveau téléphone. C'est un service de Google, régi par les conditions de Google ; nous n'y avons pas accès. **Ton jeton de connexion Intervals.icu est exclu de cette sauvegarde.** Tu peux désactiver la sauvegarde dans les paramètres d'Android.
- **Export** (Réglages › Mes données) : crée un fichier lisible (JSON) avec ton profil, tes produits, tes modèles et ton historique, à l'endroit que tu choisis. Ce fichier ne contient ni ton jeton de connexion Intervals.icu, ni ton identifiant Intervals.icu, ni ta position. Une fois créé, il est sous ta responsabilité : si tu le partages ou le mets dans un cloud, il suit les règles de ce service.
- **Import** : remplace les données du téléphone par celles d'un fichier d'export, après confirmation.

### 6. Combien de temps ?

- Tes données restent sur ton téléphone **jusqu'à ce que tu les supprimes** ou que tu désinstalles l'appli.
- Ta position n'est **jamais conservée**.
- Les séances planifiées d'Intervals.icu ne sont gardées qu'en mémoire, le temps de les afficher.
- Les fichiers d'export et la sauvegarde Android sont gardés tant que tu (ou Google, selon ses règles pour la sauvegarde) les conserves.

### 7. Tes droits et comment tout supprimer

- **Tout supprimer** : Réglages › Mes données › « Supprimer toutes mes données ». Cela efface du téléphone ton profil, tes produits, tes modèles, ton historique et ton jeton de connexion Intervals.icu (après avoir demandé à Intervals.icu de retirer l'accès), et annule les rappels. C'est définitif.
- **Désinstaller l'appli** efface aussi toutes ses données du téléphone.
- **Accès et portabilité** : tout est visible dans l'appli, et l'export te donne une copie dans un format ouvert.
- **Position** : tu peux refuser ou retirer l'autorisation à tout moment dans les paramètres d'Android ; la météo reste saisissable à la main.
- Comme nous ne détenons aucune de tes données, nous ne pouvons ni les consulter ni les effacer à ta place : tout se fait depuis ton téléphone. Pour tes données chez Intervals.icu ou Open-Meteo, adresse-toi à eux.
- Pour toute question : hzecreation@gmail.com. Si tu es dans l'Union européenne et estimes que tes droits ne sont pas respectés, tu peux saisir l'autorité de protection des données de ton pays (en France : la CNIL, www.cnil.fr).

### 8. Autorisations demandées par l'appli

| Autorisation Android | Pourquoi |
|---|---|
| Notifications | Te rappeler tes prises pendant la séance |
| Alarmes et rappels (alarmes exactes) | Déclencher chaque rappel à l'heure prévue, même écran éteint |
| Démarrage du téléphone | Reprogrammer les rappels d'une séance après un redémarrage |
| Vibreur | Faire vibrer le téléphone à chaque rappel |
| Service de premier plan | Afficher la séance en cours et la prochaine prise tant que tu fais ta séance |
| Accès à Internet | Météo (Open-Meteo) et séances planifiées (Intervals.icu) |
| Position approximative | Météo à l'endroit de ta séance, uniquement quand tu le demandes |

L'appli ne demande ni ta position précise, ni ta position en arrière-plan, ni l'accès à tes fichiers, contacts, photos, micro ou appareil photo.

### 9. Public

Kerozen s'adresse aux **adultes (18 ans et plus)**. Ses calculs sont des estimations générales, pas un avis médical : en cas de problème de santé, demande conseil à un professionnel de santé.

### 10. Modifications

Si cette politique change (par exemple si l'appli ajoute une fonctionnalité qui envoie des données), la nouvelle version sera publiée à cette adresse avec sa date de mise à jour, et l'appli t'en informera si le changement est important.

---

## Partie 2 — Play Console (interne, ne pas publier)

### 2.1 Fiche « Sécurité des données » prête à recopier

Définitions Google : « collecte » = données transmises hors de l'appareil par l'appli (y compris directement vers un tiers) ; les données traitées uniquement sur l'appareil ne sont pas à déclarer ; « partage » = transfert à un tiers, **sauf** exceptions dont le transfert initié par l'utilisateur et attendu par lui. Source : https://support.google.com/googleplay/android-developer/answer/10787469

**Collecte et sécurité des données**

| Question | Réponse proposée | Justification |
|---|---|---|
| Votre appli collecte-t-elle ou partage-t-elle des types de données utilisateur obligatoires ? | **Oui** | Position approximative envoyée à Open-Meteo ; identifiant Intervals.icu envoyé à Intervals.icu |
| Toutes les données collectées sont-elles chiffrées en transit ? | **Oui** | HTTPS uniquement (Ktor + OkHttp, URLs `https://`) |
| Proposez-vous un moyen de demander la suppression des données ? | **Oui** | « Supprimer toutes mes données » dans l'appli ; aucune donnée conservée par le développeur |
| Votre appli permet-elle de créer un compte ? | **Non** | Aucun compte Kerozen ; la connexion Intervals.icu utilise un compte existant chez un tiers, saisi par l'utilisateur (pas de création de compte dans l'appli) |

**Types de données**

| Type (catégorie Play) | Collectée | Partagée | Éphémère | Obligatoire / facultative | Finalité |
|---|---|---|---|---|---|
| **Position › Position approximative** | Oui | Non (transfert initié par l'utilisateur, exception « user-initiated ») | **Oui** | Facultative | Fonctionnalité de l'appli (météo) |
| **Infos personnelles › ID utilisateur** (identifiant d'athlète Intervals.icu) | Oui | Non (même exception) | **Oui** (envoyé pour s'authentifier, non conservé par le développeur) | Facultative | Fonctionnalité de l'appli (séances planifiées) |

Tous les autres types : **non collectés** (santé et remise en forme, poids, ressentis, symptômes, historique : traités uniquement sur l'appareil ; Google n'exige pas leur déclaration).

**Pratiques de sécurité**
- Examen de sécurité indépendant (MASA) : **Non**.
- Engagement envers la politique Familles : **Non concerné** (public adulte, H6).

**Points à trancher par le porteur [À TRANCHER]**
1. **Identifiant Intervals.icu** : déclaration **prudente** proposée ci-dessus. Lecture minimale possible : ne déclarer que la position (l'identifiant sert seulement à s'authentifier auprès d'un service où l'utilisateur a déjà son compte). Recommandation PO : garder la déclaration prudente ; sur-déclarer n'est pas sanctionné, sous-déclarer peut l'être. La clé API elle-même n'est pas un type de données de la liste Play (identifiant d'authentification) : rien à déclarer.
2. **Adresse IP** : Google ne la classe pas comme type de données à déclarer quand elle n'est que transmise par la connexion réseau ; rien à ajouter.
3. **Sauvegarde automatique Android** (activée pour la base et le profil, clé exclue) : service système de Google, chiffré de bout en bout sur Android 9+ avec verrouillage d'écran ; le développeur n'y a pas accès. Proposition : **pas de déclaration**, au titre de l'exception « chiffrement de bout en bout ». **[À VÉRIFIER]** dans l'aide Play au moment du remplissage, l'aide ne citant pas explicitement ce cas.
4. **Android vitals** : la Play Console fournit au développeur des statistiques de plantages agrégées, collectées par Google si l'utilisateur partage ses diagnostics avec Google ; ce n'est pas une collecte de l'appli, rien à déclarer.

### 2.2 Permissions réellement déclarées (manifeste `app/src/main/AndroidManifest.xml`)

Seul manifeste source du projet (`data` et `network` n'en ont pas). Aucune bibliothèque n'ajoute de permission dangereuse ; AndroidX Core ajoute automatiquement `<applicationId>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (niveau `signature`, interne à l'appli). **À revérifier sur l'AAB final** (Play Console › Explorateur d'app bundle › Autorisations) après le passage à `com.hze.kerozen` : le manifeste fusionné présent dans `app/build/` est périmé (encore `app.fuel`, sans les permissions actuelles).

| Permission | Type | Déclaration Play Console | Justification à saisir |
|---|---|---|---|
| `POST_NOTIFICATIONS` | Exécution (Android 13+) | Aucune | Rappels de prises (boire, manger) pendant la séance. |
| `SCHEDULE_EXACT_ALARM` | Spéciale, accordée par l'utilisateur (refusée par défaut pour les nouvelles installations sur Android 14+) | Pas de formulaire « fonction principale » (réservé à `USE_EXACT_ALARM`, que l'appli **n'utilise pas**). Si la Console pose la question : | « Les rappels de ravitaillement doivent sonner à la minute prévue pendant l'effort, écran éteint, sur une séance de plusieurs heures : une alarme inexacte (différée de plusieurs minutes par Android) ferait manquer une prise de glucides ou d'eau. L'utilisateur accorde l'autorisation depuis l'écran Rappels & batterie. » |
| `RECEIVE_BOOT_COMPLETED` | Normale | Aucune | Reprogrammer les rappels d'une séance en cours après un redémarrage. |
| `VIBRATE` | Normale | Aucune | Vibration des rappels (utilisateur en mouvement, téléphone en poche). |
| `FOREGROUND_SERVICE` | Normale | Voir ligne suivante | — |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Normale + **déclaration obligatoire** | **Oui** : Contenu de l'appli › Autorisations de service de premier plan › « Utilisation spéciale », avec description et **lien vers une vidéo** | Voir texte ci-dessous. |
| `INTERNET` | Normale | Aucune | Météo (Open-Meteo) et séances planifiées (Intervals.icu). |
| `ACCESS_COARSE_LOCATION` | Exécution | Aucune déclaration de permission (premier plan seulement, pas de `ACCESS_FINE_LOCATION` ni `ACCESS_BACKGROUND_LOCATION`) ; **à refléter dans Sécurité des données** (§ 2.1) | Météo prévue au lieu de la séance, à la demande de l'utilisateur. |

**Texte proposé — service de premier plan « specialUse »** (à saisir en anglais si la Console le demande ; reprend la propriété `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` du manifeste) :

> FR : Pendant une séance d'endurance (vélo, course, trail), démarrée par l'utilisateur, le service affiche en continu le chronomètre de la séance et la prochaine prise prévue (gel, boisson), et garantit que les rappels de ravitaillement se déclenchent à l'heure, écran éteint, pendant plusieurs heures. Il s'arrête à la fin de la séance. Aucun type de service standard ne convient : `health` exige des capteurs ou permissions de santé que l'appli n'utilise pas ; `dataSync`, `location` et `mediaPlayback` ne correspondent pas à l'usage.
>
> EN : While a user-started endurance workout (cycling, running, trail) is in progress, the service shows the live session timer and the next scheduled intake (gel, drink) and makes sure fueling reminders fire on time with the screen off, for several hours. It stops when the session ends. No standard type fits: `health` requires body-sensor or health permissions the app does not use; `dataSync`, `location` and `mediaPlayback` do not match this use.

**Vidéo** (à tourner par le porteur, 30 s à 1 min, lien YouTube non répertorié ou Drive public) : démarrer une séance → notification « Séance en cours » visible → écran éteint → rappel qui sonne et vibre → action sur la notification → fin de séance → notification disparue.

### 2.3 Autres points Play Console liés à la confidentialité

- **Lien vers la politique** : champ « Règles de confidentialité » (Contenu de l'appli) avec l'URL publique.
- **Lien dans l'appli** : le règlement Données utilisateur de Google demande que la politique soit accessible **aussi depuis l'appli**. Aujourd'hui, « À propos » ne contient pas de lien vers la politique : **ticket à créer** (lien « Politique de confidentialité » dans Réglages › À propos, ouvrant l'URL publique).
- **Conditions de l'API Intervals.icu** (en vigueur au 31/12/2026, art. 5.3 et annexe 1 point 6) : elles exigent aussi une politique de confidentialité et un contact publiés par l'appli. Ce document y répond, une fois les champs remplis.

---

## Partie 3 — Publier la page (action réservée au porteur)

Publier est une action visible de l'extérieur : **rien n'a été publié**. Exigences Google : URL publique, active, sans connexion, non géorepérée, pas un PDF, et le nom de l'appli (ou du développeur) doit y figurer.

Options, de la plus simple à la plus pérenne :

1. **Dépôt GitHub public dédié + GitHub Pages** (recommandé) : le dépôt de l'appli étant privé, GitHub Pages n'y est pas disponible en offre Free. Créer un petit dépôt **public** (ex. `kerozen-legal`), y mettre la partie 1 dans `index.md` (ou `privacy.md`), activer Settings › Pages › branche `main`. URL du type `https://<compte>.github.io/kerozen-legal/`. Gratuit, versionné, modifiable par commit.
2. **Google Sites** : page publique gratuite, rapide à créer depuis le compte Google du porteur ; moins pratique à versionner.
3. **Site ou nom de domaine du porteur**, s'il en a un (ex. `kerozen.app/confidentialite`), le plus durable si l'appli passe en public.

Après publication : renseigner l'URL dans la Play Console, la reporter dans le ticket 021 et dans le futur lien « À propos ». Toute modification ultérieure de l'appli touchant aux données (OAuth Intervals.icu, nouvelle intégration, analytique) doit mettre à jour cette page **avant** la publication de la version concernée.

---

## Historique

| Version | Date | Auteur | Changement |
|---|---|---|---|
| 0.1 | 04/12/2026 | product-owner | Première rédaction (ticket 021) : politique, fiche Sécurité des données, permissions, publication. |

## Décision du porteur (04/12/2026)
Hébergement : **Google Sites**, page créée et publiée par le porteur. Le responsable et l'e-mail de contact sont remplis par le porteur lui-même avant publication. Ajouter avant publication le paragraphe sur la connexion OAuth à Intervals.icu (ADR 008).
- **Publiée le 04/12/2026** par le chef de projet, avec l'accord du porteur, sur le compte Google hzecreation : https://sites.google.com/view/kerozen-confidentialite. Responsable : hze creation ; contact : hzecreation@gmail.com. Toute modification de la partie 1 doit être reportée sur la page.
- **Note du 09/12/2026 (ticket 120, décision du porteur)** : la page de référence devient https://kerozen.pages.dev/confidentialite (site Kerozen, `site/confidentialite.html`), déclarée dans la Play Console et ouverte par l'appli à partir de la version qui embarque le ticket 120. La page Google Sites reste en ligne comme copie (anciennes versions de l'appli, Intervals.icu). Toute modification de la partie 1 est reportée aux deux endroits le même jour.
