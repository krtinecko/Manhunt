# Manhunt

Manhunt je venkovní týmová hra pro Android. Založ soukromou místnost pro kamarády, vyznač herní zónu na mapě a rozděl hráče na lovce a štvance.

<img width="542" height="1206" alt="image" src="https://github.com/user-attachments/assets/5d8602db-719d-4798-a7c0-519bb365ee78" />
<img width="542" height="1206" alt="image" src="https://github.com/user-attachments/assets/87ada168-ad5b-498c-8cf5-6130b89979eb" />


## Stažení a instalace

**[Stáhnout Manhunt 1.4 pro Android](https://github.com/krtinecko/Manhunt/releases/download/v1.4/Manhunt-1.4-test.apk)** · [Poznámky k vydání](https://github.com/krtinecko/Manhunt/releases/tag/v1.4)

1. Otevři odkaz na telefonu s Androidem 7.0 nebo novějším, stáhni APK a otevři ho.
2. Pokud se Android zeptá, povol instalaci aplikací z prohlížeče nebo správce souborů, ve kterém APK otevíráš.
3. Při prvním spuštění si nastav přezdívku a povol přesnou polohu a oznámení. APK už obsahuje nastavení pro připojení k hernímu serveru.

Pro společnou hru použijte všichni stejnou verzi. Vydání obsahuje testovací APK podepsané vývojovým klíčem.

## Jak hrát

1. **Vytvoř místnost.** Kamarádi se připojí kódem nebo naskenují QR pozvánku. Pozvánka platí dvě hodiny od vytvoření místnosti. Po startu je místnost vyhrazená hráčům, kteří se připojili před začátkem.
2. **Nakresli zónu.** Hostitel v lobby klepne na mapu alespoň třikrát. Body tvoří vyplněnou oblast a její hranice se nesmějí křížit.
3. **Rozděl role a připravte GPS.** Hostitel může zvolit roli u každého hráče včetně sebe. Kolo potřebuje aspoň jednoho lovce a jednoho štvance. Každý hráč v lobby stiskne **Připravit GPS**.
4. **Sleduj odhalení.** Od verze 1.6 vidí po spuštění všichni 30 sekund do začátku lovu. Lovci pak sledují odpočet do dalšího odhalení a do konce jeho minutového okna. Hostitel může tyto odpočty zapnout i štvancům. Při odhalení dostanou lovci upozornění se dvěma krátkými vibracemi a na mapě uvidí pevný snímek poslední dostupné přibližné polohy štvanců. Výchozí interval je pět minut a hostitel ho může nastavit na 2 až 15 minut. Štvanci na mapě vidí vlastní polohu a herní zónu.
5. **Potvrďte chycení.** Od verze 1.9 lovec vybere v seznamu štvance a klepne na **Nahlásit chycení**. Štvanec má minutu na potvrzení nebo odmítnutí. Vyřadí se až po potvrzení. Po dvou minutách mimo zónu při spolehlivém signálu je hráč vyřazen a dostane oznámení.
6. **Dejte si odvetu.** Kolo končí na pokyn hostitele nebo vyřazením posledního hráče jednoho týmu. Ve výsledcích se zobrazí vítěz, délka lovu a kdo koho chytil. Tlačítko **Hrát znovu** vrátí hráče do stejné místnosti se stejnou zónou a nastavením. Pro další kolo si každý znovu připraví GPS a hostitel může upravit role.

## Poloha a oznámení

Před startem aplikace používá GPS k ověření připravenosti. Souřadnice posílá až v běžícím kole. Server používá polohu ke kontrole hranic a krátce uchovává poslední přibližnou polohu štvance a snímek pro aktuální odhalení. Souřadnice ostatních hráčů poskytuje jen aktivním lovcům během odhalení. Sdílení zastavíš odchodem ze hry nebo tlačítkem v trvalém oznámení Androidu.

Po konci 30sekundového náskoku dostanou všichni aktivní hráči krátkou vibraci. Vibrace se řídí nastavením oznámení **Začátek lovu** a **Odhalení štvanců** v Androidu. Mapa používá podklady [OpenStreetMap](https://www.openstreetmap.org/copyright).

## Vývoj ve Windows

Aplikace používá Kotlin, Jetpack Compose, Android SDK a Supabase. Historie změn databáze je ve složce `supabase/migrations`.

1. Otevři složku `Manhunt` v Android Studiu a nainstaluj Android SDK pro API 37 ve **Tools → SDK Manager**. Pro Gradle použij JDK 25. Můžeš vybrat složku `jbr` z instalace Android Studia, pokud obsahuje JDK 25.
2. Do místního souboru `local.properties` přidej `SUPABASE_PUBLISHABLE_KEY=sb_publishable_…` s veřejným klíčem z [projektu Manhunt v Supabase](https://supabase.com/dashboard/project/splncbwnkspdnlxwlokd). Soubor je vynechaný z Gitu. Klíče `service_role` a `sb_secret_…` patří na server.
3. Spusť aplikaci tlačítkem **Run** v emulátoru nebo na telefonu s povoleným laděním USB.

V kořeni projektu spusť sestavení, jednotkové testy a Android Lint příkazem:

```powershell
.\verify-android.bat
```

Skript hledá JDK ve výchozí instalaci Android Studia. Pokud máš Studio jinde, nastav `JAVA_HOME` na jeho složku `jbr` nebo samostatné JDK 25. Sestavené ladicí APK najdeš v `app/build/outputs/apk/debug/app-debug.apk`.

## Zpětná vazba od hráčů

Od verze 1.5 odešle tlačítko **Zpětná vazba** zprávu přímo do Supabase. Pro čtení otevři [tabulku player_feedback v administraci Manhuntu](https://supabase.com/dashboard/project/splncbwnkspdnlxwlokd/editor?schema=public). V **Table Editoru** vyber `player_feedback`. Každý řádek obsahuje zprávu, verzi aplikace a čas přijetí. Z aplikace je možné zprávy pouze odesílat.
