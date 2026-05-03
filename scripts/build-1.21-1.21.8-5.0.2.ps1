# Builds TierTagger against MC 1.21 -> 1.21.8 using per-version dependency coordinates.
# Usage: powershell -ExecutionPolicy Bypass -File .\scripts\build-1.21-1.21.8-5.0.2.ps1

$ErrorActionPreference = 'Stop'

$versions = @(
    @{ mc = '1.21';   yarn = '1.21+build.9';     loader = '0.15.11'; fabric = '0.100.7+1.21' },
    @{ mc = '1.21.1'; yarn = '1.21.1+build.3';   loader = '0.16.0';  fabric = '0.102.0+1.21.1' },
    @{ mc = '1.21.2'; yarn = '1.21.2+build.1';   loader = '0.16.2';  fabric = '0.106.0+1.21.2' },
    @{ mc = '1.21.3'; yarn = '1.21.3+build.2';   loader = '0.16.5';  fabric = '0.110.0+1.21.3' },
    @{ mc = '1.21.4'; yarn = '1.21.4+build.1';   loader = '0.16.9';  fabric = '0.119.3+1.21.4' },
    @{ mc = '1.21.5'; yarn = '1.21.5+build.1';   loader = '0.16.10'; fabric = '0.122.0+1.21.5' },
    @{ mc = '1.21.6'; yarn = '1.21.6+build.1';   loader = '0.16.14'; fabric = '0.128.0+1.21.6' },
    @{ mc = '1.21.7'; yarn = '1.21.7+build.1';   loader = '0.16.14'; fabric = '0.129.0+1.21.7' },
    @{ mc = '1.21.8'; yarn = '1.21.8+build.1';   loader = '0.16.14'; fabric = '0.136.1+1.21.8' }
)

$outDir = 'builds-mc1.21-1.21.8-5.0.2'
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
