# Manhunt

Manhunt je venkovní týmová hra pro Android. Založ soukromou místnost pro kamarády, vyznač herní zónu na mapě a rozděl hráče na lovce a štvance.

<img width="542" height="1206" alt="image" src="https://github.com/user-attachments/assets/213f9085-60c8-45fe-94bf-f5851989e4c2" />

<img width="542" height="1206" alt="image" src="https://github.com/user-attachments/assets/dd740832-9a65-43cb-95f7-79e42c5b029e" />



## Stažení a instalace

**[Stáhnout Manhunt 1.12 pro Android](https://github.com/krtinecko/Manhunt/releases/download/v1.12/Manhunt-1.12-test.apk)** · [Nejnovější vydání na GitHubu](https://github.com/krtinecko/Manhunt/releases/latest)

1. Otevři odkaz na telefonu s Androidem 7.0 nebo novějším, stáhni APK a otevři ho.
2. Pokud se Android zeptá, povol instalaci aplikací z prohlížeče nebo správce souborů, ve kterém APK otevíráš.
3. Při prvním spuštění si nastav přezdívku a povol přesnou polohu a oznámení. Průvodce můžeš kdykoli otevřít znovu klepnutím na přezdívku na úvodní mapě. APK už obsahuje nastavení pro připojení k hernímu serveru.

Pro společnou hru použijte všichni stejnou verzi. Vydání obsahuje testovací APK podepsané vývojovým klíčem.

## Jak hrát

1. **Vytvoř místnost.** Tlačítko **Pozvat** otevře kód a QR pozvánku pro kamarády. Pozvánka platí dvě hodiny od vytvoření místnosti. Po startu je místnost vyhrazená hráčům, kteří se připojili před začátkem.
2. **Nakresli zónu.** Hostitel klepne na **Nakreslit zónu**, na mapě vyznačí alespoň tři body a zónu uloží. Body vymezí herní oblast a její hranice se nesmějí křížit. Uložená mapa se zobrazí nad seznamem hráčů.
3. **Rozděl role a připrav GPS.** Seznam pod mapou ukazuje lovce, štvance a stav jejich GPS. Hostitel může změnit roli každého hráče včetně sebe. Kolo potřebuje aspoň jednoho lovce a jednoho štvance. Každý hráč v lobby stiskne **Připravit GPS**.
4. **Nastav a spusť kolo.** Hostitel otevře **Nastavení kola** vedle tlačítka **Spustit kolo**. Tlačítky **+** a **−** nastaví po minutách náskok štvanců (1 až 10 minut, výchozí 1) a interval odhalení (2 až 15 minut, výchozí 5). Po skončení náskoku začne běžet první odpočet. Lovci při každém odhalení uvidí na jednu minutu pevný snímek přibližné polohy štvanců. Hostitel může odpočet zobrazit i štvancům.
5. **Potvrď chycení.** Lovec v seznamu hráčů klepne na **Chytit**, zkontroluje jméno a klepne na **Potvrdit chycení**. Tím štvance hned vyřadí z kola. Po dvou minutách mimo zónu při spolehlivém signálu je hráč vyřazen a dostane oznámení.
6. **Dejte si odvetu.** Kolo končí na pokyn hostitele nebo vyřazením posledního hráče jednoho týmu. Ve výsledcích se zobrazí výsledek, délka lovu a kdo koho chytil. Hostitel klepnutím na **Hrát znovu** vrátí hráče do místnosti se stejným kódem, zónou, náskokem a nastavením odhalení. Pro další kolo si každý znovu připraví GPS a hostitel může upravit role.

## Poloha a oznámení

Před startem aplikace používá GPS k ověření připravenosti. Souřadnice posílá až v běžícím kole. Server používá polohu ke kontrole hranic a krátce uchovává poslední přibližnou polohu štvance a snímek pro aktuální odhalení. Souřadnice ostatních hráčů poskytuje jen aktivním lovcům během odhalení. Sdílení zastavíš odchodem ze hry nebo tlačítkem v trvalém oznámení Androidu.

Po konci náskoku dostanou všichni aktivní hráči krátké vibrační upozornění. Při odhalení přijde další vibrační upozornění lovcům. Vibrace se řídí nastavením oznámení **Začátek lovu** a **Odhalení štvanců** v Androidu. Podklady mapy poskytuje OpenStreetMap. [OpenStreetMap](https://www.openstreetmap.org/copyright)

## Vývoj ve Windows

Aplikace používá Kotlin, Jetpack Compose, Android SDK a Supabase. Historie změn databáze je ve složce `supabase/migrations`.

1. Otevři složku `Manhunt` v Android Studiu a nainstaluj Android SDK pro API 37 ve **Tools → SDK Manager**. Pro Gradle použij JDK 25. Můžeš vybrat složku `jbr` z instalace Android Studia, pokud obsahuje JDK 25.
2. Do místního souboru `local.properties` přidej `SUPABASE_PUBLISHABLE_KEY=sb_publishable_…` s veřejným klíčem z [projektu Manhunt v Supabase](https://supabase.com/dashboard/project/splncbwnkspdnlxwlokd). Soubor je vynechaný z Gitu. Klíče `service_role` a `sb_secret_…` patří na server.
3. Spusť aplikaci tlačítkem **Run** v emulátoru nebo na telefonu s povoleným laděním USB. Pokud po změně Gradlu tlačítko zešedne, spusť **Sync Project with Gradle Files** zkratkou **Ctrl+Shift+O** a počkej na dokončení synchronizace.

V kořeni projektu tímto příkazem spustíš sestavení, jednotkové testy a Android Lint.

```powershell
.\verify-android.bat
```

Skript hledá JDK ve výchozí instalaci Android Studia. Pokud máš Studio jinde, nastav `JAVA_HOME` na jeho složku `jbr` nebo samostatné JDK 25. Sestavené ladicí APK najdeš v `app/build/outputs/apk/debug/app-debug.apk`.

## Zpětná vazba od hráčů

Tlačítko **Zpětná vazba** na úvodní obrazovce odešle zprávu správci Manhuntu. Správce najde zprávy, verze aplikace a časy přijetí v tabulce `player_feedback`. [Otevřít Table Editor v Supabase](https://supabase.com/dashboard/project/splncbwnkspdnlxwlokd/editor?schema=public)
