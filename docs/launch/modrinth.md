# Modrinth listing: Earn Your World

**Name:** Earn Your World
**Slug:** earn-your-world
**Summary (max 256 chars):** Start on a single block in the void. Every advancement you earn reveals more of the real world around you.
**Categories:** Adventure, Game Mechanics, World Generation
**Environment:** Server side required, client side optional
**License:** MIT
**Source:** https://github.com/Chris-Sipe/earn-your-world
**Issues:** https://github.com/Chris-Sipe/earn-your-world/issues

## Description

![The world growing from one column to a 151 block square](https://raw.githubusercontent.com/Chris-Sipe/earn-your-world/main/docs/growth.gif)

You spawn on top of one tree. Below it is a single column of the world, all the way down to bedrock. Around it is nothing.

Every advancement you complete brings back more of the world.

| Advancement | Every edge moves out by |
|---|---|
| Normal | 1 block |
| Goal | 10 blocks |
| Challenge | 50 blocks |
| Hidden | 100 blocks |

## It is the real world, not a border

Other mods and datapacks with this idea move a world border. This one removes the terrain. What comes back is exactly
what your seed would have generated: the same caves, ores, villages and strongholds. Until you earn them, they are not
there to see, mine under, or bridge to.

## Every advancement is possible

Leave the seed box empty and the mod picks a world, and a starting point in it, where every advancement is in reach:
a stronghold, a woodland mansion, an ancient city, trial chambers, and every biome Adventuring Time asks for, all
inside the area a full run unlocks. These seeds are found ahead of time and each one is checked in a real world.
The single exception is Subspace Bubble, which needs a Nether bigger than any run can earn.

Type your own seed and the mod still places you where the run can reach the End, and tells you up front which
advancements that world cannot offer.

## You can see where you stand

- A banner at the top of the screen shows progress on multi-part advancements and what each finished one earned.
- Press **J** for the full list: what each advancement is worth, how far along you are, what is still missing,
  and whether this world can reach it. Pin the ones you are working on to the HUD.
- A world border marks the edge, and a chime and a wave of particles play each time it moves.

## What to expect

- Works in the Overworld and the Nether. The End is unchanged.
- Progress is shared. On a server, everyone works on the same world and each advancement counts once.
- You can always get started: the starting column has wood you can reach, by default a tree.
- Only new worlds are affected. Your existing worlds load normally.
- On a multiplayer server only the server needs the mod. Players with a normal client get chat messages;
  players who also install it get the banner and the list.
- Every number is configurable in `config/eyw.json`, including the starting size and the blocks per tier.

## Commands

`/eyw status` shows the current size. `/eyw feasibility` reports which advancements the world can reach and what
blocks the rest. Operators can use `/eyw add <blocks>` and `/eyw set <blocks>`.

## Requirements

Minecraft Java 26.3, Fabric Loader, Fabric API.

## Credit

Inspired by Beppo's video ["Achievement = 1 Block"](https://www.youtube.com/watch?v=Sv78gB7zi_E).
This is an independent project and is not affiliated with or endorsed by Beppo.

## Gallery captions

1. `start.png`: Where every world begins.
2. `side-31.png`: Thirty advancements in.
3. `side-151.png`: A 151 block world, with the caves and ores your seed always had.
4. `nether.png`: The Nether grows with you.
