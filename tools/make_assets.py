"""Draws the textures and writes the models, recipes, names and loot tables of AT/RF Weather.

Run from the project folder: python tools/make_assets.py <folder of the AT/RF source code>
It draws with AT/RF's own tools, so that both mods look alike. Needs Pillow.
"""
import gzip, json, struct, sys
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(sys.argv.pop(1)) / "tools"))
import make_assets as art

ID = "atrf_weather"
RES = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS, DATA = RES / f"assets/{ID}", RES / f"data/{ID}"
art.ASSETS = ASSETS
write, tint = art.write, art.tint
RED, DIM, GREEN, DARK, GLASS, AMBER = (236, 48, 38), (92, 26, 24), (108, 232, 108), (34, 66, 38), (142, 160, 118), (240, 170, 50)


class Atlas(art.Atlas):
    def model(self, name, shift=(0, 0, 0), **extra):
        super().model(name, shift, **extra)
        path = ASSETS / f"models/{name}.json"
        path.write_text(path.read_text(encoding="utf-8").replace("atrf:block/", f"{ID}:block/"), encoding="utf-8", newline="\n")


def transmitter(name, lamp, on=False):
    """A steel cabinet with three drawers, as in the hut below a mast: the exciter, the voice with its meters, and the amplifier. The mast stands on an insulator."""
    a = Atlas(name, 512, 4)
    a.rng.seed("crownstone_fm100")  # Only the lamps are different, and not the metal.
    body, panel, line, silver = (74, 80, 92), (196, 200, 204), (120, 126, 134), (206, 210, 216)

    def exciter(g):  # 22 by 7. The frequency in amber, and keys below it
        g.rect(2, 1, 13, 4, (22, 20, 20)); g.art(3, 2, ("a.aa.a.aa",), {"a": AMBER}); g.dot(4, 3, (120, 82, 30)); g.dot(8, 3, (120, 82, 30))
        for x in range(2, 13, 3): g.rect(x, 5, x + 2, 6, line)
        g.rect(15, 5, 20, 6, (52, 116, 176))

    def voice(g):  # 22 by 7. Two meters and a knob
        for x, n in ((2, 2), (9, 4)):
            g.rect(x, 1, x + 6, 5, (240, 232, 204)); g.rect(x, 1, x + 6, 2, (206, 196, 164))
            for k in range(1, 5): g.dot(x + k, 2, (196, 56, 40) if k == 4 else (84, 78, 70))
            g.dot(x + n, 3, (40, 40, 44)); g.dot(x + (n + 2) // 2, 4, (40, 40, 44))

    def power(g):  # 22 by 9
        for y in range(1, 8, 2): g.rect(4, y, 18, y + 1, (66, 70, 78))
        for x in (1, 20): g.dot(x, 1, line); g.dot(x, 7, line)
    slits = art.px(lambda g: [g.rect(3, y, g.w - 3, y + 1, tint(body, -34)) for y in (*range(4, 11, 2), *range(g.h - 8, g.h - 2, 2))])

    def behind(g):  # A door with a handle, and a fan
        art.fan(g, 11, 8, 4.4, (110, 114, 122), (72, 76, 84)); g.ring(11, 8, 4.7, silver); g.ring(11, 8, 2.4, silver, 0.8)
        for y in range(17, g.h - 3, 2): g.rect(4, y, g.w - 4, y + 1, tint(body, -34))
    a.box([2.3, 0.5, 2.6], [13.7, 13, 13.8], body, paint={"south": art.px(behind), "east": slits, "west": slits}, mat="metal")
    a.box([2, 0, 2.2], [14, 0.6, 14], tint(body, -24), mat="metal"); a.box([2, 13, 2.2], [14, 13.5, 14], tint(body, 10), mat="metal")
    for x in (2, 13.5): a.box([x, 0.6, 2.1], [x + 0.5, 13, 2.8], tint(body, 14), mat="metal")
    for y0, y1, draw in ((9.6, 12.9, exciter), (5.9, 9.4, voice), (0.8, 5.7, power)): a.box([2.6, y0, 2.1], [13.4, y1, 2.6], panel, skip=("south",), paint={"north": art.px(draw)}, mat="metal")
    for x in (3.0, 12.6): a.box([x, 1.8, 1.6], [x + 0.4, 4.7, 1.8], silver, mat="flat"); a.box([x, 1.8, 1.8], [x + 0.4, 2.2, 2.1], silver, skip=("south",), mat="flat"); a.box([x, 4.3, 1.8], [x + 0.4, 4.7, 2.1], silver, skip=("south",), mat="flat")
    for k in (1, 0.72): a.box([4.4 - 0.75 * k, 7.7 - 0.75 * (1.72 - k), 1.5], [4.4 + 0.75 * k, 7.7 + 0.75 * (1.72 - k), 2.1], (46, 48, 54), skip=("south",))
    a.box([3.6, 11, 1.85], [5.4, 12.6, 2.1], (52, 55, 62), skip=("south",)); a.box([3.9, 11.2, 1.5], [5.1, 12.3, 1.85], RED if lamp else DIM, glow=lamp, skip=("south",), mat="flat")
    a.box([5.85, 11.45, 1.8], [6.55, 12.15, 2.1], GREEN if on else DARK, glow=on, skip=("south",), mat="flat")  # It sends
    a.box([5.8, 13.5, 5.8], [10.2, 13.9, 10.2], (120, 124, 130), skip=("down",), mat="metal")
    for i in range(3): a.box([6.9 + i % 2 * 0.3, 13.9 + i * 0.5, 6.9 + i % 2 * 0.3], [9.1 - i % 2 * 0.3, 14.4 + i * 0.5, 9.1 - i % 2 * 0.3], (164, 92, 62), skip=("down",), mat="flat")  # Glazed clay
    a.box([7.5, 15.4, 7.5], [8.5, 21.5, 8.5], (232, 232, 228), skip=("down",)); a.box([7.3, 21, 7.3], [8.7, 21.8, 8.7], (120, 124, 130)); a.box([7.7, 21.8, 7.7], [8.3, 27.2, 8.3], (232, 232, 228), skip=("down",), mat="flat")
    for x0, z0, x1, z1 in ((8.5, 7.8, 13, 8.2), (3, 7.8, 7.5, 8.2), (7.8, 8.5, 8.2, 13), (7.8, 3, 8.2, 7.5)): a.box([x0, 15.8, z0], [x1, 16.2, z1], silver, mat="flat")
    a.box([7.4, 27.2, 7.4], [8.6, 28, 8.6], (206, 60, 48))
    a.save(display={"gui": {"rotation": [30, 225, 0], "translation": [0, -2, 0], "scale": [0.44] * 3}, "ground": {"translation": [0, 3, 0], "scale": [0.25] * 3},
                    "fixed": {"rotation": [0, 180, 0], "scale": [0.45] * 3}, "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
                    "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4] * 3}})


def receiver(name, lamp):
    """White plastic with the speaker on the left, and a long bar on the lid to make it be quiet. WeatherClient writes on the glass."""
    a = Atlas(name, 256, 4)
    a.rng.seed("midlandia_wr120")
    body, grey = (226, 226, 220), (92, 96, 106)

    def front(g):  # 20 by 10
        for y in range(1, 9):
            for x in range(1 + y % 2, 7, 2): g.dot(x, y, tint(body, -84))
        g.rect(8, 0, 19, 5, GLASS); g.rect(8, 0, 19, 1, tint(GLASS, -26))
        g.rect(8, 9, 11, 10, (52, 116, 176))
    a.box([3, 0.4, 5], [13, 5.1, 6], body, paint={"north": art.px(front)}); a.box([3.2, 0.5, 6], [12.8, 5, 10.8], tint(body, -8), skip=("north",), paint={"south": art.px(lambda g: ([g.rect(3, y, 9, y + 1, tint(body, -60)) for y in (2, 4, 6)], g.rect(12, 4, 16, 7, grey), g.dot(13, 5, (24, 25, 29)), g.dot(14, 5, (24, 25, 29))))})
    a.box([3.3, 5.1, 5.3], [12.7, 5.5, 10.6], body, skip=("down",))
    for p, q in (((3.3, 5.1), (9.2, 5.3)), ((3.3, 2.4), (9.2, 2.6)), ((9, 2.6), (9.2, 5.1)), ((3.3, 2.6), (3.5, 5.1))): a.box([*p, 4.85], [*q, 5], grey, skip=("south",), mat="flat")
    for i in range(4): a.box([7.9 - i * 1.4, 1.1, 4.75], [8.8 - i * 1.4, 1.8, 5], (62, 65, 73) if i else (206, 60, 48), skip=("south",), mat="flat")
    a.box([3.8, 5.5, 6], [9.8, 5.8, 7.6], grey, skip=("down",)); a.box([4, 5.8, 6.2], [9.6, 5.95, 7.4], tint(grey, 16), skip=("down",), mat="flat")
    a.box([10.4, 5.5, 6], [12.2, 5.7, 7.6], grey, skip=("down",), mat="flat"); a.box([10.7, 5.7, 6.2], [11.9, 6.2, 7.4], RED if lamp else DIM, glow=lamp, skip=("down",), mat="flat")
    a.box([3.7, 5.5, 9.3], [4.9, 6.1, 10.5], (60, 62, 68), skip=("down",)); a.box([4.05, 6.1, 9.65], [4.55, 10, 10.15], (178, 182, 188), skip=("down",), mat="flat"); a.box([4.15, 10, 9.75], [4.45, 13, 10.05], (206, 210, 216), skip=("down",), mat="flat"); a.box([4, 13, 9.6], [4.6, 13.5, 10.2], (60, 62, 68))
    for x in (3.6, 11): a.box([x, 0, 5.8], [x + 1.4, 0.4, 10.2], (50, 50, 56), skip=("up",))
    a.save(display=art.big(0.9))


def stormstick(box):
    """A white stick with a small radar dome, and a wind meter of three cups on top."""
    white, blue, dark, steel = (226, 230, 234), (52, 116, 176), (56, 60, 70), (196, 200, 208)
    box([-0.1, 0, 0.1], [1.2, 0.42, 2.2], white); box([0.02, 0.02, 0], [1.08, 0.4, 0.1], blue, mat="flat"); box([0, 0.42, 0.2], [1.1, 0.5, 2.1], tint(white, 8), skip=("down",))
    box([0.05, 0.5, 0.25], [1.05, 0.52, 0.4], blue, skip=("down",), mat="flat"); box([0.85, 0.5, 0.75], [1.0, 0.54, 0.9], (90, 220, 110), skip=("down",), mat="flat")
    box([0.1, 0.5, 1.1], [1.0, 0.62, 2.0], dark, skip=("down",), mat="flat")  # The dome of the radar, on a dark ring
    box([0.15, 0.62, 1.15], [0.95, 0.98, 1.95], white, skip=("down",)); box([0.25, 0.98, 1.25], [0.85, 1.16, 1.85], tint(white, 8), skip=("down",), mat="flat"); box([0.38, 1.16, 1.38], [0.72, 1.24, 1.72], tint(white, 12), skip=("down",), mat="flat")
    box([0.4, 0.5, 0.45], [0.7, 0.7, 0.75], dark, skip=("down",)); box([0.49, 0.7, 0.54], [0.61, 2.3, 0.66], (150, 154, 160), skip=("down",), mat="flat"); box([0.44, 2.2, 0.49], [0.66, 2.55, 0.71], dark, mat="flat")
    box([0.51, 2.34, 0.0], [0.59, 2.42, 0.6], steel, mat="flat"); box([0.4, 2.23, -0.3], [0.7, 2.53, 0.0], blue, mat="flat")
    for s in (-1, 1):  # Three arms with a cup on each. These two lean back
        k = {"turn": ("y", -22.5 * s, (0.55, 2.4, 0.6)), "mat": "flat"}
        box([0.55 + min(0, 0.6 * s), 2.34, 0.56], [0.55 + max(0, 0.6 * s), 2.42, 0.64], steel, **k); box([0.4 + 0.75 * s, 2.23, 0.45], [0.7 + 0.75 * s, 2.53, 0.75], blue, **k)
    art.usb_plug(box)


def suite(g):
    """Printed on the disc: a cloud with rain and a bolt of lightning."""
    cloud, shade, bolt, rain = (240, 244, 248), (188, 204, 224), (250, 208, 62), (150, 200, 240)
    g.art(2, 2, ("....www....", "..wwwwwww..", ".wwwwwwwwww", "wwwwwwwwwww", ".sssssssss."), {"w": cloud, "s": shade})
    g.art(3, 9, ("..r..bb..", ".r..bb..r", ".r.bbbb.r", "r....b.r.", "....b...."), {"b": bolt, "r": rain})


def floor():
    """The floor that all animated explanations share, as a structure file: nine by nine blocks in two colors."""
    def text(s): return struct.pack(">H", len(s)) + s.encode()
    def tag(kind, name): return bytes([kind]) + text(name)
    def ints(name, *values): return tag(9, name) + struct.pack(">bi", 3, len(values)) + struct.pack(f">{len(values)}i", *values)
    n = 9
    out = tag(10, "") + tag(3, "DataVersion") + struct.pack(">i", 3955) + ints("size", n, 1, n) + tag(9, "entities") + struct.pack(">bi", 0, 0)
    out += tag(9, "palette") + struct.pack(">bi", 10, 2) + b"".join(tag(8, "Name") + text(f"minecraft:{c}_concrete") + b"\0" for c in ("white", "light_gray"))
    out += tag(9, "blocks") + struct.pack(">bi", 10, n * n)
    out += b"".join(ints("pos", x, 0, z) + tag(3, "state") + struct.pack(">i", (x + z) % 2) + b"\0" for x in range(n) for z in range(n)) + b"\0"
    path = ASSETS / "ponder/floor.nbt"
    path.parent.mkdir(exist_ok=True)
    path.write_bytes(gzip.compress(out, mtime=0))


def main():
    floor()
    art.Atlas = Atlas
    art.disc("weather_suite", (54, 116, 190), (-30, -4, 12), suite)
    art.part("davistone_stormstick", (1.1, 0.42, 3.1), 3.6, stormstick)
    for name, draw in (("crownstone_fm100", transmitter), ("midlandia_wr120", receiver)):
        draw(name, False)
        sends = draw is transmitter
        if sends: draw(name + "_on", False, True)
        draw(name + "_warning", True, *(True,) * sends)
        write(ASSETS / f"blockstates/{name}.json", {"variants": {f"facing={side},warning={str(lamp).lower()}" + f",on={str(on).lower()}" * sends: {
            "model": f"{ID}:block/{name}" + ("_warning" if lamp else "_on" if on else ""), **({"y": y} if y else {})}
            for side, y in art.FACINGS for lamp in (False, True) for on in ((False, True) if sends else (False,))}})
        write(ASSETS / f"models/item/{name}.json", {"parent": f"{ID}:block/{name}"})
        write(DATA / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": f"{ID}:{name}"}],
                                                                                              "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    write(RES / "data/minecraft/tags/block/mineable/pickaxe.json", {"values": [f"{ID}:crownstone_fm100", f"{ID}:midlandia_wr120"]})
    known = {"I": {"tag": "c:ingots/iron"}, "R": {"tag": "c:dusts/redstone"}, "Q": {"tag": "c:gems/quartz"}, "C": {"tag": "c:ingots/copper"}, "G": {"tag": "c:glass_blocks"},
             "1": {"item": "minecraft:lightning_rod"}, "2": {"item": "minecraft:note_block"}, "A": {"item": "minecraft:amethyst_shard"}, "B": {"tag": "c:dyes/light_blue"}, "D": {"tag": "c:gems/diamond"}, "N": {"tag": "c:nuggets/iron"}}

    def shaped(name, *pattern):
        write(DATA / f"recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "redstone", "pattern": list(pattern),
                                             "key": {k: known[k] for k in sorted(set("".join(pattern)) - {" "})}, "result": {"id": f"{ID}:{name}", "count": 1}})
    shaped("crownstone_fm100", " 1 ", "QAD", "ICI")
    shaped("weather_suite", " G ", "GBG", " G ")
    shaped("midlandia_wr120", "1N ", "2AG", "IRI")
    shaped("davistone_stormstick", "N1N", "QDA", "IRI")
    write(ASSETS / "lang/en_us.json", {
        "itemGroup.atrf_weather": "AT/RF Weather",
        "block.atrf_weather.crownstone_fm100": "Crownstone FM-100 Weather Transmitter",
        "block.atrf_weather.crownstone_fm100.tooltip": "Reads the weather, warnings and the forecast aloud on one of seven weather channels. Has an antenna of its own. Click to switch it on or off, sneak and click for the next channel",
        "block.atrf_weather.midlandia_wr120": "Midlandia WR-120 Weather Radio",
        "block.atrf_weather.midlandia_wr120.tooltip": "Hears weather transmitters, and gives a redstone signal during a warning. Click for on, standby and off, sneak and click for the next channel",
        "item.atrf_weather.weather_suite": "AT/RF Weather Suite Disc",
        "item.atrf_weather.weather_suite.tooltip": "Put it in the disc drive of a computer, then pick Install Weather in the start menu",
        "item.atrf_weather.davistone_stormstick": "Davistone StormStick USB Radar",
        "item.atrf_weather.davistone_stormstick.tooltip": "Radar and weather station for the USB socket, also of a laptop in your hands. Sees 512 blocks, roughly and slowly",
        "message.atrf_weather.plugged": "The computer on its serial port runs this. Unplug the cable to use it by hand",
        "message.atrf_weather.station_on": "Station %s sends on %s MHz",
        "message.atrf_weather.station_off": "Station %s is off (%s MHz)",
        "message.atrf_weather.receiver_off": "Off (%s MHz)",
        "message.atrf_weather.receiver_on": "Listening on %s MHz",
        "message.atrf_weather.receiver_standby": "Standby on %s MHz: only warnings are heard",
    } | json.loads((RES.parent.parent.parent / "tools/ponder-texts.json").read_text(encoding="utf-8")))

    art.fit()


main()
