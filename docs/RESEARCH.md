# Research (2026-11-22)

Sources were read on 2026-11-22. Re-verify anything older than a few months before relying on it.

## OneClient (Polyfrost)

- **Distribution:** a Fabric modpack on Modrinth (`oneclient-modpack`, GPL-3.0-only), updated
  daily (v2.0.572 on 2026-11-22), for Minecraft **1.21.1, 1.21.10, 1.21.11, 26.1.2, 26.2, 26.3**.
  It is a launcher plus pack, not a separate loader: everything is ordinary Fabric.
- **1.21.11 pack contents (144 files):** Fabric Loader 0.20.1, Fabric API 0.141.6, Fabric Language
  Kotlin, **OneConfig 1.9.1**, **PolyCompose 3.0.3** (Compose UI for screens/overlays), Polyfrost's
  Poly* mods, Sodium 0.8.14, Sodium Extra, Iris 1.10.8, ImmediatelyFast, Lithium, ModernFix,
  EntityCulling, **Simple Voice Chat 2.6.24**, Mod Menu, YACL, Cloth Config, and others. No replay
  mod is bundled.
- **OneClient mod** (`Polyfrost/OneClient`, GPL-3.0): replaces the title screen with the OneClient
  menu. README lists Minecraft 26.3 only. Requires OneConfig and Fabric Language Kotlin. Built with
  Stonecutter multi-version.
- **OneConfig** (`Polyfrost/OneConfig`, LGPL-3.0 + "Additional Terms Applicable to OneConfig"):
  supported on 1.21.1–26.3 Fabric and 1.8.9 Ornithe. Modules: `config`, `config-impl`, `hud`,
  `notifications`, `ui`, `events`, `utils`, `internal`. Maven: `https://repo.polyfrost.org/releases`,
  artifacts `org.polyfrost.oneconfig:<mc>-fabric:<ver>` and `org.polyfrost.oneconfig:<module>:<ver>`
  (1.9.1 published). Config API: subclass `org.polyfrost.oneconfig.api.config.v1.Config` with
  annotated fields (`@Switch`, ...). Right Shift opens the OneConfig screen.
- **Extension points for us:** OneConfig config page, keybinds page, notifications, HUD editor;
  OneClient main menu (no public API for adding entries found; would need a mixin or a PR to
  Polyfrost). Conclusion: integrate as an **optional** OneConfig adapter; standalone Fabric
  remains the base.
- **Licensing note:** linking to OneConfig is fine for a GPL mod. Read the Additional Terms before
  shipping the integration.

## Tooling decisions informed by research

- Fabric Loom 1.17.21 (newest running on Java 21; 1.18+ needs Java 25), Gradle 9.5.1.
- Mojang mappings for 1.21.11; 26.x is unobfuscated with Mojang names, so porting is mostly API
  changes, not renames.
- Fabric client gametest API runs a real client headlessly under Xvfb: used for end-to-end tests.
- FFmpeg: system binary first; downloading it on first export is a later option.
  Encoders on Linux: libx264/libx265/SVT-AV1 software; NVENC (NVIDIA), VAAPI (AMD/Intel), QSV.
