# Publicação do X11 Araújo Web

## Situação

O workflow `.github/workflows/deploy-web.yml` está pronto para publicar o conteúdo de `web/` pelo GitHub Pages. A primeira execução falhou porque o repositório ainda não tem um site Pages configurado. Uma tentativa de habilitar o Pages automaticamente também foi recusada pela permissão da integração (`Resource not accessible by integration`).

O workflow foi deixado sem a etapa de auto-habilitação. Um administrador do repositório precisa configurar o Pages uma vez.

## Configuração manual necessária

1. Abra o repositório `-X11-Control-Android` no GitHub.
2. Entre em **Settings → Pages**.
3. Em **Build and deployment**, selecione **GitHub Actions** como fonte.
4. Salve a configuração.
5. Depois disso, um novo push na branch `web/x11-araujo-web-prototype` executará o deploy automaticamente.

## Atenção à visibilidade

O repositório atual é privado. Segundo a documentação do GitHub, Pages está disponível em repositórios públicos no GitHub Free; repositórios privados exigem GitHub Pro, Team ou Enterprise. Mesmo quando o código-fonte fica privado, um site Pages publicado é acessível publicamente pela internet.

Não tornar o repositório inteiro público automaticamente: ele também contém o aplicativo Android e outras partes do projeto. Se a conta estiver no GitHub Free e o repositório precisar continuar privado, a alternativa é publicar somente os arquivos estáticos da pasta `web/` em um repositório público separado ou usar outro serviço de hospedagem estática.

## Estado funcional

Mesmo depois do deploy, a versão atual é experimental e somente de leitura. A publicação do site não significa que o Chrome do Galaxy S10 Plus/Android 12 suporte WebHID nem que o mouse já possa ser configurado.
