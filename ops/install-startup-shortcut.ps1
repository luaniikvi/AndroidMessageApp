# Creates a Startup-folder shortcut (no admin needed) so the backend starts at logon.
# Run install-autostart.ps1 with an elevated shell for crash-restart supervision instead.
param([switch]$Unregister)
$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$startScript = Join-Path $repo 'ops\start-server.ps1'
$startup = [Environment]::GetFolderPath('Startup')
$link = Join-Path $startup 'AndroidMessageApp-Server.lnk'

if ($Unregister) {
  Remove-Item -LiteralPath $link -ErrorAction SilentlyContinue
  Write-Output 'Startup shortcut removed.'
  return
}

$shell = New-Object -ComObject WScript.Shell
$shortcut = $shell.CreateShortcut($link)
$shortcut.TargetPath = 'powershell.exe'
$shortcut.Arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$startScript`" -Background"
$shortcut.WorkingDirectory = $repo
$shortcut.Description = 'AndroidMessageApp integrated backend'
$shortcut.WindowStyle = 7
$shortcut.Save()
Write-Output "Startup shortcut created: $link"
