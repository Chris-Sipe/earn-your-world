# The Way Home Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give Earn Your World an ending: a call home when the world is finished, a lectern with a poem at the first block, and a signed choice to keep the small world or open it into normal Minecraft.

**Architecture:** One new server class, `Homecoming`, owns the ending's state machine (`NONE → CALLED → RETURNED → KEPT ⇄ / → OPENED`), stored in `EywState`. Opening is done by publishing a `Runtime.Snapshot` flagged `open` whose side ramps up and then becomes effectively infinite, so the existing `Revealer` does the revealing and every other system steps back when it sees the flag. The lectern holds a real written book, which is the whole experience for vanilla clients; clients with the mod get a poem screen instead, opened by a payload.

**Tech Stack:** Minecraft 26.3, Fabric Loader/API, Java 25, Mojang names. Fabric game tests (`./gradlew build`).

**Spec:** `docs/superpowers/specs/2026-12-12-the-way-home-design.md` — read it first; the poem text is copied from it verbatim.

## Global Constraints

- Everything is per world, not per player: one call, one return, one choice.
- "Keep" can always be changed later; "open" can never be undone.
- The world never opens unless a player chooses it at the lectern.
- The lectern and book cannot be lost, taken or destroyed; if missing they are put back.
- `eyw:where_it_all_started` and `minecraft:nether/fast_travel` are worth no blocks and are not in the "x of y" totals.
- Seed checking and `requirements.json` are untouched; `seeds.json` must stay valid.
- Vanilla clients on a modded server must be able to complete the whole ending.
- Existing worlds, including already finished ones, load unchanged and get the call on next load.
- New `EywState` fields are optional in the codec.
- All six existing game tests keep passing. Run `./gradlew build` before every commit.
- After the last task run `python scripts/deploy.py` and report the build stamp (the game must be closed).
- Commit messages end with `Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>`.
- Read `CLAUDE.md` ("Things that are easy to get wrong") before touching `Revealer`, `Carver` or `ChunkStash`.

## Review Focus

1. **The first column is built up to the height limit.** The lectern must still appear (replace the top block). → Task 4 test.
2. **A world finished before this feature existed.** Loading it must fire the call without any new advancement being earned. → Task 3 test.
3. **The server stops halfway through opening.** On the next load the world must be fully open, with no half-ring left hidden. → Task 5 test.
4. **A bad signature.** Empty, longer than 32 characters, or containing `§` codes or line breaks: it is cleaned and trimmed, and an empty one becomes the player's name. → Task 5 test.
5. **Signing from the wrong place or time.** `/eyw home sign …` before the call, or more than 8 blocks from the lectern, is refused and changes nothing; "keep" after "open" is refused. → Task 5 test.

---

## File Structure

| File | Responsibility |
|---|---|
| `src/main/java/dev/eyw/EywState.java` (modify) | Ending stage, lectern height, signatures |
| `src/main/java/dev/eyw/Homecoming.java` (create) | The state machine: trigger, call, return, sign, open, reset |
| `src/main/java/dev/eyw/HomeLectern.java` (create) | Placing, filling, protecting and restoring the lectern |
| `src/main/java/dev/eyw/PoemText.java` (create) | Reads the poem lines from the language file for server-side use |
| `src/main/java/dev/eyw/Runtime.java`, `Border.java`, `Effects.java`, `Progress.java`, `Carver.java`, the two spawn mixins (modify) | Step back when the snapshot is open |
| `src/main/java/dev/eyw/EywCommand.java` (modify) | `finish`, `home`, `home tp`, `home reset`, `home sign`, `poem`, status line |
| `src/main/java/dev/eyw/net/Payloads.java`, `Sync.java` (modify) | Stage and lectern position in `Status`; row group; poem payloads |
| `src/main/java/dev/eyw/client/PoemScreen.java` (create) | The scrolling poem, the two lines, the name prompt |
| `src/main/java/dev/eyw/client/HomeBeam.java` (create) | The beam |
| `src/main/java/dev/eyw/client/EywHud.java`, `EywScreen.java`, `ClientState.java`, `EywClient.java` (modify) | Forced mission, list section, wiring |
| `src/main/resources/data/eyw/advancement/where_it_all_started.json` (create) | The new advancement |
| `src/main/resources/assets/eyw/lang/en_us.json` (modify) | Poem and UI text |
| `src/gametest/java/dev/eyw/test/HomecomingGameTest.java` (create) | Tests for all of the above that a flat world allows |

---

### Task 1: Saved state for the ending

**Files:**
- Modify: `src/main/java/dev/eyw/EywState.java`
- Test: `src/gametest/java/dev/eyw/test/HomecomingGameTest.java` (create; register it the same way `EywGameTest` is registered in `src/gametest/resources/fabric.mod.json`)

**Interfaces — produces:**
```java
public enum Stage { NONE, CALLED, RETURNED, KEPT, OPENED }   // nested in EywState, saved by lower-case name
public record Signature(String name, String date, boolean open) {}   // nested; date is ISO yyyy-MM-dd
public Stage stage();
public void setStage(Stage stage);            // marks dirty
public int lecternY();                        // Integer.MIN_VALUE when never placed
public void setLecternY(int y);
public List<Signature> signatures();          // unmodifiable, in signing order
public void addSignature(Signature s);
public void clearEnding();                    // stage NONE, no lectern height, no signatures
```
`activate(...)` also calls `clearEnding()`.

- [ ] **Step 1: Write the failing test** `endingStateSurvivesSaving`: build a state, `setStage(KEPT)`, `setLecternY(70)`, add `new Signature("Ada", "2026-12-12", false)`; encode with `EywState.CODEC` to NBT and decode; assert stage, height and the one signature are equal. Also decode NBT written without the three new fields and assert `stage() == NONE`, `lecternY() == Integer.MIN_VALUE`, `signatures().isEmpty()`.
- [ ] **Step 2: Run `./gradlew runGameTest`** — expected: compile failure, `Stage` not found.
- [ ] **Step 3: Implement** with `optionalFieldOf("stage", "none")`, `optionalFieldOf("lectern_y", Integer.MIN_VALUE)`, `optionalFieldOf("signatures", List.of())`.
- [ ] **Step 4: Run `./gradlew runGameTest`** — expected: 7 tests pass.
- [ ] **Step 5: Commit** `Ending: saved state`.

---

### Task 2: The new advancement, kept out of growth and totals

**Files:**
- Create: `src/main/resources/data/eyw/advancement/where_it_all_started.json`
- Modify: `Progress.java`, `Feasibility.java`, `net/Sync.java`, `en_us.json`
- Test: `HomecomingGameTest.java`

**Interfaces — produces:**
```java
// Homecoming.java (created here with only these two members; later tasks add to it)
public static final Identifier ADVANCEMENT = Identifier.fromNamespaceAndPath("eyw", "where_it_all_started");
public static final Identifier LAST = Identifier.withDefaultNamespace("nether/fast_travel");
public static boolean outsideTheCount(Identifier id);   // true for ADVANCEMENT and LAST
```

The advancement: parent `minecraft:story/root`, frame `challenge`, icon `minecraft:lectern`, title key `eyw.home.title` ("Where It All Started"), description key `eyw.home.description` ("Return to your first block"), `hidden: false`, one criterion `returned` with trigger `minecraft:impossible`.

- [ ] **Step 1: Write the failing test** `theWayHomeIsOutsideTheCount`: with an active state, complete `ADVANCEMENT` for a mock player with the existing `complete(player, holder)` helper (move it to a shared test utility or duplicate it); assert `state.points()` is unchanged and `state.isAwarded(ADVANCEMENT)` is false. Assert the `Feasibility.Report` for the test world has no entry with either id in `entries()` or `unchecked()`.
- [ ] **Step 2: Run** — expected: FAIL (points grow by the challenge value).
- [ ] **Step 3: Implement.** `Progress.onAdvancementDone` returns before `markAwarded` when `outsideTheCount(id)`. `Feasibility.analyse` skips both ids when building entries, so totals, `finalSide` and `/eyw feasibility` no longer mention them. `Sync.sendStatus` totals skip them. Check `scripts/verify_seeds.py` and `SeedScout`: `ALLOWED_MISSING`/`NEVER` name `nether/fast_travel`; the verifier's "x/126" becomes "x/125" and must still treat a full count as kept — adjust the script if it compares against a fixed number.
- [ ] **Step 4: Run `./gradlew build`** — expected: 8 tests pass, including `feasibilityTableMatchesTheGame`.
- [ ] **Step 5: Verify one shipped seed still verifies:** `head -1` of a tsv made from `seeds.json` through `python scripts/verify_seeds.py <file> --out <scratch file>` — expected: `kept`.
- [ ] **Step 6: Commit** `Ending: the Where It All Started advancement`.

---

### Task 3: The call, the return, and the testing commands

**Files:**
- Modify: `Homecoming.java`, `EywCommand.java`, `EarnYourWorld.java`, `Progress.java`, `net/Sync.java`, `en_us.json`
- Test: `HomecomingGameTest.java`

**Interfaces — consumes:** Task 1 state API; Task 2 ids. `Sync.report()` — add this package-visible-to-`dev.eyw` accessor returning the cached `Feasibility.Report` (computing it if null).

**Interfaces — produces:**
```java
public static boolean finished(MinecraftServer server, EywState state);
    // every report entry that is reachable(), is not in report.unchecked(), and is not outsideTheCount, is in state.awarded
public static void check(MinecraftServer server);      // NONE + finished → call(server)
public static void call(MinecraftServer server);       // NONE → CALLED; no-op otherwise
public static void tick(MinecraftServer server);       // every 10 ticks: CALLED and a player within RETURN_RADIUS → returned(server)
public static void reset(MinecraftServer server);      // throws IllegalStateException when OPENED
public static BlockPos home(MinecraftServer server);   // lectern position; uses state.lecternY(), or the column top when unset
public static final int RETURN_RADIUS = 2;             // horizontal blocks from the first column, any height
```

Behaviour:
- `call`: set stage, `HomeLectern.place` (Task 4; until then a no-op stub), chime via `Effects`, `Sync.sendStatusToAll`, and for players without the mod a chat line `eyw.home.call` ("Everything this world holds is yours. Return to your first block.").
- `returned`: stage `RETURNED`; grant `ADVANCEMENT` (criterion `returned`) to every online player; `Sync.sendStatusToAll`.
- On player join, when stage is `RETURNED` or later and the player lacks `ADVANCEMENT`, grant it.
- `check` is called from `Progress.onAdvancementDone` after points are set, and once on `SERVER_STARTED` after `Sync.prepare`.
- `reset`: revoke `ADVANCEMENT` from online players, `HomeLectern.remove`, `state.clearEnding()`.

Commands (all `LEVEL_GAMEMASTERS` unless noted), with the one-line replies the spec's table implies:
- `/eyw finish` — grants the executing player every advancement `finished` waits for, through `PlayerAdvancements.award` per remaining criterion, so growth and banners happen normally.
- `/eyw home` — `call`. `/eyw home tp` — teleport the executing player onto the block beside the lectern. `/eyw home reset` — `reset`, with the refusal text "This world has been opened. Hidden terrain cannot be hidden again." when opened.
- `/eyw status` gains " Ending: not called | called | returned | kept | opened."

- [ ] **Step 1: Write the failing tests.**
  - `callFiresWhenTheWorldIsFinished`: mark every id `finished` waits for as awarded except one; `check`; assert `NONE`. Award the last through `Progress.onAdvancementDone`; assert `CALLED`.
  - `aWorldFinishedEarlierIsCalledOnLoad` (Review Focus 2): mark all awarded directly on the state, stage still `NONE`; call `check`; assert `CALLED`.
  - `anUnknownAdvancementDoesNotHoldTheCallBack`: with a report whose `unchecked()` contains an id that is not awarded, `finished` is true.
  - `returningCompletesItForTheWorld`: `call`; place a mock player 10 blocks away, run `tick`, assert `CALLED`; move them to `RETURN_RADIUS`, run `tick`, assert `RETURNED` and that the player has `ADVANCEMENT`.
  - `resetGoesBackToBeforeTheCall`: after the above, `reset`; assert `NONE` and the advancement revoked.
- [ ] **Step 2: Run** — expected: FAIL, methods missing.
- [ ] **Step 3: Implement** as above; register `Homecoming.tick` on `END_SERVER_TICK` and the join hook in `EarnYourWorld`.
- [ ] **Step 4: Run `./gradlew build`** — expected: 13 tests pass.
- [ ] **Step 5: Commit** `Ending: the call, the return and testing commands`.

---

### Task 4: The lectern and its book

**Files:**
- Create: `HomeLectern.java`, `PoemText.java`
- Modify: `Homecoming.java`, `EarnYourWorld.java`, `en_us.json`, possibly a new mixin in `mixin/` plus `eyw.mixins.json`
- Test: `HomecomingGameTest.java`

**Interfaces — produces:**
```java
// PoemText: lines come from assets/eyw/lang/en_us.json, read as a jar resource on the server
public static List<String> lines(String part);   // part ∈ "opening", "kept", "opened", "again"; keys eyw.poem.<part>.<n>, n from 1; "" is a blank line
public static String keepLine();                 // eyw.poem.choice.keep  = "Keep this world your own"
public static String openLine();                 // eyw.poem.choice.open  = "Let the edge go"

// HomeLectern
public static BlockPos place(ServerLevel overworld, EywState state);   // chooses and stores lecternY on first call
public static void ensure(ServerLevel overworld, EywState state);      // re-place block and book if either is wrong
public static void remove(ServerLevel overworld, EywState state);
public static boolean is(ServerLevel level, BlockPos pos);
public static ItemStack book(EywState state);                          // a written book for the current stage
```

Decisions:
- Height: one above the highest non-air block of the first column. When that would be above the build limit, the top block of the column is replaced by the lectern (Review Focus 1).
- The poem lines go into `en_us.json` exactly as in the spec's "The text" section, one key per line, blank lines as empty strings.
- Book content by stage. `CALLED`/`RETURNED`: opening pages, then a last page with the two choice lines, each a click event running `/eyw home sign keep` or `/eyw home sign open`. `KEPT`: the "again" lines, the signatures ("— Ada, 2026-12-12, kept"), then the same two-line page. `OPENED`: the "opened" lines and the signatures, no choice page. Title "The Way Home", author "Earn Your World". About 12 lines per page.
- `ensure` runs from `Homecoming.tick` every 20 ticks when stage is not `NONE` and the chunk is loaded, and whenever the stage changes.
- Protection: cancel breaking by players (`PlayerBlockBreakEvents.BEFORE`), block taking the book (the lectern menu's take-book button), and rely on `ensure` for explosions, fire and anything else. The builder picks the mechanism for the take-book block (mixin or event).

- [ ] **Step 1: Write the failing tests.**
  - `lecternStandsOnTheFirstColumn`: `call`; assert a lectern block with a written book at `Homecoming.home(server)`, directly above the column's previous top.
  - `lecternFitsUnderTheHeightLimit` (Review Focus 1): fill the first column to the build limit, `call`; assert a lectern at the top y of the level.
  - `lecternComesBack`: set the lectern position to air, run 20 ticks, assert it is a lectern with a book again; empty the block entity's book, run 20 ticks, assert the book is back.
  - `playersCannotBreakIt`: a mock player in survival destroys the block through the game mode; assert it is still a lectern.
  - `bookOffersBothChoicesUntilOpened`: `book(state)` for `CALLED` contains both command strings; for `OPENED` contains neither.
- [ ] **Step 2: Run** — expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run `./gradlew build`** — expected: 18 tests pass.
- [ ] **Step 5: Commit** `Ending: the lectern and its book`.

---

### Task 5: Signing, keeping and opening

**Files:**
- Modify: `Homecoming.java`, `Runtime.java`, `Border.java`, `Effects.java`, `Progress.java`, `Carver.java`, `mixin/NaturalSpawnerMixin.java`, `mixin/ServerLevelMixin.java`, `EywCommand.java`, `net/Sync.java`
- Test: `HomecomingGameTest.java`

**Interfaces — produces:**
```java
// Runtime
public record Snapshot(int centerX, int centerZ, int side, boolean open) {}
public static final int OPEN_SIDE = 60_000_000;
public static boolean limiting();      // snapshot != null && !snapshot.open()  — "is the mod still shaping this world"

// Homecoming
public enum Refusal { NOT_CALLED, TOO_FAR, ALREADY_OPEN }
public static @Nullable Refusal sign(ServerPlayer player, boolean open, String typedName);   // null on success
public static String cleanName(String typed, String fallback);
public static final int SIGN_REACH = 8;      // blocks from the lectern
public static final int RING_STEP = 16;      // blocks of side added per tick while opening
public static final int RING_END = 1100;     // side at which the ring gives way to OPEN_SIDE
```

Behaviour:
- `cleanName`: strip `§` and the character after it, control characters and line breaks; trim; cut to 32 characters; empty → `fallback`.
- `sign(…, false, …)`: allowed in `CALLED`, `RETURNED`, `KEPT`. Stage `KEPT`, signature added, book refreshed, beam off (stage change is enough; the client hides the beam from `KEPT` on).
- `sign(…, true, …)`: allowed in the same stages. Stage `OPENED` is saved first, then the ring starts: a transient side starting at the current side grows by `RING_STEP` each tick, published as `Snapshot(…, side, true)` with `Revealer.markAllDirty()`, until `RING_END`, then `OPEN_SIDE`. A system message to all players: `eyw.home.opened` ("%s let the edge go. The world is open."). On server start with stage `OPENED`, publish `OPEN_SIDE` at once.
- `Runtime.publish` reads the stage: `OPENED` → `open = true`, side `OPEN_SIDE` (unless the ring is running).
- Stepping back, each keyed on `!Runtime.limiting()`: `Border.tick` resets both dimensions once to vanilla defaults (centre 0,0; size `5.9999968E7`; warning blocks 5; warning time 15) and then does nothing; `Effects.grew` and the edge sparkles do nothing; `Progress.onAdvancementDone` returns at once (no points, no banner, no chat line); both spawn mixins fall through to vanilla; `Carver` does nothing (confirm it already returns when the region contains the whole chunk, and make it explicit).
- `Revealer` is not changed: with an open snapshot its region covers every chunk, so loaded stashes are revealed nearest first and unloaded ones when they load. Confirm `Runtime.regionFor` cannot overflow with `OPEN_SIDE` in the Nether branch.
- `/eyw home sign keep|open` (no permission needed): calls `sign` with the player's own name; replies with the refusal text or nothing.

- [ ] **Step 1: Write the failing tests.**
  - `cleanNameHandlesBadInput` (Review Focus 4): `""` → fallback; 40 × `"a"` → 32 × `"a"`; `"§kAda\n"` → `"Ada"`; `"   "` → fallback.
  - `signingIsRefusedOutOfPlace` (Review Focus 5): before the call → `NOT_CALLED`; after the call from 9 blocks away → `TOO_FAR`; after opening, `sign(..., false, ...)` → `ALREADY_OPEN`; in each case stage and signatures unchanged.
  - `keepThenOpen`: `sign(false)` → `KEPT`, one signature, `Runtime.limiting()` true, world side unchanged. `sign(true)` → `OPENED`, two signatures in order.
  - `openingRevealsHiddenTerrain`: in the growing-world test setup, pick a column outside the square that is empty; `sign(true)`; run until the snapshot side is `OPEN_SIDE` plus 40 ticks; assert the column is solid, the overworld border size is the vanilla default, and `Runtime.limiting()` is false.
  - `anInterruptedOpeningFinishesOnLoad` (Review Focus 3): set stage `OPENED` directly on a state whose chunks still hold stashes, call `Runtime.publish(state)`, run 40 ticks; assert the hidden column is solid.
  - `noGrowthAfterOpening`: after opening, complete a normal advancement; assert `state.points()` unchanged.
- [ ] **Step 2: Run** — expected: FAIL.
- [ ] **Step 3: Implement.** Fix every `new Snapshot(` and every `Runtime.snapshot() == null` use; grep for both.
- [ ] **Step 4: Run `./gradlew build`** — expected: 24 tests pass.
- [ ] **Step 5: Real-terrain check** on `runServer` with a fresh world (see `CLAUDE.md` for the scripted console form): `forceload add` around the centre, `eyw home`, `eyw home sign open` cannot be run from the console, so add a console-usable `/eyw home open` under `LEVEL_OWNERS` that calls the same opening path with the name "console". After it: `eyw probe` on a column 200 blocks out reports terrain; the log has no errors. Then stop, start again, probe a column 400 blocks out after `forceload add` there: terrain present.
- [ ] **Step 6: Commit** `Ending: signing, keeping and opening the world`.

---

### Task 6: Client — the mission, the beam and the list section

**Files:**
- Modify: `net/Payloads.java`, `net/Sync.java`, `client/ClientState.java`, `client/EywHud.java`, `client/EywScreen.java`, `client/EywClient.java`, the client advancement-toast mixin, `en_us.json`
- Create: `client/HomeBeam.java`
- Test: `src/gametest/java/dev/eyw/test/EywClientTest.java` (screenshots)

**Interfaces — produces:**
```java
// Payloads.Status gains, at the end:  int stage (EywState.Stage ordinal), int homeX, int homeY, int homeZ
// Payloads.Row gains, at the end:     int group   (0 = normal, 1 = The Way Home)
// ClientState
public static int stage();                 // 0 when not in a mod world
public static @Nullable BlockPos home();   // null before the call
```

Behaviour:
- `Sync.sendRows` sets `group = 1` for the two ids, `blocks = 0`, and for `nether/fast_travel` in a world that is not opened sets `reachable = false` and `why = "only in an open world"`; in an opened world `reachable = true`, `why = ""`.
- `EywScreen`: group 1 rows are taken out of the normal list, filters and counts, and drawn last under a header "The Way Home" (`eyw.home.section`) with a gold rule. Before the call, `where_it_all_started` shows its title only, greyed, with no description.
- `EywHud.goals`: when stage is `CALLED`, a first row is drawn above the pinned goals with the lectern icon, title "Where It All Started" and second line "Return to your first block" plus the horizontal distance in blocks. It is not in `ClientPrefs.pinned` and has no way to be removed. It disappears at `RETURNED`.
- `HomeBeam`: drawn from the lectern to the top of the world while stage is `CALLED` or `RETURNED`, using the vanilla beacon beam renderer, white, visible at any distance the vanilla beam is. Not drawn in other dimensions.
- Players without the mod: `Homecoming.tick` sends a column of `END_ROD` particles above the lectern every 10 ticks while the beam would show.
- Stage `OPENED`: the HUD readout and progress bar are hidden, the banner is off and the toast mixin lets vanilla toasts through; key J and the pause-menu button still open the list.

- [ ] **Step 1: Extend the client game test** to run `/eyw home` and take screenshots named `home-call` (HUD mission and beam visible from 30 blocks away) and `home-list` (list scrolled to the bottom).
- [ ] **Step 2: Implement.**
- [ ] **Step 3: Run `./gradlew build` and `./gradlew runClientGameTest`**; open the two screenshots in `build/run/clientGameTest/screenshots/` and check them against the spec's sketch of the section.
- [ ] **Step 4: Commit** `Ending: mission, beam and list section`.

---

### Task 7: The poem screen

**Files:**
- Create: `client/PoemScreen.java`
- Modify: `net/Payloads.java`, `net/Sync.java`, `Homecoming.java`, `HomeLectern.java`, `EywCommand.java`, `client/EywClient.java`, `en_us.json`
- Test: `EywClientTest.java` (screenshots), `HomecomingGameTest.java`

**Interfaces — produces:**
```java
// Payloads
public record OpenPoem(boolean preview, int stage, List<String> signatures) implements CustomPacketPayload {}   // S2C; signatures pre-formatted
public record SignPoem(boolean open, String name) implements CustomPacketPayload {}                           // C2S
```

Behaviour:
- Using the lectern (`UseBlockCallback`, `HomeLectern.is`): a player with the mod gets `OpenPoem(false, stage, …)` and the vanilla lectern screen does not open; a player without the mod gets the vanilla lectern screen with the book from Task 4.
- `SignPoem` on the server calls `Homecoming.sign(player, open, name)`; a refusal is sent back as a system message.
- `/eyw poem` (`LEVEL_GAMEMASTERS`) sends `OpenPoem(true, CALLED, [])`. In a preview the screen never sends `SignPoem`.
- `PoemScreen`, text from the language keys of Task 4 via `Component.translatable`:
  1. The world dims to near black over one second.
  2. Lines scroll up from the bottom, centred, at 0.5 pixels per tick; holding Space scrolls four times as fast. Stage `KEPT` uses the "again" lines in place of the opening. Stage `OPENED` shows the "opened" lines and signatures and then closes on any key.
  3. When the last line reaches the upper third the scroll stops and the two choice lines fade in, centred, plain text with no button background. The line under the pointer is white, the other grey; Up/Down and Enter also work.
  4. After a choice: a single text field, centred, prefilled with the player's name, 32 characters at most, with the hint `eyw.poem.sign` ("Sign your name") above it. Enter confirms.
  5. `SignPoem` is sent (not in preview), then the "kept" or "opened" lines scroll, and the screen closes itself two seconds after the last line.
  6. Escape before step 5 closes the screen with nothing sent.
- `isPauseScreen()` is false, so the ring can be watched when the screen closes; the opened verse is short for that reason.

- [ ] **Step 1: Write the failing server test** `aPreviewSignsNothing` is client-only and cannot be server-tested; instead test `signPayloadGoesThroughTheSameChecks`: invoke the `SignPoem` handler for a mock player 20 blocks from the lectern after a call; assert stage still `CALLED`.
- [ ] **Step 2: Extend the client game test**: `/eyw poem`, screenshots `poem-scroll` (mid-scroll), `poem-choice` (the two lines), `poem-sign` (the name field).
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run `./gradlew build` and `./gradlew runClientGameTest`**; check the three screenshots: no button backgrounds, no title bar, text centred, legible at GUI scale 2 and 4.
- [ ] **Step 5: Commit** `Ending: the poem screen`.

---

### Task 8: Documents and hand-over

**Files:**
- Modify: `CHANGELOG.md`, `CLAUDE.md`, `README.md` if it lists commands or features, `docs/launch/` listing copy only if it enumerates features

- [ ] **Step 1:** `CHANGELOG.md` under 0.1.0: the ending in three plain lines (the call, the choice, the testing commands).
- [ ] **Step 2:** `CLAUDE.md`: a "How it works" paragraph for `Homecoming`/`HomeLectern`/the open snapshot; the five commands in the commands table; under "Things that are easy to get wrong": "`Runtime.snapshot() != null` no longer means the mod is shaping the world; use `Runtime.limiting()`."
- [ ] **Step 3:** `./gradlew build` — expected: all tests pass.
- [ ] **Step 4:** Commit `Ending: notes and changelog`, push to `main`.
- [ ] **Step 5:** `python scripts/deploy.py`; report the build stamp. If it refuses because the game is open, say so and stop.
- [ ] **Step 6:** Tell the owner how to try it: new world, `/eyw finish`, follow the beam, use the lectern; `/eyw poem` to reread; `/eyw home reset` to go again; a copy of the save before choosing "Let the edge go".
