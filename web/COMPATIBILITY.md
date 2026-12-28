# X11 Araújo Web — compatibilidade e plano de transporte

## Estado atual

A branch `web/x11-araujo-web-prototype` contém a interface inicial e a detecção de capacidades do navegador. A interface continua sendo uma prévia, mas agora contém um módulo puro `protocol.js` que monta relatórios DPI (0x04), polling (0x06) e iluminação (0x05), calcula os checksums e valida os tamanhos/cabeçalhos. Testes internos executam ao abrir a página. Esses relatórios são apenas gerados localmente: não são enviados ao mouse.

## Identificadores conhecidos no projeto Android

- VID: `0x1D57`
- PID do receptor 2.4 GHz: `0xFA60`
- PID da conexão USB com fio: `0xFA55`
- A implementação Android procura a interface HID 2.
- A confirmação de modelo e os relatórios de configuração são específicos do protocolo X11.

Esses dados vêm da implementação Kotlin existente neste repositório. Selecionar um dispositivo por VID/PID não basta para provar que ele é um Attack Shark X11.

## Limite importante no Android

O navegador precisa expor uma API capaz de conversar com HID. WebHID é suportado em Chromium para computador; a disponibilidade em Android depende de versões recentes do Chrome e de suporte do próprio sistema operacional. O plano atual do Chromium associa a chegada ao Android ao Android 17 (API 37) e Chrome 158. Aparelhos em Android 12 ou Android 16 não devem ser presumidos compatíveis.

O Galaxy S10 Plus usado no projeto está em Android 12. Portanto, a interface web pode abrir nele, mas não há base técnica para prometer controle direto do X11 pelo Chrome nesse aparelho. O Poco X6 também precisa passar pela detecção real de `navigator.hid`; não se deve inferir compatibilidade apenas por ser um Android mais novo.

WebUSB não é um substituto garantido: o dispositivo aparece como HID e o sistema pode manter a interface reivindicada pelo driver de mouse. Não se deve tentar contornar proteções do navegador nem destacar a interface do driver.

## Progresso do protocolo Web\n\n- [x] Tabela de códigos do sensor e conversão DPI copiada da implementação de referência sob licença MIT.\n- [x] Montagem do relatório DPI de 56 bytes, com seis estágios ativos, duas posições ocultas desativadas e checksum.\n- [x] Montagem do relatório polling de 9 bytes.\n- [x] Montagem do relatório iluminação de 15 bytes.\n- [x] Validação local de cabeçalho, tamanho e checksum; testes básicos no carregamento da página.\n- [ ] Confirmar no navegador os descritores e coleções reais do receptor.\n- [ ] Implementar leitura de feature reports e validar handshake/ACK no navegador compatível.\n- [ ] Somente então implementar gravação com confirmação e releitura.\n\nA implementação de referência pública descreve o protocolo e está licenciada sob MIT; o port Web foi escrito para este projeto, sem copiar a aplicação oficial.\n\n## Próximas etapas

1. Executar detecção de `isSecureContext` e `navigator.hid` no navegador real.
2. Em navegador compatível, pedir seleção explícita do VID/PID e inspecionar coleções/IDs de relatório sem abrir a interface nem enviar comandos.
3. Comparar os descritores observados com a documentação pública do protocolo e com `X11Protocol.kt`.
4. Portar o protocolo para JavaScript com testes unitários de checksum, codificação/decodificação e tamanhos de relatório.
5. Implementar leitura segura primeiro; só habilitar gravação após confirmação de modelo, ACK e releitura.
6. Não tratar o APK como requisito do produto. Se o navegador do aparelho não oferecer transporte HID compatível, registrar essa limitação e investigar uma solução Web compatível antes de anunciar suporte nesse aparelho.

## Segurança

A prévia web não envia relatórios HID, não altera DPI, não muda iluminação e não grava configurações. A seleção de um dispositivo USB/HID não é tratada como identificação confirmada.
