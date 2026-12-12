$ErrorActionPreference = 'Stop'
$pidFile = Join-Path $PSScriptRoot 'server-prod.pid'
if (-not (Test-Path -LiteralPath $pidFile)) { Write-Output 'No PID file; server not started by start-server.ps1?'; exit 0 }
$target = Get-Content -LiteralPath $pidFile -Raw
$proc = Get-Process -Id ([int]$target) -ErrorAction SilentlyContinue
if ($proc) {
  Stop-Process -Id $proc.Id -Force
  Write-Output "Server process $($proc.Id) stopped."
}
Remove-Item -LiteralPath $pidFile -ErrorAction SilentlyContinue
