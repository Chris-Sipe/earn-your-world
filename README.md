# Earn Your World

A Fabric mod for Minecraft Java 26.3. A new world starts as a single column of blocks floating in the void.
Every advancement you complete reveals more of the real world around it.

| Advancement | Blocks |
|---|---|
| Normal (task) | 1 |
| Goal | 10 |
| Challenge | 50 |
| Hidden | 100 |

The world is a square. Each block earned pushes every edge out by one block, so after 10 blocks the world reaches
10 blocks from the centre in every direction (21 wide).
The terrain that appears is the terrain your seed would have generated anyway: same biomes, caves, ores and structures.
The one thing the mod tips is luck, where bad luck would make an advancement impossible in a world this small: see
[Luck](#luck).

![The world growing from one column to a 151 block square](docs/growth.gif)

Inspired by Beppo's video ["Achievement = 1 Block"](https://www.youtube.com/watch?v=Sv78gB7zi_E). Not affiliated with or endorsed by Beppo.

## Installing

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.3 and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Put the mod jar in your `mods` folder.
3. Create a **new** world. Existing worlds are left alone.

The mod runs on the server side. In single-player that is your own game. On a multiplayer server only the server needs it;
players can join with an unmodded client.

### One click with the Modrinth app

Download the `.mrpack` file from the [latest release](https://github.com/Chris-Sipe/earn-your-world/releases/latest),
then in the Modrinth app choose **Create new instance > From file**. It installs Minecraft 26.3, Fabric, Fabric API and the mod.

### Lite version (datapack, no mod loader)

`earn-your-world-lite` is a datapack with the same scoring. It cannot remove terrain, so instead of a void it shrinks the
world border to one block and widens it as you earn advancements. Drop the zip into the **Data Packs** screen when creating
a world. Stand still for a second after joining: the block you are on becomes the centre. Tier values can be changed with
`/scoreboard players set #goal eyw 5` (`#task`, `#goal`, `#challenge`, `#hidden`).

## The start

The mod picks a centre the run can be finished from, then a starting column you can actually begin from.

**Leave the seed box empty and every advancement is in reach.** A centre with everything close enough exists on
roughly one seed in three thousand, so the mod ships a list of seeds where one was found and then checked in a real
world. A new world made without typing a seed gets one of those, starting at that centre. The one exception on every
seed is Subspace Bubble (travel 7 km through the Nether): a finished world is not wide enough for it. It waits for
[the ending](#the-ending).

If you type a seed, it is used as typed and the mod does the best it can with it, as described next. Some advancements
will then usually be off the map; the list (key J) and `/eyw feasibility` say which. Set `verifiedSeeds` to `false`
to get ordinary random seeds back.

First it scores a set of candidate areas with the feasibility check described below and keeps the one with the most
reachable advancements. A world centred on the world origin is usually too far from every stronghold for the End to
come into reach, so the candidates sit within a few hundred blocks of the nearest stronghold. Then it checks the real
blocks there for a column with enough wood for a crafting table and a wooden pickaxe. Expect world creation to take
five to ten seconds longer than usual.

Your world will not be centred on x=0, z=0. `/eyw status` shows where the centre is.

- **Easy start on** (the default): wood is within 5 blocks of where you stand. In practice you spawn on top of a tree.
- **Easy start off**: wood is guaranteed somewhere in the column, at any depth.

In single-player it is a game rule, "Earn Your World: easy start", on the Create World screen under Game Rules.
A dedicated server creates its world before anyone can set a game rule, so use `easyStart` in the config there.
The choice is read once, when the world is created.

## How it behaves

- Progress is shared by everyone in the world. Each advancement counts once, no matter who earns it.
- Recipe unlocks do not count.
- The Nether uses the same square, centred on the matching Nether coordinates. The End is untouched.
- A world border sits on the edge and grows with the world, so you cannot fall or build off it. Turn the
  "world border" game rule off for an open edge.
- Every expansion plays a chime; if you are near the edge you also see it sparkle.
- Blocks you place out in the void are kept when terrain is revealed around them.
- Revealed water and lava stay still until something disturbs them.

## The ending

When every advancement this world can reach has been earned, a beam of light rises over the block you started on and a
mission pins itself to the screen: **return to your first block**. It cannot be unpinned. It goes when somebody gets
there.

A lectern stands on that block from then on. It cannot be broken and its book cannot be taken. The first time, using it plays a short
poem that stops on two buttons. After that it shows only the buttons:

- **Keep this world your own.** Nothing changes. The world stays the size you earned.
- **Let the edge go.** The border is removed and the rest of the world is revealed, outward from the lectern. From
  then on it is ordinary Minecraft, and Subspace Bubble can finally be earned. This cannot be undone.

Keeping is never final: the lectern stays, and anyone can come back and choose the other way. The choice belongs to the
world, not to a player. On a server the first player home completes the return for everyone, any player at the lectern
may choose.

The two advancements of the ending, Where It All Started and Subspace Bubble, sit in a section of their own at the
bottom of the list and are not part of the count. Players without the mod see a column of sparks in place of the beam
and read the poem as a written book whose last page has the two lines to click.

## Can this world be finished?

`/eyw feasibility` answers that for the world you are in. For each advancement it works out the smallest world that
contains what the advancement needs: ores, lava and water are counted from the real hidden terrain near the centre,
and structures and biomes are located through the world generator. It then plays the run forward, earning whatever
the current size allows and growing by what that awards, and reports where it gets stuck.

With the default values, earning all 126 advancements is worth 2,185 blocks, so nothing more than 2,185 blocks from
the centre can ever appear. The run usually stalls well before that: a fortress, village or stronghold that is further
out than the advancements before it can pay for stops everything behind it.

The rules live in `eyw/requirements.json` inside the jar. Mob drops, trades, luck and skill are not modelled.

## Luck

A few advancements need something the game only hands out by chance, from containers a limited world has very few
of. The Silence trim is in about one ancient city chest in a hundred, and a world this size may hold one city. So the
mod makes these certain within a few tries. It never adds a container or a structure; it only decides what a roll
that was happening anyway gives. A lucky roll of your own counts, and once the world has given what the advancements
need, nothing more is touched.

| What | Certain by |
|---|---|
| Silence trim | the 4th ancient city chest opened |
| Ward trim | the 2nd ancient city chest |
| Snout trim | the 3rd bastion chest |
| Rib trim | the 2nd fortress chest |
| Vex trim | the 2nd mansion chest |
| Wayfinder trim | the 2nd rare suspicious gravel brushed in trail ruins |
| Tide trim | the 2nd elder guardian killed |
| Heavy core (for the mace) | the 3rd ominous vault opened |
| Enchanted golden apple | the 8th chest of a kind that can hold one |
| Sniffer eggs | the 2nd and 4th suspicious sand brushed in warm ocean ruins |

Three things are placed, once per world and only if the world did not make its own: a sculk shrieker and a sculk
catalyst on the first patch of sculk in the deep dark, and two allays at the first pillager outpost: in place of
the iron golem in its cage, as a second where a cage came with only one, or in the watchtower where there is no such cage. They go into terrain that is still hidden, the first time it is generated, so a world made
before this version only gets them in parts nobody has been near yet.

All of this stops once a world has been opened at the end.

## Commands

| Command | Who | What |
|---|---|---|
| `/eyw status` | anyone | Current size and progress |
| `/eyw add <blocks>` | operators | Grow or shrink the count (the world never un-reveals) |
| `/eyw set <blocks>` | operators | Set the count |
| `/eyw probe <x> <z>` | operators | Report what is in a column |
| `/eyw feasibility` | operators | Which advancements this world can reach, and what blocks the rest |
| `/eyw feasibility detail` | operators | The same, plus every reachable advancement with the world size it needs |
| `/eyw sign keep`, `/eyw sign open` | anyone, standing at the lectern | What the last page of the lectern's book runs |

For trying out the ending without playing a whole world (operators; `/eyw status` shows how far the ending has got):

| Command | What |
|---|---|
| `/eyw finish` | Gives you every advancement this world can reach, which sends the call home |
| `/eyw home` | Sends the call home without earning anything |
| `/eyw home tp` | Takes you to the first block |
| `/eyw home reset` | Back to before the call: beam, mission, lectern and signatures are removed. Refused once the world has been opened |
| `/eyw poem`, `/eyw poem again`, `/eyw poem opened` | Plays the poem as a preview. Choosing in a preview changes nothing |
| `/eyw home open` | Opens the world from anywhere, signed with the name of whoever ran it ("Server" from the console). Owners only. Cannot be undone |

Copy the save before choosing "Let the edge go" in a world you care about.

## On screen

With the mod installed on your own game (it always is in singleplayer):

- A banner at the top of the screen shows each step of a multi-part advancement as a bar filling up ("A Balanced Diet 16/40"),
  and each finished advancement with the blocks it earned and the new world size. It replaces the vanilla toast.
- A small readout in the corner shows the world size and how many advancements are earned.
- Press **J**, or use the Earn Your World button on the pause menu, for the full list: every advancement, what it is worth,
  how far along it is and what is still missing. Click a row for details; sort by progress, name or points.
- Click the star on a row to keep it on screen as a goal (up to three), top right.
- **Hints** (off by default) adds whether this world is big enough yet for each advancement and what it is waiting for.
  The sizes are for your world and seed, measured edge to edge like the readout.
- **F3 counts from your first block.** The block you started on reads 0, 0, and so does the matching spot in the Nether.
  The true position follows in brackets on the Block line; commands such as `/tp` and seed map sites use the true one.
  The End is unchanged, and the numbers stay this way after a world is opened.

Players on a server who do not have the mod get chat messages instead.

## Settings

`config/eyw.json` is created on first launch.

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `true` | When false, new worlds are normal worlds |
| `startSize` | `1` | Side of the starting square |
| `taskBlocks`, `goalBlocks`, `challengeBlocks`, `hiddenBlocks` | `1`, `10`, `50`, `100` | Blocks per advancement tier |
| `growEachSide` | `true` | Each block pushes every edge out by one. When false, the square only gets one block wider per block |
| `affectNether` | `true` | When false, the Nether generates normally |
| `announce` | `true` | Chat message on each expansion, for players without the mod |
| `worldBorder` | `true` | World border on the edge of the unlocked area (the game rule must be on too) |
| `growEffects` | `true` | Chime and edge sparkles on each expansion |
| `showBanner` | `true` | Your game only: the banner at the top of the screen |
| `showReadout` | `true` | Your game only: the world-size readout in the corner |
| `revealMillisPerTick` | `8` | Time budget for revealing terrain each tick |
| `feasibleStart` | `true` | Place the centre where the most advancements are reachable. When false, near the world origin |
| `verifiedSeeds` | `true` | With the seed box left empty, use a seed from the mod's list of seeds that have every advancement in reach. Typed seeds are never changed |
| `easyStart` | `true` | Set false for a start where the wood may be deep (see The start) |
| `easyStartMaxDig` | `5` | With easy start, the most blocks you dig before reaching wood |
| `startSearchChunks`, `startSearchSeconds` | `625`, `30` | Limits on the search for a starting column |
| `feasibilityScanChunks` | `4` | How far from the centre `/eyw feasibility` counts real blocks |

## Building

Requires JDK 25.

```
./gradlew build
```

The jar is written to `build/libs/`. `python scripts/make_dist.py` then writes the jar, the Modrinth pack and the
lite datapack to `dist/`. The datapack in `datapack/` is generated by `scripts/make_datapack.py` from the game jar.
Pushing a tag such as `v0.1.0` runs the release workflow. See [CLAUDE.md](CLAUDE.md) for how the code is organised and tested.

## License

MIT
