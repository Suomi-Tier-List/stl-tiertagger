$ErrorActionPreference = 'Stop'

$jdkZip = Join-Path $env:TEMP 'jdk21.zip'
$jdkDir = Join-Path $env:TEMP 'jdk21'
$jdkUrl = 'https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk'

if (Test-Path $jdkZip) { Remove-Item -Force $jdkZip }
if (Test-Path $jdkDir) { Remove-Item -Recurse -Force $jdkDir }

Invoke-WebRequest -Uri $jdkUrl -OutFile $jdkZip
Expand-Archive -Path $jdkZip -DestinationPath $jdkDir -Force

$jdkHome = (Get-ChildItem -Directory $jdkDir | Select-Object -First 1).FullName
if (-not $jdkHome) { throw 'Failed to locate extracted JDK directory' }

$env:JAVA_HOME = $jdkHome
$env:Path = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:Path

& "$PSScriptRoot\..\gradlew.bat" --no-daemon --version
& "$PSScriptRoot\..\gradlew.bat" --no-daemon build -x test
