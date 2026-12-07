# 0005 — Clean-room policy

Status: Accepted by the owner (2026-11-22)

## Context
Reizo is GPL-3.0-or-later and public. Other replay and recording mods and clients are proprietary
or under licenses the owner does not want mixed in.

## Decision
- Allowed: public documentation, feature lists, observed behavior and high-level design ideas
  (e.g. "snapshot the world at recording start").
- Not allowed: copying, translating or line-by-line porting source code from other replay or
  recording mods or clients, copying their assets, shaders or localization text, or using file
  formats derived from their code.
- Third-party code is used only when it is GPL-3.0-compatible and recorded in an ADR.
- Implementation is written without another project's source open.

## Consequences
+ No licensing risk to the GPL release.
− Some problems take longer to solve than copying would.
