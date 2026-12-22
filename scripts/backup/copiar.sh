#!/usr/bin/env bash
# Faz uma cópia cifrada do banco e prova que ela restaura num banco descartável.
#
# Variáveis obrigatórias:
#   BACKUP_DATABASE_URL  banco a copiar (só é lido)
#   BACKUP_PASSPHRASE    senha que cifra a cópia (16 caracteres ou mais)
#   VERIFY_DATABASE_URL  banco VAZIO e descartável para o teste de restauração
# Opcional:
#   BACKUP_DIR           pasta onde fica o arquivo cifrado (padrão: ./copias)
set -euo pipefail
umask 077

aqui="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=conexao.sh
source "$aqui/conexao.sh"

faltando=()
for nome in BACKUP_DATABASE_URL BACKUP_PASSPHRASE VERIFY_DATABASE_URL; do
  [[ -n "${!nome:-}" ]] || faltando+=("$nome")
done
if ((${#faltando[@]})); then
  echo "Falta configurar: ${faltando[*]} (veja docs/agent/COPIA_DO_BANCO.md)." >&2
  exit 1
fi
if ((${#BACKUP_PASSPHRASE} < 16)); then
  echo "BACKUP_PASSPHRASE curta demais: use 16 caracteres ou mais." >&2
  exit 1
fi

origem="$(preparar_url "$BACKUP_DATABASE_URL")"
testar_conexao "$origem"

temporario="$(mktemp -d)"
trap 'rm -rf "$temporario"' EXIT

destino="${BACKUP_DIR:-./copias}"
mkdir -p "$destino"
arquivo="$destino/banco-$(date -u +%Y-%m-%d-%H%M)Z.dump.gpg"

# Só o schema public: é onde estão todos os dados do app.
pg_dump --dbname="$origem" --format=custom --schema=public --file="$temporario/banco.dump"

export GNUPGHOME="$temporario/gnupg"
mkdir -m 700 "$GNUPGHOME"
printf '%s' "$BACKUP_PASSPHRASE" | gpg --batch --quiet --no-symkey-cache --pinentry-mode loopback \
  --passphrase-fd 0 --symmetric --cipher-algo AES256 --output "$arquivo" "$temporario/banco.dump"
rm "$temporario/banco.dump"

# O teste usa o arquivo cifrado, o mesmo que será guardado: se ele não abrir ou não restaurar, a cópia falha.
RESTORE_DATABASE_URL="$VERIFY_DATABASE_URL" "$aqui/restaurar.sh" "$arquivo"

contar_tabelas="select count(*) from pg_tables where schemaname = 'public'"
esperadas="$(psql --dbname="$origem" --no-psqlrc -qAt -c "$contar_tabelas")"
restauradas="$(psql --dbname="$(preparar_url "$VERIFY_DATABASE_URL")" --no-psqlrc -qAt -c "$contar_tabelas")"
if [[ "$esperadas" != "$restauradas" || "$restauradas" == 0 ]]; then
  echo "A restauração de teste trouxe $restauradas tabelas e o banco tem $esperadas." >&2
  rm -f "$arquivo"
  exit 1
fi

echo "Cópia pronta e testada: $(basename "$arquivo"), $restauradas tabelas, $(du -h "$arquivo" | cut -f1)."
