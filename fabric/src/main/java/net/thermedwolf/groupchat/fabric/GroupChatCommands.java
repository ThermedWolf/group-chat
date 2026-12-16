package net.thermedwolf.groupchat.fabric;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.thermedwolf.groupchat.core.ChatFormat;
import net.thermedwolf.groupchat.core.CommandResult;
import net.thermedwolf.groupchat.core.GroupChatService;
import net.thermedwolf.groupchat.core.JoinMessageStore;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.Function;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * All GroupChat command registration for Fabric. Every top-level command is
 * built by its own builder method so the same tree can be registered
 * standalone (/gmsg, /dm, ...) and as subcommands under the /gc umbrella
 * (also /groupchat, /gchat via Brigadier redirect - the same alias pattern
 * vanilla uses for /xp -> /experience), so typing "/gc " lists every
 * GroupChat command in autocomplete.
 *
 * <p>Confirmed working: compiled and ran on a real 26.1.2 server
 * (CommandSourceStack, Commands.literal/argument, Component,
 * sendSuccess/getPlayerOrException all correct as written), and
 * retargeted to 26.4 in 2.1.1. The tab-completion helpers below were
 * confirmed against the real 26.1.2 class file; as of 26.4 they live
 * on net.minecraft.commands.suggestions.SuggestionContext (the old
 * SharedSuggestionProvider was removed in 26.4).
 */
public class GroupChatCommands {

    private static final List<String> UMBRELLA_SUBCOMMANDS =
            List.of("group", "gmsg", "gmoffline", "dm", "unread", "groupgui", "announce", "joinmsg");

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Standalone commands - every documented syntax keeps working as-is.
        // Each call gets a fresh builder instance; Brigadier nodes may not be
        // shared between two parents.
        dispatcher.register(groupBuilder());
        dispatcher.register(groupMessageBuilder("gmsg", false));
        dispatcher.register(groupMessageBuilder("gm", false));
        dispatcher.register(groupMessageBuilder("gmoffline", true));
        dispatcher.register(dmBuilder());
        dispatcher.register(unreadBuilder());
        dispatcher.register(groupGuiBuilder());
        dispatcher.register(announceBuilder());
        dispatcher.register(joinMsgBuilder());

        // Umbrella: /gc <command> ... with /groupchat and /gchat as aliases.
        LiteralCommandNode<CommandSourceStack> gcNode = dispatcher.register(literal("gc")
                .executes(GroupChatCommands::printUmbrellaHelp)
                .then(groupBuilder())
                .then(groupMessageBuilder("gmsg", false))
                .then(groupMessageBuilder("gmoffline", true))
                .then(dmBuilder())
                .then(unreadBuilder())
                .then(groupGuiBuilder())
                .then(announceBuilder())
                .then(joinMsgBuilder()));
        dispatcher.register(literal("groupchat").executes(GroupChatCommands::printUmbrellaHelp).redirect(gcNode));
        dispatcher.register(literal("gchat").executes(GroupChatCommands::printUmbrellaHelp).redirect(gcNode));
    }

    private static int printUmbrellaHelp(CommandContext<CommandSourceStack> ctx) {
        String text = ChatFormat.color("&bGroupChat commands: &e"
                + String.join("&7, &e", UMBRELLA_SUBCOMMANDS));
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    // ---- /group ----

    private static LiteralArgumentBuilder<CommandSourceStack> groupBuilder() {
        return literal("group")
                .then(literal("create").then(argument("name", StringArgumentType.word())
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().createGroup(player(src).getUUID(),
                                        StringArgumentType.getString(ctx, "name"))))))
                // delete: supports both /group delete <name> and /group delete (infer) and /group <name> delete
                .then(literal("delete")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().deleteGroup(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name")))))
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().deleteGroup(player(src).getUUID(), null))))
                // invite: /group invite <name> <player> and shorthand /group invite <player>
                .then(literal("invite")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .then(argument("player", StringArgumentType.word())
                                        .suggests(GroupChatCommands::suggestOtherOnlinePlayers)
                                        .executes(ctx -> run(ctx.getSource(), src -> service().invite(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "player"))))))
                        .then(argument("player", StringArgumentType.word())
                                .suggests(GroupChatCommands::suggestOtherOnlinePlayers)
                                .executes(ctx -> run(ctx.getSource(), src -> service().invite(player(src).getUUID(),
                                        null, StringArgumentType.getString(ctx, "player"))))))
                .then(literal("accept")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestInvitedGroups(ctx, builder))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().acceptInvite(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name")))))
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().acceptInvite(player(src).getUUID(), null))))
                .then(literal("decline")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestInvitedGroups(ctx, builder))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().declineInvite(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name")))))
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().declineInvite(player(src).getUUID(), null))))
                .then(literal("leave")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().leaveGroup(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name")))))
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().leaveGroup(player(src).getUUID(), null))))
                .then(literal("kick")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .then(argument("player", StringArgumentType.word())
                                        .suggests(GroupChatCommands::suggestOtherOnlinePlayers)
                                        .executes(ctx -> run(ctx.getSource(), src -> service().kickMember(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name"),
                                                StringArgumentType.getString(ctx, "player"))))))
                        .then(argument("player", StringArgumentType.word())
                                .suggests(GroupChatCommands::suggestOtherOnlinePlayers)
                                .executes(ctx -> run(ctx.getSource(), src -> service().kickMember(player(src).getUUID(),
                                        null, StringArgumentType.getString(ctx, "player"))))))
                .then(literal("list").executes(ctx -> {
                    CommandSourceStack source = ctx.getSource();
                    String text = ChatFormat.color(service().listGroupsFormatted(player(source).getUUID()));
                    source.sendSuccess(() -> Component.literal(text), false);
                    return 1;
                }))
                .then(literal("members")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().members(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name")))))
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().members(player(src).getUUID(), null))))
                // history: /group history [count|group] [count]
                .then(literal("history")
                        .then(argument("count", IntegerArgumentType.integer(1, 5))
                                .executes(ctx -> {
                                    int count = IntegerArgumentType.getInteger(ctx, "count");
                                    CommandSourceStack source = ctx.getSource();
                                    for (String line : service().getGroupHistory(player(source).getUUID(), null, count)) {
                                        source.sendSuccess(() -> Component.literal(line), false);
                                    }
                                    return 1;
                                }))
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .then(argument("count", IntegerArgumentType.integer(1, 5))
                                        .executes(ctx -> {
                                            String name = StringArgumentType.getString(ctx, "name");
                                            // try treat name as count if numeric
                                            try {
                                                int maybeCount = Integer.parseInt(name);
                                                if (maybeCount >= 1 && maybeCount <= 5) {
                                                    int count = maybeCount;
                                                    CommandSourceStack source = ctx.getSource();
                                                    for (String line : service().getGroupHistory(player(source).getUUID(), null, count)) {
                                                        source.sendSuccess(() -> Component.literal(line), false);
                                                    }
                                                    return 1;
                                                }
                                            } catch (NumberFormatException ignore) {}
                                            int count = IntegerArgumentType.getInteger(ctx, "count");
                                            CommandSourceStack source = ctx.getSource();
                                            for (String line : service().getGroupHistory(player(source).getUUID(), name, count)) {
                                                source.sendSuccess(() -> Component.literal(line), false);
                                            }
                                            return 1;
                                        }))
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    try {
                                        int count = Integer.parseInt(name);
                                        if (count >= 1 && count <= 5) {
                                            CommandSourceStack source = ctx.getSource();
                                            for (String line : service().getGroupHistory(player(source).getUUID(), null, count)) {
                                                source.sendSuccess(() -> Component.literal(line), false);
                                            }
                                            return 1;
                                        }
                                    } catch (NumberFormatException ignore) {}
                                    CommandSourceStack source = ctx.getSource();
                                    for (String line : service().getGroupHistory(player(source).getUUID(), name, 5)) {
                                        source.sendSuccess(() -> Component.literal(line), false);
                                    }
                                    return 1;
                                }))
                        .executes(ctx -> {
                            CommandSourceStack source = ctx.getSource();
                            for (String line : service().getGroupHistory(player(source).getUUID(), null, 5)) {
                                source.sendSuccess(() -> Component.literal(line), false);
                            }
                            return 1;
                        }))
                // toggle: /group toggle [name]
                .then(literal("toggle")
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().toggleGroupChat(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "name")))))
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().toggleGroupChat(player(src).getUUID(), null))))
                // support "group-first" syntax via sub-nodes: /group <name> history|toggle
                // This is done by registering a generic word argument that branches if matches a group name
                // But Brigadier ambiguous; we handle via execution-time check using a dynamic argument:
                .then(argument("groupName", StringArgumentType.word())
                        .then(literal("history")
                                .then(argument("count", IntegerArgumentType.integer(1, 5))
                                        .executes(ctx -> {
                                            String g = StringArgumentType.getString(ctx, "groupName");
                                            int count = IntegerArgumentType.getInteger(ctx, "count");
                                            CommandSourceStack source = ctx.getSource();
                                            for (String line : service().getGroupHistory(player(source).getUUID(), g, count)) {
                                                source.sendSuccess(() -> Component.literal(line), false);
                                            }
                                            return 1;
                                        }))
                                .executes(ctx -> {
                                    String g = StringArgumentType.getString(ctx, "groupName");
                                    CommandSourceStack source = ctx.getSource();
                                    for (String line : service().getGroupHistory(player(source).getUUID(), g, 5)) {
                                        source.sendSuccess(() -> Component.literal(line), false);
                                    }
                                    return 1;
                                }))
                        .then(literal("toggle")
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().toggleGroupChat(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "groupName"))))));
    }

    // ---- /gmsg, /gm, /gmoffline ----

    /**
     * /gmsg, /gm (alias), and /gmoffline (persistent variant).
     * Now supports omitted group when player has exactly one group: /gmsg <message>
     * plus toggle/history shortcuts: /gmsg toggle [group], /gmsg history [group] [count],
     * and group-first: /gmsg <group> toggle, /gmsg <group> history [count]
     */
    private static LiteralArgumentBuilder<CommandSourceStack> groupMessageBuilder(String name, boolean persistent) {
        return literal(name)
                // /gmsg toggle [group]
                .then(literal("toggle")
                        .then(argument("group", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().toggleGroupChat(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "group")))))
                        .executes(ctx -> run(ctx.getSource(),
                                src -> service().toggleGroupChat(player(src).getUUID(), null))))
                // /gmsg history [count|group] [count]
                .then(literal("history")
                        .then(argument("count", IntegerArgumentType.integer(1, 5))
                                .executes(ctx -> {
                                    int count = IntegerArgumentType.getInteger(ctx, "count");
                                    CommandSourceStack source = ctx.getSource();
                                    for (String line : service().getGroupHistory(player(source).getUUID(), null, count)) {
                                        source.sendSuccess(() -> Component.literal(line), false);
                                    }
                                    return 1;
                                }))
                        .then(argument("name", StringArgumentType.word())
                                .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                                .then(argument("count", IntegerArgumentType.integer(1, 5))
                                        .executes(ctx -> {
                                            String grp = StringArgumentType.getString(ctx, "name");
                                            int count = IntegerArgumentType.getInteger(ctx, "count");
                                            CommandSourceStack source = ctx.getSource();
                                            for (String line : service().getGroupHistory(player(source).getUUID(), grp, count)) {
                                                source.sendSuccess(() -> Component.literal(line), false);
                                            }
                                            return 1;
                                        }))
                                .executes(ctx -> {
                                    String grp = StringArgumentType.getString(ctx, "name");
                                    // numeric group name means it was actually a count - handle via service infer fallback
                                    try {
                                        int n = Integer.parseInt(grp);
                                        if (n >= 1 && n <= 5) {
                                            CommandSourceStack source = ctx.getSource();
                                            for (String line : service().getGroupHistory(player(source).getUUID(), null, n)) {
                                                source.sendSuccess(() -> Component.literal(line), false);
                                            }
                                            return 1;
                                        }
                                    } catch (NumberFormatException ignore) {}
                                    CommandSourceStack source = ctx.getSource();
                                    for (String line : service().getGroupHistory(player(source).getUUID(), grp, 5)) {
                                        source.sendSuccess(() -> Component.literal(line), false);
                                    }
                                    return 1;
                                }))
                        .executes(ctx -> {
                            CommandSourceStack source = ctx.getSource();
                            for (String line : service().getGroupHistory(player(source).getUUID(), null, 5)) {
                                source.sendSuccess(() -> Component.literal(line), false);
                            }
                            return 1;
                        }))
                // /gmsg <group> toggle  /  /gmsg <group> history [count]  /  /gmsg <group> <message>
                .then(argument("groupName", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestOwnGroups(ctx, builder))
                        .then(literal("toggle")
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().toggleGroupChat(player(src).getUUID(),
                                                StringArgumentType.getString(ctx, "groupName")))))
                        .then(literal("history")
                                .then(argument("count", IntegerArgumentType.integer(1, 5))
                                        .executes(ctx -> {
                                            String g = StringArgumentType.getString(ctx, "groupName");
                                            int count = IntegerArgumentType.getInteger(ctx, "count");
                                            CommandSourceStack source = ctx.getSource();
                                            for (String line : service().getGroupHistory(player(source).getUUID(), g, count)) {
                                                source.sendSuccess(() -> Component.literal(line), false);
                                            }
                                            return 1;
                                        }))
                                .executes(ctx -> {
                                    String g = StringArgumentType.getString(ctx, "groupName");
                                    CommandSourceStack source = ctx.getSource();
                                    for (String line : service().getGroupHistory(player(source).getUUID(), g, 5)) {
                                        source.sendSuccess(() -> Component.literal(line), false);
                                    }
                                    return 1;
                                }))
                        .then(argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    CommandResult result = persistent
                                            ? service().sendGroupMessagePersistent(player(ctx.getSource()).getUUID(),
                                                    StringArgumentType.getString(ctx, "groupName"),
                                                    StringArgumentType.getString(ctx, "message"))
                                            : service().sendGroupMessage(player(ctx.getSource()).getUUID(),
                                                    StringArgumentType.getString(ctx, "groupName"),
                                                    StringArgumentType.getString(ctx, "message"));
                                    sendResult(ctx.getSource(), result);
                                    return 1;
                                })))
                // shorthand: /gmsg <message> (infer single group) — greedy
                .then(argument("message", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String msg = StringArgumentType.getString(ctx, "message");
                            // If message is exactly "toggle" or "history" treat as shortcuts without group? Already handled by literals above,
                            // but this fallback still covers single-word messages that aren't those literals.
                            CommandResult result = persistent
                                    ? service().sendGroupMessagePersistent(player(ctx.getSource()).getUUID(), null, msg)
                                    : service().sendGroupMessage(player(ctx.getSource()).getUUID(), null, msg);
                            sendResult(ctx.getSource(), result);
                            return 1;
                        }));
    }

    // ---- /dm ----

    private static LiteralArgumentBuilder<CommandSourceStack> dmBuilder() {
        return literal("dm")
                .then(argument("player", StringArgumentType.word())
                        .suggests(GroupChatCommands::suggestOtherOnlinePlayers)
                        .then(argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    CommandResult result = service().sendDirectMessage(
                                            player(ctx.getSource()).getUUID(),
                                            StringArgumentType.getString(ctx, "player"),
                                            StringArgumentType.getString(ctx, "message"));
                                    sendResult(ctx.getSource(), result);
                                    return 1;
                                })));
    }

    // ---- /unread ----

    private static LiteralArgumentBuilder<CommandSourceStack> unreadBuilder() {
        return literal("unread")
                .then(argument("page", StringArgumentType.word())
                        .executes(ctx -> {
                            CommandSourceStack source = ctx.getSource();
                            String raw = StringArgumentType.getString(ctx, "page");
                            if (raw.equalsIgnoreCase("clear")) {
                                for (String line : service().viewAndClearUnread(player(source).getUUID())) {
                                    source.sendSuccess(() -> Component.literal(line), false);
                                }
                                return 1;
                            }
                            try {
                                int page = Integer.parseInt(raw);
                                for (String line : service().viewUnreadPage(player(source).getUUID(), page)) {
                                    source.sendSuccess(() -> Component.literal(line), false);
                                }
                            } catch (NumberFormatException ex) {
                                for (String line : service().viewAndClearUnread(player(source).getUUID())) {
                                    source.sendSuccess(() -> Component.literal(line), false);
                                }
                            }
                            return 1;
                        }))
                .executes(ctx -> {
                    CommandSourceStack source = ctx.getSource();
                    for (String line : service().viewAndClearUnread(player(source).getUUID())) {
                        source.sendSuccess(() -> Component.literal(line), false);
                    }
                    return 1;
                });
    }

    // ---- /groupgui ----

    private static LiteralArgumentBuilder<CommandSourceStack> groupGuiBuilder() {
        return literal("groupgui").executes(ctx -> {
            GroupChatMod.gui.openMainMenu(player(ctx.getSource()));
            return 1;
        });
    }

    // ---- /announce ----

    /**
     * /announce [highlight] <message> - server-wide announcement, admin-only
     * (gamemaster permission level, console allowed).
     */
    private static LiteralArgumentBuilder<CommandSourceStack> announceBuilder() {
        return literal("announce")
                .requires(GroupChatCommands::hasGamemasterPermission)
                .then(literal("highlight")
                        .then(argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    CommandResult result = service().sendServerAnnouncement(
                                            sourceUuidOrNull(ctx.getSource()),
                                            StringArgumentType.getString(ctx, "message"),
                                            true);
                                    sendResult(ctx.getSource(), result);
                                    return 1;
                                })))
                .then(argument("message", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            CommandResult result = service().sendServerAnnouncement(
                                    sourceUuidOrNull(ctx.getSource()),
                                    StringArgumentType.getString(ctx, "message"),
                                    false);
                            sendResult(ctx.getSource(), result);
                            return 1;
                        }));
    }

    // ---- /joinmsg ----

    /**
     * /joinmsg - manage the automatic messages shown to players when they
     * join (with a configurable cooldown), admin-only, console allowed.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> joinMsgBuilder() {
        return literal("joinmsg")
                .requires(GroupChatCommands::hasGamemasterPermission)
                .then(literal("add")
                        .then(argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().addJoinMessage(StringArgumentType.getString(ctx, "message"))))))
                .then(literal("list").executes(ctx -> run(ctx.getSource(), src -> service().listJoinMessages())))
                .then(literal("remove")
                        .then(argument("id", IntegerArgumentType.integer(1))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().removeJoinMessage(IntegerArgumentType.getInteger(ctx, "id"))))))
                .then(literal("clear").executes(ctx -> run(ctx.getSource(), src -> service().clearJoinMessages())))
                .then(literal("cooldown")
                        .then(argument("minutes", IntegerArgumentType.integer(0, JoinMessageStore.MAX_COOLDOWN_MINUTES))
                                .executes(ctx -> run(ctx.getSource(),
                                        src -> service().setJoinMessageCooldown(IntegerArgumentType.getInteger(ctx, "minutes")))))
                        .executes(ctx -> {
                            CommandSourceStack source = ctx.getSource();
                            source.sendSuccess(() -> Component.literal(ChatFormat.color(
                                    "&7Current join message cooldown: &e" + service().getJoinMessageCooldown()
                                            + " &7minutes (0 = every join).")), false);
                            return 1;
                        }))
                .then(literal("preview").executes(ctx -> {
                    CommandSourceStack source = ctx.getSource();
                    for (String line : service().previewJoinMessages()) {
                        source.sendSuccess(() -> Component.literal(line), false);
                    }
                    return 1;
                }));
    }

    // ---- suggestion helpers ----

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestOwnGroups(
            CommandContext<CommandSourceStack> ctx,
            com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        return SuggestionContext.suggest(service().getGroupNamesForPlayer(player(ctx.getSource()).getUUID()),
                builder);
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestInvitedGroups(
            CommandContext<CommandSourceStack> ctx,
            com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        return SuggestionContext.suggest(service().getInvitedGroupNames(player(ctx.getSource()).getUUID()),
                builder);
    }

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestOtherOnlinePlayers(
            CommandContext<CommandSourceStack> ctx,
            com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        ServerPlayer self = player(ctx.getSource());
        String selfName = self.getName().getString();
        String[] names = self.level().getServer().getPlayerNames();
        return SuggestionContext.suggest(
                java.util.Arrays.stream(names).filter(n -> !n.equals(selfName)), builder);
    }

    // ---- misc helpers ----

    private static GroupChatService service() {
        return GroupChatMod.service;
    }

    /**
     * Gate for admin commands. Minecraft 26.3 replaced the old
     * {@code hasPermission(int)} with level-based permission sets;
     * GAMEMASTERS is the level previously written as {@code hasPermission(2)}.
     */
    private static boolean hasGamemasterPermission(CommandSourceStack source) {
        return source.permissions().hasPermission(
                new net.minecraft.server.permissions.Permission.HasCommandLevel(
                        net.minecraft.server.permissions.PermissionLevel.GAMEMASTERS));
    }

    /** Player UUID if the source is a player, null for console/command blocks. */
    private static java.util.UUID sourceUuidOrNull(CommandSourceStack source) {
        try {
            return source.getPlayerOrException().getUUID();
        } catch (CommandSyntaxException e) {
            return null;
        }
    }

    /**
     * getPlayerOrException() throws a checked CommandSyntaxException (for when
     * the command sender isn't a player, e.g. run from console). The generic
     * Function<CommandSourceStack, CommandResult> lambdas used by run() below
     * can't declare checked exceptions, so this converts it to an unchecked
     * one at the boundary. Anyone hitting this will get a stack trace instead
     * of a friendly message - fine for now since these are player-only chat
     * commands, but worth wrapping in a nicer error if you ever expose them
     * to console/command blocks.
     */
    private static ServerPlayer player(CommandSourceStack source) {
        try {
            return source.getPlayerOrException();
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("This command can only be used by a player.", e);
        }
    }

    private static int run(CommandSourceStack source, Function<CommandSourceStack, CommandResult> action) {
        sendResult(source, action.apply(source));
        return 1;
    }

    private static void sendResult(CommandSourceStack source, CommandResult result) {
        if (result.getMessage() == null) {
            return;
        }
        String text = ChatFormat.color(result.getMessage());
        source.sendSuccess(() -> Component.literal(text), false);
    }
}
