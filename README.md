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
3. V Android Studiu spusť aplikaci a stiskni **Ověřit připojení**. Aplikace načte přes HTTPS veřejná nastavení Supabase Auth. Po úspěchu zobrazí „Připojení k Supabase funguje.“

Bez klíče sestavení projde a aplikace zobrazí pokyn k nastavení. [Dokumentace Supabase k API klíčům](https://supabase.com/docs/guides/api/api-keys)
