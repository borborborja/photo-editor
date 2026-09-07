# Photo Editor

Photo Editor és un editor de fotografies Android FOSS basat en el motor de
[PhotonCamera](https://github.com/bjzhou/PhotonCamera), amb una interfície i un
flux d’edició inspirats en Snapseed.

## Funcions

- Ajustos de llum i color, detalls, corbes RGB, balanç de blancs i HSL.
- Crop, gir, perspectiva, expand, selecció local, pinzell i healing.
- Lens Blur, Vignette, Grain, Bloom, HDR Scape, Drama, Vintage, Retrolux,
  Grunge, Noir, Black & White i Head Pose.
- Text amb controls de mida i opacitat.
- LUTs locals `.cube` i `.plut`, presets inclosos i importació de LUTs propis.
- Edició no destructiva amb una pila tipada d’operacions, màscares, undo/redo,
  comparació abans/després, exportació JPEG/PNG i compartir local.
- Desenvolupament RAW local via LibRaw; consulta [RAW_COMPATIBILITY.md](RAW_COMPATIBILITY.md)
  per les famílies de formats i els límits.

Totes les operacions de l’editor es processen al dispositiu. El flavor `default`
és la distribució FOSS per a F-Droid i no inclou Google Play Services, Play
Billing, Firebase, Bugly ni Crashlytics. Declara permisos d’Internet i
d’instal·lació de paquets per al comprovador manual d’actualitzacions de GitHub.
L’edició de fotografies funciona sense connexió.

## Compilar

```sh
./gradlew assembleDefaultRelease
./gradlew :app:assembleDefaultPreview
```

L’APK unsigned queda a:

```text
app/build/outputs/apk/default/release/app-default-release-unsigned.apk
app/build/outputs/apk/default/preview/app-default-preview.apk
```

El workflow de [GitHub Actions](.github/workflows/android-build.yml) executa
els tests de l’editor i els parsers LUT, compila l’APK FOSS i publica un
GitHub Release automàtic per cada tag `v*`. L’APK `preview` es pot instal·lar
directament per provar l’app; l’APK `unsigned` és el paquet que ha de signar
F-Droid.

Consulta [FOSS_BUILD.md](FOSS_BUILD.md) per als detalls de la compilació,
l’auditoria de permisos i les notes de reproductibilitat.
Consulta [QUALITY.md](QUALITY.md) per la política de previsualització i els controls de qualitat.

## Llicència

El codi de Photo Editor es distribueix sota [Apache License 2.0](LICENSE),
subjecte a les llicències dels components, models, fonts i LUTs de tercers
incloses al repositori.
