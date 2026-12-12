<#
.SYNOPSIS
  Registers a Scheduled Task that starts the backend at logon and restarts it on failure.

.DESCRIPTION
  Uses a per-user task (no admin required) with RestartCount/RestartInterval so the server
  comes back after a crash. The connector (cloudflared) is expected to be registered
  separately by the operator. Secrets stay in ops/prod.env (gitignored).
#>
param([string]$TaskName = 'AndroidMessageApp-Server', [switch]$Unregister)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$startScript = Join-Path $repo 'ops\start-server.ps1'
if (-not (Test-Path -LiteralPath $startScript)) { throw "Missing $startScript" }

if ($Unregister) {
  Unregister-ScheduledTask -TaskName $TaskName -Confirm:$false -ErrorAction SilentlyContinue
  Write-Output "Task '$TaskName' removed."
  return
}

$action = New-ScheduledTaskAction -Execute 'powershell.exe' `
  -Argument "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$startScript`""
$trigger = New-ScheduledTaskTrigger -AtLogOn
$settingsParams = @{
  AllowStartIfOnBatteries = $true
  DontStopIfGoingOnBatteries = $true
  StartWhenAvailable = $true
  RestartCount = 5
  RestartInterval = (New-TimeSpan -Minutes 1)
  ExecutionTimeLimit = (New-TimeSpan -Days 0)
}
$settings = New-ScheduledTaskSettingsSet @settingsParams

Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger $trigger -Settings $settings `
  -Description 'AndroidMessageApp integrated backend (restarts after crash)' -Force | Out-Null
Write-Output "Task '$TaskName' registered: starts at logon, restarts up to 5x on failure."
Write-Output "Unregister with: powershell -File ops\install-autostart.ps1 -Unregister"
