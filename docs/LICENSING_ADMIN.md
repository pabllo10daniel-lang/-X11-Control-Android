# Administração de licenças X11 Araújo

As rotinas administrativas ficam no schema privado `private`. Elas não alteram o endpoint público de ativação/validação usado pelo aplicativo.

## Segurança

- As tabelas de licenças continuam privadas.
- As funções administrativas não podem ser executadas por `anon` nem `authenticated`.
- A execução foi concedida somente a `service_role`; no momento, a administração manual deve ser feita pelo SQL Editor autenticado como administrador do projeto.
- Nunca coloque a chave `service_role` no APK, em código Android ou em repositório.
- A chave em texto puro aparece somente uma vez, no momento da criação. Guarde-a em local seguro.

## Criar uma licença

No SQL Editor do Supabase:

```sql
select private.admin_create_x11_license('Cliente ou finalidade', 'Observações opcionais');
```

Copie o campo `license_key` retornado e entregue ao usuário. O banco armazena apenas o hash SHA-256.

## Consultar licenças

```sql
select id, label, status, created_at, revoked_at, notes
from private.license_keys
order by created_at desc;
```

Para ver se uma licença está vinculada a um aparelho, sem expor o identificador completo:

```sql
select k.id, k.label, k.status, a.activated_at, a.last_seen_at,
       left(a.device_hash, 8) as device_reference
from private.license_keys k
left join private.license_activations a on a.license_id = k.id
order by k.created_at desc;
```

## Bloquear uma licença

```sql
select private.admin_revoke_x11_license('UUID-DA-LICENCA');
```

## Reativar uma licença bloqueada

```sql
select private.admin_reactivate_x11_license('UUID-DA-LICENCA');
```

## Liberar a ativação para outro aparelho

Isso remove somente o vínculo do aparelho. Não reativa uma licença que esteja revogada.

```sql
select private.admin_reset_x11_activation('UUID-DA-LICENCA');
```

Todas as ações administrativas geram eventos de auditoria em `private.license_events`.


## API administrativa protegida (preparação do painel)

Também existe a Edge Function `x11-license-admin`. Ela exige JWT válido (`verify_jwt=true`) e confere no servidor se o usuário possui `app_metadata.x11_admin = true`. O navegador não recebe a chave `service_role`.

### Autorizar o administrador

A conta precisa existir no Supabase Auth. Depois de confirmar o e-mail correto do administrador, um proprietário do projeto pode conceder o papel no SQL Editor:

```sql
update auth.users
set raw_app_meta_data = jsonb_set(
  coalesce(raw_app_meta_data, '{}'::jsonb),
  '{x11_admin}',
  'true'::jsonb,
  true
)
where email = 'EMAIL_CONFIRMADO_DO_ADMIN';
```

Confira que somente a conta pretendida foi alterada:

```sql
select id, email, raw_app_meta_data->>'x11_admin' as x11_admin
from auth.users
where email = 'EMAIL_CONFIRMADO_DO_ADMIN';
```

Não execute a atualização com um e-mail não confirmado. Para retirar o acesso, defina `x11_admin` como `false` em `raw_app_meta_data`.

### Ações já disponíveis na API

Enviar POST para `/functions/v1/x11-license-admin` com `Authorization: Bearer <access_token>` e JSON:

- Listar até 200 licenças (sem chave nem hash completo do aparelho): `{"action":"list"}`
- Criar: `{"action":"create","label":"Cliente","notes":"Observação"}`
- Revogar: `{"action":"revoke","license_id":"UUID"}`
- Reativar: `{"action":"reactivate","license_id":"UUID"}`
- Liberar aparelho: `{"action":"reset_activation","license_id":"UUID"}`

A criação retorna a chave em texto puro uma única vez. A API já oferece listagem segura para alimentar o painel; a interface visual ainda não está implementada. Até o painel ficar pronto, use as consultas SQL acima.


## Painel web

A interface inicial está em `admin/index.html`. Ela permite entrar, listar licenças, criar, revogar, reativar e liberar o vínculo de aparelho. A chave recém-criada aparece uma única vez, com botão para copiar.

Para preparar a publicação:
1. Copie `admin/config.example.js` para `admin/config.js`.
2. Preencha `SUPABASE_PUBLISHABLE_KEY` com a chave **publishable** do projeto (ou a chave anon legada, se ainda estiver em uso).
3. Publique a pasta `admin` em um host de páginas estáticas com HTTPS.
4. No Supabase Auth, habilite o método de login por e-mail/senha e autorize a conta administrativa conforme a seção acima.

Nunca use uma chave `service_role` ou `sb_secret` no arquivo `config.js`. O arquivo real `config.js` não deve ser commitado no GitHub. A interface ainda precisa ser publicada em um endereço HTTPS e vinculada à conta administrativa antes do uso real.
\n## Escopo desta etapa

Esta etapa adiciona funções administrativas seguras no banco. Ainda não existe painel visual de administração, nem uma tela de recuperação dentro do aplicativo. A validação normal de licenças e o código de comunicação do mouse não foram alterados.
