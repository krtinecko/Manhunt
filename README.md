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
3. V Android Studiu spusť aplikaci a stiskni **Vytvořit místnost**. Druhý hráč může v **Připojit se kódem** vložit kód nebo naskenovat pozvánku. Každý hráč může před vstupem nastavit vlastní přezdívku.

Bez klíče sestavení projde a aplikace zobrazí pokyn k nastavení. [Dokumentace Supabase k API klíčům](https://supabase.com/docs/guides/api/api-keys)

Pozvánka platí dvě hodiny od vytvoření místnosti. Po zahájení kola se mohou vrátit jen hráči, kteří už v místnosti byli. Kód databázových funkcí je v `supabase/migrations`.

## První kolo

1. Hostitel vybere na mapě střed, nastaví poloměr a stiskne **Uložit zónu**. Mapa používá podklady OpenStreetMap.
2. Jakmile jsou v lobby aspoň dva hráči, hostitel stiskne **Spustit kolo**. Hostitel hraje za lovce, ostatní za uprchlíky. Kolo trvá nejvýše 15 minut. Chycení potvrzuje chycený hráč.
3. **Sdílet herní polohu** funguje pouze po souhlasu hráče během kola. Polohu zaokrouhluje server přibližně na 100 metrů. Tým ji vidí průběžně, soupeři jen během krátkého odhalení. Sdílení lze zastavit v aplikaci nebo v průběžném oznámení Androidu.

Supabase drží nejvýše jeden bod na hráče. Po výpadku se bod přestane zobrazovat po 22 sekundách a pravidelný úklid ho smaže. Oznámení o začátku a konci kola vznikají místně, když lobby zjistí změnu stavu. Během sdílení poloha funguje i se zhasnutou obrazovkou a telefon může upozornit na opuštění zóny nebo konec kola. Android vyžaduje pro sdílení povolená oznámení.
