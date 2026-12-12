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

## Testing commands

All operator only, all under the existing `/eyw` command.

| Command | What it does |
|---|---|
| `/eyw finish` | Grants the player every advancement this world can reach, exactly as if earned (the world grows, banners play), which sets off the call. |
| `/eyw home` | Starts the call by hand without granting anything. Also the fix for a world the report misjudged. |
| `/eyw home tp` | Teleports the player to the lectern. |
| `/eyw poem` | Plays the poem screen as a preview. Choosing and signing in a preview changes nothing. |
| `/eyw home reset` | Takes the world back to before the call: beam, mission, lectern, signatures and the new advancement are removed. Refused once the world has been opened, because hidden terrain cannot be hidden again. |

Testing "open" for real therefore needs a throwaway world or a copy of the save. `/eyw status` also reports
the ending's state (not called, called, returned, kept, opened).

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
- Everything is per world, not per player: one mission, one return, one choice.
- The poem should not read as machine-written: plain, specific, a little dry, in the manner of the vanilla
  ending rather than of a greeting card.
- There are testing commands so the owner can try the ending without playing a whole run.
- Both choices carry meaning: the bubble as a home of your own; the open world as the infinite, with the
  last advancement waiting in it. The "keep" text should carry the thought that the list never mattered.

## Open questions

None. The beam question was put to the owner and not answered, so the designer's pick stands until they say
otherwise: the beam burns from the call until the first signature, either way, then goes out for good.

## Decisions made by the designer (open to correction)

- **After opening, the mod steps back.** Carving, the border, the size readout, the growth banners and the
  mod's spawn rules all stop; the world border returns to the vanilla default in every dimension, vanilla
  advancement toasts and vanilla spawn rules return. What remains: the lectern and its book, the list
  screen as a record, and the Subspace Bubble entry, now earnable.
- **How "per world" is carried out** (the owner's decision, below): the first player to reach the first
  block completes the mission for the world. The advancement is then given to every player online, and to
  anyone else the next time they join. The full opening plays until the world has a signature; after that
  everyone gets the short "back again" text.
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

## The text (for the owner to edit)

Kept in the language file, one entry per line, so it can be edited without touching code. Second draft.

**Opening**

> You started on one block.
> You probably remember what it was.
>
> There was a tree, if you were lucky,
> and nothing at all on every side.
>
> You punched the tree. Everybody does.
> Then the world got one block wider, and you noticed,
> and after that you couldn't stop.
>
> Some of it was hard. The first night was hard.
> Some of it was only walking somewhere new
> and turning round to see how far the edge had moved.
>
> That's all of it now.
> Everything that fits in here, you've done.
>
> So this is the block again.
> It hasn't changed. Look around from it anyway.
>
> One more thing, and then the book is quiet.

**The two lines**

> Keep this world your own
>
> Let the edge go

**If kept**

> Good.
> Then this is the whole map, and you know every part of it.
>
> There was a list. You can stop reading it.
> It got you out of the house, and that's all it was for.
>
> The book stays here in case you ever think differently.

**If opened**

> All right.
> Watch the edge. It's going now.
>
> Your place is still here, in the middle,
> the same size it always was.
>
> There's one thing on the list that needed more room than this.
> It's a long walk. You have the room.

**On returning after "keep"**

> Back again.
> Nothing here has changed. Same question.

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
