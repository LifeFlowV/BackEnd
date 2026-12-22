# Cópia automática do banco

O plano gratuito do Supabase não faz cópia. O fluxo `.github/workflows/copia-do-banco.yml` faz uma por dia (03:23 em Salvador), sem depender de onde o servidor está hospedado.

## O que ele faz
1. Lê o schema `public` do banco de produção (todos os dados do app).
2. Cifra o arquivo com AES-256 (gpg), usando a senha `BACKUP_PASSPHRASE`.
3. Abre o arquivo cifrado e restaura num PostgreSQL 17 descartável. Se não restaurar, a execução falha e nada é guardado.
4. Guarda o arquivo cifrado como artefato `banco-cifrado` no GitHub Actions deste repositório (privado) por **30 dias**; depois o GitHub apaga.

Dados de uma conta excluída continuam nas cópias cifradas por até 30 dias.

## Configurar (uma vez)
Em [Settings > Secrets and variables > Actions](https://github.com/LifeFlowV/BackEnd/settings/secrets/actions), crie dois segredos:

| Segredo | Valor |
|---|---|
| `BACKUP_DATABASE_URL` | o mesmo valor de `POSTGRES_PRISMA_URL` no Render (aba Environment) |
| `BACKUP_PASSPHRASE` | uma senha nova, longa (16 caracteres ou mais; melhor 24 gerados por um gerenciador de senhas) |

**Guarde a `BACKUP_PASSPHRASE` também fora do GitHub.** O GitHub não mostra um segredo depois de salvo, e sem a senha nenhuma cópia abre.

Depois, em [Actions > Cópia do banco](https://github.com/LifeFlowV/BackEnd/actions/workflows/copia-do-banco.yml), clique em **Run workflow** e confira que terminou verde. O agendamento só funciona com o fluxo na branch `main`.

Se a senha do banco mudar, atualize `BACKUP_DATABASE_URL` junto com o Render. Quem pode escrever neste repositório consegue usar os segredos por meio de um fluxo; dê acesso com cuidado.

## Restaurar
Nunca por cima do banco em uso: restaure num banco **vazio** (um projeto novo no Supabase ou um PostgreSQL local), confira, e só então aponte o servidor para ele. O programa recusa um destino que já tenha tabelas.

1. Em Actions, abra a execução do dia desejado, baixe `banco-cifrado` e extraia o `.zip` na raiz deste repositório.
2. Com o Docker aberto, no PowerShell, na raiz do repositório:

```powershell
$env:RESTORE_DATABASE_URL = Read-Host "Endereço do banco vazio"
$env:BACKUP_PASSPHRASE = Read-Host "Senha da cópia"
docker run --rm -v "${PWD}:/repo" -w /repo -e RESTORE_DATABASE_URL -e BACKUP_PASSPHRASE postgres:17 bash scripts/backup/restaurar.sh banco-AAAA-MM-DD-HHMMZ.dump.gpg
```

Para um PostgreSQL que roda no próprio computador, use `host.docker.internal` no lugar de `localhost`. Apague o arquivo baixado quando terminar.

## O que não está coberto
- Só o schema `public`. Se um dia o app usar o Auth ou o Storage do Supabase, o fluxo precisa incluir esses dados.
- Há no máximo uma cópia por dia: o que for lançado depois da última se perde numa falha.
- As 30 cópias ficam todas no GitHub. Se a conta ou o repositório for perdido, elas vão junto.
