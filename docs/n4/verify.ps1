[CmdletBinding()]
param([switch]$WithDevice)

$ErrorActionPreference = 'Stop'
$repository = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
Push-Location -LiteralPath $repository
try {
    & .\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build, unit test or lint failed. Read Gradle output.' }
    & git diff --check
    if ($LASTEXITCODE -ne 0) { throw 'Whitespace validation failed.' }
    $allowed = '^(README_N4\.md|docs/n4/|app/build\.gradle\.kts$|app/src/main/AndroidManifest\.xml$|app/src/debug/|app/src/main/java/com/example/androidmessageapp/(feature/|foundation/contracts/)|app/src/main/res/(layout|drawable|values|values-night)/n4_|app/src/(test|androidTest)/java/com/example/androidmessageapp/n4/)'
    $changed = @(& git diff --name-only) + @(& git ls-files --others --exclude-standard)
    $outside = @($changed | Where-Object { $_ -notmatch $allowed })
    if ($outside.Count -gt 0) { throw "Files outside the approved N4 scope: $($outside -join ', ')" }
    Get-ChildItem app\build\test-results\testDebugUnitTest -Filter TEST-*.xml | ForEach-Object {
        [xml]$report = Get-Content -LiteralPath $_.FullName
        Write-Output "$($report.testsuite.name): tests=$($report.testsuite.tests), failures=$($report.testsuite.failures), errors=$($report.testsuite.errors)"
    }
    if ($WithDevice) {
        & .\gradlew.bat :app:connectedDebugAndroidTest --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Connected Android tests failed or no device is available.' }
    }
} finally {
    Pop-Location
}
