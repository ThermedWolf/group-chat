# Changelog

All notable changes to GroupChat will be documented in this file.

This project follows [Semantic Versioning](https://semver.org/). The initial public release (1.0) was published to Modrinth before this repository existed. The commits below constitute everything that shipped after that baseline.

---

## [2.1.1] - 2026-12-16

Platform retarget to Minecraft 26.4 on both Paper and Fabric — no functional changes.

> **Minecraft target:** 26.4 · **JDK:** 26 · **Fabric Loom:** 1.20.2 / Loader 0.20.1 / Fabric API 0.169.4+26.4 · **Paper API:** 26.4.build.70-alpha

### Changed

- **Platform upgrade** to **Minecraft 26.4** on both Paper and Fabric (was 26.3). The supported range covers 26.4 and 26.4.1: the jar is compiled against stable 26.4, because 26.4.1 existed only as a release candidate at build time and is not on Mojang's Maven yet. `fabric.mod.json` declares `"minecraft": ">=26.4"`, which Fabric's version matching extends to 26.4.1, and Paper's `plugin.yml` declares `api-version: "26.4"`, which Paper accepts on a 26.4.1 server. Once 26.4.1 ships stable, the follow-up is to bump the compile target and verify against it.
- **Toolchain bumps**: Fabric Loom `1.18.2` → `1.20.2`, Fabric Loader `0.19.5` → `0.20.1`, Fabric API `0.160.6+26.3` → `0.169.4+26.4`, `paper-api` `26.3.build.8-alpha` → `26.4.build.70-alpha`. Loom 1.20.2 requires Gradle ≥ 9.9.0, so the Gradle wrapper and `mise.toml` both moved `9.7.0` → `9.9.4`. The declared `fabricloader` minimum rose to `>=0.20.1` along with the loader bump.
- **Version** `2.1.0` → `2.1.1`; both jars now report 2.1.1 in their metadata.

### Fixed

- **Fabric build against 26.4**: `net.minecraft.commands.SharedSuggestionProvider` no longer exists — its static `suggest(...)` helpers moved to `net.minecraft.commands.suggestions.SuggestionContext`. Updated the 3 call sites in `fabric/GroupChatCommands.java`, verified against the actual 26.4 jar.

### Technical notes

- Verified: `./gradlew clean build` on JDK 26 is BUILD SUCCESSFUL, with the core test suite 14/14 green. Post-build jar metadata checked: `groupchat-fabric-2.1.1.jar` reports version 2.1.1, `minecraft >=26.4`, `fabricloader >=0.20.1`; `groupchat-paper-2.1.1.jar` reports version 2.1.1, `api-version 26.4`.
- No other source changes were needed for 26.4 — `core/` and `paper/` compiled unchanged against the new target.
- Still pending: a runtime smoke-test on a live 26.4/26.4.1 server, so everything above is compile-level verification only.

---

## [2.1.0] - 2026-10-23

### Added

- **Server-wide announcements** (`/announce [highlight] <message>`):
  - Delivered live to every online player; queued in the mailbox of every known offline player (via `/unread` on next join).
  - `highlight` argument adds on-screen emphasis on top of the chat line: subtitle-style title + level-up sound on Paper, action-bar overlay on Fabric.
  - Admin-only: `groupchat.admin` (Paper, default op) / gamemaster permission level (Fabric). Console can send (scheduler-friendly). Feedback summarises live/queued/full-mailbox counts.
  - Recipient set: every player who has joined since install, tracked in new `known-players.json` (`KnownPlayerStore`). Chosen over per-platform offline-player enumeration (Paper's `getOfflinePlayers()` has no Fabric equivalent) so behaviour is identical on both platforms.
- **Automatic join messages** (`/joinmsg add|list|remove|clear|cooldown|preview`):
  - Admin-configured messages shown to each player on join (max 10 × 300 chars), stored in `joinmessages.json` (`JoinMessageStore`).
  - Per-player cooldown in minutes counts from the last actual show: `cooldown 30` → "joins 3× within 30 minutes, sees the message once". `0` = every join. "Last shown" state persisted (30-day retention); while no cooldown is set nothing is tracked, so enabling one later starts everyone fresh.
  - `preview` renders them as a joining player would see them, ignoring the cooldown.
  - Same permission model as `/announce`; every subcommand works from console.
- **Message styling** (`MarkdownFormat`, core): Markdown/MiniMessage-style subset → legacy `§` codes, identical on both platforms. `**bold**`, `*italic*`, `__underline__`, `~~strike~~`, `||spoiler||`, `` `code` ``, all 16 colour tags (`<red>…</red>`, …), style tags (`<bold>`, `<italic>`, `<underlined>`, `<strikethrough>`, `<obfuscated>`, `<reset>` + short forms) with proper nesting (close re-applies still-open codes). Raw `§` in input stripped first; legacy `&`-codes keep working. Applies to announcements + join messages.
- **Platform bridge additions** (`PlatformBridge`): `getOnlinePlayerUuids()` and `sendHighlight(UUID, String)` (Paper: Adventure `Title` + `Sound.ENTITY_PLAYER_LEVELUP`; Fabric: `sendOverlayMessage`).
- **Mailbox message types** (`PendingMessage`): new `type` field (`group`/`dm`/`announcement`) with legacy-JSON fallback based on `context`; `/unread` renders announcement entries with the `[Announce]` tag.
- **GUI: Server Tools** (admin-only entry in the `/groupgui` main menu, command-block icon):
  - **Announce** / **Announce (Highlighted)** — compose mode: the next chat message is sent as a server-wide announcement (plain or highlighted).
  - **Join Messages** menu — lists configured join messages (click to remove), **Add join message** via compose mode, and a **Cooldown** dial cycled with left/right-click through presets 0/15/30/60/120/360/720/1440/10080 minutes.
  - New `PlatformBridge.isAdmin(UUID)` drives visibility (Paper: `groupchat.admin`; Fabric: gamemaster level); click handlers re-check server-side so stale menus can't be used.
  - `ComposeSession` gained compose targets (`ANNOUNCE`, `ANNOUNCE_HIGHLIGHT`, `JOIN_MESSAGE`) alongside the existing group/DM ones; `PickerMenu.ClickHandler` now receives the vanilla click button (needed for the cooldown dial).
- **Umbrella commands** — `/gc`, plus aliases `/groupchat` and `/gchat`: every GroupChat command (`group`, `gmsg`, `gmoffline`, `dm`, `unread`, `groupgui`, `announce`, `joinmsg`) works as a subcommand, so autocomplete doubles as command discovery. Paper: a dispatch executor delegates to the existing executors (labels preserved so usage strings read `/gc announce ...`); Fabric: the registration was refactored into per-command builders registered both standalone and under `/gc`, with `/groupchat`/`/gchat` as Brigadier redirects (the same alias pattern vanilla uses for `/xp` → `/experience`). `/gc` with no arguments prints the command list.

### Fixed

- Highlight sound on Paper now plays only for the receiving player (entity-targeted `playSound`) instead of everyone within earshot.
- DRY: duplicated mailbox-line rendering in `viewAndClearUnread`/`viewUnreadPage` extracted to `formatMailboxLine`.
- Join message "last shown" state is no longer recorded while no cooldown is configured, so enabling a cooldown later starts everyone fresh.

### Technical notes

- New core files: `MarkdownFormat`, `KnownPlayerStore` (`known-players.json`), `JoinMessageStore` (`joinmessages.json`). New Paper files: `AnnounceCommand`, `JoinMsgCommand`. `saveAll()` includes the two new stores; both platforms deliver join messages via their existing join hooks (`JoinListener` / `ServerPlayConnectionEvents.JOIN`).
- 26.3 API notes for the new code: `CommandSourceStack.hasPermission(int)` was replaced by level-based permission sets (admin gate: `permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS))`, equal to the old level 2); the pre-26.3 `Player.displayClientMessage(Component, boolean)` is now `sendOverlayMessage(Component)`; Paper titles use Adventure `Title` (with `LegacyComponentSerializer` for `§` styling) rather than the deprecated `sendTitle`.
- Verified: full `./gradlew build` on JDK 26 (daemon pinned via `gradle/gradle-daemon-jvm.properties`, JDK provisioned via mise); `MarkdownFormat` parser test suite committed under `core/src/test` and green.

---

## [2.0.0] - 2026-09-17

Second public release — same Paper + Fabric dual-target, now hardened, with group history and toggle-chat.

> **Minecraft target:** 26.3 · **JDK:** 26 · **Fabric Loom:** 1.18.2 / Loader 0.19.5 / Fabric API 0.160.6+26.3 · **Paper API:** 26.3.build.8-alpha

### Added

- **Per-group message history (last 5)** — persisted in `history.json` per player per group (FIFO, oldest → newest with timestamps). View with flexible syntax (`b783312`, `24b397c`):
  - `/group history` / `/group <group> history [1-5]` / `/group history <group> [1-5]`
  - `/gmsg history [group] [1-5]` / `/gmsg <group> history [1-5]` (and `gm`/`gmoffline` aliases)
  - `/gm history`, `/gmoffline history` — same
  - Shorthand: if you are in exactly 1 group the group argument is optional (`inferSingleGroup`/`resolveGroupName`). `getGroupHistory` API added to `GroupChatService`; history is also written for every `sendGroupMessage*` call for **all** members (online and offline).
  - New core types: `GroupHistoryStore`, `GroupHistoryEntry`, `ToggleSession` (`core/src/main/java/.../core/`).
- **Toggle chat mode** — stay in a group's chat without prefixing every line (`24b397c`, `44a75a4`):
  - `/group toggle` / `/group <group> toggle`
  - `/gmsg toggle [group]` / `/gmsg <group> toggle` (and `gm`/`gmoffline` variants)
  - Once enabled, every normal chat line is routed to the toggled group until `/group toggle` again, `cancel` in chat, or disconnect/quit (cleared via `QuitListener` on Paper and `DISCONNECT` on Fabric, `clearToggleOnDisconnect`). `ToggleSession` is in-memory only.
  - Unified chat intercept (`ChatComposeListener` on Paper, `ServerMessageEvents.ALLOW_CHAT_MESSAGE` on Fabric) now handles both compose-mode and toggle-mode.
- **Interactive selection when in multiple groups** (`44a75a4`, `920956d`):
  - Running `/group toggle` or `/group history` (and `/gmsg toggle|history` etc.) without a group while in 2+ groups no longer fails — it enters a pending chat-selection: `You are part of multiple groups, type the name of one of the groups in chat to select it: <groups>`. Type the group name or `cancel`. Pending state is per-player, cleared on cancel/disconnect/explicit group choice. History variant preserves the requested count (e.g. `/group history 3` → pending → shows 3).
  - Re-running `/group toggle <group>` while already pending toggles directly.
- **Improved startup logging**:
  - Fabric (`b7ac626`): logs absolute data folder on start (`GroupChat data folder: <abs>`) and `Loaded <n> groups from <abs>/groups.json`; broadcasts data folder.
  - Paper (`e2c9d5e`): mirrors Fabric — `onEnable` now logs same via plugin logger (visible regardless of JUL level). Core adds `GroupManager.getGroupsFile()` and `GroupChatService.getTotalGroupCount()`/`getGroupsFile()`.

### Fixed

- **Fabric persistence after restart** (`b7ac626`): `server.getServerDirectory()/groupchat` resolved to a relative/ephemeral CWD on some launchers, so saves appeared lost after stop/rejoin. Switched canonical location to `FabricLoader.getInstance().getGameDir()/groupchat`, with migration from legacy `/world/config` paths. Logs absolute paths on load/save. Paper was unaffected (`plugins/GroupChat` was already absolute). (`GroupManager`, `GroupChatMod`)
- **Paper parity logging** (`e2c9d5e`): `GroupChatPlugin` now reports data folder + loaded count like Fabric.

### Security & Hardening

Full audit from `4e4b774` — 10 findings fixed:

- **Atomic persistence & corrupt-data resilience** (`GroupManager`, `MessageStore`): write via `tmp` + `ATOMIC_MOVE`, backup corrupt JSON (`.corrupt.<ts>`), validate entries on load (name regex `^[A-Za-z0-9_]{2,24}$`, case-insensitive, `owner in members`, entry validation), use `Logger` instead of `printStackTrace`.
- **Mailbox DoS protection** (`MessageStore`, `ChatFormat`): hard caps **500 chars** per message / **200 messages** per player (newest beyond cap rejected), strip `§` formatting codes, prune expired (>30 days) and oversized entries on load.
- **`/unread` pagination** (`paper/UnreadCommand`, `fabric/GroupChatCommands`): `/unread [page|clear]` — paginated view + explicit `clear` (Paper + Fabric).
- **Access control** (`GroupCommand`, `GroupChatCommands`, `PaperPlatformBridge`): `/group members` now requires membership, `invite` deduped (`already invited` check), **permission nodes** `groupchat.use` (default `true`) with `hasPermission` gates on all Paper commands (`DmCommand`, `PmCommand`, `GmOfflineCommand`, `GmsgCommand`, `GroupCommand`, `GroupGuiCommand`, `UnreadCommand`), `groupchat.admin` (default `op`, reserved).
- **Sync-blocking mitigation** (`PaperPlatformBridge`): `ConcurrentHashMap` cache for `name ↔ UUID` to avoid repeated `Bukkit.getOfflinePlayer` hits.
- **Reproducible builds** (`paper/build.gradle.kts`): pin `paper-api` to `26.3.build.8-alpha`.
- **Audit logging & ownership**: log `create/delete/invite/accept/decline/leave/kick` and owner transfer on leave; notify new owner when previous owner leaves.

### Changed

- **Platform upgrade** (`b783312`): retargeted to **Minecraft 26.3** (Paper 26.3, Fabric 26.3), **JDK 26**, Loom `1.18.2`; mappings now use Mojang official names (no Yarn), `modImplementation` → `implementation`, `pluginManagement` with `https://maven.fabricmc.net/`, `fabric.mod.json` entrypoint `"server"` for `DedicatedServerModInitializer`.
- **`plugin.yml` usages** updated for new `history`/`toggle` syntax and single-group shorthand (`/group <group> <history|toggle> [count]`, `/gmsg`/`gmoffline` toggle/history aliases).
- **Core lifecycle**: `GroupChatService.saveAll()` now includes `history`; `leave`/`kick`/`delete` clean up history and toggle state; `QuitListener` added.

### Technical notes

- Commits included in this release (oldest → newest):
  - `b783312` feat: upgrade to Minecraft 26.3
  - `4e4b774` security: harden GroupChat
  - `24b397c` feat: add per-group history (last 5) and toggle chat mode
  - `44a75a4` feat: interactive /group toggle selection when multiple groups
  - `b7ac626` fix(fabric): persist groups correctly after restart
  - `920956d` feat: interactive /group history selection when multiple groups
  - `e2c9d5e` feat(paper): log loaded groups count like fabric
- Build outputs: `paper/build/libs/groupchat-paper-2.0.0.jar`, `fabric/build/libs/groupchat-fabric-2.0.0.jar`
- No external runtime dependencies beyond Fabric API on Fabric; Gson remains `compileOnly` (provided by Paper/vanilla).

---

## [1.0.0] - Pre-repository

Initial Modrinth release. Repository was created afterwards — no git history for this version. Features at that point: group create/delete/invite/accept/decline/leave/kick/list/members, `gmsg`/`gmoffline`/`dm`/`pm`/`unread`, offline mailbox (`groups.json`/`messages.json`), `/groupgui` GUI, Paper + Fabric dual build.
