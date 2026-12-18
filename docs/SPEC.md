# AlpineCam – kravspecifikation

Senast uppdaterad 2026-12-18. Levande version: https://claude.ai/artifact/CBQfewg5Mh8BoYrUYPmosx

## Syfte och omfattning

AlpineCam är en Android-app där en tränare filmar åkare på alpin träning och varje klipp automatiskt märks med åkare och träningspass. Appen är fristående: allt lagras på telefonen och ingen molntjänst eller inloggning behövs.

Första versionen (MVP) omfattar:

- Åkarregister med grupper
- Träningspass, planerade i förväg eller startade direkt i backen
- Inspelning av video och stillbild där varje fil kopplas till åkare och pass
- En klipplista per pass med enkel uppspelning

Utanför MVP: jog/shuttle-uppspelning, export till Google Drive och delning mellan telefoner (se Senare versioner).

## Användare och användningsmiljö

Appen används av en tränare per telefon, som står vid sidan av banan och filmar åk efter åk. Miljön ställer hårda krav på gränssnittet:

- Kyla och handskar: stora knappar och fysiska volymknappar för start/stopp.
- Starkt solljus på snö: hög kontrast och få detaljer på skärmen.
- Ofta en hand fri: allt under inspelningen ska gå med en tumme.
- Dålig eller ingen täckning: appen ska fungera helt offline.
- Tidspress: åkarna kommer tätt, så att byta åkare får ta högst ett tryck.

## Begrepp och datamodell

Datamodellen har fem tabeller i en lokal databas, och databasen är den enda sanningen om vem som är på vilket klipp.

| Tabell | Innehåll | Kopplingar |
| --- | --- | --- |
| Åkare | Förnamn, efternamn, klubb, födelseår (valfritt), aktiv/arkiverad | Tillhör en eller flera grupper |
| Grupp | Namn (t.ex. U14), klubb, färg för snabb igenkänning | Har många åkare |
| Pass | Datum, plats, disciplin (SL, GS, SG, fri åkning, övrigt), anteckning, status (planerat, pågår, avslutat) | Har många deltagare och klipp |
| Deltagare | Startordning i passet | Kopplar en åkare till ett pass |
| Klipp | Typ (video/foto), starttid, längd, filens URI, åknummer, anteckning, status (spelar in, klar, saknas) | Hör till ett pass och högst en åkare |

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
| PA-07 | Lista pass, nyast först, med antal klipp och deltagare per pass. | Ska |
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
| IN-02 | Spela in video med start/stopp på skärmen och med volymknapparna. | Ska |
| IN-03 | Ta stillbild med en egen knapp, även under pågående videoinspelning om telefonen klarar det. | Ska |
| IN-04 | Efter stopp väljs nästa åkare i startordningen automatiskt. | Ska |
| IN-05 | Val “Okänd åkare” för klipp där tränaren inte hann välja. | Ska |
| IN-06 | Tagga om ett klipp till en annan åkare i efterhand. Åknumren räknas om. | Ska |
| IN-07 | Visa inspelningstid, kvarvarande lagring och batterinivå i kameravyn. | Ska |
| IN-08 | Ångra senaste klippet inom 10 sekunder efter stopp (för felstarter). | Bör |
| IN-09 | Välja upplösning och bildfrekvens i inställningar, bland de lägen telefonen stöder. Standard är 1080p i 60 bilder/s. | Ska |
| IN-10 | Zoom med nypgest och fasta zoomsteg (1x, 2x, 5x om telefonen har teleobjektiv). | Bör |
| IN-11 | Klipplista per pass, grupperad per åkare, med miniatyrbild och åknummer. | Ska |
| IN-12 | Enkel uppspelning av ett klipp med play/paus och tidslinje. | Ska |
| IN-13 | Radera klipp, ett i taget eller flera markerade. | Ska |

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
| NF-01 | Fungerar helt utan nätverk | Inga nätverksbehörigheter i MVP |
| NF-02 | Tid från tryck på start till att inspelningen faktiskt går | Under 300 ms |
| NF-03 | Tid från öppnat pass till färdig kameravy | Under 1,5 s |
| NF-04 | Inga förlorade klipp vid krasch, låg batterinivå eller inkommande samtal | Inspelningen stoppas och sparas |
| NF-05 | Varning när lagringen börjar ta slut | Under 2 GB ledigt |
| NF-06 | Tryckytor i kameravyn | Minst 56 dp |
| NF-07 | Gränssnittsspråk | Svenska, med texter i resursfiler så att engelska kan läggas till |
| NF-08 | Android-version | Android 10 (API 29) och senare |
| NF-09 | Personuppgifter | Namn och video stannar på telefonen; inget skickas någonstans |

## Teknikval

Appen byggs som en enda modul i Kotlin med Androids egna bibliotek, och inga tredjepartstjänster.

| Område | Val | Varför |
| --- | --- | --- |
| Språk och UI | Kotlin, Jetpack Compose, Material 3 | Standard för nya Android-appar |
| Kamera | CameraX (Preview, VideoCapture med Recorder, ImageCapture) | Hanterar skillnader mellan telefoner; användes i förra versionen |
| Databas | Room med Flow | Reaktiva listor och typsäkra frågor |
| Filer | MediaStore | Delad mediemapp utan extra lagringsbehörigheter från Android 10 |
| Arkitektur | En aktivitet, Navigation Compose, ViewModel + repository | Enkelt att testa; kameran hålls i en egen klass med tydligt livscykelägande |
| Beroenden | Manuell injicering via en `AppContainer` | Räcker för en modul; Hilt kan läggas till senare |
| Uppspelning | Media3 ExoPlayer | Grund för jog/shuttle i nästa version |
| Bygge | Gradle version catalog, GitHub Actions som bygger och kör enhetstester vid varje push | Samma bygge lokalt och i CI |

Volymknapparna fångas i aktiviteten och skickas som händelser till kameravyn, bara när den är öppen.

## Senare versioner

Nästa steg efter MVP är analysuppspelningen, sedan export.

| Version | Innehåll |
| --- | --- |
| 2 | Uppspelning med jog-hjul (stega bild för bild), shuttle-reglage (variabel hastighet framåt och bakåt), slow motion och loop av ett markerat avsnitt |
| 3 | Export: dela klipp via Androids delningsmeny, och export av ett helt pass till Google Drive med mappar per åkare |
| Senare | Jämförelse av två åk sida vid sida, ritverktyg i bilden, flera tränare som delar åkarregister |

## Öppna frågor

- [ ] Vilken telefon testas appen på i första hand? Den avgör vilka upplösningar, bildfrekvenser och zoomsteg som går att använda.
- [ ] Ska ljud spelas in? Vind och lift ger mest brus, men tränarens kommentarer kan vara värdefulla.
- [ ] Behövs samtycke från vårdnadshavare för att filma och lagra namn på minderåriga åkare, enligt klubbens regler?
- [ ] Räcker 1080p i 60 bilder/s som standard, eller behövs 120 bilder/s för slow motion i version 2?
- [ ] Jog/shuttle i version 2 kräver snabb stegning bakåt. Går det att spela in med tätare nyckelbilder i CameraX, eller måste klippen kodas om för analys?
- [ ] Ska tidtagning (start/mål) kopplas till klippen längre fram, t.ex. från AlpinTiming?
