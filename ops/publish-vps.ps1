[CmdletBinding()]
param(
    [string] $Destination = 'ubuntu@134.185.81.61',
    [string] $IdentityFile,
    [switch] $CheckOnly
)
$ErrorActionPreference = 'Stop'
if (!$IdentityFile) { $IdentityFile = Join-Path $PSScriptRoot '..\ssh-key-2026-12-15.key' }
$identity = (Resolve-Path -LiteralPath $IdentityFile).Path
$sshOptions = @('-i', $identity, '-o', 'IdentitiesOnly=yes', '-o', 'StrictHostKeyChecking=yes', '-o', 'ConnectTimeout=12')
$path = '/opt/luan-backend'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    & ssh.exe @sshOptions $Destination "cd $path && test -f ops/.env && sudo -n docker compose version"
    if ($LASTEXITCODE -ne 0) { throw 'VPS unavailable or not yet initialized.' }
    if (!$CheckOnly) {
        & node ops/package-vps.mjs
        if ($LASTEXITCODE -ne 0) { throw 'Packaging failed.' }
        $archive = 'build/messy-vps.tar.gz'
        $hash = (Get-FileHash $archive -Algorithm SHA256).Hash.ToLowerInvariant()
        & scp.exe @sshOptions $archive "${Destination}:$path/$hash.tar.gz"
        if ($LASTEXITCODE -ne 0) { throw 'Upload failed.' }
        # A concurrent release cannot unpack files while this build is reading them.
        $update = "cd $path && flock -n .deploy.lock sh -ec 'sha256sum $hash.tar.gz | grep -q ^$hash && tar -xzf $hash.tar.gz && mv -f $hash.tar.gz backend.tar.gz && sudo -n sh ops/deploy-vps.sh'"
        & ssh.exe @sshOptions $Destination $update
        if ($LASTEXITCODE -ne 0) { throw 'Deployment failed. Check Compose logs on the VPS.' }
    }
    & ssh.exe @sshOptions $Destination "cd $path && sudo -n docker compose -p luan-backend -f infra/compose.app.yml -f infra/compose.vps.yml --env-file ops/.env ps -a && curl -fsS http://127.0.0.1:3101/ready"
    if ($LASTEXITCODE -ne 0) { throw 'VPS readiness check failed.' }
    if ($Destination -eq 'ubuntu@134.185.81.61') {
        # A healthy old tunnel can also return 200. Check the marker set by this VPS's Caddy.
        $headers = & curl.exe --silent --max-time 12 --dump-header - --output NUL https://luaniikvi.online/ready
        if ($LASTEXITCODE -ne 0 -or !($headers -match '^HTTP/\S+ 200\b') -or !($headers -match '^X-Backend:\s*luan-backend\s*$')) {
            Write-Warning 'VPS is healthy locally. Public HTTPS did not confirm luan-backend. Check DNS and Caddy TLS.'
        } else {
            Write-Host 'Public HTTPS confirmed luan-backend.'
        }
    }
} finally {
    Pop-Location
}
