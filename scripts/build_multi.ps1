# Build multiple Minecraft 1.21.x variants for SuomiTierTagger
# Usage: run in PowerShell
#   pwsh -ExecutionPolicy Bypass -File scripts/build_multi.ps1

$ErrorActionPreference = 'Stop'

$versions = @(
  '1.21', '1.21.1', '1.21.2', '1.21.3', '1.21.4', '1.21.5', '1.21.6', '1.21.7', '1.21.8',
  '1.21.9', '1.21.10', '1.21.11'
)

function Get-LatestYarn([string]$mcver) {
  $meta = Invoke-WebRequest -Uri 'https://maven.fabricmc.net/net/fabricmc/yarn/maven-metadata.xml' -UseBasicParsing | Select-Object -Expand Content
  $vers = [regex]::Matches($meta, '<version>([^<]+)</version>') |
    ForEach-Object { $_.Groups[1].Value } |
    Where-Object { $_ -like "$mcver+build.*" }
  if (-not $vers) { throw "No Yarn mapping found for $mcver" }
  # Sort numerically by build number suffix
  $vers | Sort-Object { [int]($_ -replace "^$([regex]::Escape($mcver))\+build\.", '') } -Descending | Select-Object -First 1
}

function Get-LatestFabricApi([string]$mcver) {
  $meta = Invoke-WebRequest -Uri 'https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml' -UseBasicParsing | Select-Object -Expand Content
  $vers = [regex]::Matches($meta, '<version>([^<]+)</version>') |
    ForEach-Object { $_.Groups[1].Value } |
    Where-Object { $_ -like "*+$mcver" }
  if (-not $vers) { throw "No Fabric API found for $mcver" }
  # They already sort lexicographically fine; pick latest
  $vers | Sort-Object -Descending | Select-Object -First 1
}

function Get-LatestLoader() {
  $meta = Invoke-WebRequest -Uri 'https://maven.fabricmc.net/net/fabricmc/fabric-loader/maven-metadata.xml' -UseBasicParsing | Select-Object -Expand Content
  $vers = [regex]::Matches($meta, '<version>([^<]+)</version>') |
    ForEach-Object { $_.Groups[1].Value } |
    Where-Object { $_ -notmatch '-' }
  if (-not $vers) { throw "No Fabric Loader versions found" }
  $vers | Sort-Object { [version]$_ } -Descending | Select-Object -First 1
}

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$proj = Resolve-Path (Join-Path $root '..')
$dist = Join-Path $proj 'dist'
New-Item -ItemType Directory -Force -Path $dist | Out-Null

# Do an initial clean
& "$proj\gradlew.bat" --no-daemon -q clean
if ($LASTEXITCODE -ne 0) { throw "initial clean failed" }

foreach ($v in $versions) {
  Write-Host "=== Building for Minecraft $v ===" -ForegroundColor Cyan
  try {
    $yarn = Get-LatestYarn $v
    $api = Get-LatestFabricApi $v
    $loader = Get-LatestLoader
    Write-Host "Using yarn=$yarn fabric_api=$api loader=$loader" -ForegroundColor DarkGray

    # No per-version clean; speeds up and keeps outputs in build/libs until we copy them

    $args = @(
      '--no-daemon','-q','build','-x','test',
      "-Pminecraft_version=$v",
      "-Pyarn_mappings=$yarn",
      "-Ploader_version=$loader",
      "-Pfabric_version=$api",
      "-Pmc_tag=$v"
    )
    Write-Host "gradlew $($args -join ' ')" -ForegroundColor DarkGray
    & "$proj\gradlew.bat" @args
    if ($LASTEXITCODE -ne 0) { throw "build failed for $v" }

    # Copy artifacts to per-version folder
    $verDir = Join-Path $dist $v
    New-Item -ItemType Directory -Force -Path $verDir | Out-Null
    $pattern = "suomitiertagger-*+mc$v*.jar"
    Get-ChildItem -Path (Join-Path $proj 'build\libs') -Filter $pattern -File | ForEach-Object {
      Copy-Item -Path $_.FullName -Destination $verDir -Force
    }
  }
  catch {
    Write-Warning ("Build failed for {0}: {1}" -f $v, $_)
    continue
  }
}

Write-Host "All builds complete. Output jars are in build\libs with +mc<version> in their version string." -ForegroundColor Green
