# Modrinth listing: Earn Your World

**Name:** Earn Your World
**Slug:** earn-your-world
**Summary (max 256 chars):** Start on a single block in the void. Every advancement you earn reveals more of the real world around you.
**Categories:** Adventure, Game Mechanics, World Generation
**Environment:** Server side required, client side optional (unsupported is fine for clients)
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

## What to expect

- Works in the Overworld and the Nether. The End is unchanged.
- Progress is shared. On a server, everyone works on the same world and each advancement counts once.
- You can always get started: the mod picks a starting column with wood in it, by default a tree.
- You can finish: the mod checks where the stronghold, Nether fortress and villages are and starts you where they come into reach.
- Only new worlds are affected. Your existing worlds load normally.
- Server-side. On a multiplayer server only the server needs the mod; players join with a normal client.
- There is no wall at the edge. Sneak.
- Every number is configurable in `config/eyw.json`, including the starting size and the blocks per tier.

## Commands

`/eyw status` shows the current size. Operators can use `/eyw add <blocks>` and `/eyw set <blocks>`.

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
