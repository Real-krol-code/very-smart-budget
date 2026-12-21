[CmdletBinding()]
param(
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$target = Join-Path (Split-Path -Parent $scriptDir) 'performance.env'

if ((Test-Path -LiteralPath $target) -and -not $Force) {
    Write-Host "Already exists, left unchanged: $target"
    Write-Host 'Do not regenerate secrets while the PostgreSQL volume exists.'
    Write-Host 'To reset the dedicated database: docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml down -v'
    exit 0
}

function New-HexString([int]$ByteCount) {
    $bytes = New-Object byte[] $ByteCount
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

$jwtBytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($jwtBytes)
$jwt = [Convert]::ToBase64String($jwtBytes)
$dbPassword = New-HexString 18
$bootstrapPassword = New-HexString 16

$lines = @(
    '# Local performance-test secrets. NEVER commit this file.',
    '# Keep these values unchanged while the performance PostgreSQL volume exists.',
    "PERF_DB_PASSWORD=${dbPassword}",
    "PERF_JWT_SECRET=${jwt}",
    'PERF_BOOTSTRAP_EMAIL=perf-read@example.test',
    "PERF_BOOTSTRAP_PASSWORD=${bootstrapPassword}",
    'PERF_BACKEND_PORT=18080',
    'PERF_DB_PORT=55432',
    'PERF_DB_NAME=smart_budget_perf',
    'PERF_DB_USER=perf_user'
)

# ASCII is UTF-8-compatible for these values and avoids the Windows PowerShell 5.1 BOM.
# LF line endings keep the file usable from Git Bash as well as from Compose.
[System.IO.File]::WriteAllText($target, (($lines -join "`n") + "`n"), [System.Text.Encoding]::ASCII)
Write-Host "Created $target (gitignored)"
Write-Host 'Keep this file while the performance volume exists. Do not commit it.'
