# X11 Araújo Web — compatibilidade e plano de transporte

## Estado atual

A branch `web/x11-araujo-web-prototype` contém a interface inicial e a detecção de capacidades do navegador. A interface é uma prévia: os campos de DPI, polling e iluminação ainda não gravam no mouse.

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

## Próximas etapas

1. Executar detecção de `isSecureContext` e `navigator.hid` no navegador real.
2. Em navegador compatível, pedir seleção explícita do VID/PID e inspecionar coleções/IDs de relatório sem abrir a interface nem enviar comandos.
3. Comparar os descritores observados com a documentação pública do protocolo e com `X11Protocol.kt`.
4. Portar o protocolo para JavaScript com testes unitários de checksum, codificação/decodificação e tamanhos de relatório.
5. Implementar leitura segura primeiro; só habilitar gravação após confirmação de modelo, ACK e releitura.
6. Manter o APK como caminho de controle no Android enquanto o navegador do aparelho não oferecer transporte HID compatível.

## Segurança

A prévia web não envia relatórios HID, não altera DPI, não muda iluminação e não grava configurações. A seleção de um dispositivo USB/HID não é tratada como identificação confirmada.
