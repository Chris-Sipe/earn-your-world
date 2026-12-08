# Launch checklist

Everything here that could be done without an account or a public post is already done. The steps below need you.
Do them in order; the whole list is about an hour, most of it waiting on Modrinth review.

## 1. Play it (15 minutes)

1. Download `Earn-Your-World-0.1.0+26.3.mrpack` from the repo's Releases page.
2. Modrinth app: **Create new instance > From file**, pick the file, press Play.
3. Create a new survival world. You should spawn on one column in the void.
4. Punch the dirt, craft what you can, or run `/eyw add 30` with cheats on to watch the world grow.

If anything looks wrong, stop here and report it. Do not publish before this step.

## 2. Make the repo public

GitHub > Settings > General > Danger Zone > Change visibility. Modrinth and CurseForge both link to the source,
and an open repo is a large part of why people trust a new mod.

## 3. Create the listings

| Site | What to create | Copy to paste |
|---|---|---|
| Modrinth | Mod project "Earn Your World" (slug `earn-your-world`) | [modrinth.md](modrinth.md) |
| Modrinth | Datapack project "Earn Your World Lite" | [lite-datapack.md](lite-datapack.md) |
| CurseForge | Mod project, same name | [curseforge.md](curseforge.md) |
| Planet Minecraft | Data pack submission for the lite version | [lite-datapack.md](lite-datapack.md) |

The two Modrinth projects do not need pasting: create a personal access token (Modrinth > Settings > PATs, scopes
"Create projects" and "Write projects"), then run `$env:MODRINTH_TOKEN = "<token>"; python scripts/create_listing.py`.
It makes both as private drafts with icon, description and gallery, and prints the ids for step 4. Nothing is
visible to anyone until you press "Submit for review" on each project page.

Icon: `docs/icon-512.png`. Gallery: the four images in `docs/screenshots/` and `docs/growth.gif`.
New Modrinth and CurseForge projects go through a manual review before they are visible. Allow a few days.

## 4. Turn on automatic releases

1. Modrinth > Settings > Personal access tokens: create one with the scopes needed to create versions and edit projects.
2. CurseForge > My API Tokens: create one.
3. GitHub repo > Settings > Secrets and variables > Actions:
   - Secrets: `MODRINTH_TOKEN`, `CURSEFORGE_TOKEN`
   - Variables: `MODRINTH_ID`, `CURSEFORGE_ID`, `MODRINTH_LITE_ID` (the project ids shown on each project page)

After that, a release is: change `version` in `gradle.properties`, add a section to `CHANGELOG.md`, push a tag such as `v0.1.1`.
The workflow builds, tests, and uploads everywhere.

## 5. Money

- Modrinth pays creators a share of ad revenue from project page views and in-app downloads. Enrol under
  Dashboard > Revenue; it asks for tax details and a payout method.
- CurseForge pays points per download through its Author Rewards Program, redeemable for PayPal or gift cards.
  Enrol in the author portal.
- Realistic expectation: both pay per view or download, so a mod earns very little until a video or a popular
  modpack features it. Treat the money as a bonus; the larger upside is the audience.

## 6. Tell people

Drafts are in [outreach.md](outreach.md). Suggested order, one a day rather than all at once:

1. The note to Beppo. If he replies or pins a comment, that is worth more than everything else combined.
2. r/feedthebeast and r/fabricmc posts with the GIF.
3. Emails to challenge-video creators.
4. r/MinecraftCommands and r/datapacks for the lite datapack, and Planet Minecraft.

## Still worth doing before a big push

- A full survival run to the End, to catch anything the tests do not.
- A NeoForge build, for the players and modpacks that are not on Fabric.
