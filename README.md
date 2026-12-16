# GroupChat

Group chat + offline mailbox for Minecraft servers, built for **both Paper and Fabric**.

## Why two separate outputs instead of one jar

Paper and Fabric aren't really compatible at the "single artifact" level — Paper
plugins run entirely server-side against the Bukkit API and get loaded via
`plugin.yml`; Fabric mods use a completely different classloader, mapping
system, and command framework (Brigadier), and get loaded via
`fabric.mod.json`. There's no single `.jar` that satisfies both loaders.

So this project uses the standard multi-loader pattern instead:

```
groupchat/
├── core/     platform-agnostic logic: groups, mailbox, JSON persistence
├── paper/    thin adapter -> Bukkit/Paper commands & events
└── fabric/   thin adapter -> Brigadier commands & Fabric API events
```

`core` has zero Minecraft dependencies — just plain Java + Gson — and contains
all the actual behavior (creating groups, invites, routing messages,
queuing offline mail). `paper` and `fabric` each implement a small
`PlatformBridge` interface (send a message, check if a player's online,
resolve a name to a UUID) and wire up their platform's commands to call into
`core.GroupChatService`. Add the logic once, get both builds.

Building `paper/` gives you a normal Paper plugin jar. Building `fabric/`
gives you a **server-side Fabric mod** jar (it doesn't touch anything
client-side, since chat routing is all server logic) — install it on a
Fabric server the same as any other mod.

## Commands (identical on both platforms)

| Command | Description |
|---|---|
| `/group create <name>` | Create a group, you become the owner |
| `/group delete <name>` | Delete a group you own |
| `/group invite <name> <player>` | Invite a player (must be a member yourself) |
| `/group accept <name>` / `/group decline <name>` | Respond to an invite |
| `/group leave <name>` | Leave a group |
| `/group list` | List groups you're in |
| `/group members <name>` | List a group's members |
| `/gmsg <group> <message>` | Message the whole group at once — only members see it |
| `/pm <player> <message>` | Private message; queued automatically if they're offline |
| `/unread` | View and clear your queued/offline messages |
| `/groupgui` | Open the graphical menu (see below) |
| `/announce [highlight] <message>` | Server-wide announcement (admins only) — see below |
| `/joinmsg <add\|list\|remove\|clear\|cooldown\|preview> [args]` | Manage automatic join messages (admins only) — see below |
| `/gc <command> [args]` | Umbrella command — *every* GroupChat command works as a `/gc` subcommand (`/groupchat` and `/gchat` are aliases), so autocomplete doubles as command discovery |

Offline members of a group, or an offline `/pm` target, get the message
stored in their mailbox. On join, they see:

```
[GroupChat] You have 3 unread messages. Type /unread to view them.
```

Data is stored as plain JSON files in the plugin/mod's data folder
(`plugins/GroupChat/` on Paper, `<gameDir>/groupchat/` on Fabric):
`groups.json`, `messages.json` (mailbox), `history.json`, and since 2.1.0
`known-players.json` (announcement recipients) and `joinmessages.json`.

## Server-wide announcements (`/announce`, admins only)

```
/announce <message>           # styled [Announce] line in chat
/announce highlight <message> # also shows as a screen title/overlay + sound
```

Requires `groupchat.admin` on Paper (default: op) or gamemaster permission
level on Fabric; works from console. Every player receives it:

- **Online players** get the chat line immediately — plus, with `highlight`,
  the message as an on-screen title (Paper: subtitle-style title + level-up
  sound; Fabric: action-bar overlay above the hotbar).
- **Offline players** get it queued in their mailbox and see it via `/unread`
  (or the join reminder) the next time they log in.

The recipient list is everyone the mod has ever seen join, tracked in
`known-players.json` (built automatically as players join, so a fresh install
picks players up the first time they connect after installing). This is why
there's no per-platform "all offline players" API: Paper has one, Fabric
doesn't, and this way both behave identically.

## Automatic join messages (`/joinmsg`, admins only)

Messages you configure here are shown to every player when they join:

```
/joinmsg add <message>        # add one (max 10, max 300 chars each)
/joinmsg list                 # numbered list + current cooldown
/joinmsg remove <id>          # remove by list number
/joinmsg clear                # remove all
/joinmsg cooldown <minutes>   # show at most once per window (0 = every join)
/joinmsg preview              # render them as a joining player would see them
```

The cooldown is per player and counts from the moment they actually last saw
the messages: with `cooldown 30`, someone who joins three times within 30
minutes only sees them the first time, and they show again on the first join
after the 30 minutes are up. Players who joined before the cooldown was
configured simply start fresh. Stored in `joinmessages.json` together with
the per-player "last shown" timestamps (30-day retention).

## Message styling (announcements & join messages)

Both features accept a small Markdown/MiniMessage-style subset, translated to
Minecraft's native chat codes, identical on Paper and Fabric:

| Input | Effect |
|---|---|
| `**text**` | Bold |
| `*text*` | Italic |
| `__text__` | Underline |
| `~~text~~` | Strikethrough |
| `||text||` | Spoiler (obfuscated/magic) |
| `` `text` `` | Gray "code" colour |
| `<red>text</red>` | Colour tags — all 16 (`red`, `gold`, `aqua`, `dark_gray`, `yellow`, `white`, …) |
| `<bold>`, `<italic>`, `<underlined>`, `<strikethrough>`, `<obfuscated>`, `<reset>` | Style tags (short forms `<b>`, `<i>`, `<u>`, `<s>` also work) |
| `&a`-style legacy codes | Still work as before |

Nesting works properly — closing an inner tag re-applies everything still
open, so `<red>Server event <bold>starts now</bold>, be there!</red>` renders
"starts now" bold but the rest stays red. Legacy `&`-codes can be mixed in.

## GUI (`/groupgui`)

Opens a chest-style menu with three options:

- **Create Group** — opens a virtual anvil GUI. Type a name in the rename
  field and click the output item to submit (this is the standard "free
  text input" trick for Minecraft GUIs, since no vanilla menu has a real
  text box outside anvils/books/signs).
- **My Groups** — lists groups you're in. Click one to message it, invite
  a player to it, leave it, or go back.
- **Message a Player** — lists online players. Click one to start a
  private message.

Admins also get a fourth entry, **Server Tools** (command block icon),
with:

- **Announce** / **Announce (Highlighted)** — arms compose mode; your next
  chat message goes out as a server-wide announcement (see
  [announcements](#server-wide-announcements-announce-admins-only)).
- **Join Messages** — lists the configured join messages (click one to
  remove it), an **Add join message** button (compose mode again), and a
  **Cooldown** dial: left-click steps the cooldown up, right-click steps it
  down, through the presets 0 / 15 / 30 / 60 / 120 / 360 / 720 / 1440 /
  10080 minutes.

Both "message this group" and "message this player" work the same way:
picking a target closes the GUI and arms compose mode, then whatever you
type in chat next gets sent as that message instead of posting publicly.
Type `cancel` to back out without sending anything. This exists because an
inventory click can't collect free-text input, so the GUI's job is picking
*who*, and chat is still how you type *what*.

Every GUI action has a matching chat command underneath — the GUI is a
convenience layer over the same `GroupChatService` calls, not a separate
system, so the two stay in sync automatically.

## Building — targeting Minecraft 26.4

Minecraft 26.1 was a big one for modders: the game shipped **unobfuscated**
for the first time, and Fabric dropped Yarn mappings entirely in favor of
Mojang's own official names. That changes both the build tooling and a lot
of class/method names compared to older Fabric mods:

- Fabric Loom's plugin id changed from `fabric-loom` to `net.fabricmc.fabric-loom`,
  there's no more `mappings(...)` dependency line, and `modImplementation`
  became plain `implementation`. `settings.gradle.kts` needs a
  `pluginManagement` block pointing at `https://maven.fabricmc.net/` so
  Gradle can resolve the Loom plugin itself (a separate lookup from regular
  dependencies).
- Minecraft 26.4 requires **JDK 26**.
- Class names changed to Mojang's own (`ServerPlayerEntity` → `ServerPlayer`,
  `ServerCommandSource` → `CommandSourceStack`, `Text` → `Component`,
  `CommandManager.literal/argument` → `Commands.literal/argument`, etc).
- `fabric.mod.json`'s entrypoint key has to match the interface your main
  class implements — `"server"` for `DedicatedServerModInitializer`, not
  `"main"` (which is for `ModInitializer`).

The `fabric/` module now builds cleanly against 26.4: confirmed working
versions are Loom `1.20.2`, Fabric Loader `0.20.1`, Fabric API
`0.169.4+26.4`. That Loom bump also raised the Gradle floor to ≥ 9.9.0, so
the wrapper (and `mise.toml`) now ship Gradle `9.9.4`. To be precise about
what is verified here: this is compile-level verification only — a green
`./gradlew clean build` on JDK 26 plus a look at the real 26.4 jar for the
renamed classes — nobody has run this on a live 26.4 server yet.
The trickier API pieces (`MinecraftServer#services().nameToIdCache()` for
offline player lookups, the `NameAndId` record, `AnvilMenu`/`ChestMenu`/
`Slot`/`DataComponents` for the GUI) were all confirmed by inspecting the
actual compiled classes from a 26.1.2 server jar rather than guessed, so
they should be reliable.

**Still unverified at runtime:** the GUI's "message this group/player"
flow captures your next chat message via Fabric API's
`ServerMessageEvents.ALLOW_CHAT_MESSAGE` (in `GroupChatMod.java`). That
event is Fabric API's own abstraction rather than vanilla Minecraft, so it
can't be confirmed by inspecting Minecraft jars — but it does now compile
against Fabric API `0.169.4+26.4`, which leaves it compile-verified and
merely unexercised: no live server has put a GUI compose-mode message
through it yet. If `fabric/` ever fails to compile after a future version
bump, this is still the first place to check. Everything it calls into
(`PlayerChatMessage#signedContent()`) remains confirmed.

You'll need **JDK 26** and Gradle installed — or just the included
`gradlew`/`gradlew.bat` wrapper, which ships Gradle `9.9.4`.

```bash
# from the project root
gradle build

# Paper plugin jar:
paper/build/libs/groupchat-paper-2.1.1.jar

# Fabric mod jar:
fabric/build/libs/groupchat-fabric-2.1.1.jar
```

**26.4 and 26.4.1:** the mod loads on both. `fabric.mod.json` declares
`"minecraft": ">=26.4"`, which Fabric's version matching extends to 26.4.1,
and Paper's `plugin.yml` declares `api-version: "26.4"`, which Paper accepts
on a 26.4.1 server. It is compiled against stable 26.4 only, because 26.4.1
existed purely as a release candidate at the time of writing and so isn't on
Mojang's Maven yet — 26.4.1 support therefore rests on the declared ranges
rather than on a compile pass. Once 26.4.1 goes stable, bump the compile
target (`minecraft(...)` in `fabric/build.gradle.kts`, the `paper-api` pin)
and build again to confirm.

If something in `fabric/` doesn't compile, it's almost always either a
version mismatch in `fabric/build.gradle.kts` (check current recommended
Loom/Loader/Fabric API versions at https://fabricmc.net/develop/) or the
`ServerMessageEvents` flagged above — the `core/` module never needs to
change, and `paper/` shouldn't either (Bukkit's public API is a stable
abstraction layer unaffected by Minecraft's internal mapping changes).

## Notes / possible follow-ups

- No permission-node gating yet (any player can use any command). Easy to
  add via Bukkit's `PluginManager` permissions / Fabric's permission API
  or LuBan/LuckPerms if you use one.
- Group names are case-insensitive, 2–24 chars, letters/numbers/underscore.
- No message history beyond the offline mailbox — read messages aren't kept.
- The Fabric player-picker GUI shows generic player-head icons rather than
  each player's actual skin (Paper's does show real skins, via
  `SkullMeta#setOwningPlayer`) — skipped to avoid guessing at the
  data-component API for skin textures. Names are still fully readable, so
  this is cosmetic only.
