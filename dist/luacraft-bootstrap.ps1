# Downloads a private Eclipse Temurin 21 JRE for LuaCraft when no Java is installed (Windows).
$ErrorActionPreference = 'Stop'
$arch = if ([Environment]::Is64BitOperatingSystem) { if ($env:PROCESSOR_ARCHITECTURE -eq 'ARM64') { 'aarch64' } else { 'x64' } } else { 'x86' }
$base = Join-Path $env:LOCALAPPDATA 'LuaCraft\bootstrap'
$target = Join-Path $base 'jre'
if (Test-Path (Join-Path $target 'bin\java.exe')) { return }
New-Item -ItemType Directory -Force -Path $base | Out-Null
$zip = Join-Path $base 'jre.zip'
$tmp = Join-Path $base 'jre.tmp'
$url = "https://api.adoptium.net/v3/binary/latest/21/ga/windows/$arch/jre/hotspot/normal/eclipse"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
Invoke-WebRequest -Uri $url -OutFile $zip -UseBasicParsing
if (Test-Path $tmp) { Remove-Item -Recurse -Force $tmp }
Expand-Archive -Path $zip -DestinationPath $tmp -Force
$inner = Get-ChildItem -Path $tmp -Directory | Select-Object -First 1
if (Test-Path $target) { Remove-Item -Recurse -Force $target }
Move-Item -Path $inner.FullName -Destination $target
Remove-Item -Recurse -Force $tmp
Remove-Item -Force $zip
Write-Host "Installed Java 21 to $target"
