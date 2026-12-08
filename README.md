# Earn Your World

A Fabric mod for Minecraft Java 26.3. A new world starts as a single column of blocks floating in the void.
Every advancement you complete reveals more of the real world around it.

| Advancement | Blocks |
|---|---|
| Normal (task) | 1 |
| Goal | 10 |
| Challenge | 50 |
| Hidden | 100 |

The world is a square. Each block earned makes the square one block wider.
The terrain that appears is the terrain your seed would have generated anyway: same biomes, caves, ores and structures.

Inspired by Beppo's video ["Achievement = 1 Block"](https://www.youtube.com/watch?v=Sv78gB7zi_E). Not affiliated with or endorsed by Beppo.

## Installing

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.3 and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Put the mod jar in your `mods` folder.
3. Create a **new** world. Existing worlds are left alone.

The mod runs on the server side. In single-player that is your own game. On a multiplayer server only the server needs it;
players can join with an unmodded client.

## How it behaves

- Progress is shared by everyone in the world. Each advancement counts once, no matter who earns it.
- Recipe unlocks do not count.
- The Nether uses the same square, centred on the matching Nether coordinates. The End is untouched.
- There is no wall at the edge. You can fall off.
- Blocks you place out in the void are kept when terrain is revealed around them.
- Revealed water and lava stay still until something disturbs them.

## Commands

| Command | Who | What |
|---|---|---|
| `/eyw status` | anyone | Current size and progress |
| `/eyw add <blocks>` | operators | Grow or shrink the count (the world never un-reveals) |
| `/eyw set <blocks>` | operators | Set the count |
| `/eyw probe <x> <z>` | operators | Report what is in a column |

## Settings

`config/eyw.json` is created on first launch.

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `true` | When false, new worlds are normal worlds |
| `startSize` | `1` | Side of the starting square |
| `taskBlocks`, `goalBlocks`, `challengeBlocks`, `hiddenBlocks` | `1`, `10`, `50`, `100` | Blocks per advancement tier |
| `growEachSide` | `false` | When true, each block is added on every side (the square grows by 2) |
| `affectNether` | `true` | When false, the Nether generates normally |
| `announce` | `true` | Chat message on each expansion |
| `revealMillisPerTick` | `8` | Time budget for revealing terrain each tick |

## Building

Requires JDK 25.

```
./gradlew build
```

The jar is written to `build/libs/`. See [CLAUDE.md](CLAUDE.md) for how the code is organised and tested.

## License

MIT
