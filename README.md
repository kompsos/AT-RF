# AT/RF

Real computers for Minecraft, from the age of beige boxes. By Kompsos.

Minecraft 1.21.1, NeoForge 21.1.269 or newer. Version 0.18.0.

## Try it

To play with the mod, put its file in the `mods` folder of a Minecraft 1.21.1 with NeoForge.

To run it from this folder, with Java 21 installed, double-click `Play AT-RF.bat`, or run `.\gradlew.bat runTestWorld`. The game opens in a test world with a
compact setup on a bench, a setup with every piece in its own block, a computer to take apart, a laptop, an
empty case with a barrel of parts to build your own, and two radio stations behind it all. The book in
the hotbar has the steps. Every version makes a new
test world of its own, in `run/saves`.

`Play AT-RF.bat` starts the last version that passed every check. `Play AT-RF untested.bat` starts the newest
work, from an `untested` folder that is not on GitHub. That one compiles and nothing more is promised. It has its own worlds and
settings in `untested/run`, so it can't harm the stable ones.

| Command | What it does |
| --- | --- |
| `.\gradlew.bat runTestWorld` | Opens the test world |
| `.\gradlew.bat runClient` | Opens the title screen |
| `.\gradlew.bat build` | Tests the computer outside the game, then puts the mod in `build/libs` |
| `.\gradlew.bat assemble` | The same without the test |
| `.\gradlew.bat buildMinestone` | Rebuilds the operating system after a change in `minestone/` |
| `sh tools/selftest.sh` | Plays through the test bench by itself, in a window that is never shown |

## What is in the mod

- **Dellslate System 433D**: a pre-built PC with an Inblock i486DX at 33 MHz, 32 MB of Kingstone memory and
  a 40 MB Seagravel disk. It boots real Linux, called Microbloc Minestone. Files stay on the disk when the
  world closes and when the computer is picked up.
- **Toshibamboo Stalklite 425**: a laptop with an Inblock i486SL at 25 MHz, a flat screen, a keyboard with a
  pointer in it, and a battery that lasts 40 minutes. A redstone signal at the laptop charges it. It keeps
  running when it is shut. Turn it over with a screwdriver to swap its memory, disk and battery.
- **Blockway 2000 P5-75**: a pre-built tower with an Inblock Pentablock at 75 MHz.
- **Animated explanations**: point at an item in an inventory and hold W to watch how it is used, in 26 short scenes. They
  are shown by Ponder, the library from Create, which is inside the mod file.
- **Laptops in your hands**: right-click in the air with a laptop to open it where you stand, and right-click a surface to
  put it down. Click its power button, type, and press Shift+Esc or click the top edge of the screen to close it. Shift-click
  the screen for the full screen. It stays on with its lid closed while you carry it, and goes on when you put it down.
  Press Left Alt to walk around with it open, and Left Alt or a right-click to type again. The key is in the controls settings.
  It saves its files and stops when it leaves your inventory. Cables, discs and parts need it on a surface.
- **Compick Prismario**: a faster laptop with a 60 minute battery and a disc drive in its side.
- **Chestec Pallet 300**: an empty tower for a computer of your own. Fit a Gigablock or Asustone motherboard first, then
  the processor, memory, disk, graphics card and power supply. A processor has to match the socket of the board, and
  the power supply has to be strong enough.
- **Hewlett-Pickaxe Netherserver LC** and **Sunflower Ultra Petal 2**: servers with six drive bays in the front. Disks slide in
  and out. Their system starts with its services running.
- **Minestone install disc**: put it in the drive of a computer to install the system. Setup asks for the disk, the
  type (minimal, workstation or server) and a name. `system`, `package` and `service` change it later.
- **Upgrading an older computer**: put the install disc in, switch on, press Enter to start from the disc, and choose "Upgrade, keep my files".
  It replaces the system and keeps your files, programs, drivers and settings. System programs that you changed are saved in `/root/before-upgrade`. If the
  power goes out halfway, start from the disc again and it goes on. A disk that was damaged before can't be repaired, so copy the world first when in doubt.
- **Dellslate 14 monitor, keyboard and mouse**: separate pieces. Put them in blocks of their own, or
  click them onto the computer to share its block. Either way they need a **Display Cable** or a
  **Peripheral Cable** (8 blocks) to work. A monitor faces you when you place it, in 16 directions like a sign.
- **Placing exactly**: gear goes into the middle of a block as usual. Sneak while you place it and it stands exactly where you point, turned the way
  you look. An outline shows where. Several pieces share one block as long as they fit, also on top of each other: with one there, just click
  the floor beside it. Each piece keeps its own cables, clicks and drops, and breaking takes only the one you look at.
- **Serial ports** are as large as the side of the block they are on: the whole side of a full block, half of a slab, the thin post of a fence.
- **Other monitors**: a Dellslate 12 that shows everything in amber, a Stony Multiscan 17, a Dellslate MultiSync 21 that is too large to stand on a computer, and
  the Dellslate 15 flat panel.
- **Using it**: click the monitor or keyboard to use the computer in the world. Sneak and click for the full
  screen.
- **Parts**: loosen the two screws with a screwdriver, lift the lid, and swap the processor, memory, disks,
  graphics card and power supply by hand. The parts decide the speed, the memory and the disk space.
- **The desktop**: with a graphics card, a keyboard and a mouse, Minestone starts to windows and icons: files, a text editor,
  a terminal, a driver window and settings. F10 goes back to the command line, and `system start text` always starts there.
  The graphics card decides the size of the picture and the number of colors.
- **3D cards**: the OCS Obsidian 3D draws solid shapes, and the Mvidibloc Rivet also puts pictures on them. Other cards draw
  lines instead. `caves` is a small block world to try them with, and `/usr/share/desktop/caves.c` shows how it is made.
- **Network**: fit a 3Cobble EtherStone or IronLink, and run a **Network Cable** (32 blocks) to a **3Cobble hub** or
  another computer. `network`, `files`, `mail` and the Network window find the other computers and share files and mail. Nothing
  leaves the game: the network only reaches computers in the same world.
- **Phone**: a 3Cobble Dialstone or Courier modem and a **Phone Cable** (16 blocks) to a **Phone Jack** call the number of any other jack.
- **Sound**: the Creeptive Noteblaster plays songs. `play` lists them. The card decides how good recordings sound: the Noteblaster 16 plays 22,050
  samples in a second, the Noteblaster 32 plays 44,100 as a CD does, and the Creeptive Music Card only plays songs. Computers with a
  system from before 0.18.0 play recordings at the old rate, with less noise.
- **Radios**: the Kenwoodland TS-440S sends and receives from 1.8 to 30 MHz and from 144 to 148 MHz in AM, FM, sideband (LSB and USB) and
  Morse (CW). The Kenwoodland S-38 is an old tube receiver that needs some seconds to get warm. An antenna on an **Antenna Cable** (48 blocks) makes them hear far, and
  sending needs one. Without it, receivers and televisions only pick up strong stations nearby. Click the knobs to use them, or sneak and click for the close-up, which
  shows the signals nearby on the Kenwoodland. A lever that powers it keys a tone, for Morse code.
- **Modes**: two radios have to use the same one. FM is clear until it is gone, AM hisses with distance and stations on one frequency whistle, sideband reaches
  farther but sounds odd until it is tuned to some 30 Hz (hold Alt while you turn the wheel), and Morse reaches farthest. People use LSB below 10 MHz and USB above.
- **How far**: short waves come back from the sky and reach thousands of blocks, the low ones at night and the high ones by day. Everything above 30 MHz ends
  a little behind the horizon, so height helps. Hills, caves, long cables and an antenna for other frequencies take a part. Thunderstorms crash on AM, and a radio that sends
  disturbs sets right next to it. The close-up of a radio that sends shows how well the antenna fits as SWR: near 1 is good, and above 2 it sends with less power.
- **Radio stations**: a Stony FM-98 transmitter with an antenna sends the sound of its **Audio Cable**, from a microphone or a computer, on 88.1 to 107.9 MHz for as long as it is on.
  The Stony Boomblock plays it without any cable and is heard 32 blocks away. The scanner and the USB receivers get these stations too.
- **Antennas**: the Cactuscraft Spine whip hears all around, the Cactuscraft beam reaches farther where it points, from 50 to 230 MHz. Height and
  power help. Hills and distance add noise, and two stations on one frequency disturb each other.
  Fourteen more kinds have frequencies they are made for: dipoles, an inverted V, a loop, a ground plane, a J-pole, a discone, a turnstile, a
  log periodic, a quad, a helix, a dish, and a telescope and rabbit ears that a click pulls out and a sneak click pushes in, which changes what they are
  best at. The tooltips say which frequencies. All hang on a wall when you click the side of a block.
- **More radios**: the Kenwoodland CB with its 40 channels, the 2100 for the 2 meter band, and the Redstone Shack Scanner, whose scan button runs through all frequencies and
  stays at a station for as long as there is something to hear.
- **How good a radio sounds**: the Kenwoodland S-38 and CB are muffled and a bit noisy, and all others have less
  noise. Stations between 88 and 108 MHz are the clearest, with high tones when a computer sends a good recording. A weak signal hisses on all of them.
- **Between radio and antenna**: a Kenwoodland amplifier (ten times the power), a tuner (an antenna works far outside its frequencies) and a switch for
  three antennas go into the antenna cable.
- **Morse**: click the left half of the Kenwoodland paddle for dots and the right half for dashes. It tells you what you sent.
- **Unplugging**: click a plug to take it out and hold that end, or sneak and click it to take the whole cable.
- **Text by radio**: the Xerocks 32 teletype sends what you type as two tones, and prints what the radio hears. Join it to a radio with an
  **Audio Cable** (16 blocks). Paper takes the print.
- **Microphone**: join a Stony 55 to a radio or a television transmitter with an **Audio Cable**. It picks up the sounds of the game around it, such as mobs,
  footsteps, note blocks, jukeboxes and the speakers of computers, and the radio sends while there is something to hear. Click it to switch it
  off. It never uses the real microphone of a player. Rain, water and other sounds that only exist in a player's own game are not picked up.
- **Photos by radio**: the Stony 600 takes photos on paper. Lay one on a Xerocks Telecopier that is joined to a radio, and it goes out line by
  line as sound. The one at the other end prints it.
- **Computers by radio**: fit a Redstone Shack SkyLink card, or put a TNC-1200 adapter box between a serial port and a radio. `radio` shows
  what it does, `radio say` and `radio listen` are for text, `radio photo` for photos, `radio network on` joins the
  computers' network over the air, and `radio screen` shows it all. A Telecopier joined straight to the card scans and prints.
  Computers from before 0.8.1 get these commands when their system is upgraded from the disc.
- **Files on computers**: `open` shows or plays a file with the program that fits it, and so does a double click in Files. `view` shows PNG, JPEG, GIF
  and BMP pictures, `zip` and `unzip` pack and unpack, `play` plays `.wav` files, and `radio play` sends one through a radio card. Computers from
  before 0.10.0 need their system upgraded from the disc.
- **Printer**: join a Xerocks LX-300 to a serial port with a **Serial Cable** and click it with paper. `print FILE` prints a text or a picture,
  `ls | print -` prints what a command says, and the editor of the desktop has a Print button. Click the printer to take the pages. Use one in the
  air to read it, or put it in an item frame.
- **Spectrum analyzer**: a Hewlett-Pickaxe 8591 with an antenna shows every signal from 100 kHz to 1800 MHz and how strong it is. Its knob moves along
  the frequencies and the keys below it zoom. Click its screen for the close-up, with markers, a history and the strongest signals.
- **Your own files**: use a Verbatlith Cruiser USB drive (64 MB), a Verbatlith CD-RW (650 MB) or a Verbatlith floppy disc (1.4 MB) in the air, and pick files
  from your real computer or drop them on the window. A USB drive goes into the socket in the front of a PC or the side of a laptop, a CD into the disc
  drive, and a floppy disc into the Verbatlith Slab, an external drive with a **USB Cable**. The computer finds them in `/drives`, and with the
  Drives button in Files. It can write to USB drives and floppy discs, and only read CDs. MP3, OGG, FLAC and WAV sounds become WAV files that the
  computers can play, as good as the room on the disc allows (a minute of the best takes 5.3 MB), and large pictures get smaller. Switch Convert off to keep files as they are. Then
  `towav song.mp3` makes a WAV file of it on the computer itself, which takes about twice as long as the sound. So does opening it in Files.
  Computers from before 0.11.1 only get this when their system is upgraded from the disc.
- **USB receiver**: the Redstone Shack SmartStone needs no radio. An **Antenna Cable** goes straight into it, and a **USB Cable** (8 blocks) to the USB
  socket that every computer has. It hears from 500 kHz to 1766 MHz and cannot send. `radio scan` lists what is on the air, `radio mode` chooses the mode, `radio pick`
  tunes to the nearest signal, and `radio screen` shows up to 8 MHz at once. Text and photos that it hears are decoded as with a card.
- **Sticks for a laptop in your hands**: the Redstone Shack Pebble is a radio and the Stony PocketTV a television, each in the USB socket itself, with no
  cable. Sneak and use the laptop in the air with a stick in the other hand to put it in, and with that hand empty to take it out. Then open `radio screen`
  or Television as with the SmartStone. They pay for being so small: their stub antenna hears a quarter as far as a whip and the walls around you count, the
  Pebble shows at most 1 MHz at once, their speaker is only heard within 8 blocks, and the battery lasts two thirds as long with the radio and half as long
  with the television. They only receive, and there is one socket, so it is one stick at a time.
- **Television**: join a Stony StudioCam to a Stony TV-100 transmitter with a **Video Cable** (24 blocks), and the transmitter to an antenna.
  Click the camera to aim it where you look, sneak and click to zoom. A Stony Trinibrick with an antenna shows channels 2 to 69, and snow and
  ghosts when the signal is weak. Sound for the channel comes from the audio cable of the transmitter. A camera also plugs straight into a
  television: that is the VIDEO channel, before 2 and after 69. Click the buttons at the right of the set, or sneak and click for a close look.
- **Other televisions**: the Stony Vegarock is large, flat and expensive, and has the sharpest picture. The Daewood has a video recorder: click it with a
  Memorock cassette, and use the buttons below the slot. A cassette holds 5 minutes of picture and sound, and a new recording in the middle wipes what comes after.
  Recordings take at most 1 GB in a world. For emergencies there are two small black and white ones with an antenna of their own: the Memorock Portavision, and the
  Mulestang Deluxe, which also plays FM and medium wave.
- **Camcorder**: use the Stony Handycart, and what you see goes out live on channel 3 to 13, for sets that aren't far away.
- **Television on computers**: a Stony WinTV card has an antenna and a video socket, and the SmartStone gets television too. Open Television
  on the desktop, or type `tv` (computers from before 0.9.0 need their system upgraded from the disc). The video socket of the card also gives out the computer's own screen, so a transmitter can send that.
- **Cables** find their own way along floors and walls and never go through a block. If there is no way, or not enough cable, they say so. Use a cable in the air to lay it by hand instead: click the points it should pass,
  sneak and click to take the last one away.
- **Working on a computer**: you lean in and your hands turn the screwdriver and move the parts. Others see you type and use the mouse. Switch View Bobbing off to stay upright.
- **Leaving a computer**: Shift+Esc steps away. Plain Esc goes to the program on its screen.
- **Battery**: a laptop shows its charge on the taskbar. Click it for details. Computers from before 0.6.2 get this
  when their system is upgraded from the disc.
- **Creative tab**: sorted by brand, with a banner above each. Buttons on the left show one kind of thing, the logos on the right jump to a brand,
  and the search field also finds brands and what a thing is for.
- **Analog Serial Port** and **Serial Cable** (16 blocks): read and power any block from one of the four com ports.
- **Drivers** for 24 kinds of redstone things, such as lamps, doors, rails, bells, dispensers, chests, daylight sensors and sculk sensors. `driver available` lists them.
- **Automation**: `when chest above 80 lamp on` does something each time a sensor passes a number, and `automation add` keeps such a rule running, also
  after a restart. Printing, drivers and automation need the system of 0.14.0, so upgrade older computers from the disc.
- **Add-ons**: other mods can bring discs with software (`kompsos.atrf.api.SoftwareDisc`) and give computers files (`ComputerAddon`). Put the disc in the drive and
  pick its entry in the start menu. On computers whose system is older than 0.15.1, type `sh /drives/cd/install` instead.

A pre-built computer takes memory, disks and cards from any brand, but only its own maker's motherboard and power
supply. A computer that is picked up keeps its parts, and its item looks the way it was left: a shut laptop stays shut.

## Files from outside, and safety

- Only a file that a player picks or drops goes into the game. The server has no way to ask for one, and no message sends a file back to a real computer.
- The server keeps the files under numbers in `atrf/media` in the world folder. Their names are cleaned and never used as paths on the real disk, and nothing on the
  server opens or runs them. The computers in the game are emulated, and see the contents of discs only through the emulator.
- Everyone who can use a disc can read what is on it. Files on a disc that is thrown away stay in `atrf/media`.
- A copy of a disc made in creative mode is the same disc, with the same files.
- The server settings are in `atrf-server.toml`: `uploads.enabled`, `uploads.permissionLevel` (2 is for operators only), `uploads.largestFileMb`,
  `uploads.kilobytesPerSecond` for each player, `discs.totalMb` for all discs together, `chunks.keepLoaded`, and for radio and television `radio.reach`
  (2 is twice as far), `radio.dayAndNight`, `radio.estimateLand`, `radio.weather` and `radio.interference`.

## Running while nobody is there

A computer that is on, a television or radio station that is on and a radio that is on and can send keep their chunk loaded,
also right after the server starts, and with it the chunks of their antenna. They let go a few seconds after they are switched off, and
right after they are taken away. A laptop in the hands of a player doesn't do this. `chunks.keepLoaded = false` turns it off for the whole server.

## Where things are

| Folder | Contents |
| --- | --- |
| `src/main/java/kompsos/atrf/vm` | The computer itself. Knows nothing about Minecraft |
| `src/main/java/kompsos/atrf/block`, `client`, `net` | Blocks, what players see, and network messages |
| `src/main/java/kompsos/atrf/dev`, `src/selftest` | The test world and the automatic check |
| `src/main/java/kompsos/atrf/client/ponder` | The animated explanations. After a change of their words, run `ATRF_ONLY=ponder sh tools/selftest.sh` and then `python tools/ponder_texts.py` |
| `minestone` | What Microbloc Minestone adds to Linux. `released` lists the fingerprints of all system files so far, for the upgrade. `buildMinestone` adds the new ones, so commit it together with `disk.img.gz` |
| `tools/make_assets.py` | Draws the textures and writes the models and recipes |

Other people's work is listed in [THIRD-PARTY.md](THIRD-PARTY.md).

## License

AT/RF is Copyright (c) 2026 Kompsos, all rights reserved. The parts by other people keep their own licenses, listed in
[THIRD-PARTY.md](THIRD-PARTY.md).
