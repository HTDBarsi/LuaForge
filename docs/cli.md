# Command line reference

```
luacraft <command> [options]            (Windows: luacraft.cmd, also callable as just "luacraft" from the dist folder)
```

| Command | Purpose |
|---|---|
| `run <mod>...` | Prepare everything and start the **client** with the given mod folders/zips. |
| `server <mod>...` | Same for a **dedicated server**. `--smoke` turns it into a start-run-stop test. |
| `validate <mod>...` | Load mods *without* Minecraft: runs the Lua entrypoints against a fake host and reports content, errors and warnings. Fast, offline. |
| `pack <mod>... -o <zip>` | Write the generated resource+data pack to a zip. |
| `new <dir> [--name <id>]` | Create a starter mod. |
| `setup [--server]` | Download/remap Minecraft only. |
| `java [--install]` | List Java runtimes LuaCraft can find; `--install` downloads Temurin 21. |
| `paths` | Print the directories in use. |
| `help`, `version` | |

Global option `--json` switches stdout to **NDJSON**: one JSON object per line, each with an `event` field.
Exit codes: `0` success, `1` failure (error object printed), `2` usage error.

## What `run` does

1. Opens and validates the mods (manifest, dependencies). A broken mod stops the launch with an error naming the mod.
2. Resolves Java (see below). Minecraft 1.21.11 needs **Java 21**.
3. Downloads (once, cached) from Mojang: version manifest, client or server jar, libraries (with the OS rules for
   your platform, native libraries for the right classifier/architecture), asset index and asset objects (client),
   the logging config, and the official **ProGuard mappings**. The jar is remapped to Mojang names into
   `<home>/cache/mapped/<version>/<side>-mojmap.jar` (first time takes a few seconds).
   Files that already exist in the official launcher folder (`%APPDATA%\.minecraft` on Windows) are copied instead of
   downloaded when their SHA-1 matches; the official folder is never modified.
4. Creates/updates the instance folder (`<home>/instances/<first mod id>`, or `--game-dir`) with `luamods/`,
   `.luacraft/launch-<side>.json` (the launch descriptor: mods, jars, hook file), `.luacraft/jvm-<side>.args`
   (the JVM argument file) and `.luacraft/natives/`.
5. Starts `java @<instance>/.luacraft/jvm-client.args`. All arguments, the class paths and the main class are in the
   argument file, so the command line stays short however many libraries there are (Windows limits command lines to
   ~32k characters).
6. The game's main class is `dev.luacraft.launcher.boot.BootMain`, which builds the LuaCraft class loader, applies the
   bytecode hooks while classes load and calls the real Minecraft `main`.

`--dry-run` stops after step 4 and prints the plan (`plan` event with `--json`).

## Options

| Option | |
|---|---|
| `--java <path>` | A `java` executable or a JDK/JRE home. Must be Java 21+ for the game. |
| `--no-java-download` | Never download a runtime; fail instead. |
| `--version <id>` | Minecraft version (default `1.21.11`; hooks are written for this one). |
| `--game-dir <dir>` | Instance directory. |
| `--username <name>` | Offline player name (default `LuaCraftDev`). The UUID is the standard offline UUID. |
| `--memory <size>` | `-Xmx`, e.g. `3G`. |
| `--jvm-arg <arg>`, `--arg <arg>` | Extra JVM / game arguments, repeatable. |
| `--strict-hooks` | Fail the launch when a bytecode hook cannot be applied (instead of logging an error). |
| `--home <dir>` | LuaCraft home (or env `LUACRAFT_HOME`). |
| `--dry-run` | Prepare, print the plan, do not start. |

Server only:

| Option | |
|---|---|
| `--eula` | Write `eula.txt` with `eula=true` (you accept <https://aka.ms/MinecraftEULA>). |
| `--smoke` | Wait for "Done", run `--command`s, wait for `--expect` texts, send `stop`, and verdict. |
| `--command <cmd>`, `--expect <text>` | Repeatable smoke steps. |
| `--smoke-timeout <s>` | Startup timeout (default 300). |

A fresh server instance gets a `server.properties` suited for tests (offline mode, small view distance, no
spawn protection, no tick watchdog). An existing file is never overwritten.

## Directories

`luacraft paths` prints them. Default home:

| OS | Home |
|---|---|
| Windows | `%LOCALAPPDATA%\LuaCraft` |
| macOS | `~/Library/Application Support/LuaCraft` |
| Linux | `$XDG_DATA_HOME/luacraft` or `~/.local/share/luacraft` |

```
<home>/cache/{versions,libraries,assets,mapped}   shared downloads
<home>/runtimes/temurin-21-x64                    runtimes LuaCraft downloaded
<home>/instances/<name>/                          game directories (saves, options, luamods/, .luacraft/)
```

## Java discovery

In order: `--java`, `LUACRAFT_JAVA`, `JAVA_HOME`, `PATH`, then on Windows the registry
(`reg query` under `HKLM\SOFTWARE\JavaSoft`, `Eclipse Adoptium`, `Microsoft\JDK`, `Azul`, `BellSoft`, `Corretto`),
`%ProgramFiles%`/`%ProgramFiles(x86)%`/`%LOCALAPPDATA%` vendor folders and the runtimes bundled with the official
launcher (`%APPDATA%\.minecraft\runtime`, Store edition folder); on Linux/macOS `/usr/lib/jvm`,
`/Library/Java/JavaVirtualMachines`, sdkman; finally runtimes LuaCraft downloaded earlier. Every candidate's version is
read from its `release` file or `java -version`. If nothing suitable exists, Temurin 21 is downloaded from
Adoptium into `<home>/runtimes` (disable with `--no-java-download`).

## JSON events

Every line has `event`. Events you will see:

| `event` | When | Fields |
|---|---|---|
| `log` | status messages | `level` (`info`/`warn`), `message` |
| `progress` | downloads | `task`, `done`, `total` (bytes) |
| `setup` | `setup` finished | paths of the prepared game |
| `plan` | `--dry-run` | `command` (array), `workingDir`, `argFile`, `descriptor`, `java`, `javaMajor`, `side`, `instance`, `minecraftVersion`, `mods` |
| `launch` | just before the process starts | same fields as `plan` |
| `started` | process started | `pid` |
| `game_output` | one per line of game stdout/stderr | `line` |
| `exited` | process ended | `exitCode`, `log` (path of `.luacraft/last-run-<side>.log`) |
| `smoke` | `--smoke` verdict | `ok`, `serverStarted`, `exitCode`, `hookProblems`, `errorLines`, `missingExpected`, `log` |
| `validate` | `validate` result | `ok`, `mods`, `content`, `generatedFiles`, `errors`, `warnings` |
| `pack`, `new`, `java`, `paths` | results of those commands | |
| `error` | any failure (exit code 1) | `kind` (`usage`, `mod`, `java`, `eula`, `internal`), `message` |

A web editor would: call `validate --json` while editing, then spawn `luacraft run <folder> --json`, show `progress`
events as a progress bar and `game_output` as the console, and use `exited` to know the game ended.

## Environment variables

`LUACRAFT_HOME`, `LUACRAFT_JAVA` (Java used for both the CLI wrapper and the game), `JAVA_HOME`,
`LUACRAFT_LIB_DIR` / `LUACRAFT_RUNTIME_DIR` (override the distribution layout, used by development setups).
