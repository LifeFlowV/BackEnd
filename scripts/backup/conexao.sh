# Funções de conexão usadas por copiar.sh e restaurar.sh (carregado com "source").

# Converte o valor de POSTGRES_PRISMA_URL (o mesmo do Render) num endereço que o
# pg_dump/pg_restore aceitam. Nunca imprime o endereço: ele contém a senha.
preparar_url() {
  local url="$1" base consulta="" parametro mantidos=""
  url="${url//[$'\r\n\t ']/}"
  url="${url#[\"\']}"
  url="${url%[\"\']}"
  url="${url#jdbc:}"

  if [[ ! "$url" =~ ^postgres(ql)?://[^/@]+:[^/@]+@[^/@?]+(/[^?]*)?(\?.*)?$ ]]; then
    echo "O endereço do banco não está no formato postgresql://usuario:senha@servidor:porta/banco." >&2
    echo "Caracteres como @ / ? # na senha precisam estar codificados (%40 %2F %3F %23)." >&2
    return 1
  fi

  base="${url%%\?*}"
  [[ "$url" == *\?* ]] && consulta="${url#*\?}"

  if [[ "$base" =~ @db\.[a-z0-9]+\.supabase\.co(:|/|$) ]]; then
    echo "Este é o endereço direto do Supabase (só IPv6), que o GitHub não alcança." >&2
    echo "Use o do pooler (...pooler.supabase.com), o mesmo que está no Render." >&2
    return 1
  fi
  # No pooler do Supabase, a porta 6543 (modo transação) não serve para cópia; a 5432 (sessão) serve.
  base="${base/pooler.supabase.com:6543/pooler.supabase.com:5432}"

  # Descarta parâmetros que só o app entende (pgbouncer, connection_limit...).
  local IFS='&'
  for parametro in $consulta; do
    case "${parametro%%=*}" in
      sslmode|connect_timeout) mantidos="${mantidos:+$mantidos&}$parametro" ;;
    esac
  done
  if [[ "$base" == *.supabase.com* && "$mantidos" != *sslmode=* ]]; then
    mantidos="${mantidos:+$mantidos&}sslmode=require"
  fi

  printf '%s%s' "$base" "${mantidos:+?$mantidos}"
}

# Testa a conexão sem repassar a mensagem original do servidor, que pode repetir trechos do endereço.
testar_conexao() {
  local erro
  if erro=$(psql --dbname="$1" --no-psqlrc -qAt -c 'select 1' 2>&1 >/dev/null); then
    return 0
  fi
  case "$erro" in
    *"password authentication failed"*) echo "O banco recusou a senha." >&2 ;;
    *"could not translate host name"*) echo "O nome do servidor do banco não existe." >&2 ;;
    *"Tenant or user not found"*) echo "Usuário ou projeto não encontrado no Supabase (confira o usuário postgres.<projeto>)." >&2 ;;
    *timeout*|*"timed out"*) echo "O banco não respondeu a tempo (o projeto no Supabase pode estar pausado)." >&2 ;;
    *) echo "Não foi possível conectar ao banco." >&2 ;;
  esac
  return 1
}
