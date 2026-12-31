**Build a computer in Minecraft, switch it on, and real Linux starts. Then cable it to an antenna and put it on the air.**

AT/RF adds 1990s computers, radios and television that really work. You put them together by hand, from the screws to the antenna on the roof.

![A workshop with a PC, a laptop and a tower, all running](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/01-workshop.png)

## Computers you can take apart

- **Buy or build.** Start with a finished PC, tower, laptop or server, or pick an empty case and fit your own motherboard, processor, memory, disks and cards. The parts decide the speed, the memory and the disk space.
- **By hand.** Loosen two screws, open the case and swap parts. A computer that you pick up keeps its parts and files.
- **Laptops to go.** Click in the air to open a laptop where you stand, and press Left Alt to walk around with it open.

![A laptop in your hands](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/07-laptop-in-your-hands.png)

![An open tower with its parts](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/03-open-tower.png)

## Real Linux inside

Every computer runs **Microbloc Minestone**, a real Linux in an emulator, with a desktop and a command line.

- Manage files, edit texts, look at pictures and play sounds. Print them, too.
- Write your own programs in C, Lua or MicroPython.
- Fit a 3D graphics card and play *Caves*, a small block game inside the block game.
- Join computers with network cables, phone lines or radio to share files and mail. They only reach computers in the same world, never the internet.
- Control redstone: drivers for 24 kinds of things, such as lamps, doors, rails, chests and sensors, and rules like `when chest above 80 lamp on` that run by themselves.

![The Minestone desktop](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/05-desktop.png)

![Caves, a 3D game on a computer](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/06-caves.png)

## Radio with real signals

- Send sound, texts, Morse code and photos from 100 kHz to 148 MHz.
- Choose from 16 antennas, each made for its own frequencies. Height, power, distance and hills all count.
- See the signals around you on the screen of a radio, a computer or a spectrum analyzer.
- Hear the difference: an old tube receiver is muffled and noisy, and the best transceiver is clear.

![A radio station with a teletype and a photo fax](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/08-radio-station.png)

![Antennas in a field](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/12-antennas.png)

![Three stations on the screen of a radio](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/10-radio-screen.png)

## Live television

Point a studio camera at your world, or walk around with a camcorder. Others watch it live on a television set or a computer.

![A television studio on the air](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/13-television-studio.png)

## New in 0.18.0

- **Every part has a new model**, with the sockets, labels and controls that the real thing would have.
- **Animated explanations.** Point at an item in your inventory and hold **W**. 24 short scenes show how to set up and use the computers, networks, radios, antennas and television.
- **Better sound.** Recordings are clearer, and the best sound card plays them at the rate of a CD.
- **Upgrade and keep your files.** The Minestone install disc brings older computers up to date.

![An animated explanation](https://raw.githubusercontent.com/kompsos/AT-RF/cb93a3dd94c346e18f247dc22ab36f02579e8ed2/docs/curseforge/atrf/15-explanation.png)

## Your first computer

1. Open the AT/RF creative tab, or craft the pieces. Everything has a recipe.
2. Place a Dellslate computer, a monitor, a keyboard and a mouse.
3. Join the monitor to the computer with a display cable, and the keyboard and mouse with peripheral cables.
4. Click the power button on the case. The system takes about 20 seconds to start.
5. Click the monitor to use it, or sneak and click for the full screen. **Shift+Esc** steps away.

On the command line, `minestone-help` lists the commands.

## Your own files, safely

USB drives, CDs and floppy discs can take music, pictures and other files from your real computer into the game.

- Only files that you pick or drop yourself are sent, and only to the server you play on. The mod never sends a file back to a real computer.
- Computers in the game are emulated. They can't reach the real files of a player or a server.
- **Everyone who can use a disc can read what is on it**, so don't put private files on one.
- Server owners can switch this off, limit it to operators, and set size limits in `atrf-server.toml`.
- The microphone in the game never uses your real microphone.

## Before you install

- Minecraft **1.21.1** with **NeoForge 21.1.269** or newer. Players and the server both need the mod.
- This is an early version, and 0.18.0 has mostly been tested by automatic checks. Make a backup of worlds that you care about.
- The server emulates every computer that is switched on, so many at once need a fast processor.
- All brands are made up. AT/RF has nothing to do with any real company.

**Want weather on your computers?** The add-on [AT/RF Weather](https://www.curseforge.com/minecraft/mc-mods/at-rf-weather) brings radar, storm warnings and weather radio.

## Credits

Made by Kompsos. The computers run on [Sedna](https://github.com/fnuecke/sedna) and Ceres by Florian Nücke (MIT). Minestone is built from Linux, BusyBox and other free software (GPL-2.0 and others). The animations are shown by [Ponder](https://github.com/Creators-of-Create/Ponder) by the Create Team and [Flywheel](https://github.com/Engine-Room/Flywheel) by Jozufozu (MIT), which are inside the mod file. The letters on the monitor are [Spleen](https://github.com/fcambus/spleen) by Frederic Cambus (BSD 2-Clause). The full list, with licenses, is in `THIRD-PARTY.md` in the [source code](https://github.com/kompsos/AT-RF) and in the mod file.
