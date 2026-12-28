# X11 Araújo Web — compatibilidade e plano de transporte

## Estado desta etapa — 0.3.0 — prévia expandida, leitura experimental

O projeto começou a migrar o comportamento do aplicativo Android existente para a Web. A interface ainda não tem paridade visual/funcional completa e não está pronta para gravação.

Arquivos:
- `protocol.js`: builders/validadores locais para DPI, polling, iluminação e mapeamento de botões; decodificadores de DPI, polling e iluminação com verificação de checksum.
- A interface inclui prévias de estágio DPI ativo, Angle Snap, Ripple Control, efeitos RGB, cor, brilho, velocidade, debounce, temporizadores e cinco botões configuráveis. Essas prévias não são aplicadas ao hardware.
- `hid-transport.js`: transporte WebHID experimental, somente leitura.
- `app.js`: seleção do receptor, confirmação passiva, apresentação de leituras validadas e preenchimento dos controles com os valores que realmente foram lidos (somente para relatórios válidos).
- `index.html`: carrega os módulos na ordem necessária.

## Fluxo de leitura implementado

1. Exige contexto HTTPS e disponibilidade de `navigator.hid`.
2. Solicita seleção explícita do receptor 2.4 GHz com VID/PID `1D57:FA60`.
3. Confere se a coleção HID expõe os relatórios de entrada/feature esperados.
4. Abre o dispositivo pelo WebHID e aguarda um evento de entrada com report ID `0x03` e byte de modelo `0x55`. O usuário deve mover/acordar o mouse.
5. Somente após essa identificação passiva, tenta ler firmware, polling, iluminação e DPI via handshake de feature report `0xA0`.
6. Valida cabeçalhos, tamanhos e checksums antes de apresentar os valores e preencher os controles correspondentes. Relatórios ausentes ou inválidos não substituem os valores exibidos.
7. Não envia relatórios de configuração `0x04`, `0x05`, `0x06` ou `0x08`.

O comportamento do handshake foi portado da implementação Android `X11UsbController.kt`, adaptando o transporte ao contrato WebHID, no qual o report ID é passado separadamente e os dados retornados não incluem esse byte. Ainda precisa ser verificado em hardware/browser reais.

## Identificadores de hardware conhecidos

- VID: `0x1D57`
- PID do receptor 2.4 GHz: `0xFA60`
- PID da conexão USB com fio: `0xFA55`
- A implementação Android usa a interface HID 2.
- A identificação de modelo usa evento passivo `03 55 ...`.

A seleção por VID/PID, sozinha, não confirma o modelo. Esta versão experimental limita a leitura ao receptor 2.4 GHz; o caminho com fio não está habilitado.

## Limite importante no Android

O navegador precisa expor uma API capaz de conversar com HID. WebHID é suportado em Chromium para computador; a disponibilidade em Android depende de versão do Chrome e do sistema operacional. Não presumir compatibilidade só porque a página abre.

O Galaxy S10 Plus do projeto está em Android 12. A página pode abrir nele, mas o Chrome pode não expor WebHID. Samsung DeX não adiciona APIs de hardware ao navegador. O Poco X6 também precisa passar pela detecção real de `navigator.hid`.

WebUSB não é um substituto garantido: o dispositivo aparece como HID e o sistema pode manter a interface reivindicada pelo driver de mouse. Não tentar contornar proteções do navegador nem destacar a interface do driver.

## Paridade a migrar do Android

- [x] Base de leitura HID experimental e validação de dados lidos.
- [x] Decodificação de DPI, polling e iluminação no JavaScript.
- [x] Prévia dos controles de DPI, estágio ativo, Angle Snap e Ripple Control (sem gravação).
- [x] Prévia dos modos RGB, cor, brilho, velocidade, debounce e temporizadores (sem gravação).
- [x] Prévia do mapeamento dos cinco botões (sem gravação).
- [x] Controles de DPI, polling e iluminação recebem os valores dos relatórios que passaram na validação.
- [x] Indicador visual de bateria preparado para eventos passivos; leitura física ainda não verificada no navegador.
- [ ] Testar o handshake e as leituras em receptor físico.
- [ ] Implementar gravação somente após confirmação do transporte, ACK e releitura idêntica.
- [ ] Verificar deploy HTTPS e compatibilidade em cada aparelho antes de anunciar o site como funcional.

## Política de segurança

Nenhuma escrita está habilitada nesta versão. Não liberar gravações com base apenas em VID/PID ou seleção do dispositivo. Não apresentar valores de prévia como valores reais do mouse. Não anunciar o site como configurador concluído até passar por testes reais de leitura e gravação com ACK/releitura.


### Precisão de DPI em valores altos

O codificador original do X11 representa a faixa acima de 20.000 DPI por um código compacto e aproximado. Por isso, alguns valores válidos de entrada podem ser decodificados para o passo representável mais próximo. A prévia agora avisa quando isso acontece; os valores só poderão ser confirmados no dispositivo após leitura física validada.
