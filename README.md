# AT/RF Weather

Connects [AT/RF](https://github.com/kompsos) computers and radios to ProtoManly's Weather. Minecraft 1.21.1, NeoForge.

It needs both mods: AT/RF 0.15.0 or newer and ProtoManly's Weather 0.17.24-alpha or newer. It only calls them. It contains nothing of either.

## Weather on a computer

1. Put a serial port on a radar, a weather station or one of the blocks below, as with any other device, and connect it to a com port of the computer.
2. Open **Weather** in the start menu, or type `weather`.

There are five pages: the weather now, the radar (rain or velocity, with storms and where they go), a list of storms with the time until they are here, the forecast, and the radio. The radar needs a finished WSR-88D dish when the settings of ProtoManly's Weather ask for one. Without a graphics card, the same is there as text: `weather now`, `weather storms`, `weather alerts`. `weather help` lists all commands.

Programs of your own can read the files in `/mnt/atrf/weather`. The source of the screen and of the forecast is in `/mnt/atrf/weather/source`.

## Weather radio

- **Crownstone FM-100**: a transmitter. It reads the weather, warnings and the forecast aloud on one of the seven weather channels, 162.400 to 162.550 MHz, all day. A warning starts with data bursts and a tone. Click: on or off. Sneak and click: next channel. From a computer: `weather say Hello`, or type on the Radio page.
- **Midlandia WR-120**: a receiver. Click: off, on, or standby, where only warnings are heard. It shows the text, its lamp lights and it gives a redstone signal during a warning. Other AT/RF radios can hear the station too.

The broadcasts are made from the weather in the game, not from the internet.

## Forecast

`weather forecast` needs a server processor, at least 64 MB of memory and a radar. It compares two radar pictures, moves the rain on in eight slightly different ways and counts how many of them bring rain. `weather forecast auto &` repeats it every two minutes. It looks ten minutes ahead and is only roughly right: it knows nothing of storms that have not formed yet, or of rain beyond the radar.

## Build

Put `atrf-0.15.0.jar` and `pmweather-1.21.1-0.17.24-alpha.jar` into `libs`, then:

    gradlew build        makes build/libs/atrf_weather-0.1.0.jar and tries the programs on an emulated computer
    gradlew runClient    starts the game with all three mods
    gradlew runCheck     tries the parts on a server without a window

`python tools/make_assets.py <AT/RF source folder>` draws the textures and models again.
