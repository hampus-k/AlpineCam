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
| `domain` | Ren Kotlin utan Android: filnamn, åknummer, CSV, zoom och ritgeometri. Enhetstestat. |
| `data` | Room-databasen, repositories, MediaStore och inställningar |
| `camera` | `CameraController`: CameraX med Preview, VideoCapture (utan ljud) och ImageCapture |
| `ui` | Compose-skärmar: start, åkarregister, pass, kameravy, åkaranalys, inställningar |

Beroenden kopplas ihop manuellt i `AppContainer`.

## YouTube-synk: engångsinställning i Google Cloud

YouTube-synken använder Googles inloggning (AuthorizationClient, behörigheten `youtube.upload`).
Google släpper bara in appen om det finns en OAuth-klient för den i ett Google Cloud-projekt:

1. Skapa ett projekt i [Google Cloud Console](https://console.cloud.google.com/) och aktivera **YouTube Data API v3**.
2. Under **Google Auth Platform → Branding**: fyll i appnamn (AlpineCam) och din e-post. Målgrupp *External*.
3. Under **Audience**: låt appen vara i *Testing* och lägg till de Google-konton som ska ladda upp som testanvändare.
4. Under **Data Access**: lägg till behörigheten `https://www.googleapis.com/auth/youtube.upload`.
5. Under **Clients → Create client**: välj *Android*, paketnamn `com.alpinecam` och SHA-1
   `F9:97:8E:80:09:D1:AD:66:20:A3:6B:AA:B7:C6:FD:20:43:C3:3C:04`.

SHA-1 hör till debug-nyckeln `app/debug.keystore` i repot, som alla byggen signeras med. Den ligger öppet
i repot, så den är bara till för test och eget bruk. Inga nycklar eller klient-id behövs i koden.

Så länge appen är i testläge visar Google en varning om att appen inte är verifierad, och inloggningen kan
behöva göras om ungefär en gång i veckan. Kvoten är 100 uppladdningar per dag.
