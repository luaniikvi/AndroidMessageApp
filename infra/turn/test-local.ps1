#requires -Version 5.1
<#
.SYNOPSIS
  Local-only coturn protocol smoke test for the project TURN contract.

.DESCRIPTION
  Starts a throwaway coturn/coturn:4.6.3 container on its own bridge network,
  issues REST-style HMAC-SHA1 credentials shaped like server/src/domain/calls/ice.ts
  ("<unix-expiry>:<user>:<session>"), and proves:
    * authenticated UDP relay via turnutils_uclient client-to-client mode
    * TCP client transport to the TURN server (UDP relay), when supported
    * rejection of an invalid credential
    * rejection of an expired credential

  This is local protocol evidence only. It is not a WebRTC selected candidate
  pair, not two physical networks, not a public VPS and not Internet acceptance.

  Safe defaults: only exact names under android-app-server-turn-test-* are created or
  removed. No prune, no global cleanup, no host port publishing. If a named
  resource already exists the script aborts instead of deleting it.

.PARAMETER SelfCheck
  Validate docker, the pinned image and the resource-name contract, then exit
  without creating anything.
#>
[CmdletBinding()]
param(
    [int]$TtlSeconds = 300,
    [int]$MessageCount = 5,
    [int]$ClientCount = 2,
    [int]$ClientTimeoutSeconds = 30,
    [string]$Image = 'coturn/coturn:4.6.3',
    [switch]$SelfCheck
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Continue'

$RepoRoot = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$WorkDir = Join-Path $RepoRoot '.git\codex-orchestrator\turn'
$ConfigPath = Join-Path $WorkDir 'turnserver.conf'
$SecretPath = Join-Path $WorkDir 'authsecret'
$NetworkName = 'android-app-server-turn-test-net'
$ServerName = 'android-app-server-turn-test-server'
$ClientNameRoot = 'android-app-server-turn-test-client'
$Realm = 'turn.test.invalid'
$RunId = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$StartedAt = Get-Date

$Failures = New-Object System.Collections.Generic.List[string]
$CreatedClients = New-Object System.Collections.Generic.List[string]
$PassCount = 0
$CreatedNetwork = $false
$CreatedServer = $false
$ImageId = $null
$ImageDigest = $null

function Write-Step([string]$Name, [string]$Status, [string]$Detail) {
    Write-Output ('{0}  {1}: {2}' -f $Status, $Name, $Detail)
}
function Add-Pass([string]$Name, [string]$Detail) {
    $script:PassCount++
    Write-Step $Name 'PASS' $Detail
}
function Add-Failure([string]$Name, [string]$Detail) {
    $script:Failures.Add(('{0}: {1}' -f $Name, $Detail))
    Write-Step $Name 'FAIL' $Detail
}

function Invoke-Docker {
    param([Parameter(Mandatory)][string[]]$ArgList)
    $output = & docker @ArgList 2>&1
    $text = (($output | ForEach-Object { "$_" }) -join "`n")
    return [pscustomobject]@{ ExitCode = $LASTEXITCODE; Text = $text }
}

function Assert-OwnedName([string]$Name) {
    $owned = ($Name -eq $ServerName) -or ($Name -eq $NetworkName) -or ($Name -like ($ClientNameRoot + '-*'))
    if (-not $owned) { throw ("refusing to touch non-owned resource: " + $Name) }
}

function New-TurnCredential([string]$Secret, [long]$Expires, [string]$Scope) {
    $username = ('{0}:{1}' -f $Expires, $Scope)
    $hmac = New-Object System.Security.Cryptography.HMACSHA1
    try {
        $hmac.Key = [Text.Encoding]::UTF8.GetBytes($Secret)
        $credential = [Convert]::ToBase64String($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes($username)))
    } finally {
        $hmac.Dispose()
    }
    return [pscustomobject]@{ Username = $username; Credential = $credential }
}

function Invoke-Client {
    param([string]$Tag, [string[]]$ExtraArgs)
    $name = ('{0}-{1}-{2}' -f $ClientNameRoot, $RunId, $Tag)
    Assert-OwnedName $name
    $script:CreatedClients.Add($name)
    $argList = @('run', '--rm', '--name', $name, '--network', $NetworkName, '--entrypoint', 'timeout', $Image, [string]$ClientTimeoutSeconds, 'turnutils_uclient') + $ExtraArgs + @($ServerIp)
    return (Invoke-Docker $argList)
}

function Test-RelayCheck {
    param([string]$Tag, [string[]]$TransportArgs)
    $now = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $cred = New-TurnCredential $Secret ($now + $TtlSeconds) 'u1:s1'
    $last = $null
    for ($attempt = 1; $attempt -le 3; $attempt++) {
        $extra = @('-u', $cred.Username, '-w', $cred.Credential, '-p', '3478', '-m', [string]$ClientCount, '-y', '-n', [string]$MessageCount) + $TransportArgs
        $last = Invoke-Client -Tag ($Tag + '-' + $attempt) -ExtraArgs $extra
        $pairs = [regex]::Matches($last.Text, 'tot_send_msgs=(\d+), tot_recv_msgs=(\d+)')
        if ($pairs.Count -gt 0) {
            $final = $pairs[$pairs.Count - 1]
            $sent = [int]$final.Groups[1].Value
            $recv = [int]$final.Groups[2].Value
            $lostMatch = [regex]::Match($last.Text, 'Total lost packets (\d+)')
            $lost = if ($lostMatch.Success) { [int]$lostMatch.Groups[1].Value } else { -1 }
            if ($last.ExitCode -eq 0 -and $sent -ge ($ClientCount * $MessageCount) -and $recv -eq $sent -and $lost -eq 0) {
                return [pscustomobject]@{ Ok = $true; Detail = ('sent={0} recv={1} lost=0 attempt={2}' -f $sent, $recv, $attempt) }
            }
        }
        Start-Sleep -Milliseconds 700
    }
    $tail = @($last.Text -split "`n" | Where-Object { $_ -match 'ERROR|Cannot|lost packets|tot_send_msgs' } | Select-Object -Last 3) -join ' / '
    return [pscustomobject]@{ Ok = $false; Detail = ('exit={0}; no verified packets; {1}' -f $last.ExitCode, $tail) }
}

function Test-RejectCheck {
    param([string]$Tag, [string]$Username, [string]$Credential)
    $extra = @('-u', $Username, '-w', $Credential, '-p', '3478', '-m', [string]$ClientCount, '-y', '-n', '2')
    $result = Invoke-Client -Tag $Tag -ExtraArgs $extra
    $rejected = ($result.Text -match 'Cannot complete Allocation')
    $gotPackets = ($result.Text -match 'tot_recv_msgs=[1-9]')
    $ok = ($result.ExitCode -ne 0) -and $rejected -and (-not $gotPackets)
    $detail = if ($ok) { 'rejected with exit=' + $result.ExitCode } else { ('exit={0} rejected={1} packets={2}' -f $result.ExitCode, $rejected, $gotPackets) }
    return [pscustomobject]@{ Ok = $ok; Detail = $detail }
}

try {
    $dockerVersion = Invoke-Docker @('version', '--format', '{{.Server.Version}}')
    if ($dockerVersion.ExitCode -ne 0) {
        Add-Failure 'docker' 'daemon not reachable'
        throw 'preflight failed'
    }
    Write-Output ('docker server version: ' + $dockerVersion.Text.Trim())

    $imageInfo = Invoke-Docker @('image', 'inspect', $Image, '--format', '{{.Id}}|{{index .RepoDigests 0}}')
    if ($imageInfo.ExitCode -ne 0) {
        Write-Output ('pulling pinned image ' + $Image)
        $pull = Invoke-Docker @('pull', $Image)
        if ($pull.ExitCode -ne 0) {
            Add-Failure 'image' ('unable to pull ' + $Image)
            throw 'preflight failed'
        }
        $imageInfo = Invoke-Docker @('image', 'inspect', $Image, '--format', '{{.Id}}|{{index .RepoDigests 0}}')
    }
    $imageParts = $imageInfo.Text.Trim() -split '\|'
    $ImageId = $imageParts[0]
    if ($imageParts.Count -gt 1) { $ImageDigest = $imageParts[1] }
    Add-Pass 'pinned-image' ('image={0} id={1} digest={2}' -f $Image, $ImageId, $ImageDigest)

    if ($SelfCheck) {
        Add-Pass 'self-check' ('would create network={0} server={1} clients={2}-<run>-<check>; no host ports; exact-name cleanup only' -f $NetworkName, $ServerName, $ClientNameRoot)
    } else {
        if ((Invoke-Docker @('container', 'inspect', $ServerName)).ExitCode -eq 0) {
            Add-Failure 'guard' ('container already exists: ' + $ServerName + '; refusing to delete it')
            throw 'guard failed'
        }
        if ((Invoke-Docker @('network', 'inspect', $NetworkName)).ExitCode -eq 0) {
            Add-Failure 'guard' ('network already exists: ' + $NetworkName + '; refusing to delete it')
            throw 'guard failed'
        }

        New-Item -ItemType Directory -Force -Path $WorkDir | Out-Null
        $secretBytes = New-Object byte[] 48
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($secretBytes) } finally { $rng.Dispose() }
        $Secret = [Convert]::ToBase64String($secretBytes)
        $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
        [System.IO.File]::WriteAllText($SecretPath, $Secret, $utf8NoBom)

        $config = @"
listening-port=3478
fingerprint
use-auth-secret
static-auth-secret=$Secret
realm=$Realm
server-name=$Realm
no-cli
no-multicast-peers
no-loopback-peers
stale-nonce=600
user-quota=12
total-quota=100
min-port=49160
max-port=49200
no-tls
no-dtls
log-file=stdout
"@
        [System.IO.File]::WriteAllText($ConfigPath, ($config + "`n"), $utf8NoBom)

        $created = Invoke-Docker @('network', 'create', '--driver', 'bridge', $NetworkName)
        if ($created.ExitCode -ne 0) {
            Add-Failure 'network' 'unable to create isolated bridge network'
            throw 'network failed'
        }
        $CreatedNetwork = $true

        $mount = ($ConfigPath + ':/tmp/turnserver.conf:ro')
        $started = Invoke-Docker @('run', '-d', '--rm', '--name', $ServerName, '--network', $NetworkName, '-v', $mount, $Image, '-c', '/tmp/turnserver.conf')
        if ($started.ExitCode -ne 0) {
            Add-Failure 'server' 'coturn container failed to start'
            throw 'server failed'
        }
        $CreatedServer = $true

        $ready = $false
        $readyDeadline = (Get-Date).AddSeconds(20)
        while ((Get-Date) -lt $readyDeadline) {
            $logs = Invoke-Docker @('logs', $ServerName)
            if ($logs.Text -match 'Total auth threads') { $ready = $true; break }
            $state = Invoke-Docker @('inspect', '--format', '{{.State.Running}}', $ServerName)
            if ($state.Text.Trim() -ne 'true') { break }
            Start-Sleep -Milliseconds 250
        }
        if (-not $ready) {
            Add-Failure 'server-ready' 'coturn did not report startup within 20s'
            throw 'server not ready'
        }
        Start-Sleep -Milliseconds 500
        Add-Pass 'server-start' 'coturn 4.6.3 listening on the isolated bridge network'

        $ports = Invoke-Docker @('inspect', '--format', '{{json .HostConfig.PortBindings}}', $ServerName)
        $portText = $ports.Text.Trim()
        if ($portText -eq '{}' -or $portText -eq 'null' -or $portText -eq '') {
            Add-Pass 'no-host-ports' 'no published host ports; bridge network only'
        } else {
            Add-Failure 'no-host-ports' ('unexpected host port bindings: ' + $portText)
        }

        $ipInfo = Invoke-Docker @('inspect', '--format', '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}', $ServerName)
        $ServerIp = $ipInfo.Text.Trim()
        if (-not $ServerIp) {
            Add-Failure 'server-address' 'no private bridge address found'
            throw 'no address'
        }

        $udp = Test-RelayCheck -Tag 'udp' -TransportArgs @()
        if ($udp.Ok) { Add-Pass 'udp-authenticated-relay' $udp.Detail } else { Add-Failure 'udp-authenticated-relay' $udp.Detail }

        $tcp = Test-RelayCheck -Tag 'tcp' -TransportArgs @('-t')
        if ($tcp.Ok) { Add-Pass 'tcp-client-transport' $tcp.Detail } else { Add-Failure 'tcp-client-transport' $tcp.Detail }

        $now = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
        $validUser = New-TurnCredential $Secret ($now + $TtlSeconds) 'u2:s2'
        $wrongCred = (New-TurnCredential $Secret ($now + $TtlSeconds) 'WRONG:SCOPE').Credential
        $invalid = Test-RejectCheck -Tag 'bad' -Username $validUser.Username -Credential $wrongCred
        if ($invalid.Ok) { Add-Pass 'invalid-credential-rejected' $invalid.Detail } else { Add-Failure 'invalid-credential-rejected' $invalid.Detail }

        $expired = New-TurnCredential $Secret ($now - 60) 'u3:s3'
        $expiredResult = Test-RejectCheck -Tag 'expired' -Username $expired.Username -Credential $expired.Credential
        if ($expiredResult.Ok) { Add-Pass 'expired-credential-rejected' $expiredResult.Detail } else { Add-Failure 'expired-credential-rejected' $expiredResult.Detail }
    }
} catch {
    if ($_.Exception.Message -ne 'preflight failed' -and $_.Exception.Message -ne 'guard failed' -and $_.Exception.Message -ne 'network failed' -and $_.Exception.Message -ne 'server failed' -and $_.Exception.Message -ne 'server not ready' -and $_.Exception.Message -ne 'no address') {
        Add-Failure 'run' $_.Exception.Message
    }
} finally {
    foreach ($clientName in @($CreatedClients)) {
        Assert-OwnedName $clientName
        $removed = Invoke-Docker @('rm', '-f', $clientName)
        if ($removed.ExitCode -ne 0 -and (Invoke-Docker @('container', 'inspect', $clientName)).ExitCode -eq 0) {
            Add-Failure 'cleanup' ('client container still present: ' + $clientName)
        }
    }
    if ($CreatedServer) {
        Assert-OwnedName $ServerName
        Invoke-Docker @('rm', '-f', $ServerName) | Out-Null
        if ((Invoke-Docker @('container', 'inspect', $ServerName)).ExitCode -eq 0) {
            Add-Failure 'cleanup' ('server container still present: ' + $ServerName)
        }
    }
    if ($CreatedNetwork) {
        Assert-OwnedName $NetworkName
        Invoke-Docker @('network', 'rm', $NetworkName) | Out-Null
        if ((Invoke-Docker @('network', 'inspect', $NetworkName)).ExitCode -eq 0) {
            Add-Failure 'cleanup' ('network still present: ' + $NetworkName)
        }
    }
    if ($CreatedNetwork -or $CreatedServer) {
        if ($script:Failures.Count -eq 0) { Write-Step 'cleanup' 'PASS' 'removed only android-app-server-turn-test-* resources' }
    }
}

$duration = (Get-Date) - $StartedAt
Write-Output ''
Write-Output ('SUMMARY image={0} imageId={1} digest={2} duration={3:N1}s passed={4} failed={5}' -f $Image, $ImageId, $ImageDigest, $duration.TotalSeconds, $PassCount, $Failures.Count)
foreach ($failure in $Failures) { Write-Output ('FAILURE ' + $failure) }
if ($Failures.Count -gt 0) { exit 1 }
exit 0