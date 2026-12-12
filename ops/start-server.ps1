param([string]$EnvFile = "$PSScriptRoot\prod.env", [switch]$Background)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
Set-Location (Join-Path $repo 'server')
Get-Content -LiteralPath $EnvFile | ForEach-Object {
  $name, $value = $_ -split '=', 2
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
