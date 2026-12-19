# Weather VN fork: what must survive

Hobby fork of Breezy Weather. Upstream is merged regularly, so keep the fork's changes few and separate. These rules apply to every AI agent (Claude, Gemini, Codex and others). `AGENTS.md`, `CLAUDE.md` and `GEMINI.md` are the same file: change all three together.

Must keep:

| Feature | Details |
| --- | --- |
| Vietnamese ward lookup (LocationIQ + Nominatim), default for new locations | `vn-geocoding` skill |
| Background update watchdog for Samsung and Xiaomi | `watchdog` skill |
| Sky widget, separate from upstream's Material You widgets | `sky-widget` skill |
| Own name and `applicationId`, no Breezy branding | `fork-maintenance` skill |
| Vietnamese text overlay (`app/src/res_fork/values-vi`) and OpenWeather condition-ID text mapping | `upstream-sync` skill |

Skills are in `.claude/skills/<name>/SKILL.md`. Passing unit tests do not prove that the app starts: **launch the APK on the emulator (`android-emulator` skill) before giving it to the owner.**

## Upstream: take its fixes, never lose the fork's features

Read the `upstream-sync` skill before any merge, and whenever you touch sources, widgets or geocoding.

- Before merging, read `git log` of `upstream/main`. If upstream fixed a bug the fork also patched, prefer upstream's fix and re-apply only what the fork still needs. If upstream rewrote the area, remake the fork feature to fit the new code. Never drop a fork feature to resolve a conflict.
- Keep watching upstream. If a better algorithm, fix, source or translation appears, **ask the owner** whether to apply it as is, re-implement it (DIY) or skip. Never apply behaviour changes unasked.
- After a merge, check every feature in the table above still exists, run both flavors' tests and launch the app on the emulator.
