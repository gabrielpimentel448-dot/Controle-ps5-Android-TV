# GameUniverse Controle • V9 Pro DualSense (Android TV & Celular)

Versão corrigida e pronta para compilar APK no **GitHub Actions** e no **Android Studio / Termux**.

## O que foi corrigido nesta versão
- **Erro crítico de compilação corrigido:** removida a referência quebrada a `EmbeddedGamepadServer.getLocalIpAddress()` em `TvReceiverActivity.kt`, substituída por leitura nativa de IP Wi-Fi (`WifiManager` + `NetworkInterface`).
- **`AndroidManifest.xml` limpo:** removido `android:keepScreenOn="true"` inválido das tags `<activity>` e movido para os layouts (`activity_main.xml` / `activity_tv_receiver.xml`) + `FLAG_KEEP_SCREEN_ON` no Kotlin.
- **Ícones adaptativos e banner Android TV:** adicionados ícones `mipmap-anydpi-v26` + PNGs em todas as densidades (`mdpi` a `xxxhdpi`) e banner oficial 320×180 (`drawable-xhdpi/tv_banner.png`).
- **Assinatura de Release opcional:** `app/build.gradle` e `.github/workflows/build-apk.yml` agora suportam `assembleRelease` automático se você cadastrar os Secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` e `KEY_PASSWORD` no GitHub.
- **Padronização V9 Pro:** `settings.gradle`, `strings.xml`, `activity_tv_receiver.xml` e nome do APK no workflow atualizados para **V9 Pro**.

## Como subir para o GitHub (Termux)
```bash
unzip GameUniverse_Controle_V9_Pro_Fixed.zip -d gameuniverse-controle
cd gameuniverse-controle
chmod +x push_to_github.sh
./push_to_github.sh https://github.com/gabrielpimentel448-dot/Controle-ps5-Android-TV
```

Depois de enviar, abra a aba **Actions** no GitHub e baixe o artifact **`GameUniverse-Controle-V9-Pro-Android11-APK`**.

## Gradle Wrapper (opcional para build local)
O arquivo `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.2) já está incluído. Para gerar o script `gradlew` localmente (no PC/Android Studio), basta rodar `gradle wrapper` na pasta do projeto. No GitHub Actions isso não é necessário porque o workflow usa `gradle/actions/setup-gradle@v3`.
