"""Generate the Earn Your World Lite datapack (world border only, no void).

Usage: python scripts/make_datapack.py <minecraft jar> [output dir]

Reads every advancement that has a display from the game jar, so the list and
the tiers always match the game version the jar belongs to.
"""
import json
import shutil
import sys
import zipfile
from pathlib import Path

NS = "eywlite"
LF = chr(10)  # the game accepts CRLF, but the files should be identical on every platform
TIERS = {"task": 1, "goal": 10, "challenge": 50, "hidden": 100}


def advancements(jar):
    prefix = "data/minecraft/advancement/"
    out = []
    with zipfile.ZipFile(jar) as z:
        fmt = json.loads(z.read("version.json"))["pack_version"]["data_major"]
        for name in sorted(z.namelist()):
            if not (name.startswith(prefix) and name.endswith(".json")):
                continue
            display = json.loads(z.read(name)).get("display")
            if not display:
                continue
            tier = "hidden" if display.get("hidden") else display.get("frame", "task")
            out.append((name[len(prefix):-len(".json")], tier))
    return fmt, out


def main():
    jar = sys.argv[1]
    root = Path(sys.argv[2] if len(sys.argv) > 2 else "datapack")
    fmt, advs = advancements(jar)
    if root.exists():
        shutil.rmtree(root)
    fn = root / "data" / NS / "function"
    fn.mkdir(parents=True)
    tags = root / "data" / "minecraft" / "tags" / "function"
    tags.mkdir(parents=True)

    (root / "pack.mcmeta").write_text(newline=LF, data=json.dumps({
        "pack": {
            "description": "Earn Your World Lite: the world border grows with every advancement",
            "min_format": fmt,
            "max_format": fmt,
        }
    }, indent=2) + "\n")
    (tags / "load.json").write_text(newline=LF, data=json.dumps({"values": [f"{NS}:load"]}, indent=2) + "\n")

    (fn / "load.mcfunction").write_text(newline=LF, data="\n".join([
        "scoreboard objectives add eyw dummy",
        "scoreboard objectives add eyw.done dummy",
        "scoreboard players set #two eyw 2",
        "scoreboard players set #eight eyw 8",
        "execute unless score #points eyw matches 0.. run scoreboard players set #points eyw 0",
        "execute unless score #shown eyw matches -1.. run scoreboard players set #shown eyw -1",
        "execute unless score #start eyw matches 1.. run scoreboard players set #start eyw 1",
        *[f"execute unless score #{t} eyw matches 0.. run scoreboard players set #{t} eyw {v}"
          for t, v in TIERS.items()],
        f"schedule function {NS}:check 1s replace",
        "",
    ]))

    (fn / "check.mcfunction").write_text(newline=LF, data="\n".join([
        f"schedule function {NS}:check 1s replace",
        "# The first player to stand in the Overworld fixes the centre of the world.",
        "execute unless score #ready eyw matches 1 as @a[gamemode=!spectator,limit=1,sort=arbitrary] "
        f"at @s if dimension minecraft:overworld run function {NS}:setup",
        f"execute if score #ready eyw matches 1 run function {NS}:scan",
        f"execute if score #ready eyw matches 1 unless score #points eyw = #shown eyw run function {NS}:grow",
        "",
    ]))

    (fn / "setup.mcfunction").write_text(newline=LF, data="\n".join([
        "execute store result score #cx eyw run data get entity @s Pos[0] 1",
        "execute store result score #cz eyw run data get entity @s Pos[2] 1",
        "scoreboard players operation #nx eyw = #cx eyw",
        "scoreboard players operation #nx eyw /= #eight eyw",
        "scoreboard players operation #nz eyw = #cz eyw",
        "scoreboard players operation #nz eyw /= #eight eyw",
        f"execute store result storage {NS}:state cx int 1 run scoreboard players get #cx eyw",
        f"execute store result storage {NS}:state cz int 1 run scoreboard players get #cz eyw",
        f"execute store result storage {NS}:state nx int 1 run scoreboard players get #nx eyw",
        f"execute store result storage {NS}:state nz int 1 run scoreboard players get #nz eyw",
        "execute align xz positioned ~0.5 ~ ~0.5 run tp @s ~ ~ ~",
        "execute align xz run setworldspawn ~ ~ ~",
        "gamerule respawn_radius 0",
        "worldborder warning distance 0",
        "execute in minecraft:the_nether run worldborder warning distance 0",
        "scoreboard players set #ready eyw 1",
        "",
    ]))

    (fn / "scan.mcfunction").write_text(newline=LF, data="\n".join(
        f"execute unless score {adv.replace('/', '.')} eyw.done matches 1 "
        f"if entity @a[advancements={{minecraft:{adv}=true}}] "
        f"store success score {adv.replace('/', '.')} eyw.done "
        f"run scoreboard players operation #points eyw += #{tier} eyw"
        for adv, tier in advs) + "\n")

    (fn / "grow.mcfunction").write_text(newline=LF, data="\n".join([
        "# Each block earned pushes every edge out by one.",
        "scoreboard players operation #side eyw = #points eyw",
        "scoreboard players operation #side eyw *= #two eyw",
        "scoreboard players operation #side eyw += #start eyw",
        "scoreboard players operation #odd eyw = #side eyw",
        "scoreboard players operation #odd eyw %= #two eyw",
        f"execute store result storage {NS}:state side int 1 run scoreboard players get #side eyw",
        f"function {NS}:apply with storage {NS}:state",
        'execute if score #shown eyw matches 0.. run tellraw @a [{text:"The world is now ",color:"gold"},'
        '{score:{name:"#side",objective:"eyw"},color:"white"},{text:" x ",color:"white"},'
        '{score:{name:"#side",objective:"eyw"},color:"white"}]',
        "scoreboard players operation #shown eyw = #points eyw",
        "",
    ]))

    # Odd sizes are centred on the block; even sizes extend one block towards negative X/Z,
    # the same rule the mod uses, so the border always sits on block edges.
    apply = []
    for dim, x, z in (("overworld", "cx", "cz"), ("the_nether", "nx", "nz")):
        base = f"$execute in minecraft:{dim} positioned $({x}) 0 $({z}) align xz"
        apply.append(f"{base.replace('$execute', '$execute if score #odd eyw matches 1')} "
                     "positioned ~0.5 ~ ~0.5 run worldborder center ~ ~")
        apply.append(f"{base.replace('$execute', '$execute if score #odd eyw matches 0')} "
                     "run worldborder center ~ ~")
        apply.append(f"$execute in minecraft:{dim} run worldborder set $(side) 1s")
    (fn / "apply.mcfunction").write_text(newline=LF, data="\n".join(apply) + "\n")

    counts = {t: sum(1 for _, x in advs if x == t) for t in TIERS}
    print(f"data format {fmt}, {len(advs)} advancements {counts} -> {root}")


if __name__ == "__main__":
    main()
