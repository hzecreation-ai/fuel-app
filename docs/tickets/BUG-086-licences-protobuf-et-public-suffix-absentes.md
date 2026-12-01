# BUG-086 — « À propos » : licences de Protocol Buffers (BSD 3-Clause) et de la Public Suffix List (MPL 2.0) absentes

- **Statut** : ouvert — constaté pendant la revue et QA du ticket 019 le 01/12/2026 (branche `feature/019-pages-methode-apropos`).
- **Gravité** : moyenne (conformité des licences ; bloquant pour la publication, ticket 021 ; aucun effet fonctionnel).
- **Lié à** : ticket 019 (À propos : licences open source), ENF-12, ticket 021 (publication).

## Étapes
1. `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`.
2. Ouvrir le contenu des bibliothèques embarquées et l'APK (`app/build/outputs/apk/debug/app-debug.apk`).
3. Comparer à `Attributions.LIBRARIES` (`app/src/main/kotlin/app/fuel/feature/settings/Attributions.kt:31-42`) et à l'écran « À propos ».

## Attendu
Toute licence dont le code ou les données sont redistribués dans l'APK figure dans « À propos », avec l'avis exigé (comme pour SLF4J).

## Obtenu
La liste ne cite que des licences Apache 2.0 et MIT (SLF4J). Il manque :
1. **Protocol Buffers (Google), licence BSD 3-Clause** — embarqué deux fois :
   - `androidx.datastore:datastore-preferences-external-protobuf` : l'APK contient `META-INF/androidx/datastore/datastore-preferences-external-protobuf/LICENSE.txt` (texte BSD 3-Clause : « Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation… ») ;
   - `com.google.crypto.tink:tink-android:1.24.0` : 540 classes `com/google/crypto/tink/shaded/protobuf/*` (protobuf-lite renommé à l'intérieur du jar).
   La BSD 3-Clause impose de reproduire l'avis de copyright, les conditions et la clause de non-garantie dans la documentation d'une distribution binaire : la mention « Tink : Apache 2.0 » ne suffit pas.
2. **Public Suffix List (Mozilla), licence MPL 2.0** — `com.squareup.okhttp3:okhttp-android` embarque `assets/PublicSuffixDatabase.list` (présent dans l'APK, 132 737 octets). La MPL 2.0 demande d'indiquer la licence et où obtenir la forme source (https://publicsuffix.org/list/).
3. Détail : `kotlinx-io`, `atomicfu` et `org.jetbrains:annotations` (Apache 2.0) ne sont pas nommés. Licence déjà couverte, mais la fiche du 019 dit que la liste reprend le relevé `releaseRuntimeClasspath`.

Vérification de ce qui est juste : Open-Meteo CC BY 4.0, Intervals.icu, Material Icons Apache 2.0 ; avis MIT de SLF4J identique au `META-INF/LICENSE.txt` de `slf4j-api-2.0.19.jar` (« Copyright (c) 2004-2023 QOS.ch »).

## Piste
- Ajouter à `Attributions` : « Protocol Buffers (Google, via DataStore et Tink) : BSD 3-Clause » avec l'avis reproduit (copyright « Copyright 2008 Google Inc. All rights reserved. », conditions et clause de non-garantie, en anglais, `translatable="false"`) et un lien vers la licence ; « Public Suffix List (Mozilla, via OkHttp) : MPL 2.0 » avec le lien https://mozilla.org/MPL/2.0/ et https://publicsuffix.org/.
- Point 2 de la fiche 019 : un générateur (plugin « OSS Licenses » de Google ou équivalent) éviterait ce type d'oubli avant la publication (ticket 021). Les dépendances embarquées dans d'autres jars (shading) restent à vérifier à la main.
