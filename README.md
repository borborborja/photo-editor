# Photo Editor

Photo Editor és un editor de fotografies Android FOSS basat en el motor de
[PhotonCamera](https://github.com/bjzhou/PhotonCamera), amb una interfície i un
flux d’edició inspirats en Snapseed.

**[Descarrega l’APK optimitzat per a Android](https://github.com/borborborja/photo-editor/releases/latest/download/app-default-preview.apk)** · Android 11 o posterior · ARM64

L’APK signat de GitHub permet actualitzar les versions anteriors de GitHub sense
desinstal·lar l’aplicació. Consulta les [notes de la versió](https://github.com/borborborja/photo-editor/releases/latest)
abans d’obrir projectes antics.

## Comença a editar

Obre una foto, prova la imatge de mostra o recupera un projecte de la biblioteca.
Pots cercar una eina pel nom, desar-la com a preferida i ajustar els paràmetres amb
els controls lliscants. Les eines es mostren al costat de la foto en horitzontal.

- Ajustos de llum, corbes RGB, balanç de blancs, HSL i gradació de color.
- Retall, gir, perspectiva, ampliació del llenç, punts de control, pinzell i retoc.
- Desenfocament, vinyeta, gra, brillantor, blanc i negre, doble exposició, marcs i text.
- Previsualitzacions dels estils, ajustos reutilitzables i LUT locals `.cube` i `.plut`.
- Capes editables amb màscares, historial i comparació amb la foto original.
- Desenvolupament RAW i visor de panoràmiques de 360°. Consulta els
  [formats i límits del revelatge RAW](RAW_COMPATIBILITY.md).

El projecte conserva una còpia de l’original. Pots exportar un JPEG o un PNG,
compartir la imatge o crear un ZIP editable amb l’original, les capes i les màscares.
L’aplicació llegeix els projectes de les versions 2 a 6 i els desa en el format 6.
Conserva una còpia del ZIP antic si l’has d’obrir amb una versió anterior.

Totes les operacions de l’editor es processen al dispositiu. El flavor `default`
és la distribució FOSS per a F-Droid i no inclou Google Play Services, Play
Billing, Firebase, Bugly ni Crashlytics. Declara permisos d’Internet i
d’instal·lació de paquets per al comprovador manual d’actualitzacions de GitHub.
L’edició de fotografies funciona sense connexió.

## Compilar i verificar

Cal Android 11 o posterior i un dispositiu ARM64. Per compilar les variants locals
i comprovar els paquets, executa les ordres següents des de l’arrel del repositori.

```sh
./gradlew :app:assembleDefaultRelease :app:assembleDefaultPreview
bash scripts/verify_android_artifacts.sh
```

La variant `release` genera l’APK sense signar per a F-Droid. La variant `preview`
local fa servir una clau de proves si no se n’ha configurat cap altra. Per instal·lar
una còpia al costat de l’aplicació habitual, compila `:app:assembleDefaultDebug`.

El [flux de GitHub Actions](.github/workflows/android-build.yml) executa les proves
de la JVM, compila les proves de dispositiu, executa Android Lint i comprova els APK.
La publicació d’una etiqueta `v*` requereix la clau de signatura persistent.

- [Guia de compilació i rutes dels APK](FOSS_BUILD.md)
- [Controls de qualitat i proves en emuladors](QUALITY.md)
- [Informe de verificació de desembre de 2026](docs/auditoria-2026-12-26.md)

## Llicència

El codi de Photo Editor es distribueix sota [Apache License 2.0](LICENSE),
subjecte a les llicències dels components, models, fonts i LUTs de tercers
incloses al repositori.
