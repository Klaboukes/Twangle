# Twangle's away rules

Read by the owner's global `/away` skill (in their personal skills folder) on top of its general
rules: never ask, take the recommended choice, keep it easy to undo, log it, report at the end. This
file holds only what is special to Twangle; where the two disagree, this file wins.

## Where the task runs
- Work in a worktree of your own (CLAUDE.md, *One worktree per session that changes files*), except
  for the full check and a release: they run in the main folder, which belongs to them (a full check
  run from a worktree writes its record there, where `scripts/release.sh` never reads it).
- The [full check](skills/full-check/SKILL.md) already works this way; when the task is the full
  check, just run that skill, in the main folder.
- Merging: the owner's policy is unchanged, merge each PR once the local checks pass. Nothing reaches
  players until the owner makes a release, so a choice they later reject is a revert, not a problem.
- Long tasks: run each increment in a sub-agent, as `/roadmap-step <N>` does.

## Choices
- Pick the way CLAUDE.md, the architecture docs and the owner's memories point (calm, plain,
  consistent; useful over advanced).
- Easiest to undo includes: behind the tool's switch (`ToolSwitches`).
- Mock-ups: the owner's rule is mock up first for big visual choices. Don't open Firefox for the
  page while they're away; that waits for the report.
- "Stuck" here often means the owner's guitar, ears or hands, a device that isn't connected, or a
  Play step.

## The phone and the room
UI tests and phone checks are fine (`/ui-test`; keep the phone cool), and so is sound from the PC or
the phone: the `:core:audio` tests, test tones, strum checks through the speaker,
`scripts/strum-check.sh` (owner, 2026-11-10: they start away runs where the sound disturbs nobody).
Each sound stays short and stops by itself, never a loop, as by day.

## Still waits for the owner
On top of the general list: anything that reaches Google Play
(`scripts/release.sh upload|promote|rollout|halt|listing`) and publishing the website
(`scripts/publish-website.sh`; its `--dry-run` needs no yes). Get it ready and put the one command in
the report.

Needs no yes: updating and publishing the privacy policy (`scripts/publish-privacy.sh` after it
landed on `main`); just report it.
