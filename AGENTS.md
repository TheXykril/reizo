# AGENTS.md

Universal instructions for every contributor, human or automated. Read this file, then [docs/AGENT_PROTOCOL.md](docs/AGENT_PROTOCOL.md) and
[docs/HANDOFF.md](docs/HANDOFF.md), before changing anything. GitHub is the source of truth;
do not rely on chat history.

## Purpose

An independent, open-source Minecraft recording, replay and video editing mod (Fabric) built for
OneClient, with OneClient/OneConfig integration. Details:
[docs/PROJECT.md](docs/PROJECT.md).

## Hard constraints

1. **The repository is public** (owner's decision, 2026-11-22). Never publish releases, and never
   change visibility, without the owner's approval. Never commit secrets: anything pushed is public.
2. **Original code only.** Never copy, translate or closely port code, assets or file formats from
   other replay or recording mods or clients. Their public behavior may inform the design; their
   source text may not. See [ADR 0005](docs/DECISIONS/0005-clean-room-policy.md).
3. **License is GPL-3.0-or-later.** Any third-party code must be GPL-3.0-compatible and recorded
   in `docs/DECISIONS/` before it is added.
4. **No claims of official support** by Polyfrost, OneClient or Mojang.
5. **Never mark a feature verified** without an executed automated test or a documented manual
   check (docs/FEATURES.md). Visual behavior that only a human can judge stays "untested" until
   someone looks at it.
6. **No placeholder implementations** to make the repo look complete. Unimplemented features are
   absent and listed as planned.
7. **No secrets** in the repository.

## Repository structure

```
core/      Minecraft-independent engine (pure Java 21, Gson only). Format, recording, storage.
fabric/    Fabric client mod for Minecraft 1.21.11 (Mojang mappings). Thin adapter over core.
  src/main/       mod code, mixins, resources
  src/gametest/   in-game end-to-end tests (Fabric client gametest API)
docs/      Project documentation, ADRs, handoff
.github/   CI workflows, issue and PR templates
```

Architecture: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). File format:
[docs/FORMAT.md](docs/FORMAT.md).

## Architecture rules

- `core` must never import Minecraft, Fabric, Netty or OneConfig classes. If logic can be written
  without them, it belongs in `core` with unit tests.
- `fabric` code adapts the game to `core`: mixins, events, rendering, UI. Keep it thin.
- Mixins capture data and call one static bridge (e.g. `PacketTap`); no logic in mixins.
- Game threads never do disk I/O during recording; the writer thread owns files.
- Recording must never crash or disconnect the game: catch, log once, continue.
- Changing the on-disk format requires updating docs/FORMAT.md, bumping the version constant, and
  keeping old files readable or documenting why not.
- Architectural changes (new module, new dependency, format change, threading model change) need
  an ADR in `docs/DECISIONS/` that the owner approves before it is shipped to `main`.

## Coding standards

- Java 21. Formatting by google-java-format via Spotless (`./gradlew spotlessApply`). Every source
  file starts with the GPL SPDX header (Spotless adds it).
- `core` compiles with `-Xlint:all -Werror`.
- Prefer immutability, explicit lifecycle (`start`/`stop`/`close`), and dependency injection over
  globals. Inject clocks for anything time-based so it can be tested.
- Validate untrusted input (files on disk are untrusted): bounded allocations, clear exceptions.
- Comments explain *why*; Javadoc on public types.

## Build and test commands

```sh
./gradlew build                          # everything CI runs except gametests
./gradlew :core:test                     # fast unit tests
./gradlew spotlessApply                  # fix formatting
xvfb-run -a ./gradlew :fabric:1.21.11:runClientGameTest   # real Minecraft client tests (needs a display or Xvfb)
./gradlew :fabric:1.21.11:runClient              # manual testing
```

## Git workflow

- No pull requests. Development happens in the owner's private repository; the public repository
  only receives finished changes. Work goes on a plain branch (`feat/<topic>`, `fix/<topic>`,
  `docs/<topic>`, `chore/<topic>`, `test/<topic>`); CI builds and unit-tests every push to it.
- When the branch is done and its build is green, ship it: run the **Ship** workflow
  (`.github/workflows/ship.yml`) in the private repository with the branch name and a commit title
  (optional body). It squashes the branch into one commit by the owner, runs the in-game tests in
  the public repository, then puts the change on `main` in both and deletes the branch. Never push
  to `main` directly.
- [Conventional Commits](https://www.conventionalcommits.org/) are welcome on work branches; the
  shipped commit title is a short plain sentence, like the existing history.
- Commits are made as the owner: set `git config user.name "Xykril"` and
  `git config user.email "48257623+TheXykril@users.noreply.github.com"` in every clone. Commit
  messages carry no co-author or session trailers and no tool or assistant names. Tool-specific
  instruction files are never committed.
- Never force-push shared branches; never rewrite `main`; never discard another agent's work.
- Semantic versioning; record user-visible changes under "Unreleased" in CHANGELOG.md.

## Documentation and handoff requirements

Before ending a session: update docs/HANDOFF.md (all 12 sections), docs/FEATURES.md status, and
CHANGELOG.md; commit and push. Full checklist: [docs/AGENT_PROTOCOL.md](docs/AGENT_PROTOCOL.md).

## Current constraints

- Single target: Minecraft 1.21.11 Fabric. Multi-version support comes later (ADR 0002).
- Playback does not exist yet, so recordings can only be verified by decoding, not by watching.
- OneConfig integration is planned, not implemented. The mod must keep working without OneConfig.

## Working notes

- Verify [docs/HANDOFF.md](docs/HANDOFF.md) against `git log` and the source before trusting it.
- Use the Minecraft sources Loom generates (`./gradlew :fabric:<version>:genSourcesWithVineflower`)
  to check class, method and field names before writing mixins, for every version the code builds
  for. Names are Mojang mappings (26.x is unobfuscated).
- Gradle needs JDK 25. On machines without a display, run in-game tests per version with
  `xvfb-run -a ./gradlew :fabric:1.21.11:runClientGameTest` (and `:fabric:1.21.10:`, `:fabric:26.1.2:`,
  `:fabric:26.2:`, `:fabric:26.3:`).
- When unsure whether something is an architectural change, treat it as one: write an ADR and get
  the owner's approval before shipping.
