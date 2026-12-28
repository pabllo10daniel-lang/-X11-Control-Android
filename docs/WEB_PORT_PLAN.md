# X11 Araújo — plano de migração Android para Web

## Objetivo do produto

A versão Web é o destino principal: abrir um endereço HTTPS, sem instalar APK, e usar a interface/configurações do X11 Araújo já existente. Não criar um configurador paralelo nem descartar o aplicativo Android como fonte de comportamento e protocolo.

## Fonte de verdade existente

O aplicativo Android em `app/src/main/java/com/pabllo/x11control/` contém:
- `MainActivity.kt`: fluxo de conexão/permissão USB, estado da tela, leitura pontual de bateria e ações da interface.
- `X11Protocol.kt`: codificação/decodificação de relatórios DPI, iluminação, polling e mapeamento de botões.
- `X11UsbController.kt`: inspeção do receptor, leitura de feature reports, confirmação de modelo, envio, ACK e releitura.
- Testes em `app/src/test/java/com/pabllo/x11control/`.

A interface Web atual em `web/` é uma prévia independente. `protocol.js` só monta e valida alguns relatórios localmente; `app.js` não abre o dispositivo nem envia configurações. Portanto, não é ainda uma migração funcional do app.

## Inventário para manter paridade

| Recurso Android | Comportamento a portar para Web |
|---|---|
| Identificação/conexão | Seleção explícita do receptor 2.4 GHz ou mouse com fio; exibir VID/PID e coleções HID sem assumir que isso confirma o modelo |
| Leitura inicial | Ler versão/identificação e relatórios suportados; mostrar cada leitura como confirmada ou indisponível |
| DPI | Seis estágios, estágio ativo, Angle Snap, Ripple Control e cores dos estágios |
| Polling rate | 125, 250, 500 e 1000 Hz |
| Iluminação | Modo, RGB, velocidade, brilho e debounce |
| Botões | Mapeamento dos cinco botões e ações já suportadas pelo protocolo |
| Bateria | Leitura pontual quando o receptor gerar evento compatível; não simular valor |
| Diagnóstico | Mensagens técnicas legíveis, status da interface e resultado de ACK/releitura |

## Arquitetura de migração

1. Tratar o código Kotlin e os testes Android como referência de comportamento.
2. Extrair/portar primeiro as funções puras do protocolo para JavaScript e criar vetores de teste equivalentes aos testes Kotlin.
3. Recriar a interface Web com os mesmos controles e estados do dashboard Android; não apresentar prévias como configurações aplicadas.
4. Implementar um adaptador de transporte HID do navegador separado da interface e do protocolo.
5. Implementar leitura passiva e validação da identificação antes de habilitar qualquer gravação.
6. Só habilitar gravação após leitura válida, ACK positivo e releitura coincidente.
7. Fazer deploy HTTPS e testar em cada plataforma real antes de divulgar o endereço como configurador funcional.

## Limitação de plataforma que afeta o requisito sem APK

WebHID não é uma API disponível de forma universal em navegadores Android. O Galaxy S10 Plus do projeto está em Android 12; não se pode prometer que Chrome/DeX nesse aparelho exponha HID ao site. Samsung DeX não adiciona APIs de hardware ao navegador.

Assim, a interface Web pode ser aberta no S10 Plus, mas controle direto do mouse sem instalação depende de o navegador e o sistema oferecerem uma API USB/HID utilizável. Se não oferecerem, um site sozinho não consegue contornar essa restrição. A decisão de produto continua sendo Web-first e sem exigir APK; a compatibilidade real precisa ser demonstrada, não presumida.

## Segurança e estado atual

- Nenhum comando de escrita deve ser enviado durante descoberta de dispositivo ou diagnóstico inicial.
- VID/PID ou seleção pelo usuário, isoladamente, não confirmam o modelo X11.
- Não usar `claimInterface`/operações equivalentes de modo a interromper o driver de mouse sem uma justificativa validada.
- A prévia atual não controla DPI, iluminação, polling ou botões.
- O site só pode ser anunciado como pronto depois de deploy verificado e testes reais de leitura e gravação com ACK/releitura.
