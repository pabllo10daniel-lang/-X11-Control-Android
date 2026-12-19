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

Copie o campo `license_key) retornado e entregue ao usuário. O banco armazena apenas o hash SHA-256.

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

## Escopo desta etapa

Esta etapa adiciona funções administrativas seguras no banco. Ainda não existe painel visual de administração, nem uma tela de recuperação dentro do aplicativo. A validação normal de licenças e o código de comunicação do mouse não foram alterados.
