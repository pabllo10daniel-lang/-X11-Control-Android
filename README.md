# X11 Control Android

Aplicativo Android nativo em Kotlin para o Attack Shark X11, usando o receptor 2.4 GHz por USB OTG.

## Estado do projeto

- [x] Estrutura Android nativa com Jetpack Compose
- [x] Pipeline GitHub Actions para compilar e publicar o APK como artefato
- [x] Primeira compilação debug concluída com sucesso (versão 0.1.0)
- [x] Detecção do VID/PID conhecido do receptor (1D57:FA60) e conexão por cabo (1D57:FA55)
- [x] Solicitação de permissão USB ao Android
- [x] Identificação do X11 pelo model ID 0x55 e leitura inicial dos relatórios HID
- [x] Construir relatórios HID para DPI, polling, iluminação/debounce e mapa de botões
- [x] Interface inicial para aplicar polling, seis DPI padrão e três modos de iluminação
- [x] Gravação com releitura de confirmação para DPI, polling e iluminação
- [ ] Validar a leitura e gravação em um Galaxy S10 Plus com o receptor físico
- [ ] Adicionar edição individual dos seis estágios de DPI
- [ ] Implementar interface e gravação do mapa de botões com confirmação ACK do receptor
- [ ] Adicionar perfis locais e backup/restauração
- [ ] Implementar leitura contínua de bateria/estado de carregamento
- [ ] Completar interface para debounce, Angle Snap e Ripple Control
- [ ] Testar o APK final em hardware real

## Recursos planejados

- Seis estágios de DPI (50 a 22.000 DPI, dentro dos limites do firmware)
- Polling rate: 125 / 250 / 500 / 1000 Hz
- Remapeamento dos cinco botões configuráveis
- Iluminação e efeitos suportados pelo X11
- Bateria e estado de carregamento, quando o receptor enviar o evento
- Debounce, Angle Snap e Ripple Control
- Perfis locais (o X11 não mantém perfis múltiplos no próprio mouse)
- Macros: não incluídas; a implementação de referência consultada também não oferece macros prontas para o X11

## Protocolo e segurança

A identificação usa o VID/PID 1D57:FA60 e o model ID 0x55. A versão atual realiza leitura de identificação/configurações e envia comandos para DPI, polling e iluminação. A releitura do relatório é usada como verificação inicial, mas ainda não substitui a confirmação por ACK do receptor nem o teste físico. Não envia firmware, comandos DFU nem o comando desconhecido de re-sincronização descrito na documentação do protocolo.

A implementação do protocolo está sendo feita a partir da documentação pública do projeto [vasfvitor/attackshark-x11](https://github.com/vasfvitor/attackshark-x11), que descreve relatórios HID, tamanhos, checksum e códigos de polling. O projeto de referência declara licença MIT. Este repositório contém uma implementação Android própria, ainda sujeita a validação no hardware do usuário.

## Compilar

O GitHub Actions executa `:app:assembleDebug` a cada push na branch `main`. O APK fica disponível em **Actions → Android APK → Artifacts** após uma execução bem-sucedida.

## Requisitos de teste

- Samsung Galaxy S10 Plus com Android e USB Host
- Adaptador USB OTG
- Receptor 2.4 GHz do Attack Shark X11
