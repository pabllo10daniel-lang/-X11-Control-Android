# X11 Control Android

Aplicativo Android nativo em Kotlin para investigar e, quando o protocolo permitir, configurar o mouse Attack Shark X11 usando o receptor USB 2.4 GHz conectado por OTG.

## Estado atual

- [x] Estrutura inicial do projeto Android
- [x] Tela inicial em Jetpack Compose
- [x] Detecção e listagem de dispositivos USB conectados
- [ ] Identificar o VID/PID e interfaces do receptor X11
- [ ] Validar comunicação USB e protocolo do dispositivo
- [ ] Implementar leitura e gravação de DPI
- [ ] Implementar polling rate e demais configurações suportadas
- [ ] Gerar e testar APK no Galaxy S10 Plus

## Importante

A presença de um dispositivo USB não comprova, por si só, que os comandos proprietários do mouse foram identificados. Os controles de configuração só serão implementados depois de validar os comandos corretos, para evitar enviar dados incorretos ao receptor.

## Requisitos de teste

- Android com suporte a USB Host
- Adaptador USB OTG
- Receptor 2.4 GHz do Attack Shark X11
