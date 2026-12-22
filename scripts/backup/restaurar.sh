#!/usr/bin/env bash
# Restaura uma cópia cifrada num banco VAZIO.
#
#   RESTORE_DATABASE_URL=... BACKUP_PASSPHRASE=... scripts/backup/restaurar.sh banco-AAAA-MM-DD-HHMMZ.dump.gpg
#
# Recusa um banco que já tenha tabelas, para nunca escrever por cima de dados.
set -euo pipefail
umask 077

aqui="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=conexao.sh
source "$aqui/conexao.sh"

arquivo="${1:-}"
if [[ -z "$arquivo" || ! -f "$arquivo" || -z "${RESTORE_DATABASE_URL:-}" || -z "${BACKUP_PASSPHRASE:-}" ]]; then
  echo "Uso: RESTORE_DATABASE_URL=... BACKUP_PASSPHRASE=... $0 arquivo.dump.gpg" >&2
  exit 1
fi

alvo="$(preparar_url "$RESTORE_DATABASE_URL")"
testar_conexao "$alvo"
consultar() { psql --dbname="$alvo" --no-psqlrc -qAt -v ON_ERROR_STOP=1 -c "$1"; }

if [[ "$(consultar "select count(*) from pg_tables where schemaname = 'public'")" != 0 ]]; then
  echo "O banco de destino já tem tabelas. A restauração só é feita num banco vazio." >&2
  exit 1
fi

temporario="$(mktemp -d)"
trap 'rm -rf "$temporario"' EXIT
export GNUPGHOME="$temporario/gnupg"
mkdir -m 700 "$GNUPGHOME"
if ! printf '%s' "$BACKUP_PASSPHRASE" | gpg --batch --quiet --no-symkey-cache --pinentry-mode loopback \
  --passphrase-fd 0 --output "$temporario/banco.dump" --decrypt "$arquivo"; then
  echo "Não foi possível abrir a cópia: senha errada ou arquivo danificado." >&2
  exit 1
fi

# O schema public já existe em qualquer banco, e os privilégios padrão são recriados abaixo.
pg_restore --list "$temporario/banco.dump" | grep -vE ' (SCHEMA - public|DEFAULT ACL) ' > "$temporario/itens"

opcoes=(--no-owner --exit-on-error --single-transaction --use-list="$temporario/itens")
# Fora do Supabase os papéis dele não existem, então as permissões não são restauradas.
tem_papeis="$(consultar "select count(*) = 3 from pg_roles where rolname in ('anon', 'authenticated', 'service_role')")"
[[ "$tem_papeis" == t ]] || opcoes+=(--no-privileges)
pg_restore --dbname="$alvo" "${opcoes[@]}" "$temporario/banco.dump"

# No Supabase, repete a proteção da migração V12: nada de acesso pela API pública.
if [[ "$tem_papeis" == t ]]; then
  consultar "revoke all on all tables in schema public from anon, authenticated;
    revoke all on all sequences in schema public from anon, authenticated;
    alter default privileges in schema public revoke all on tables from anon, authenticated;
    alter default privileges in schema public revoke all on sequences from anon, authenticated;"
fi

consultar "analyze"
echo "Restauração concluída. Migrações registradas: $(consultar "select count(*) from flyway_schema_history where success")."
