# Manhunt

Manhunt je připravovaná venkovní multiplayerová hra pro Android. Hráči se rozdělí na lovce a uprchlíky, připojí se do soukromé místnosti a mohou během hry dobrovolně sdílet polohu. Projekt zatím obsahuje výchozí obrazovku v Kotlinu a Jetpack Compose.

## První spuštění na Windows

1. V Android Studiu otevři složku `Manhunt` a počkej na synchronizaci Gradlu. Pro sestavení projekt používá JDK 25. Pokud se synchronizace zastaví kvůli Javě, vyber v **Settings → Build, Execution, Deployment → Build Tools → Gradle** JDK 25, například `jbr` z instalace Android Studia.
2. V **Tools → SDK Manager** ověř, že máš nainstalovaný Android SDK pro API 37. Android Studio zapisuje cestu k SDK do místního souboru `local.properties`, který je vynechaný z Gitu.
3. V **Device Manageru** vyber emulátor, například **Medium Phone API 37**, a klikni na **Run ▶**. Můžeš také vybrat připojený telefon s povoleným laděním USB.

## Ověření před commitem

V PowerShellu v kořenové složce spusť:

```powershell
.\verify-android.bat
```

Příkaz sestaví ladicí APK, spustí jednotkové testy a zkontroluje projekt pomocí Android Lintu. Emulátor k tomu nepotřebuješ. Při prvním spuštění si Gradle může stáhnout závislosti. APK najdeš v `app/build/outputs/apk/debug/app-debug.apk`.

Skript používá JDK z Android Studia ve výchozí instalační složce Windows. Pokud máš Android Studio jinde, nastav pro aktuální PowerShell `JAVA_HOME` na jeho složku `jbr` nebo na samostatné JDK 25.

## Supabase

Android se připojuje k [vývojovému projektu Manhunt v Supabase](https://supabase.com/dashboard/project/splncbwnkspdnlxwlokd) v regionu Frankfurt (`eu-central-1`).

1. V Supabase otevři **Connect** a zkopíruj veřejný klíč s předponou `sb_publishable_`.
2. Do `local.properties` v kořeni projektu přidej řádek `SUPABASE_PUBLISHABLE_KEY=sb_publishable_…` a nahraď ukázkovou hodnotu zkopírovaným klíčem. Klíč `service_role` a klíče začínající `sb_secret_` patří pouze na server.
3. V Android Studiu spusť aplikaci a projdi průvodce. Na úvodní mapě stiskni **Vytvořit místnost**. Druhý hráč se připojí kódem nebo naskenuje QR pozvánku. Pro společnou hru použijte stejnou verzi APK.

Bez klíče sestavení projde a aplikace zobrazí pokyn k nastavení. [Dokumentace Supabase k API klíčům](https://supabase.com/docs/guides/api/api-keys)

Pozvánka platí dvě hodiny od vytvoření místnosti. Po zahájení kola se mohou vrátit jen hráči, kteří už v místnosti byli. Kód databázových funkcí je v `supabase/migrations`.

## První kolo

1. Hostitel v lobby otevře **Nakreslit zónu** a klepne na mapu alespoň třikrát. Body vymezí vyplněnou oblast. Hranice se nesmějí křížit. Mapa používá podklady OpenStreetMap.
2. Kolo může začít, jakmile se připojí aspoň dva hráči a všichni stisknou **Připravit GPS**. Aplikace vyžaduje přesnou polohu a povolená oznámení. V lobby potvrzuje připravený signál bez odeslání souřadnic.
3. Hostitel v seznamu přiřadí každému hráči roli. Kolo potřebuje aspoň jednoho lovce a jednoho štvance. Každých pět minut dostanou lovci vibrační upozornění a na mapě po dobu jedné minuty uvidí pevný snímek poslední přibližné polohy štvanců z okamžiku odhalení. Hostitel může nastavit interval mezi dvěma a patnácti minutami. Štvanci polohu lovců nevidí.
4. Chycení bez kontaktu potvrzuje chycený hráč. Dvě minuty nepřetržitých spolehlivých měření mimo zónu vedou k vyřazení a oznámení pro vyřazeného hráče. Kolo nemá časový limit. Skončí ukončením hostitelem nebo vyřazením lovce či posledního štvance.

Sdílení v průběhu hry lze zastavit odchodem ze hry v aplikaci nebo v trvalém oznámení Androidu. Server krátce drží poslední přibližný bod štvance a snímek pro aktuální odhalení. Po výpadku se starý bod nepoužije k dalšímu odhalení a pravidelný úklid ho odstraní. Aplikace upozorňuje na konec kola, když má otevřené lobby nebo běží herní služba.
