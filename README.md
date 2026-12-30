# AT/RF

Real computers for Minecraft, from the age of beige boxes. By Kompsos.

Minecraft 1.21.1, NeoForge 21.1.269 or newer. Version 0.1.0.

## Try it

Double-click `Play AT-RF.bat`, or run `.\gradlew.bat runTestWorld`. The game opens in a test world with a
computer, a lamp and a lever on a bench. The book in the hotbar has the steps. Every version makes a new
test world of its own, in `run/saves`.

| Command | What it does |
| --- | --- |
| `.\gradlew.bat runTestWorld` | Opens the test world |
| `.\gradlew.bat runClient` | Opens the title screen |
| `.\gradlew.bat build` | Tests the computer outside the game, then puts the mod in `build/libs` |
| `.\gradlew.bat assemble` | The same without the test |
| `.\gradlew.bat buildMinestone` | Rebuilds the operating system after a change in `minestone/` |
| `sh tools/selftest.sh` | Plays through the test bench by itself, in a window that is never shown |

## What is in 0.1.0

- **Dellslate System 433D**: a pre-built PC with an Inblock i486DX at 33 MHz, 32 MB of Kingstone memory and
  a 40 MB Seagravel disk. It boots real Linux, called Microbloc Minestone. Files stay on the disk when the
  world closes and when the computer is picked up.
- **Analog Serial Port**: goes on any side of any block. It powers that block and reads its signal.
- **Serial Cable**: joins a port to one of the four com ports of a computer, up to 16 blocks away.
- **Drivers** for lamps, doors, pistons, levers, buttons and sensors.

## Where things are

| Folder | Contents |
| --- | --- |
| `src/main/java/kompsos/atrf/vm` | The computer itself. Knows nothing about Minecraft |
| `src/main/java/kompsos/atrf/block`, `client`, `net` | Blocks, what players see, and network messages |
| `src/main/java/kompsos/atrf/dev`, `src/selftest` | The test world and the automatic check |
| `minestone` | What Microbloc Minestone adds to Linux |
| `tools/make_assets.py` | Draws the textures and writes the models and recipes |

Other people's work is listed in [THIRD-PARTY.md](THIRD-PARTY.md).
