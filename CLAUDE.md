# Earn Your World: working notes

Fabric mod, Minecraft 26.4, Java 25, Mojang names (the game is unobfuscated since 26.1). Mod id `eyw`, package `dev.eyw`.

## Commands

| Task | Command |
|---|---|
| Build and run server tests | `./gradlew build` |
| Server tests only (headless, ~20 s) | `./gradlew runGameTest` |
| Screenshot test (opens a real client window) | `./gradlew runClientGameTest` |
| Dedicated server with real world generation | `./gradlew runServer` (world in `run/`, port 25599) |
| Client for manual play | `./gradlew runClient` |
| Put the current code into the owner's Modrinth instance | `python scripts/deploy.py` (do this after every change they will test; they then only press Play) |
| Decompile Minecraft for reading | `./gradlew genSources` |
| Package jar, Modrinth pack and lite datapack into `dist/` | `python scripts/make_dist.py` (after a build) |
| Find seeds with everything in reach | `/eyw scout <count>` on `runServer` (appends to `run/eyw-scout.tsv`, ~50 seeds/s, about 1 hit in 3,000), then `python scripts/verify_seeds.py run/eyw-scout.tsv --keep --jobs 8` (a real world per hit, ~10 s each at 8 jobs). `python scripts/sweep.py <rounds> <seeds per round>` does both in rounds |
| Regenerate the lite datapack for a new game version | `python scripts/make_datapack.py <minecraft jar>` |
| Release | bump `version` in `gradle.properties`, update `CHANGELOG.md`, push tag `v<version>` |
| Try the ending | `/eyw finish` (earn all that is reachable), `/eyw home` (call only), `/eyw home tp`, `/eyw poem [again\|opened]` (preview, signs nothing), `/eyw home reset` (not after opening), `/eyw home open` (console, permanent) |

Screenshots from the client test land in `build/run/clientGameTest/screenshots/`. Look at them after any change to carving, revealing or lighting.

`runServer` reads console commands from stdin, so a scripted check looks like:

```
( sleep 45; echo "eyw probe 24 -40"; echo "eyw add 80"; sleep 20; echo "stop" ) | ./gradlew runServer --console=plain
```

`/eyw probe <x> <z>` prints the block count, top Y and sky light of a column. Delete `run/world` for a fresh world; keep it to test save and reload.

On Windows the project must sit in a short path. Deep paths break git and Gradle. Client runs unpack their native
libraries into the temp folder (`build.gradle`), because 26.4's shader library does not load from a deep path.

## How it works

- `SpawnPicker` replaces vanilla's initial spawn search. The `setInitialSpawn` mixin only leaves a placeholder; the choice is
  made at the end of `MinecraftServer.createLevels`, because scoring a centre needs the Nether level, which does not exist
  earlier. It scores 17 candidate areas (the origin plus two rings around the nearest stronghold) with the quick form of
  `Feasibility`, then generates chunks in the best one to FEATURES status (trees and structures placed, not yet carved), picks the nearest column with enough reachable
  wood for a table and a pickaxe, and creates `EywState`. The `eyw:easy_start` game rule limits how deep the wood may be. That method only runs for brand-new worlds,
  so a world without `EywState` is never touched.
- `VerifiedSeeds` (`eyw/seeds.json`) lists seeds with a centre from which every advancement but `nether/fast_travel` is
  reachable. `WorldOptionsMixin` returns one of them from `WorldOptions.randomSeed()`, which the game only uses when no
  seed was typed, and `SpawnPicker` starts such a seed at its listed centre instead of scoring candidates. `SeedScout`
  finds candidates from noise alone through `WorldProbe.Seed` (biomes exact, structures estimated by placement grid plus
  biome); `scripts/verify_seeds.py` then checks each in a real world. The list is only valid for the game version and
  default block values it was made with: regenerate it after a game update.
- `Carver` runs at the head of the chunk LIGHT step (mixin on `ChunkStatusTasks.light`). It copies the chunk's block sections
  into a `ChunkStash` attachment and clears every column outside the unlocked `Region`. LIGHT is the first point at which no
  neighbour can still write features into the chunk.
- `Revealer` runs each level tick. For loaded chunks whose stash is behind the current size, it writes the stashed blocks,
  block entities and entities back, nearest chunk first, within a time budget. Unloaded chunks catch up when they load.
- `Progress` receives completed advancements (mixin on `PlayerAdvancements.award`) and converts them to blocks by tier.
- `Feasibility` answers "which advancements can this world reach". `src/main/resources/eyw/requirements.json` lists what each
  advancement needs; each need becomes a minimum world side (blocks counted from stashed terrain, structures and biomes
  from the generator); a greedy pass then simulates the run. The `feasibilityTableMatchesTheGame` test fails if the table
  names an advancement, block, structure or biome the game does not have, so run it after a game update.
- `FlowingFluidMixin` makes the edge hold liquid: `FlowingFluid.canMaybePassThrough` answers no for a block outside the
  unlocked square (not in an opened world, not during world generation). `Revealer.wakeHeldLiquid` schedules a fluid tick
  for liquid in old-edge columns next to newly opened ones, since revealed blocks send no neighbour updates.
- `EdgeLiquid` sweeps each chunk once after it loads and removes flowing (never source) liquid in columns outside the
  square: spills from before the mixin never drain by themselves, because the liquid inside still feeds them.
- `Tips` (Fabric's `LootTableEvents.MODIFY_DROPS`) promises each chance item an advancement needs by the Nth container
  of its kind a player opens, brushes or kills for; counts live in `EywState.tips`. Rolls with no player in the context
  (a vault choosing its display item, `Feasibility` rolling suspicious sand) are ignored.
- `Plants` runs at the top of `Carver.carve`: the first sculk patch without a shrieker or catalyst gets one, and the
  first caged outpost golem becomes two allays (an outpost without a golem or allay cage gets them in its watchtower,
  from the start chunk), unless the world already has its own. Generation threads share a
  concurrent set; the server tick copies it into `EywState.tips` (`has_shrieker`, `has_catalyst`, `has_allay`).
- `Border` keeps the vanilla world border of each affected dimension on the unlocked square, checked every server tick.
  `Effects` plays the growth chime and edge particles with vanilla packets.
- `net/Sync` sends three payloads to clients that have the mod: `Status` (size and score), `Banner` (a step or a finished
  advancement) and `Rows` (the whole list with feasibility, on request). Players without the mod get chat lines instead.
- `client/` is the only client code: `EywHud` (banner and readout), `EywScreen` (the list, key J), `ClientState`. The client
  mixin drops the vanilla advancement toast while the banner is on. Banner timing uses the wall clock, and the client game
  test runs ticks faster than real time, so screenshots catch banners mid-animation; that is not a bug.
- `client/ShownCoords` makes F3 count from the centre (Nether: centre / 8, End: untouched), through mixins on
  `DebugEntryPosition` and `DebugEntryLookingAt`. Display only: commands, packets and saves keep true coordinates.
- `Runtime` holds an immutable snapshot of centre and size for generation worker threads. Everything else is server-thread only.
  `Runtime.limiting()` is false once a world has been opened; everything that restricts the world (carving, border, spawn
  mixins, leaf decay, growth) asks it rather than `Runtime.state(...) != null`.
- `Homecoming` is the ending, kept per world in `EywState` (`stage`, `lectern_y`, `signatures`): NONE → CALLED when
  `Feasibility` says nothing reachable is left (`check`, after every award and at server start) → RETURNED when a player
  stands within 2 blocks of the first column → KEPT or OPENED when somebody signs. KEPT can still become OPENED; OPENED is
  final. Opening publishes a snapshot whose side ramps outward each tick and then jumps to `Runtime.OPEN_SIDE`; the
  ordinary `Revealer` does the revealing. The stage is saved before the ramp starts, so a server stopped mid-opening
  finishes on its next start.
- `HomeLectern` owns the lectern and its book (a real written book, marked in its custom data, rewritten whenever the
  stage or the signatures change, re-placed every second if anything removed it). `PoemText` reads the poem from
  `en_us.json` on the server so the book and the client's `PoemScreen` share one text.
- With the mod, using the lectern sends `OpenPoem` and the client shows `client/PoemScreen`: the poem and two buttons
  the first time, only the menu once somebody has chosen. Nothing is typed; opening is asked once more, then the screen
  closes and `Sync.openedBanner` shows "Entire world unlocked" with the biggest growth effects. It sends `SignPoem`
  (name empty, the server records the player's own; nothing shows the record) and the server runs the same checks as `/eyw sign`. `client/HomeBeam` draws the beam from
  the stage and lectern position carried in `Status`.
- `eyw:where_it_all_started` and `minecraft:nether/fast_travel` are "outside the count" (`Homecoming.outsideTheCount`):
  no blocks, not in the totals shown, a section of their own in the list. `fast_travel` is still inside `Feasibility`'s
  arithmetic, so the shipped seed list stays valid.

Side length is `startSize + 2 * points` (`growEachSide`, the default), or `startSize + points` with it off. `Region.of` centres odd sizes and extends even sizes one block towards negative X/Z,
so each size contains the previous one.

## Things that are easy to get wrong

- Carving earlier than LIGHT lets neighbouring chunks' trees and lakes spill into cleared columns.
- Light-emitting blocks are removed through `ProtoChunk.setBlockState` so the light engine retracts their light. Everything
  else is cleared directly on the section for speed, followed by a heightmap and sky-light-source rebuild.
- `ChunkStash` is immutable. Replace the attachment, never mutate it: chunk saving reads it off-thread.
- The game test server reuses its world folder between runs. `cleanGameTestWorld` deletes it first; keep that dependency.
- Revealed blocks are placed with `UPDATE_KNOWN_SHAPE | UPDATE_SKIP_ON_PLACE` so water does not flow and sand does not fall
  the moment terrain appears.
- Because of that, nothing tells revealed blocks to react. What the game would have done when the chunk was finished
  (post-processing marks and scheduled ticks: springs, bubble columns) is kept in `ChunkStash.post` and `ticks` and
  done on reveal; liquid that had poured into a column gets neighbour updates after the terrain is written through it.
- Game tests share one world and one `EywState`. Ending tests use a detached `EywState` at the real centre, and must
  never really open the shared world; the one opening scenario runs as the tail of the growth test for that reason.
  Mock players stay in the player list after `discard()`, so move them far away first or they "arrive home" in a later test.
- The poem scrolls on the frame clock (`PoemScreen.advance` from the render call), not in `tick()`: per-tick steps looked choppy.
- The client game test holds Space to hurry the poem. Space held with no screen open makes a creative player fly off.
- `runServer` pauses ticking after 60 s with nobody online (`pause-when-empty-seconds` in `run/server.properties`), so
  anything that needs ticks (liquid flowing, scheduled ticks) silently does nothing in a scripted check. It is set to -1 in
  `run/`; set it again if that folder is recreated.
- The game test world is flat. Anything that depends on real terrain (springs, ores, structures) needs `runServer`;
  with no player online, `forceload add` around the centre is what makes chunks reach LIGHT and get carved.

## Not done yet

- Candidate centres are scored without counting blocks, so the quick score can be higher than the full report for the final
  centre (121 against 110 on seed -777).
- The requirements table has been checked against the game's advancement, spawn and recipe data, not against play.
  Structures stand in for their loot: `Tips` makes the chance items certain, so that is now sound for the items it lists.
  `brush_loot`, `piece` and `sculk` generate what is in reach and look (full analysis only; the quick form and
  `SeedScout` still go by the structure or biome).
- `eyw/seeds.json` holds only two seeds, from a quick 26.4 sweep of 30,000 (about 1 hit in 15,000 under the stricter
  table, against 1 in 3,000 before; too few to trust the rate). It needs a long `scripts/sweep.py` run. The 26.3 list
  is in git history (`main` before the port). A new underground biome must be added to `SeedScout.CAVE_BIOMES`, or
  the scout looks for it on the surface and rejects every seed.
- Ported to 26.4 from compile errors, the server tests, one `runServer` world and the client game test. In the client
  test's screenshots the whole interface, the game's own F3 and hotbar included, is drawn in the top-left 854x480 of a
  1920x1080 frame; the mod's screens are right inside it. Probably the test window under the new Vulkan default,
  but nobody has looked at 26.4 in a real game window yet.
- The 26.4 table rows (`frostbite`: ice caves or a snowy biome, for the new advancement, Monsters Hunted and the
  Freezing potion) come from the game's biome spawn lists, loot table and brewing recipes, not from play.
- `Tips` has been tested through the loot event with a mock player, not by opening real chests, vaults or killing an
  elder guardian in play. `Plants` has been tested on a hand-made chunk, not seen in a generated world.
- With easy start off the search still takes the nearest column with wood, which is usually a tree as well.
- A full survival playthrough. Structure-dependent advancements (fortress, stronghold, monument, trial chambers, ancient city)
  have not been checked in play.
- The banner, list and border have only been seen in the client game test's screenshots, not played with. A dedicated
  server with a vanilla client has not been tried since the payloads and the second game rule were added.
- Generation speed and memory have not been measured against vanilla.
- The End is not affected.
- The ending has been run by the client game test (call, return, poem, signing to keep) and opened on a real
  `runServer` world from the console. Nobody has played to it, a vanilla client has not clicked the book's last page,
  and the client test now opens the world through the menu for real.
- The poem exists in English only. The lite datapack has no ending.
- The lite datapack was tested from the server console (setup, growth, Nether border). It has not been tested with a real
  player earning advancements.
- NeoForge build. Modrinth, CurseForge and Planet Minecraft listings (copy is in `docs/launch/`).
