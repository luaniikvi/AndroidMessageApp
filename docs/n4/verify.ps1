[CmdletBinding()]
param([switch]$WithDevice)

$ErrorActionPreference = 'Stop'
$repository = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Push-Location -LiteralPath $repository
try {
    & .\gradlew.bat :app:assembleDebug :app:assembleRelease :demo:identity:assembleDebug :demo:conversations:assembleDebug :demo:chat:assembleDebug :demo:conversations:assembleDebugAndroidTest lint testDebugUnitTest --max-workers=2 --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build, unit test or lint failed. Read Gradle output.' }
    $previousErrorActionPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        & git diff --check 2>&1 | ForEach-Object { Write-Output $_.ToString() }
        $gitCheckExitCode = $LASTEXITCODE
        & python docs/n4/check-scope.py 2>&1 | ForEach-Object { Write-Output $_.ToString() }
        $scopeCheckExitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousErrorActionPreference
    }
    if ($gitCheckExitCode -ne 0) { throw 'Whitespace validation failed.' }
    if ($scopeCheckExitCode -ne 0) { throw 'Social ownership or feature dependency check failed.' }
    Get-ChildItem app\build\test-results\testDebugUnitTest -Filter TEST-*.xml | ForEach-Object {
        [xml]$report = Get-Content -LiteralPath $_.FullName
        Write-Output "$($report.testsuite.name): tests=$($report.testsuite.tests), failures=$($report.testsuite.failures), errors=$($report.testsuite.errors)"
    }
    if ($WithDevice) {
        & .\gradlew.bat :demo:conversations:connectedDebugAndroidTest --max-workers=2 --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Connected Android tests failed or no device is available.' }
    }
} finally {
    Pop-Location
}
