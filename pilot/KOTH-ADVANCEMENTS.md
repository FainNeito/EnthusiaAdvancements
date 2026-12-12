# KOTH display and held Crown cue

This is a presentation change to the **pilot** renderer. It does not replace the
provider, open a quest, issue an item, grant a cosmetic, or authorize a release.

* Extend the **existing white-banner Enthusia tab** only. Its owner, LumaGuilds,
  supplies `lumaguilds_mastery:root`, the banner or installed item model, the
  Guild Mastery shield (`guilds_root`), and every original branch. No layout
  change to the orange-logo `enthusia` tab, vanilla, or seasonal tabs.
* The additive `registerKothBranch` API projects only the EnthusiaKOTH owner's
  logical `ekoth` keys. UAA requires parent and child to share a physical
  namespace, so only the newly projected cards use
  `lumaguilds_mastery:koth/<key>`. The website, KOTH records and calls keep
  the original logical identities; evidence comes from the game provider,
  never from copying a legacy projection. No preexisting key or grant changes.
* The existing layout ends at y=32.5 in the 3.0.43 catalogue. The host's
  actual last row plus 1.5 sets the new section's first row; each child of
  the main spine extends from x=2. The first row is the independently gated
  server firsts. The next row contains just First Ascent, Contender and Warzone
  Veteran. One card per tier names the qualifying goals, the title and its
  three effects. Each connects directly to the spine, with no redundant child
  challenges, gateway grant or surrogate root. The first row collapses when
  no honors are visible. With all six active this is the original 61 plus 6.
* LumaGuilds controls its own progress exclusively. KOTH may show the tree
  to a solo player, but never grants either the root or a Guilds card.
  Separate owner maps block cross-writes, including prefixed keys.
  Removing KOTH restores the original tab, removing the host detaches both,
  and the next successful bind reattaches without making another tab. A
  missing or incompatible renderer/host means no KOTH overlay, not a fallback.
  ProjectionService retains the pilot.7 constructors and methods.
* The `ekoth:honors/` firsts use **one** criterion each; the renderer retains
  that behavior for previous `ekoth:cosmetics/` clients. The compact producer
  sends no such cosmetic child nodes. A full 1000 is required: an incomplete
  value does not fill the card. Milestones, archived tiers and other namespaces
  keep the 100-criterion scale. No data conversion or reset is required.
* EnthusiaKOTH remains the authority. The ordinary projection stays silent on
  join, restart, reconciliation and per-player progress updates. Shared UAA teams
  are still ineligible for personal projections.
* **Crown of Sorrow is not released.** KOTH's source gate is closed. The retained
  storage key is `ekoth:sovereign_crown`; there is no node at this release and
  no production code in KOTH which calls the celebration for it.
* The renderer is ready for an eventual **durably issued** award. The owning
  EnthusiaKOTH plugin must first project an incomplete node to a loaded individual
  player. Only a new live award may then project 1000 followed by a same-tick
  `celebrate(owner, "ekoth", player, "sovereign_crown", false)`. Never use that
  call for first sync, a held match, queue acceptance, a submission receipt,
  retry, recovery or historical import. The renderer has no access to custody
  evidence; a future provider change requires separate review and proof.
* The existing **The Last Watch** event and OGG are reused, not copied. The
  tree frame stays CHALLENGE; a TASK toast suppresses the stock challenge
  fanfare. The exact sound is private to the recipient, MASTER 1.0 / 1.0.
  Offline, no acknowledged pack, or detected Floodgate player: no replacement
  audio. A successful client pack status alone does not prove which assets
  were included, so the pack guard below is mandatory for a future release.

## Verification before any Crown activation

1. Build and test the pilot with JDK 25: `mvn clean package`. Test a delayed,
   failed and duplicate projection, historical first sync and a new session.
2. Run `pwsh -File scripts/verify-last-watch-pack.ps1 -Pack <generated-player.zip>`
   against the exact ZIP the player downloads. The script does not extract or
   modify files. It resolves the potentially hashed sound file and verifies
   the event, mix settings and byte identity. An input overlay is not the final
   ZIP. Keep the `enthusia_last_watch` namespace when archiving holiday assets;
   retest after every repackage. Missing or different assets block activation.
3. On an isolated server only, open the native advancement screen as an ordinary
   player, check the white-banner root and old nodes before and after binding,
   then scroll below The First Month to verify the KOTH firsts and collections.
   Check a guild member and a solo observer across rejoin and restart. Confirm
   absent Crown and disabled rewards, no new root, and all other tabs unchanged.
   A separate direct audition of the sound asset is not
   an issued-Crown test. Do not invent a completion to satisfy this check.
4. Only after a separately authorized, durable issuance path exists, verify
   exactly one recipient-only sound for a legitimate live award, none for a
   second player or after relog/restart, and no simultaneous challenge fanfare.
