param(
  [string]$EnvFile = "$PSScriptRoot\.env",
  [switch]$Background
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location (Join-Path $repo 'server')
if (-not (Test-Path -LiteralPath $EnvFile)) {
  Write-Error "Env file not found: $EnvFile. Copy ops\.env.example to ops\.env and fill in the values."
  exit 1
}
# The merged env file carries section comments and blank lines, so parse defensively:
# skip anything without '=', strip one layer of matching quotes, and ignore inline secrets
# from being echoed (values are only assigned to the process environment).
Get-Content -LiteralPath $EnvFile | ForEach-Object {
  $line = $_.Trim()
  if (-not $line -or $line.StartsWith('#')) { return }
  $index = $line.IndexOf('=')
  if ($index -lt 1) { return }
  $name = $line.Substring(0, $index).Trim()
  $value = $line.Substring($index + 1).Trim()
  if ($value.Length -ge 2 -and (
      ($value.StartsWith('"') -and $value.EndsWith('"')) -or
      ($value.StartsWith("'") -and $value.EndsWith("'")))) {
    $value = $value.Substring(1, $value.Length - 2)
  }
  Set-Item -Path "Env:$name" -Value $value
}
if ($Background) {
  $out = Join-Path $PSScriptRoot 'server-prod.log'
  $err = Join-Path $PSScriptRoot 'server-prod.err.log'
  $p = Start-Process -FilePath 'node' -ArgumentList 'dist/server/src/bootstrap/main.js' `
    -WorkingDirectory (Get-Location).Path -RedirectStandardOutput $out -RedirectStandardError $err -PassThru -WindowStyle Hidden
  $p.Id | Set-Content -LiteralPath (Join-Path $PSScriptRoot 'server-prod.pid')
  Write-Output "Server started in background with PID $($p.Id). Log: $out"
} else {
  node dist/server/src/bootstrap/main.js
}
