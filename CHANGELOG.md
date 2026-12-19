## 0.1.0

First release, for Minecraft Java 26.4 (Deep Freeze) on Fabric.

- New worlds start as a single column in the void.
- Every advancement reveals more of the real world: 1 block for a normal advancement, 10 for a goal, 50 for a challenge, 100 for a hidden one.
- The starting column always has wood you can reach. The "easy start" game rule keeps it within a few blocks.
- Leave the seed box empty and the world is one where every advancement is in reach (all but Subspace Bubble, which no world this size allows). These seeds are found ahead of time and checked in real worlds.
- With a typed seed, the centre is placed where the run can reach the End, usually within a few hundred blocks of a stronghold.
- `/eyw feasibility` reports which advancements the world can reach and what blocks the rest.
- A banner at the top of the screen shows progress on multi-part advancements and what each finished one earned.
- Press J for a list of every advancement: worth, progress, what is missing, and whether this world can reach it.
- A world border follows the edge of the unlocked area; a chime plays on every expansion.
- Mobs spawn normally in a small world: the game's rules against spawning within 24 blocks of the world spawn, and in any chunk not wholly inside the world border, are lifted, since the early world is smaller than both.
- Water or lava that pours off the edge into the void no longer leaves a one-block hole when that column is revealed.
- Works in the Overworld and the Nether. The End is unchanged.
- Server-side: players can join a server running the mod without installing anything.
- Earn Your World Lite: a datapack with the same scoring that grows the world border instead of revealing terrain.
- Water over magma blocks and soul sand forms its bubble column when that terrain is revealed.
- Leaves of a tree cut in two by the edge decay once you break a log near them.
- Springs in revealed terrain start to flow, as they do in a normal world.
- Sniffer advancements are only called possible when the warm ocean ruins in reach really hold eggs: one for the egg, snifflet and seed advancements, two for Two by Two.
- The advancement requirements were checked against the game's data: frogs, netherite gear, turtles, llamas and the newer mobs are now accounted for, and Uh Oh and the spear advancement are included.
- Water and lava that poured off the edge no longer hang in place, cut off from their source, when terrain is revealed through them.
- F3 shows coordinates counted from your first block, so home is 0, 0 in the Overworld and the Nether. The true block position follows in brackets.
- Water and lava stop at the edge of the world as if it were a wall, and flow on when the world grows past them. They no longer pour off into the void, and spills left outside the edge by an older version are cleared when the world is loaded.
- The scroll bar of the advancements list is the game's own and can be dragged.
- An ending. When everything the world can reach is earned, a beam rises over the first block and a mission to return to it stays on screen until somebody does. A lectern there, which cannot be broken, plays a short poem ending in a choice you sign your name to: keep the world as it is, or let the edge go and reveal the rest as ordinary Minecraft. Keeping can be changed later; opening cannot.
- The ending belongs to the world: one return and one choice for everyone in it, and the book keeps every signature.
- Where It All Started and Subspace Bubble have a section of their own at the bottom of the list, outside the count. Subspace Bubble can be earned once the world is opened.
- Players without the mod get a column of sparks for the beam and the poem as a written book with the two choices on its last page.
- `/eyw finish`, `/eyw home`, `/eyw home tp`, `/eyw home reset` and `/eyw poem` for trying the ending out.
- Luck no longer decides whether a world can be finished: rare items that advancements need (the Silence trim and five other trims, the heavy core, an enchanted golden apple, sniffer eggs) are certain within a few chests, vaults, kills or brushed blocks. The README lists each one.
- A world whose deep dark has no shrieker or catalyst gets one of each on its first sculk patch, and the first outpost holds two allays (in place of a caged iron golem, as a second where a cage has one, or in the watchtower where there is no such cage), if the world has no pair of its own. A mansion no longer counts as a source of allays, since most have none.
- The check for what a world can reach is stricter: sparse jungle no longer counts as jungle, dolphins need a temperate or warm ocean, strays need a snowy biome, and it now looks for buried treasure with a map source, a mineshaft, rabbits, a warped forest for breeding striders, an outpost, and real sculk. Deep dark, lush caves, jungle, mushroom fields and oceans must be more than a sliver.

Known limits: leaving the Nether through a portal far from the centre can put you outside the revealed area.
