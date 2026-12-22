# GameUniverse Controle • V9 Pro DualSense (Compatível com App TV Games)

- **Servidor próprio removido** (`EmbeddedGamepadServer` / `EmbeddedServerService` removidos).
- **Pareamento Wi-Fi na mesma rede IP** com o aplicativo **PS5 Philco 40" TV Games** via `TvPairingClient.kt` (`ws://<IP>:5000/ws/pair`, número da TV `TV-40`, código `XXX-XXX`, CRC-8 `0x07` e leitura de link `ps5pair://`).
- **Novo design PlayStation Blue Wave** nas Configurações com aba dedicada **Pareamento TV Wi-Fi** (busca automática na sub-rede Wi-Fi + pareamento por código + envio real de todos os botões, analógicos e gatilhos L2/R2).
- **Compatível com Termux e GitHub Actions** (`.github/workflows/build-apk.yml` gera o APK automaticamente ao enviar para o repositório).

## Subir para o GitHub pelo Termux
```bash
unzip GameUniverse_Controle_V9_TVPair_Termux_GitHub.zip -d gameuniverse-controle
cd gameuniverse-controle
./push_to_github.sh https://github.com/gabrielpimentel448-dot/Controle-ps5-Android-TV
```
