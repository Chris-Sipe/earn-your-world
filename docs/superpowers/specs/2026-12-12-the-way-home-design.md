# The Way Home — an ending for Earn Your World

## Intent

Today the mod just stops: once the last reachable advancement is earned, nothing marks it. The owner wants
a bow on it. When a player has earned everything the small world can give, the game should call them back
to the first block, give them a quiet, poetic moment in the spirit of the vanilla End Poem, and offer a
choice that is theirs to make: keep the small world as their own, or let the edge go and play on in the
full, ordinary Minecraft world. Neither choice is the "right" one and the text must not lean.

The one advancement the small world can never hold, `minecraft:nether/fast_travel` (7 km of overworld
distance through the Nether), stops being an awkward leftover and becomes the thing the open world is for.

## Goals

- Finishing is noticed: a beam at the first block, and a mission on screen that cannot be dismissed.
- Returning to the first block completes that mission and earns a new advancement.
- A book on a lectern at the first block opens a scrolling poem that ends in the choice.
- The player signs their name to their choice.
- "Keep it" can be changed later, any time, at the same lectern. "Open it" cannot be undone.
- Opening the world reveals it outward from the lectern and returns the game to normal Minecraft.
- The lectern and book cannot be lost, taken or destroyed.

## Non-goals

- No dragon egg or any other item the player could lose as part of the ceremony.
- No automatic opening. The world never opens unless a player chooses it at the lectern.
  (Standing feedback from the owner: no auto-growing the world when it is maxed out.)
- No way to close an opened world again.
- No change to how blocks are earned before the ending.

## Anti-goals

- The choice must not look like a settings menu: no grey buttons, boxes or title bar.
- The text must not make "keep it" read as declining a reward, or "open it" as the true ending.
- The ending must never be unreachable because of something the player did earlier
  (built over the first block, lost an item, broke something).

## How it plays

1. **The call.** The moment the last advancement this world can reach is earned (see "When it starts"),
   a beam of light rises from the first block, visible from far away, and a mission is pinned at the top
   of the existing pinned-goals display: **Where It All Started — return to your first block.** It cannot
   be unpinned. A line in chat says the same for players without the mod.
2. **The return.** Standing on or next to the first column completes the mission, earns the advancement
   `eyw:where_it_all_started`, and removes the pinned mission.
3. **The lectern.** From the moment of the call, a lectern holding a book stands on top of the first
   column. Using it opens the poem.
4. **The poem.** The world dims and text scrolls slowly up the screen, like the vanilla ending. It stops
   on two lines:

   ```
               Keep this world your own

               Let the edge go
   ```

   The player picks one (click, or a key for each), then is asked to type their name. Escape at any point
   before signing leaves without choosing.
5. **Keep.** A short closing verse plays and the player is returned to their world. Nothing about the
   world changes. The book records the name, the date and the choice.
6. **Open.** A different closing verse plays while the world is revealed outward from the lectern. The
   world border is removed, hidden terrain comes back, and the mod stops limiting the world in every
   dimension. The book records the name, the date and the choice.
7. **Coming back.** Using the lectern again after "keep" shows a shorter text and the same two lines, so
   the player can sign the other way. After "open" it shows the closing verse and the signatures only.

## The advancement list

The Advancements List screen gets a section of its own at the bottom, visually distinct from the rest:

```
 ── The Way Home ──────────────────────────
  ✦ Where It All Started    return to your first block
  ◌ Subspace Bubble         only in an open world
```

- Before the call, "Where It All Started" is shown as locked and unexplained (title only, no hint).
- `nether/fast_travel` moves out of its normal place into this section. In a closed world it reads
  "only in an open world" rather than as an ordinary unreachable advancement; in an opened world it reads
  as a normal, earnable advancement.
- Neither entry counts toward the "x of y" totals or is worth any blocks.

## When it starts

The call fires when every advancement that the world's feasibility report marks as reachable has been
earned for the world (`EywState.awarded`). On the shipped seeds that is everything except
`nether/fast_travel`. On a typed seed where the report says more are out of reach, those do not hold the
ending back. Advancements the requirements table does not know (other mods, datapacks) never hold it back
either; they stay in the list as ordinary open rows. The check runs when an advancement is awarded and once on server start, so worlds that
finished before this feature existed get the call on their next load.

`/eyw home` (operator only) starts the call by hand, for worlds where the report is wrong and for testing.

## Approaches considered for the choice

1. **A poem screen that ends in the choice (picked).** Both choices get the same weight and the slow
   reveal the owner asked for. Cost: a custom screen, plus a fallback for players without the mod.
2. **Two books on the lectern, sign the one you mean.** Entirely in-world, but vanilla book pages are
   small and plain; the poetry loses its room and its pacing.
3. **A physical act: break the first block to open, leave it to keep.** Simple, but only one path gets a
   moment, and "keep" becomes doing nothing.

The owner picked the poem screen.

## Decisions made by the owner

- The poem screen, with the choice as its last two lines.
- Signing a name seals the choice.
- "Keep" is revisitable for ever; the object you return to cannot be destroyed.
- The mission pins itself, behaves like a pinned goal, and cannot be turned off until the player arrives.
- A beam appears as soon as everything but the one advancement is done.
- Both choices carry meaning: the bubble as a home of your own; the open world as the infinite, with the
  last advancement waiting in it. The "keep" text should carry the thought that the list never mattered.

## Open question for the owner

- **How long the beam lasts.** Proposed: it burns from the call until the first signature, either way, then
  goes out for good; the lectern remains as the marker. The alternative is a permanent beam over the first
  block.

## Decisions made by the designer (open to correction)

- **After opening, the mod steps back.** Carving, the border, the size readout, the growth banners and the
  mod's spawn rules all stop; the world border returns to the vanilla default in every dimension, vanilla
  advancement toasts and vanilla spawn rules return. What remains: the lectern and its book, the list
  screen as a record, and the Subspace Bubble entry, now earnable.
- **Per player and per world.** The call, the lectern, the choice and the signatures belong to the world.
  The mission and the advancement belong to each player: everyone, including players who join later, keeps
  the pinned mission until they themselves return. Each player sees the full opening the first time they
  read the book; the short "you came back" text is for players who have read it before.
- **The Lite datapack gets no ending.** It is out of scope.

- **The beam is drawn by the mod's client**, not a real beacon block, so it works under a roof and cannot
  be broken. Players without the mod get a column of particles sent by the server instead.
- **The lectern is a real block**, placed on top of whatever is highest in the first column so nothing
  the player built is overwritten. It cannot be broken, pushed, burned or blown up, its book cannot be
  taken, and if it is ever missing the mod puts it back.
- **Players without the mod** (the server already supports them) get the poem as an ordinary written book
  whose last page has two clickable lines; the name recorded is their player name.
- **Multiplayer:** the world is shared, so the choice is too. Any player at the lectern may sign. The first
  "open" signature opens the world for everyone and is announced to all players. Every signature is kept
  in the book, in order.
- **The typed name** is free text, limited to 32 characters, defaulting to the player's name.
- **The new advancement** is a real advancement in the mod's namespace with a trigger only the mod can
  fire, so it shows the normal toast and appears in the vanilla advancements screen.
- **Reveal on opening:** loaded chunks are revealed in a ring moving outward from the lectern over a few
  seconds, reusing the existing reveal effects; chunks that were carved earlier but are not loaded are
  revealed when they next load; chunks never generated simply generate normally from then on.
- **After opening**, the mod's HUD (size, progress bar) no longer shows a size; the list screen stays
  available as a record.
- **Saved state:** the world's saved data gains optional fields for "called", "opened" and the list of
  signatures, so existing worlds load unchanged.
- **Seed checking and the feasibility table are untouched**: the new advancement is excluded from growth,
  from the totals and from the reachability report.

## The text (first draft, for the owner to edit)

Kept in the language file, one entry per line, so it can be edited without touching code.

**Opening**

> You were given one block.
> One block, and a sky too big for it.
>
> You did not ask for more.
> You earned it:
> a step, a tree, a night survived,
> a furnace lit, a door that closed behind you.
>
> Each thing you learned, the world answered.
> It gave back exactly what you had become.
>
> And now it has nothing left to ask.
> Everything this small world held, you found.
> Every edge it has, you drew.
>
> So here you are again, where it all started,
> standing on the first block,
> and it is still only a block,
> and you are not who stood here then.
>
> There is one thing left, and it is not a task.
> It is only a question.

**The two lines**

> Keep this world your own
>
> Let the edge go

**If kept**

> Then let the map end where your walls end.
> The list was only ever a way of walking you home.
> Nothing past this edge is missing.
>
> This is a whole world.
> It was whole when it was one block wide.
>
> Stay as long as you like.
> The book will be here.

**If opened**

> Then let the edge go.
>
> You built a home small enough to know by heart.
> It will still be here, at the centre of everything.
>
> There is one road left that no small world could hold.
> Go and find how far it runs.

**On returning after "keep"**

> You came back.
> The world is as you left it, and so is the question.

## Constraints

- Minecraft 26.3, Fabric, Mojang names; the mod must keep working for vanilla clients on a modded server.
- Opening must be safe to interrupt: if the server stops mid-reveal, the world finishes opening on the
  next load.
- Existing worlds, including ones already finished, must load and behave correctly.
- All six existing game tests keep passing; new behaviour gets game tests where the flat test world
  allows (the call firing, the lectern being restored, keep then open, state surviving a reload).

## Left to the builder

- Exact look of the beam, the section header in the list, and the dimming behind the poem.
- Scroll speed, and whether a key press speeds it up as in the vanilla credits.
- How the lectern is protected (events, mixin, or both) and how often its presence is checked.
- Packet shapes and where the new client screen lives.
- The radius that counts as "returned" (suggested: within 2 blocks of the first column, any height).
