# Headless dedicated-server smoke test (Windows PowerShell / pwsh). See smoke-server.sh.
# Usage: .\scripts\smoke-server.ps1 [luacraft options...]
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
& .\gradlew.bat dist -q
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$home_ = if ($env:LUACRAFT_SMOKE_HOME) { $env:LUACRAFT_SMOKE_HOME } else { 'build\smoke-home' }
Remove-Item -Recurse -Force (Join-Path $home_ 'instances') -ErrorAction SilentlyContinue
& .\build\dist\luacraft\luacraft.cmd server examples\ruby_mod examples\mob_demo examples\commands_demo tests\smoke\smoke_test `
  --eula --smoke --home $home_ `
  --expect "SMOKE_RESULT ok" --expect "SMOKE_PASS entity_death event" --expect "hooks:" `
  --smoke-timeout 300 @args
exit $LASTEXITCODE
