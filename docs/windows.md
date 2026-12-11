# LuaCraft on Windows 10/11

Windows is the primary target. Linux and macOS use the same Java code and a shell wrapper (`luacraft`).

## Install

1. Build or unpack the distribution. A built distribution looks like

   ```
   luacraft\
     luacraft.cmd                 entry point
     luacraft-bootstrap.ps1       downloads a private Java 21 if the PC has none
     lib\                         the CLI and boot loader (jars)
     runtime\                     loader, core, LuaJ (loaded into the game)
     examples\  docs\  README.md
   ```

   Build it with PowerShell (JDK 21 required, Gradle is bundled):

   ```powershell
   .\gradlew.bat build dist
   cd build\dist\luacraft
   ```

2. Optionally put that folder on your `PATH`, or call it by path.

No installer, no admin rights and no `.sh` scripts are needed. Everything is per user.

## First run

```powershell
.\luacraft.cmd new "$env:USERPROFILE\Desktop\my_mod"     # scaffold a mod
.\luacraft.cmd validate "$env:USERPROFILE\Desktop\my_mod"  # no Minecraft needed, instant feedback
.\luacraft.cmd run "$env:USERPROFILE\Desktop\my_mod"       # download Minecraft 1.21.11 once, then start it
```

`luacraft.cmd` works from `cmd.exe` and PowerShell. In PowerShell, put paths with spaces in quotes; do not use `~`.

The first `run` downloads the client, libraries (about 25 MB), assets (about 400 MB) and the mappings, and remaps the
jar. Later runs start immediately. When you already have the official launcher installed, files that match by SHA-1 are
copied from `%APPDATA%\.minecraft` instead of downloaded.

Your world, options and screenshots of the dev instance live in
`%LOCALAPPDATA%\LuaCraft\instances\<mod id>\`. Put extra mods (folders, `.zip`, `.luamod`) in that instance's
`luamods\` folder and they load too.

## Which Java is used

Two Javas are involved:

* **The CLI itself** runs on any Java 17+ that `luacraft.cmd` finds: `LUACRAFT_JAVA`, `JAVA_HOME`, `PATH`, then
  `%LOCALAPPDATA%\LuaCraft\bootstrap\jre`. If none exists, `luacraft-bootstrap.ps1` downloads Eclipse Temurin 21 (JRE
  zip, from `api.adoptium.net`, to `%LOCALAPPDATA%\LuaCraft\bootstrap\jre`) using PowerShell's `Invoke-WebRequest`.
* **The game** needs **Java 21**. The CLI searches `--java`, `LUACRAFT_JAVA`, `JAVA_HOME`, `PATH`, the registry
  (`HKLM\SOFTWARE\JavaSoft`, `Eclipse Adoptium`, `Microsoft\JDK`, `Azul Systems\Zulu`, `BellSoft`, `Amazon Corretto`),
  `C:\Program Files\{Java,Eclipse Adoptium,Microsoft,Zulu,...}`, `%LOCALAPPDATA%\Programs\Eclipse Adoptium`, and the
  runtimes bundled with the official launcher. If nothing is Java 21+, it downloads Temurin 21 into
  `%LOCALAPPDATA%\LuaCraft\runtimes`. `luacraft java` shows what it found, `--no-java-download` forbids downloads.

If an old Java (8, 11) is first on your `PATH`, the CLI wrapper may fail with `UnsupportedClassVersionError`: set
`LUACRAFT_JAVA` to a Java 21 `java.exe` (`$env:LUACRAFT_JAVA = "C:\Program Files\Eclipse Adoptium\jdk-21...\bin\java.exe"`).

## What is Windows-specific in the implementation

* Directories: `%LOCALAPPDATA%\LuaCraft` (home), `%APPDATA%\.minecraft` (read-only reuse). Environment variable names
  are matched case-insensitively; missing variables fall back to `%USERPROFILE%\AppData\...`.
* Natives: libraries with `natives-windows`, `natives-windows-arm64` or `natives-windows-x86` classifiers are chosen
  by OS *and* CPU architecture using Mojang's rules (`os.name`, `os.arch`).
* Class path separator `;`.
* Long command lines: the JVM is started as `java.exe @C:\...\.luacraft\jvm-client.args`; the file has one quoted
  argument per line with `\` and `"` escaped, as the JVM's `@argfiles` require (a path like `C:\Users\me\My Mods` is
  written as `"C:\\Users\\me\\My Mods"`). The command line itself is two arguments long.
* Windows file locking: downloads go to `*.part` files then move into place; the natives folder is per instance.
* Mod paths: mods can be unpacked on Windows without surprises because manifest paths use `/` only and reject
  `\`, drive letters, `..` and names ending in a dot or space.
* The Mojang `os` rules (`windows` with version regex) are evaluated; the macOS-only `-XstartOnFirstThread` is skipped.

## Verification status (honest)

I develop on Linux. What was **run on Windows**: nothing. What was done instead:

* The path logic is covered by unit tests that run on any OS by using an in-memory *Windows-flavoured* file system
  (drive letters, backslashes) via jimfs: `launcher/src/test/java/dev/luacraft/launcher/WindowsTest.java` (directories,
  case-insensitive environment lookup, argument file escaping, a full launch plan with `C:\Program Files\...` paths and
  300 libraries, natives selection for x64/arm64, registry output parsing, Java version parsing, Adoptium URLs).
* `.github/workflows/ci.yml` builds, tests, assembles the dist, validates the examples through `luacraft.cmd`, creates
  a mod in a path with spaces, and runs the headless server smoke test (`scripts/smoke-server.ps1`) on
  `windows-latest`. Those jobs exist to catch exactly what could not be tried locally.

Not verified on Windows: `luacraft.cmd` itself, `luacraft-bootstrap.ps1`, the registry queries (`reg query`), the real
class loader / JVM on a Windows file system, the client window. See [testing.md](testing.md).

## Troubleshooting

* `luacraft run ... --dry-run` prints the exact Java command and writes the argument file; run
  `& "<java.exe>" "@<argfile>"` yourself to see raw JVM errors.
* The last game output is in `<instance>\.luacraft\last-run-client.log` when run with `--json` or in smoke mode.
* Antivirus or Defender may slow the first start (many jars are read and remapped).
* Corporate proxies: downloads use the JVM's default proxy settings; pass `--jvm-arg` for the *game*, and set
  `JAVA_TOOL_OPTIONS="-Dhttps.proxyHost=... -Dhttps.proxyPort=..."` for the CLI.
