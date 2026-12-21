#!/usr/bin/env bash
set -euo pipefail
cd /app
# Render injects its public URL. Use an explicit PUBLIC_URL for custom domains.
export PUBLIC_URL="${PUBLIC_URL:-${RENDER_EXTERNAL_URL:-http://localhost:${PORT:-10000}}}"
if [[ -z "${DB_JDBC_URL:-}" && -n "${DB_HOST:-}" ]]; then
  export DB_JDBC_URL="jdbc:postgresql://${DB_HOST}:${DB_PORT:-5432}/${DB_NAME:-roomsync}?sslmode=${DB_SSLMODE:-prefer}"
fi
if [[ -z "${DB_JDBC_URL:-}" ]]; then echo "Set a PostgreSQL DB_JDBC_URL (or DB_HOST, DB_PORT, DB_NAME) for cloud operation."; exit 1; fi
export ML_TOKEN="${ML_TOKEN:-$(python3 -c 'import secrets; print(secrets.token_urlsafe(32))')}"
PYTHON=python3
if [[ -x /opt/ml/bin/python ]]; then PYTHON=/opt/ml/bin/python; fi
"$PYTHON" ml-service/server.py & mlpid=$!
java -jar roomsync.jar & javapid=$!
cleanup(){ kill "$mlpid" "$javapid" 2>/dev/null || true; wait "$mlpid" "$javapid" 2>/dev/null || true; }
trap cleanup EXIT
trap 'exit 0' TERM INT
wait -n "$mlpid" "$javapid"
