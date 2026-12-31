**A tornado is coming. Watch it on the radar of a 1990s computer.**

AT/RF Weather joins two mods. [AT/RF](https://www.curseforge.com/minecraft/mc-mods/at-rf) adds computers that run real Linux, and radios. [ProtoManly's Weather](https://modrinth.com/mod/protomanlys-weather) adds the storms. With this add-on, your computers and radios can follow them.

![A storm chaser's laptop with a tornado behind it](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/01-storm-chaser.png)

## Radar on your screen

- Follow rain and wind on a live radar, with the storms marked on it.
- Read the temperature, pressure and wind, and get tornado warnings that tell you where the storm is and what to do.
- Prefer the command line? Everything is there as text too.

![A weather office with a radar on the screen](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/04-weather-office.png)

![Rain on the radar](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/05-radar-rain.png)

![Wind on the radar](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/06-radar-wind.png)

## Take it with you

The **StormStick** is a small radar and weather stick for the USB socket of a laptop. It reaches 512 blocks and works without any cable, so you can chase a storm with it.

![The StormStick in a laptop](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/02-stormstick.png)

## Weather radio

- The **transmitter** reads out conditions, storms and warnings in a synthetic 1990s voice, on seven channels.
- A new warning interrupts with an alert tone.
- The **receiver** can stay silent until there is a warning, and gives a redstone signal while one is active. Let it ring a bell, or close the shelter doors.

![The receiver's red lamp is lit by a tornado warning](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/08-weather-radio.png)

## What comes next?

A server-class computer can work out a rough forecast for the next ten minutes. It can't foresee storms that haven't formed yet.

![A forecast](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/10-forecast.png)

## New in 0.5.0

- New models for the transmitter, the receiver, the StormStick and the disc.
- Three animated explanations: point at an item in your inventory and hold **W**. They need AT/RF 0.18.0 or newer.

![An animated explanation](https://raw.githubusercontent.com/kompsos/AT-RF/11270a5e930f7366014fe72440302a73fe5c9f2e/docs/curseforge/weather/12-explanation.png)

## Set it up

1. Install AT/RF and ProtoManly's Weather as well. See the versions below.
2. Set up an AT/RF computer with a graphics card.
3. Put an Analog Serial Port on a radar or weather station from ProtoManly's Weather, and join it to the computer with a Serial Cable. Or plug in a StormStick.
4. Put the add-on's disc in the drive, run **Install Weather** and pick the parts you want.

While a cable is plugged in, the computer has taken over the radar: a click no longer opens it, and it stops drawing its own map. Unplug the cable to use it by hand again.

| Part | Needs |
| --- | --- |
| Current weather and warnings | A radar, weather station, METAR, StormStick or this add-on's transmitter |
| Radar and storms | A radar or StormStick |
| Forecast | A server processor, at least 64 MB of memory and a radar on a cable |
| Weather screen | A graphics card; the text commands work without one |

The disc, StormStick, transmitter and receiver all have recipes, and are in the AT/RF Weather creative tab.

## Versions

| What | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.269 or newer |
| [AT/RF](https://www.curseforge.com/minecraft/mc-mods/at-rf) | 0.17.0 or newer, best with 0.18.0 |
| [ProtoManly's Weather](https://modrinth.com/mod/protomanlys-weather) | 0.17.24-alpha for 1.21.1 NeoForge |

Both mods are required and are not included in this download.

## Known limits

- ProtoManly's Weather is an alpha, and an update to it can break this add-on. Version 0.5.0 was built for 0.17.24-alpha.
- The StormStick is weaker than a full radar on purpose: a shorter reach, a coarser and slower picture, no forecast and half the battery life.
- Playing with several people at once has not been tested yet.

## Credits

The weather itself is the work of ProtoManly, creator of ProtoManly's Weather. This is a separate add-on by Kompsos. It contains none of that mod's code or files, so please [download it from its own page](https://modrinth.com/mod/protomanlys-weather).

AT/RF and AT/RF Weather are by Kompsos. All Rights Reserved.
