# AT/RF Weather

Connects [AT/RF](https://github.com/kompsos/AT-RF) computers and radios to ProtoManly's Weather. Minecraft 1.21.1, NeoForge.

It needs both mods: AT/RF 0.17.0 or newer and exactly ProtoManly's Weather 0.17.24-alpha, because other versions may work differently inside. It only calls them. It contains nothing of either.

## Weather on a computer

1. Put a serial port on a radar, a weather station or one of the blocks below, as with any other device, and connect it to a com port of the computer. From then on the computer runs the radar or the station: a right-click does nothing there, and the radar no longer draws its own map above it. Unplug the cable to get both back.
2. Put the **AT/RF Weather Suite Disc** in the disc drive and pick **Install Weather** in the start menu, or type `sh /drives/cd/install`. Pick the parts you want. Nothing else on the computer changes. Run it again to add parts or leave some out.
3. Open **Weather** in the start menu, or type `weather`.

| Part | What it is |
| --- | --- |
| Reports | the weather, storms and warnings as text |
| Screen | weather, radar and storms as pictures, needs a graphics card |
| Radio | run a weather transmitter and read a receiver |
| Forecast | the forecast model, for servers |

Computers with a system older than AT/RF 0.15.1 don't show the disc or Weather in the start menu. There, type the commands.

There are five pages: the weather now, the radar (rain or velocity, with storms and where they go), a list of storms with the time until they are here, the forecast, and the radio. The radar needs a finished WSR-88D dish when the settings of ProtoManly's Weather ask for one. Without a graphics card, the same is there as text: `weather now`, `weather storms`, `weather alerts`. `weather help` lists all commands.

The screen shows what is new many times per second, more often on a faster processor: 4 times at 25 MHz, 11 at 75 MHz and up to 20 on the fastest. `weather speed` measures it. A computer that has the programs from an older disc keeps them until you run Install Weather again.

Programs of your own can read the files in `/mnt/atrf/weather`. The source of the screen and of the forecast is on the disc.

## Davistone StormStick

A radar and weather station for the USB socket of a computer, made for a laptop in your hands. With the stick in the other hand, sneak and use the laptop in the air to plug it in. With that hand empty, the same takes it out. It sees the weather around you while you walk. It pays for being small: its radar sees 512 blocks instead of 2048, one spot of its picture is about 43 blocks wide and its values are rougher, a turn takes 12 seconds instead of 6, a forecast can't be made from it, and the battery of the laptop lasts half as long. It takes the only USB socket. An instrument on a cable goes first.

## Weather radio

- **Crownstone FM-100**: a transmitter. It reads the weather, warnings and the forecast aloud on one of the seven weather channels, 162.400 to 162.550 MHz, all day. A warning starts with data bursts and a tone. Every seventh day at about 11 in the morning there is a short weekly test, which doesn't wake receivers on standby. Click: on or off, and its green lamp shows which. Sneak and click: next channel. From a computer: `weather say Hello`, or type on the Radio page.
- **Midlandia WR-120**: a receiver. Click: off, on, or standby, where only warnings are heard. It shows the text, its lamp lights and it gives a redstone signal during a warning. Other AT/RF radios can hear the station too.

A transmitter that is on keeps its chunk loaded while nobody is near, also right after the server starts. `chunks.keepLoaded = false` in `atrf_weather-server.toml` turns that off.

The broadcasts are made from the weather in the game, not from the internet.

## Forecast

`weather forecast` needs a server processor, at least 64 MB of memory and a radar. It compares two radar pictures, moves the rain on in eight slightly different ways and counts how many of them bring rain. `weather forecast auto &` repeats it every two minutes. It looks ten minutes ahead and is only roughly right: it knows nothing of storms that have not formed yet, or of rain beyond the radar.

## Animated explanations

If the Ponder mod is there, hold its key (W) over the transmitter, the receiver, the stick, the disc, a radar or a weather station to see how they are used.

## Build

Put a jar of AT/RF built from its newest `main` (`gradlew jar` makes `build/libs/atrf-0.18.0.jar`) and `pmweather-1.21.1-0.17.24-alpha.jar` into `libs`, then:

    gradlew build        makes build/libs/atrf_weather-0.5.0.jar and tries the programs on an emulated computer
    gradlew runClient    starts the game with all three mods
    gradlew runCheck     tries the parts on a server without a window
    tools/loadedcheck.sh restarts a server without players and checks that what is on keeps running
    tools/selftest.sh    plays the animated explanations in the real game, in a window that is never shown

`python tools/make_assets.py <AT/RF source folder>` draws the textures and models again.
