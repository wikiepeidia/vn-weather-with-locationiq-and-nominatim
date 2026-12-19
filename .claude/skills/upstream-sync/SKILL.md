---
name: upstream-sync
description: Use when merging or reviewing upstream breezy-weather, when the owner asks what upstream changed, or when checking whether upstream has a better algorithm, bug fix or translation than the fork. Protects the fork's features while still taking upstream's fixes.
---

# Upstream sync: take upstream's fixes, never lose the fork's features

The owner wants both: keep every fork feature (see `AGENTS.md`) and keep receiving upstream's work. Never silently drop either. Applies to every agent (Claude, Gemini, Codex, others).

## Before a merge

1. Ensure the `upstream` remote exists (`git remote get-url upstream || git remote add upstream https://github.com/breezy-weather/breezy-weather.git`), then run `git fetch upstream` and `git log --oneline --first-parent HEAD..upstream/main`. Read the subjects. For each commit (including merge commits) that touches a file the fork owns (`git diff --name-only HEAD...upstream/main` against the fork's files), run `git show -m --first-parent <hash>` and decide whether it is a bug fix, a rewrite or a new feature.
2. List the fork-owned files and symbols you must still find after the merge: Nominatim/LocationIQ ward lookup and the `nominatim` default in `SourceManager`, the watchdog, `SkyWidgetIMP` and its layouts, `applicationId`/brand, `app/src/res_fork/` (including `values-vi`), the OpenWeather condition-ID text mapping.

## Resolving a conflict

Decide per case and tell the owner what you chose:

| Situation | Do |
| --- | --- |
| Upstream fixed the same bug the fork patched | Take upstream's fix, then re-apply only what the fork still needs on top |
| Upstream rewrote the area the fork's feature lives in | Remake the fork feature against the new code. Do not revert upstream's rewrite and do not drop the feature |
| Upstream change is unrelated to the fork | Take upstream as is |
| Upstream and the fork disagree on behaviour (defaults, UI, sources) | Keep the fork's behaviour, mention it in the PR |

Fork changes go in separate files or overlays where possible (`res_fork`, `src_nonfreenet` patches kept small) so merges stay clean.

## After a merge

1. Check every item from step 2 still exists. A green test run is not proof: a forced dependency once crashed the app on launch with all tests passing.
2. Run the tests of both flavors, build one flavor at a time, then launch on the emulator (`android-emulator` skill).
3. Translation overlay: if upstream now has a Vietnamese string that matches or beats an entry in `app/src/res_fork/values-vi/strings.xml`, delete the overlay entry. `VietnameseTranslationIntegrityTest` must still pass.

## Keep watching upstream (do this every session that touches sources, widgets or merges)

- Ensure the `upstream` remote is configured (`git remote get-url upstream || git remote add upstream https://github.com/breezy-weather/breezy-weather.git`), then run `git fetch upstream` and skim `git log --oneline --first-parent HEAD..upstream/main`.
- Look for: better algorithms (`CommonConverter`, weather/forecast parsing, refresh and caching logic), bug fixes in files the fork also edits, new or changed weather sources, new Open-Meteo models, performance work, and translation fixes.
- If something looks worth having, **ask the owner before applying it**, in three options: apply upstream's version as is, re-implement it (DIY) to fit the fork, or skip. Give one line on what it does and what it risks. Never apply behaviour changes on your own.
- If upstream fixed a bug the fork still has, say so and propose the fix.

## Report

End with a short list: what upstream changed that matters, what you took, what you remade, what you left out and why, and what still needs the owner's decision.
