**AT/RF puts working computers and radios into Minecraft.** The PCs run real Linux inside an emulator, with a desktop, files and programs. The radios send sound, text, photos and live television through antennas, over hills and distance. Everything is built from separate pieces that you cable together, take apart and repair by hand.

![Radio stations and a photo from the game](PICTURES/radio-stations.png)

## Computers

- **Pre-built machines**: beige PCs, towers, laptops with batteries, and servers with drive bays you can slide disks out of.
- **Build your own**: an empty case, motherboards with different sockets, processors, memory, disks, graphics cards, sound cards and power supplies. The parts decide the speed, the memory and the disk space.
- **Work with your hands**: loosen the screws with a screwdriver, lift the lid and swap parts. A computer that is picked up keeps its parts and files.
- **Laptops in your hands**: click in the air to open a laptop where you stand, type on it, and press Left Alt to walk around with it open.
- **Microbloc Minestone**, the operating system, is a real Linux with a command line and a desktop. It opens pictures, sounds, texts and zip files, and you can write programs of your own in C, Lua or MicroPython. The install disc also upgrades an older computer and keeps its files.
- **3D graphics cards** draw simple 3D worlds. The small block game *Caves* is included.
- **Networks** by cable, phone line with a modem, or radio. They only reach computers in the same world, never the internet.
- **Redstone**: a serial port reads and powers any block, with drivers for 24 kinds of things such as lamps, doors, rails, bells, chests and sensors. Rules such as `when chest above 80 lamp on` run by themselves.
- **Sound cards** decide how good recordings sound.
- **Printer**: put paper in and print texts and pictures. Pages can be read, given away or hung in an item frame.

![The inside of two computers](PICTURES/inside.png)

## Radio

- Transceivers, an old tube receiver, a CB radio, a 2 meter radio and a scanner, from 100 kHz to 148 MHz in AM and FM.
- **Antennas**: 16 kinds, such as whips, dipoles, beams, loops and dishes. Each is made for its own frequencies. Height, power, distance and hills all count.
- **See the signals**: the screen of a radio or a computer shows everything on the air around you, and a **spectrum analyzer** shows how strong each signal is from 100 kHz to 1800 MHz.
- **Text** with a teletype, **photos** with a camera and a photo fax, **Morse code** with a paddle, and **sound** with a microphone that hears the game around it.
- Amplifiers, antenna tuners and switches to go in between.
- **Some radios sound better**: an old tube receiver is muffled and noisy, and the best transceiver is clear.
- A **USB receiver** and radio cards join computers to the radio. A small **USB stick** turns a laptop in your hands into a radio, and another one into a television.

![Signals on a radio](PICTURES/radio-close-up.png)

## Television

Put a studio camera on a transmitter, or carry a camcorder, and others watch it live on a television set or a computer.

![Live television](PICTURES/television.png)

## Your own files

USB drives, CDs and floppy discs take files that you pick on your real computer, such as music and pictures, so that computers in the game can use them.

- Only files that you pick or drop yourself are sent, and only to the server you play on. The mod never sends a file back to a real computer.
- Computers in the game are emulated. They can't reach the real files of a player or a server.
- **Everyone who can use a disc can read what is on it**, so don't put private files on one.
- Server owners can switch this off, limit it to operators, and set size limits in `atrf-server.toml`.

The microphone in the game never uses your real microphone.

## How to start

1. Open the AT/RF creative tab. Things are sorted by brand, and the buttons on the left show one kind at a time.
2. Place a Dellslate computer, a monitor, a keyboard and a mouse. Join the monitor with a display cable, and the other two with peripheral cables.
3. Click the power button on the case. The system takes about 20 seconds to start.
4. Click the monitor to use it, or sneak and click for the full screen. **Shift+Esc** steps away.
5. Type `minestone-help` for a list of commands.

**To see how something works, point at it in your inventory and hold W.** 24 short animations show how to set up computers, cables, radios, antennas, television and more.

Everything also has a recipe for survival.

![Everything in the mod](PICTURES/models.png)

## Good to know

- Minecraft **1.21.1** with **NeoForge 21.1.269** or newer. Players and the server both need the mod.
- This is an early version. Make a backup of worlds that you care about.
- Every computer that is switched on is emulated by the server, so many at once need a fast processor.
- All brands are made up. AT/RF has nothing to do with any real company.

## Credits

Made by Kompsos. The computers run on [Sedna](https://github.com/fnuecke/sedna) and Ceres by Florian Nücke (MIT). Minestone is built from Linux, BusyBox and other free software (GPL-2.0 and others). The animations are shown by [Ponder](https://github.com/Creators-of-Create/Ponder) by the Create Team and [Flywheel](https://github.com/Engine-Room/Flywheel) by Jozufozu (MIT), which are inside the mod file. The letters on the monitor are [Spleen](https://github.com/fcambus/spleen) by Frederic Cambus (BSD 2-Clause). The full list, with licenses, is in `THIRD-PARTY.md` in the source code and in the mod file.
