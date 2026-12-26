# AlpineCam – kravspecifikation

Senast uppdaterad 2026-12-23. Levande version: https://claude.ai/artifact/CBQfewg5Mh8BoYrUYPmosx

## Syfte och omfattning

AlpineCam är en Android-app där en tränare filmar åkare på alpin träning och varje klipp automatiskt märks med åkare och träningspass. Appen fungerar fullt ut utan nätverk och utan inloggning, och allt lagras på telefonen. Molnfunktioner, som synk till YouTube, är valfria och slås på av användaren.

Första versionen (MVP) omfattar:

- Åkarregister med grupper
- Träningspass, planerade i förväg eller startade direkt i backen
- Inspelning av video och stillbild där varje fil kopplas till åkare och pass
- En klipplista per pass
- Åkaranalys i appen: titta på klippet, skriv en kort text och rita på en stillbild (tillagd efter MVP)

Utanför MVP: jog/shuttle, tidtagning, YouTube-synk och delning mellan telefoner (se Senare versioner).

## Användare och användningsmiljö

Appen används av en tränare per telefon, som står vid sidan av banan och filmar åk efter åk. Miljön ställer hårda krav på gränssnittet:

- Kyla och handskar: stora knappar och fysiska volymknappar för start/stopp.
- Starkt solljus på snö: hög kontrast och få detaljer på skärmen.
- Ofta en hand fri: allt under inspelningen ska gå med en tumme.
- Dålig eller ingen täckning: appen ska fungera helt offline.
- Tidspress: åkarna kommer tätt, så att byta åkare får ta högst ett tryck.

## Begrepp och datamodell

Datamodellen har sex tabeller i en lokal databas, och databasen är den enda sanningen om vem som är på vilket klipp.

| Tabell | Innehåll | Kopplingar |
| --- | --- | --- |
| Åkare | Förnamn, efternamn, klubb, födelseår (valfritt), aktiv/arkiverad, SSLK-id om åkaren kommer från SSLK Pass (version 3) | Tillhör en eller flera grupper |
| Grupp | Namn (t.ex. U14), klubb, färg för snabb igenkänning | Har många åkare |
| Pass | Datum, plats, disciplin (SL, GS, SG, fri åkning, övrigt), anteckning, status (planerat, pågår, avslutat) | Har många deltagare och klipp |
| Deltagare | Startordning i passet | Kopplar en åkare till ett pass |
| Klipp | Typ (video/foto), starttid, längd, filens URI, åknummer, anteckning, status (spelar in, klar, saknas), YouTube-id och länk samt SSLK-film-id (version 3) | Hör till ett pass och högst en åkare |
| Analys | Text, stillbild utan och med ritningar (valfri), ritningarna, beskärning, position i filmen, tidpunkt (databasversion 6) | Hör till ett klipp, som kan ha flera |

Ett klipp utan åkare är tillåtet (“okänd åkare”) och kan taggas om i efterhand. Åknumret räknas upp per åkare och pass: Annas tredje åk i passet blir åk 3.

## Krav: åkarregister och grupper

Tränaren lägger upp åkare och grupper i förväg, hemma eller i liften, så att inget behöver skrivas i backen. Prioritet: **Ska** ingår i MVP, **Bör** tas med om tiden räcker.

| ID | Krav | Prio |
| --- | --- | --- |
| ÅK-01 | Lägga till, ändra och arkivera åkare. Arkiverade åkare syns inte i nya pass men finns kvar på gamla klipp. | Ska |
| ÅK-02 | Lägga till, ändra och ta bort grupper. En grupp som har åkare kan inte tas bort förrän den är tom. | Ska |
| ÅK-03 | Koppla en åkare till en eller flera grupper. | Ska |
| ÅK-04 | Lista åkare filtrerat på grupp och sökbart på namn. | Ska |
| ÅK-05 | Importera åkare från CSV (förnamn, efternamn, klubb, grupp, födelseår). Dubbletter på namn + klubb uppdateras i stället för att skapas igen. | Bör |
| ÅK-06 | Exportera åkarregistret till CSV i samma format. | Bör |

## Krav: träningspass

Ett pass kan planeras i förväg eller startas med ett tryck i backen; båda vägarna leder till samma inspelningsvy.

| ID | Krav | Prio |
| --- | --- | --- |
| PA-01 | Skapa ett planerat pass med datum, plats, disciplin och anteckning. | Ska |
| PA-02 | Välja deltagare till passet: hela grupper, enskilda åkare eller båda. | Ska |
| PA-03 | Snabbstart: nytt pass med dagens datum och alla aktiva åkare, eller en vald grupp. Plats och disciplin kan fyllas i efteråt. | Ska |
| PA-04 | Ändra deltagarlistan medan passet pågår (någon kommer sent eller går hem). | Ska |
| PA-05 | Sätta startordning genom att dra i listan. Standard är efternamn i bokstavsordning. | Bör |
| PA-06 | Avsluta ett pass. Ett avslutat pass kan öppnas igen. | Ska |
| PA-07 | Lista pass på startsidan: dagens, sedan kommande i tidsordning, sedan tidigare med det senaste först, med antal klipp och deltagare per pass. | Ska |
| PA-08 | Ta bort ett pass. Appen frågar om klippen också ska raderas och visar hur många det gäller. | Ska |

## Krav: inspelning med åkartaggning

Kameran är alltid igång under passet, och tränaren byter åkare direkt i kameravyn i stället för att gå till en annan skärm. Ett åk går till så här:

1. Tränaren öppnar ett pass, och kameravyn startar med första åkaren i startordningen förvald.
2. Åkarens namn och grupp syns stort överst i bilden.
3. Tränaren startar inspelningen med knappen på skärmen eller en volymknapp.
4. Vid stopp sparas klippet med åkare, pass och åknummer.
5. Nästa åkare i startordningen väljs automatiskt. Vill tränaren byta väljer hen en annan åkare med ett tryck.

| ID | Krav | Prio |
| --- | --- | --- |
| IN-01 | Kameravy med åkarväljare: en horisontell rad med deltagarnas namn som går att svepa i, den valda markerad. | Ska |
| IN-02 | Spela in video utan ljud, med start/stopp på skärmen och med ett kort tryck på valfri volymknapp. | Ska |
| IN-03 | Ta stillbild med en egen knapp, även under pågående videoinspelning om telefonen klarar det. | Ska |
| IN-04 | Efter stopp väljs nästa åkare i startordningen automatiskt. | Ska |
| IN-05 | Val “Okänd åkare” för klipp där tränaren inte hann välja. | Ska |
| IN-06 | Tagga om ett klipp till en annan åkare i efterhand. Åknumren räknas om. | Ska |
| IN-07 | Visa inspelningstid, kvarvarande lagring och batterinivå i kameravyn. | Ska |
| IN-08 | Ångra senaste klippet inom 10 sekunder efter stopp (för felstarter). | Bör |
| IN-09 | Välja upplösning och bildfrekvens i inställningar, bland de lägen telefonen stöder. Standard är 1080p i 60 bilder/s. | Ska |
| IN-10 | Zoom med nypgest och fasta zoomsteg (1x, 2x, 5x om telefonen har teleobjektiv). | Bör |
| IN-11 | Klipplista per pass, grupperad per åkare, med miniatyrbild och åknummer. | Ska |
| IN-12 | Ett tryck på ett klipp öppnar det i appens analysvy (se Åkaranalys). Telefonens egen videospelare nås via klippets meny. | Ska |
| IN-13 | Radera klipp, ett i taget eller flera markerade. | Ska |
| IN-14 | Byta åkare under pågående inspelning: ett tryck på en annan åkare taggar om det pågående klippet (om man valde fel vid start). Åknummer och filnamn räknas om när klippet sparas. | Ska |
| IN-15 | I liggande läge ligger åkarlistan och kontrollerna i smala kolumner längs kanterna och statusen i en kompakt rad, så att bilden får mest plats. | Ska |
| IN-16 | Genomskinligt zoomhjul ovanpå bilden, i både stående och liggande läge. Skalan är logaritmisk och täcker hela telefonens zoomområde. | Ska |
| IN-17 | Zooma med volymknapparna, även under inspelning: håll in volym upp för att zooma in och volym ned för att zooma ut. Från 0,4 s räknas trycket som zoom och startar eller stoppar inte inspelningen. | Ska |

## Krav: åkaranalys

Tränaren kan titta på passets klipp direkt i telefonen, under eller efter passet, och spara en kort analys på klippet. Allt fungerar utan nät. Analysen stannar i telefonen tills passet publiceras i SSLK Pass (SP-13).

| ID | Krav | Prio |
| --- | --- | --- |
| AN-01 | Spela upp klippet i appen, pausa, dra i tidslinjen, stega en bild framåt eller bakåt och spela i 1/2 och 1/4 hastighet. | Ska |
| AN-02 | Zooma in på åkaren med nypgest, upp till 8 gånger. | Ska |
| AN-03 | Ta en stillbild av det som syns, i filmens upplösning (högst 1920 bildpunkter på längsta sidan). | Ska |
| AN-04 | Rita på stillbilden: linje, pil, ring och penna i fyra färger, med ångra. Figurerna har en mörk kant så att de syns mot snö. Ett finger ritar, två fingrar zoomar och flyttar bilden. | Ska |
| AN-05 | Skriva en kort text, högst 1 000 tecken, med eller utan stillbild. Ett klipp kan ha flera analyser. När en ny analys har sparats stängs klippet och klipplistan visas. | Ska |
| AN-06 | Ändra en sparad analys: texten, ritningarna (rita mer, ångra, rensa), beskärningen och stillbilden, som kan bytas mot en annan från samma klipp. En analys kan också raderas. | Ska |
| AN-07 | Analysera ett foto på samma sätt som en film. | Ska |
| AN-08 | Visa i klipplistan vilka klipp som har en analys, och hoppa från en analys till rätt ställe i filmen. | Bör |
| AN-09 | Beskära stillbilden med en rektangel. Hela stillbilden sparas, så beskärningen går att ändra eller ta bort i efterhand. | Ska |
| AN-10 | Ett klipp som redan har en analys öppnas på stillbilden och texten, utan filmen. Filmen visas när man trycker på "Visa filmen" eller på analysens tid, och tillbaka leder till analysen igen. | Ska |

Stillbilderna ligger i appens egen mapp och syns inte i Galleriet. De raderas tillsammans med klippet eller passet, och försvinner om appen avinstalleras, precis som resten av databasen.

## Lagring och metadata

Filerna sparas i telefonens delade mediemapp, så att de syns i Galleriet och överlever att appen avinstalleras. Metadata ligger i appens databas, och filnamnen är läsbara även utan appen.

- **Plats:** `Movies/AlpineCam/<datum>_<plats>_<disciplin>/` för video och `Pictures/AlpineCam/...` med samma undermapp för stillbilder.
- **Filnamn:** `<datum>_<efternamn>-<förnamn>_<åknummer>_<klockslag>.mp4`, t.ex. `2026-12-18_Svensson-Anna_ak03_101512.mp4`. Bara a–z, 0–9, bindestreck och understreck; å, ä och ö skrivs som a, a och o.
- **Krocksäkert:** raden i databasen skapas när inspelningen startar och får status “klar” vid stopp. Kraschar appen mitt i hittas halvfärdiga klipp vid nästa start och räddas eller städas bort.
- **Externa ändringar:** raderas en fil utanför appen markeras klippet som “saknas” i stället för att försvinna tyst.
- **Omtaggning:** när ett klipp byter åkare byts även filnamnet, så att filen och databasen alltid säger samma sak.

## Icke-funktionella krav

Målvärdena nedan är förslag och ska stämmas av mot verkliga mätningar på en testtelefon i backen.

| ID | Krav | Mål |
| --- | --- | --- |
| NF-01 | Fungerar helt utan nätverk | Inga nätverks- eller mikrofonbehörigheter i MVP |
| NF-02 | Tid från tryck på start till att inspelningen faktiskt går | Under 300 ms |
| NF-03 | Tid från öppnat pass till färdig kameravy | Under 1,5 s |
| NF-04 | Inga förlorade klipp vid krasch, låg batterinivå eller inkommande samtal | Inspelningen stoppas och sparas |
| NF-05 | Varning när lagringen börjar ta slut | Under 2 GB ledigt |
| NF-06 | Tryckytor i kameravyn | Minst 56 dp |
| NF-07 | Gränssnittsspråk | Svenska, med texter i resursfiler så att engelska kan läggas till |
| NF-08 | Android-version | Android 10 (API 29) och senare |
| NF-09 | Personuppgifter | Namn och video stannar på telefonen; inget skickas någonstans utan att användaren själv startar en synk. Samtycke från vårdnadshavare krävs inte. |

## Teknikval

Appen byggs som en enda modul i Kotlin med Androids egna bibliotek, och inga tredjepartstjänster. Testtelefon är Samsung Galaxy S22.

| Område | Val | Varför |
| --- | --- | --- |
| Språk och UI | Kotlin, Jetpack Compose, Material 3 | Standard för nya Android-appar |
| Kamera | CameraX (Preview, VideoCapture med Recorder, ImageCapture) | Hanterar skillnader mellan telefoner; användes i förra versionen |
| Databas | Room med Flow | Reaktiva listor och typsäkra frågor |
| Filer | MediaStore | Delad mediemapp utan extra lagringsbehörigheter från Android 10 |
| Arkitektur | En aktivitet, Navigation Compose, ViewModel + repository | Enkelt att testa; kameran hålls i en egen klass med tydligt livscykelägande |
| Beroenden | Manuell injicering via en `AppContainer` | Räcker för en modul; Hilt kan läggas till senare |
| Uppspelning | Media3 ExoPlayer | Används i analysvyn, och är grunden för jog/shuttle i version 2 |
| Bygge | Gradle version catalog, GitHub Actions som bygger och kör enhetstester vid varje push | Samma bygge lokalt och i CI |

Volymknapparna fångas i aktiviteten och skickas som händelser till kameravyn, bara när den är öppen. Start/stopp sker när knappen släpps, eftersom appen först då vet att det inte var en zoom.

## Senare versioner

Nästa steg efter MVP är analysuppspelningen, sedan YouTube-synken och kopplingen till SSLK Pass.

| Version | Innehåll |
| --- | --- |
| 2 | Jog-hjul, shuttle-reglage (variabel hastighet framåt och bakåt) och loop av ett markerat avsnitt. MVP spelar in i 60 bilder/s; om 120 bilder/s behövs för slow motion avgörs här, liksom om klippen måste kodas om med tätare nyckelbilder för snabb stegning bakåt |
| 3 | Valfri synk till YouTube och publicering i SSLK Pass (se nedan) |
| Senare | Jämförelse av två åk sida vid sida, flera tränare som delar åkarregister, koppling till tidtagning (start/mål), t.ex. från AlpinTiming |

### YouTube-synk (version 3)

Tränaren kan välja att ladda upp passets klipp till sitt eget YouTube-konto som olistade videor, och appen sparar delningslänken på klippet. Utan inloggning fungerar appen precis som annars.

1. Tränaren loggar in med sitt vanliga Google-konto i inställningarna (OAuth, behörigheten `youtube.upload`).
2. Efter passet trycker tränaren på “Synka till YouTube” i passet.
3. Klippen laddas upp i bakgrunden med WorkManager och resumable upload, som standard bara på wifi. Ändras wifi-inställningen gäller den även det som redan är köat. En avbruten uppladdning fortsätter där den slutade.
4. Varje video laddas upp som olistad. Titel och beskrivning fylls i från åkare, pass och åknummer, t.ex. “Svensson Anna – SL 2026-12-18 – åk 3”.
5. Videons id och länk sparas på klippet i databasen. Klipplistan visar vilka klipp som är uppladdade, och länken kan kopieras eller delas.
6. Fel visas som en kort rad på svenska, inte som YouTubes egna feltexter. När en dygnsgräns är nådd (`uploadLimitExceeded` för kanalen eller API-kvoten) slutar synken att försöka, och tränaren synkar resten senare.

Villkor från Google:

- Kvoten är 100 uppladdningar per dag, och normalt behov är ungefär 10 ([videos.insert](https://developers.google.com/youtube/v3/docs/videos/insert)).
- Videor från ett ogranskat API-projekt begränsas inte till privat läge, så olistad uppladdning kräver ingen granskning ([videos.insert](https://developers.google.com/youtube/v3/docs/videos/insert), [kvot- och efterlevnadsgranskning](https://developers.google.com/youtube/data/guides/quota_and_compliance_audits)).
- Användarna behöver bara ett vanligt Google-konto. Utvecklaren skapar en gång ett Google Cloud-projekt med ett OAuth-klient-id för appen. Så länge OAuth-inloggningen är i testläge måste varje konto som ska logga in läggas till som testanvändare.

### Koppling till SSLK Pass (version 3)

Tränaren kan publicera passets YouTube-länkar i SSLK Pass, så att åkarna ser sina filmer där under "Mina filmer". Kopplingen är valfri: utan SSLK-inloggning fungerar appen som i MVP, med åkare som läggs upp i telefonen.

[SSLK Pass](https://github.com/hampus-k/sslk-training-planner) har redan åkare, pass och filmer som olistade YouTube-länkar. Appen heter numera SSLK Coachen. Kopplingen använder dess API. Analyserna (SP-13) kräver en version där en åkaranalys kan höra till en film.

| ID | Krav | Prio |
| --- | --- | --- |
| SP-01 | Logga in med sitt SSLK Pass-konto (tränare eller admin) i inställningarna via `POST /api/auth/login`. Appen sparar inloggningscookien, som gäller i 30 dagar, men aldrig lösenordet. När cookien gått ut ber appen om ny inloggning. | Ska |
| SP-02 | Hämta åkarna i tränarens grupper (`GET /api/riders`) och spara en lokal kopia med SSLK-id och grupp. Listan synkas när telefonen har nät, och inspelningen fungerar utan täckning. | Ska |
| SP-03 | SSLK-åkare ändras bara i SSLK Pass och är skrivskyddade i appen. Lokala åkare finns kvar bredvid och märks tydligt. En åkare som tagits bort i SSLK Pass arkiveras i appen, så att gamla klipp behåller namnet. | Ska |
| SP-04 | Koppla ett AlpineCam-pass till ett publicerat SSLK-pass samma dag (`GET /api/sessions`). | Bör |
| SP-05 | Knappen "Publicera i SSLK Coachen" i passet skapar en film (`POST /api/videos`) för varje YouTube-uppladdat klipp på en SSLK-åkare: länk, datum, rubrik, SSLK-pass och åkaren. Filmens id sparas på klippet så att den inte publiceras två gånger. De uppladdade klippen kan publiceras även om andra klipp i passet inte har kunnat laddas upp; resten publiceras senare. | Ska |
| SP-06 | Klipp på lokala eller okända åkare publiceras inte. De får bara sin YouTube-länk i appen. | Ska |
| SP-07 | Publiceringen köas och körs när det finns nät, på samma sätt som YouTube-synken. | Ska |
| SP-08 | Taggas ett publicerat klipp om, uppdateras filmen i SSLK Pass (`PUT /api/videos/{id}`). | Bör |
| SP-09 | Hämta kommande publicerade pass för tränarens grupper (`GET /api/sessions`) som planerade pass, redan kopplade till SSLK-passet: datum, starttid, plats och rubrik. Deltagarna är de aktiva åkarna i passets grupper. Disciplinen gissas ur rubriken. Utkast hämtas inte. | Ska |
| SP-10 | Ett hämtat pass följer ändringar i SSLK Pass tills det startas i appen. Datum och plats ändras bara i SSLK Pass. Disciplin och anteckning ändras i appen, liksom deltagarna; har tränaren ändrat dem rör synken dem inte. | Ska |
| SP-11 | Ett hämtat pass utan klipp som aldrig startats tas bort när det ställs in i SSLK Pass eller dagen har passerat. Pass med klipp tas aldrig bort av synken. Ett pass som tränaren raderar i appen hämtas inte igen. | Ska |
| SP-12 | Synken körs i bakgrunden ungefär var åttonde timme, när startsidan visas (högst en gång per kvart) och med en knapp på startsidan. | Ska |
| SP-13 | Klippets analyser publiceras tillsammans med filmen (`POST`/`PUT /api/analyses`) och visas under den för åkaren: text och stillbild med ritningarna inbrända, högst 600 kB. Analyser av klipp utan film i SSLK Pass publiceras inte. | Ska |
| SP-14 | Ändras eller raderas en publicerad analys, eller taggas klippet om, följer analysen i SSLK Pass med vid nästa publicering. Synken är enkelriktad: ändringar i SSLK Pass kan skrivas över. Raderas klippet eller passet i appen ligger film och analyser kvar i SSLK Pass. | Ska |

I SSLK Pass har en åkare exakt en grupp (U8–U16), medan en åkare i AlpineCam kan vara med i flera. En SSLK-åkare får sin SSLK-grupp i appen.

Senare kan SSLK Pass få en personlig API-nyckel för AlpineCam i stället för cookien. Den gäller längre och kan dras tillbaka, men kräver en ändring i SSLK Pass.

## Öppna frågor

Inga öppna frågor just nu.
