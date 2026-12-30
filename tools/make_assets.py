"""Draws the textures and writes the models, recipes, names and loot tables of AT/RF Weather.

Run from the project folder: python tools/make_assets.py <folder of the AT/RF source code>
It draws with AT/RF's own tools, so that both mods look alike. Needs Pillow.
"""
import json, sys
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(sys.argv.pop(1)) / "tools"))
import make_assets as art

ID = "atrf_weather"
RES = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS, DATA = RES / f"assets/{ID}", RES / f"data/{ID}"
art.ASSETS = ASSETS
write, tint = art.write, art.tint
RED, DIM, GLASS, AMBER = (236, 48, 38), (92, 26, 24), (142, 160, 118), (240, 170, 50)


class Atlas(art.Atlas):
    def model(self, name, shift=(0, 0, 0), **extra):
        super().model(name, shift, **extra)
        path = ASSETS / f"models/{name}.json"
        path.write_text(path.read_text(encoding="utf-8").replace("atrf:block/", f"{ID}:block/"), encoding="utf-8", newline="\n")


def transmitter(name, lamp):
    a = Atlas(name, 256, 4)
    body, panel = (62, 68, 80), (196, 200, 204)

    def front(f):
        f.sunk(4, 4, 44, 14, (18, 20, 24)); f.pixels(20, 6, ("a.a.aa.a", "aaa.a.aa"), {"a": AMBER})
        for i in range(4): f.raised(6 + i * 8, 18, 12 + i * 8, 22, (222, 222, 216))
        f.sunk(4, 26, 44, 36, (232, 226, 200)); f.pixels(8, 28, ("k.k.k.k", ".....r."), {"k": (40, 40, 44), "r": (200, 60, 40)})
        f.slots(6, 40, 42, 50, tint(body, -26), 3)
    a.box([2, 0, 2], [14, 13.5, 14], body, paint={"north": lambda f: (f.rect(2, 2, 46, 52, panel), front(f)), "south": lambda f: f.slots(8, 12, 40, 40, tint(body, -26), 3),
                                               "east": lambda f: f.slots(8, 8, 40, 20, tint(body, -26), 3), "west": lambda f: f.slots(8, 8, 40, 20, tint(body, -26), 3)})
    a.box([11, 11.6, 1.6], [12.4, 12.8, 2], RED if lamp else DIM, glow=lamp, skip=("south",))
    a.box([6, 13.5, 6], [10, 14, 10], (120, 124, 130)); a.box([7.5, 14, 7.5], [8.5, 27, 8.5], (232, 232, 228))
    for x0, z0, x1, z1 in ((8.5, 7.7, 12.5, 8.3), (3.5, 7.7, 7.5, 8.3), (7.7, 8.5, 8.3, 12.5), (7.7, 3.5, 8.3, 7.5)): a.box([x0, 15.5, z0], [x1, 16, z1], (150, 154, 160))
    a.box([7.2, 27, 7.2], [8.8, 28, 8.8], (206, 60, 48))
    a.save(display={"gui": {"rotation": [30, 225, 0], "translation": [0, -2, 0], "scale": [0.44] * 3}, "ground": {"translation": [0, 3, 0], "scale": [0.25] * 3},
                    "fixed": {"rotation": [0, 180, 0], "scale": [0.45] * 3}, "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3},
                    "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.4] * 3}})


def receiver(name, lamp):
    a = Atlas(name, 256, 4)
    body = (226, 226, 222)

    def front(f):
        f.sunk(16, 2, 38, 12, GLASS)
        f.slots(2, 4, 13, 18, tint(body, -110), 2)
        for i in range(3): f.raised(17 + i * 7, 15, 21 + i * 7, 18, (90, 94, 104))
    a.box([3, 0.4, 5], [13, 5.6, 11], body, paint={"north": front, "up": lambda f: f.sunk(12, 6, 28, 18, tint(body, -14)), "south": lambda f: f.slots(8, 6, 32, 14, tint(body, -60), 3)})
    a.box([11, 5.6, 6], [12.2, 6.1, 7.2], RED if lamp else DIM, glow=lamp, skip=("down",))
    a.box([4, 5.6, 9.6], [4.6, 13, 10.2], (178, 182, 188)); a.box([3.9, 13, 9.5], [4.7, 13.6, 10.3], (60, 62, 68))
    for x in (3.6, 11): a.box([x, 0, 5.8], [x + 1.4, 0.4, 10.2], (50, 50, 56), skip=("up",))
    a.save(display=art.big(0.9))


def main():
    art.Atlas = Atlas
    art.disc("weather_suite", (70, 150, 220), (-30, -4, 12))
    for name, draw in (("crownstone_fm100", transmitter), ("midlandia_wr120", receiver)):
        draw(name, False)
        draw(name + "_warning", True)
        write(ASSETS / f"blockstates/{name}.json", {"variants": {f"facing={side},warning={str(on).lower()}": {"model": f"{ID}:block/{name}" + "_warning" * on, **({"y": y} if y else {})}
                                                                   for side, y in art.FACINGS for on in (False, True)}})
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
    write(ASSETS / "lang/en_us.json", {
        "itemGroup.atrf_weather": "AT/RF Weather",
        "block.atrf_weather.crownstone_fm100": "Crownstone FM-100 Weather Transmitter",
        "block.atrf_weather.midlandia_wr120": "Midlandia WR-120 Weather Radio",
        "item.atrf_weather.weather_suite": "AT/RF Weather Suite Disc",
        "item.atrf_weather.weather_suite.tooltip": "Put it in the disc drive of a computer, then pick Install Weather in the start menu",
        "message.atrf_weather.station_on": "Station %s sends on %s MHz",
        "message.atrf_weather.station_off": "Station %s is off (%s MHz)",
        "message.atrf_weather.receiver_off": "Off (%s MHz)",
        "message.atrf_weather.receiver_on": "Listening on %s MHz",
        "message.atrf_weather.receiver_standby": "Standby on %s MHz: only warnings are heard",
    })


main()
