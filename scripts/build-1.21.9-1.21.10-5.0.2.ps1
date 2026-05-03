# Builds TierTagger against MC 1.21.9 -> 1.21.11.
# Usage: powershell -ExecutionPolicy Bypass -File .\scripts\build-1.21.9-1.21.10-5.0.2.ps1

$ErrorActionPreference = 'Stop'

$versions = @(
    @{ mc = '1.21.9';  yarn = '1.21.9+build.1';  loader = '0.17.2'; fabric = '0.134.0+1.21.9' },
    @{ mc = '1.21.10'; yarn = '1.21.10+build.1'; loader = '0.17.2'; fabric = '0.138.3+1.21.10' },
    @{ mc = '1.21.11'; yarn = '1.21.11+build.2'; loader = '0.18.2'; fabric = '0.140.0+1.21.11' }
)

$outDir = 'builds-mc1.21.9-1.21.11-5.0.2'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$ok = @()
$fail = @()

foreach ($v in $versions) {
    Write-Host "`n=== Building MC $($v.mc) ===" -ForegroundColor Cyan
    try {
        $args = @(
            '--no-daemon',
            'clean',
            'build',
            '-x', 'test',
            "-Pminecraft_version=$($v.mc)",
            "-Pyarn_mappings=$($v.yarn)",
            "-Ploader_version=$($v.loader)",
            "-Pfabric_version=$($v.fabric)",
            "-Pmc_tag=$($v.mc)"
        )

        & .\gradlew.bat @args
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle build failed for MC $($v.mc)"
        }

        Get-ChildItem 'build\libs' -Filter '*.jar' |
            Where-Object Name -NotLike '*-sources.jar' |
            ForEach-Object {
                Copy-Item $_.FullName (Join-Path $outDir $_.Name) -Force
                Write-Host "Saved: $($_.Name)" -ForegroundColor Green
            }

        $ok += $v.mc
    }
    catch {
        Write-Host "ERROR: $($_.Exception.Message)" -ForegroundColor Red
        $fail += $v.mc
    }
}

Write-Host "`n=== SUMMARY ===" -ForegroundColor Yellow
Write-Host "OK:   $($ok -join ', ')" -ForegroundColor Green
if ($fail.Count -gt 0) {
    Write-Host "FAIL: $($fail -join ', ')" -ForegroundColor Red
}
Write-Host "`nJars in $($outDir):" -ForegroundColor Yellow
Get-ChildItem $outDir -Filter '*.jar' | Sort-Object Name | Select-Object -ExpandProperty Name
