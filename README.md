# AlpineCam

Android-app för alpin träning: tränaren filmar åkare och varje klipp märks automatiskt med åkare och träningspass. Allt lagras lokalt på telefonen.

Kraven finns i [docs/SPEC.md](docs/SPEC.md).

## Bygga

Kräver JDK 17 och Android SDK (API 35). Appen kör på Android 10 (API 29) och senare.

```sh
./gradlew assembleDebug          # bygger app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # enhetstester
```

GitHub Actions bygger och kör enhetstesterna vid varje push. Debug-APK:n laddas upp som artefakt på körningen.

## Struktur

| Paket | Innehåll |
| --- | --- |
| `domain` | Ren Kotlin utan Android: filnamn, åknummer, CSV. Enhetstestat. |
| `data` | Room-databasen, repositories, MediaStore och inställningar |
| `camera` | `CameraController`: CameraX med Preview, VideoCapture (utan ljud) och ImageCapture |
| `ui` | Compose-skärmar: start, åkarregister, pass, kameravy, inställningar |

Beroenden kopplas ihop manuellt i `AppContainer`.
