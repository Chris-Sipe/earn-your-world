## 0.1.0

First release, for Minecraft Java 26.3 on Fabric.

- New worlds start as a single column in the void.
- Every advancement reveals more of the real world: 1 block for a normal advancement, 10 for a goal, 50 for a challenge, 100 for a hidden one.
- The starting column always has wood you can reach. The "easy start" game rule keeps it within a few blocks.
- The centre is placed where the run can reach the End, usually within a few hundred blocks of a stronghold.
- `/eyw feasibility` reports which advancements the world can reach and what blocks the rest.
- Works in the Overworld and the Nether. The End is unchanged.
- Server-side: players can join a server running the mod without installing anything.
- Earn Your World Lite: a datapack with the same scoring that grows the world border instead of revealing terrain.

Known limits: there is no wall at the edge, so you can fall off. Leaving the Nether through a portal far from the centre can put you outside the revealed area.
