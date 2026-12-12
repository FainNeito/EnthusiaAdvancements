# KOTH display and held Crown cue

This is a presentation change to the **pilot** renderer. It does not replace the
provider, open a quest, issue an item, grant a cosmetic, or authorize a release.

* Only the `ekoth` root is titled **King of the Hill**. It links the player to the
  existing `/koth` menu and `/koth claims`. All other roots retain their previous
  title, copy and owner checks. Existing pilot.7 method signatures are unchanged.
* The new `ekoth:honors/` and `ekoth:cosmetics/` branches use **one**
  criterion each. A full 1000 is required: an incomplete value does not
  fill the card. Existing challenge IDs, archived tiers and other namespaces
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
   player and check that inactive rewards and the Crown are absent and other
   tabs are unchanged. A separate direct audition of the sound asset is not
   an issued-Crown test. Do not invent a completion to satisfy this check.
4. Only after a separately authorized, durable issuance path exists, verify
   exactly one recipient-only sound for a legitimate live award, none for a
   second player or after relog/restart, and no simultaneous challenge fanfare.
