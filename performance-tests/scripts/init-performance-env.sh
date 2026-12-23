#!/usr/bin/env bash
set -euo pipefail

force=false
if [[ "${1:-}" == "--force" ]]; then
    force=true
fi

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
target="${script_dir}/../performance.env"

if [[ -e "${target}" && "${force}" != "true" ]]; then
    echo "Already exists, left unchanged: ${target}"
    echo "Do not regenerate secrets while the PostgreSQL volume exists."
    echo "To reset the dedicated database: docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml down -v"
    exit 0
fi

umask 077
{
    echo '# Local performance-test secrets. NEVER commit this file.'
    echo '# Keep these values unchanged while the performance PostgreSQL volume exists.'
    printf 'PERF_DB_PASSWORD=%s\n' "$(openssl rand -hex 18)"
    printf 'PERF_JWT_SECRET=%s\n' "$(openssl rand -base64 32 | tr -d '\n')"
    echo 'PERF_BOOTSTRAP_EMAIL=perf-read@example.test'
    printf 'PERF_BOOTSTRAP_PASSWORD=%s\n' "$(openssl rand -hex 16)"
    echo 'PERF_BACKEND_PORT=18080'
    echo 'PERF_DB_PORT=55432'
    echo 'PERF_DB_NAME=smart_budget_perf'
    echo 'PERF_DB_USER=perf_user'
} > "${target}"
chmod 600 "${target}" 2>/dev/null || true

echo "Created ${target} (gitignored)"
echo 'Keep this file while the performance volume exists. Do not commit it.'
