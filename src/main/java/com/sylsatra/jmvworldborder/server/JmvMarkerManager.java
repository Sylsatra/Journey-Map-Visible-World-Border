package com.sylsatra.jmvworldborder.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import com.sylsatra.jmvworldborder.JmvWorldBorderMod;
import com.sylsatra.jmvworldborder.network.JmvWbNetwork;
import com.sylsatra.jmvworldborder.network.packet.JmvBillboardActionS2CPacket;
import com.sylsatra.jmvworldborder.network.packet.JmvWaypointActionS2CPacket;

import java.util.Map;
import java.util.UUID;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.commands.arguments.NbtPathArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.CommandStorage;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod.EventBusSubscriber(modid = JmvWorldBorderMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class JmvMarkerManager {
    private static final Logger LOGGER = LogManager.getLogger(JmvWorldBorderMod.MOD_ID);
    private static final String DEFAULT_ICON = "journeymap:ui/img/waypoint-icon.png";
    private static final int DEFAULT_COLOR = 0x00FF00;
    private static final String DEFAULT_ORIGIN = "external";
    private static final AtomicInteger COMMAND_EVENT_ANY_COUNTER = new AtomicInteger(0);
    private static final AtomicInteger SERVER_CHAT_ANY_COUNTER = new AtomicInteger(0);

    private static final Map<UUID, Long> BILLBOARD_SEND_LAST_MS = new ConcurrentHashMap<>();
    private static final long BILLBOARD_SEND_MIN_INTERVAL_MS = 100;

    private static final String CMD_ROOT = "jmvwp";
    private static final String CMD_ROOT_SERVER = "jmvwp_server";
    private static final String CMD_SAFE_ROOT = "jwbwp";
    private static final String CMD_SAFE_ROOT_SERVER = "jwbwp_server";

    private static final Gson GSON = new GsonBuilder().create();
    private static final Map<String, WaypointRecord> LAST_WAYPOINTS = new ConcurrentHashMap<>();

    private JmvMarkerManager() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        LOGGER.info("[jmvwp] RegisterCommandsEvent selection={} thread={}", event.getCommandSelection(), Thread.currentThread().getName());
        LOGGER.info("[jmvwp] Registering /jwbwp commands");
        register(event.getDispatcher());
        logRegisteredJmvwpSubcommands(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent event) {
        try {
            CommandDispatcher<CommandSourceStack> dispatcher = event.getServer().getCommands().getDispatcher();
            boolean hasSafe = false;
            boolean hasSafeAlias = false;
            for (CommandNode<CommandSourceStack> child : dispatcher.getRoot().getChildren()) {
                if (CMD_SAFE_ROOT.equals(child.getName())) {
                    hasSafe = true;
                } else if (CMD_SAFE_ROOT_SERVER.equals(child.getName())) {
                    hasSafeAlias = true;
                }
            }

            LOGGER.info("[jmvwp] ServerStartingEvent thread={} has{}={} has{}={}",
                    Thread.currentThread().getName(),
                    CMD_SAFE_ROOT, hasSafe,
                    CMD_SAFE_ROOT_SERVER, hasSafeAlias);

            if (!hasSafe || !hasSafeAlias) {
                LOGGER.info("[jmvwp] ServerStartingEvent: registering missing commands into server dispatcher");
                register(dispatcher);
                logRegisteredJmvwpSubcommands(dispatcher);
            }
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] ServerStartingEvent handler failed", t);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onCommandEvent(CommandEvent event) {
        try {
            String input = event.getParseResults().getReader().getString();
            String trimmed = input != null && input.startsWith("/") ? input.substring(1) : input;
            CommandSourceStack source = event.getParseResults().getContext().getSource();
            Throwable ex = event.getException();
            String exInfo = ex == null ? "null" : (ex.getClass().getName() + ":" + ex.getMessage());

            int anyIndex = COMMAND_EVENT_ANY_COUNTER.getAndIncrement();
            if (anyIndex < 50) {
                LOGGER.info("[jmvwp] CommandEvent(any #{}) canceled={} exception={} input='{}' source='{}' perm2={} perm4={}",
                        anyIndex, event.isCanceled(), exInfo, trimmed, source.getTextName(), source.hasPermission(2), source.hasPermission(4));
            }

            if (trimmed == null || !(trimmed.startsWith(CMD_ROOT) || trimmed.startsWith(CMD_ROOT_SERVER)
                    || trimmed.startsWith(CMD_SAFE_ROOT) || trimmed.startsWith(CMD_SAFE_ROOT_SERVER))) {
                return;
            }

            LOGGER.info("[jmvwp] CommandEvent(jmvwp*) canceled={} exception={} input='{}' cursor={} source='{}' perm2={} perm4={}",
                    event.isCanceled(), exInfo, trimmed, event.getParseResults().getReader().getCursor(),
                    source.getTextName(), source.hasPermission(2), source.hasPermission(4));
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] CommandEvent logger failed", t);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onServerChat(ServerChatEvent event) {
        try {
            int idx = SERVER_CHAT_ANY_COUNTER.getAndIncrement();
            String raw = event.getRawText();
            boolean interesting = false;
            if (raw != null) {
                String lower = raw.toLowerCase(Locale.ROOT);
                interesting = raw.startsWith("/")
                        || lower.contains(CMD_ROOT)
                        || lower.contains(CMD_ROOT_SERVER)
                        || lower.contains(CMD_SAFE_ROOT)
                        || lower.contains(CMD_SAFE_ROOT_SERVER);
            }
            if (interesting || idx < 20) {
                LOGGER.info("[jmvwp] ServerChatEvent(#{}): canceled={} user='{}' raw='{}'", idx, event.isCanceled(), event.getUsername(), raw);
            }
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] ServerChatEvent logger failed", t);
        }
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        registerIfMissing(dispatcher, CMD_SAFE_ROOT);
        registerIfMissing(dispatcher, CMD_SAFE_ROOT_SERVER);
    }

    private static void registerIfMissing(CommandDispatcher<CommandSourceStack> dispatcher, String rootName) {
        try {
            if (dispatcher.getRoot().getChild(rootName) != null) {
                return;
            }
        } catch (Throwable ignored) {
        }

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(rootName)
                .requires(source -> source.hasPermission(2))
                .then(buildPing())
                .then(buildCreatePos())
                .then(buildCreateEntity())
                .then(buildDeletePos())
                .then(buildBillboards());
        dispatcher.register(root);
    }

    private static void logRegisteredJmvwpSubcommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        try {
            CommandNode<CommandSourceStack> jmvwp = null;
            for (CommandNode<CommandSourceStack> child : dispatcher.getRoot().getChildren()) {
                if (CMD_SAFE_ROOT.equals(child.getName())) {
                    jmvwp = child;
                    break;
                }
            }

            if (jmvwp == null) {
                LOGGER.error("[jmvwp] Could not find '{}' in dispatcher root children", CMD_SAFE_ROOT);
                return;
            }

            boolean hasSafeRoot = false;
            boolean hasSafeAlias = false;
            for (CommandNode<CommandSourceStack> child : dispatcher.getRoot().getChildren()) {
                if (CMD_SAFE_ROOT.equals(child.getName())) {
                    hasSafeRoot = true;
                } else if (CMD_SAFE_ROOT_SERVER.equals(child.getName())) {
                    hasSafeAlias = true;
                }
            }

            StringBuilder children = new StringBuilder();
            for (CommandNode<CommandSourceStack> child : jmvwp.getChildren()) {
                if (children.length() > 0) {
                    children.append(", ");
                }
                children.append(child.getName());
            }

            String implVersion = JmvMarkerManager.class.getPackage() != null ? JmvMarkerManager.class.getPackage().getImplementationVersion() : null;
            String implTs = JmvMarkerManager.class.getPackage() != null ? JmvMarkerManager.class.getPackage().getImplementationTitle() : null;
            String codeSource = null;
            try {
                if (JmvMarkerManager.class.getProtectionDomain() != null
                        && JmvMarkerManager.class.getProtectionDomain().getCodeSource() != null
                        && JmvMarkerManager.class.getProtectionDomain().getCodeSource().getLocation() != null) {
                    codeSource = JmvMarkerManager.class.getProtectionDomain().getCodeSource().getLocation().toString();
                }
            } catch (Throwable ignored) {
            }
            LOGGER.info("[jmvwp] Registered /{} subcommands: {}", CMD_SAFE_ROOT, children);
            LOGGER.info("[jmvwp] Registered /{}: {}", CMD_SAFE_ROOT, hasSafeRoot);
            LOGGER.info("[jmvwp] Registered /{}: {}", CMD_SAFE_ROOT_SERVER, hasSafeAlias);
            LOGGER.info("[jmvwp] Build metadata: version={} title={}", implVersion, implTs);
            LOGGER.info("[jmvwp] CodeSource: {}", codeSource);
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] Failed to log registered /jmvwp subcommands", t);
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildPing() {
        return Commands.literal("ping")
                .executes(ctx -> {
                    LOGGER.info("[jmvwp] ping source='{}'", ctx.getSource().getTextName());
                    if (ctx.getSource().getEntity() instanceof ServerPlayer invoker) {
                        invoker.sendSystemMessage(Component.literal("[jmvwp] pong"));
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("[jmvwp] pong"), false);
                    return 1;
                });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildCreatePos() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("create_pos");

        RequiredArgumentBuilder<CommandSourceStack, String> name = Commands.argument("wp_name", StringArgumentType.string());
        RequiredArgumentBuilder<CommandSourceStack, ?> pos = Commands.argument("wp_pos", Vec3Argument.vec3());
        RequiredArgumentBuilder<CommandSourceStack, ?> players = Commands.argument("wp_players", EntityArgument.players());

        players.executes(ctx -> executeCreatePos(ctx, null, null, null, true, false));

        attachCreatePosOptionalArgs(players);

        pos.then(players);
        name.then(pos);
        root.then(name);
        
        root.then(pos);

        root.then(buildCreatePosKeywordBranch());

        return root;
    }

    private static int executeCreatePos(CommandContext<CommandSourceStack> ctx, String iconArg, String colorArg, String originArg, boolean persistent, boolean announce) throws CommandSyntaxException {
        String name = null;
        try {
            name = StringArgumentType.getString(ctx, "wp_name");
        } catch (IllegalArgumentException ignored) {
        }
        LOGGER.info("[jmvwp] executeCreatePos ENTER name='{}' source='{}'", name, ctx.getSource().getTextName());

        try {
            Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "wp_players");
            if (players.isEmpty()) {
                ctx.getSource().sendFailure(Component.literal("No target players found (your <players> selector matched nobody)."));
                return 0;
            }

            Vec3 vec = Vec3Argument.getVec3(ctx, "wp_pos");
            BlockPos pos = BlockPos.containing(vec);
            String dim = ctx.getSource().getLevel().dimension().location().toString();

            if (name == null || name.isBlank()) {
                name = String.format(Locale.ROOT, "[%d,%d,%d]", pos.getX(), pos.getY(), pos.getZ());
            }
            final String finalName = name;

            int rgb = colorArg != null ? parseRgb(colorArg, DEFAULT_COLOR) : DEFAULT_COLOR;
            String icon = iconArg != null ? parseIcon(iconArg, DEFAULT_ICON) : DEFAULT_ICON;
            String origin = parseOrigin(originArg);

            String json = buildCreatePayloadJson(name, pos, dim, rgb, icon, origin, persistent);
            List<String> payloads = Collections.singletonList(json);
            LOGGER.info("[jmvwp] create_pos name='{}' pos={} dim={} targets={} icon={} colorArg={} origin={} persistent={} announce={} payload={}",
                    name, pos, dim, players.size(), icon, colorArg, origin, persistent, announce, json);

            ResourceLocation dimRl = ctx.getSource().getLevel().dimension().location();
            for (ServerPlayer target : players) {
                JmvWbNetwork.sendToPlayer(target, new JmvWaypointActionS2CPacket(payloads, "create", announce));
            }

            String bbId = cssSafe(name);
            if (bbId.length() > 64) {
                bbId = bbId.substring(0, 64);
            }
            rememberWaypoint(name, bbId, dimRl, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, rgb);


            ctx.getSource().sendSuccess(() -> Component.literal("Created waypoint '" + finalName + "' for " + players.size() + " player(s)."), false);
            return 1;
        } catch (CommandSyntaxException e) {
            LOGGER.error("[jmvwp] executeCreatePos CommandSyntaxException: {}", e.getMessage());
            throw e;
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] executeCreatePos unexpected error", t);
            throw t;
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildCreateEntity() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("create_entity");

        RequiredArgumentBuilder<CommandSourceStack, String> name = Commands.argument("wp_name", StringArgumentType.string());
        RequiredArgumentBuilder<CommandSourceStack, ?> entities = Commands.argument("wp_entities", EntityArgument.entities());
        RequiredArgumentBuilder<CommandSourceStack, ?> players = Commands.argument("wp_players", EntityArgument.players());

        players.executes(ctx -> executeCreateEntity(ctx, null, null, null, true, false));

        attachCreateEntityOptionalArgs(players);

        entities.then(players);
        name.then(entities);
        root.then(name);
        
        root.then(entities);

        root.then(buildCreateEntityKeywordBranch());

        return root;
    }

    private static int executeCreateEntity(CommandContext<CommandSourceStack> ctx, String iconArg, String colorArg, String originArg, boolean persistent, boolean announce) throws CommandSyntaxException {
        String name = null;
        try {
            name = StringArgumentType.getString(ctx, "wp_name");
        } catch (IllegalArgumentException ignored) {
        }
        LOGGER.info("[jmvwp] executeCreateEntity ENTER name='{}' source='{}'", name, ctx.getSource().getTextName());

        try {
            Collection<? extends Entity> entities = EntityArgument.getEntities(ctx, "wp_entities");
            Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "wp_players");
            if (entities.isEmpty()) {
                throw EntityArgument.NO_ENTITIES_FOUND.create();
            }
            if (players.isEmpty()) {
                ctx.getSource().sendFailure(Component.literal("No target players found (your <players> selector matched nobody)."));
                return 0;
            }

            int rgb = colorArg != null ? parseRgb(colorArg, DEFAULT_COLOR) : DEFAULT_COLOR;
            String icon = iconArg != null ? parseIcon(iconArg, DEFAULT_ICON) : DEFAULT_ICON;
            String origin = parseOrigin(originArg);

            List<String> payloads = new java.util.ArrayList<>(entities.size());
            ResourceLocation lastDimRl = null;
            double lastX = 0.0;
            double lastY = 0.0;
            double lastZ = 0.0;
            for (Entity entity : entities) {
                if (!(entity.level() instanceof ServerLevel level)) {
                    continue;
                }
                BlockPos pos = entity.blockPosition();
                String dim = level.dimension().location().toString();
                String eName = name;
                if (eName == null || eName.isBlank()) {
                    eName = "[" + entity.getDisplayName().getString() + "]";
                }
                payloads.add(buildCreatePayloadJson(eName, pos, dim, rgb, icon, origin, persistent));
                lastDimRl = level.dimension().location();
                lastX = pos.getX() + 0.5;
                lastY = pos.getY();
                lastZ = pos.getZ() + 0.5;
            }
            if (payloads.isEmpty()) {
                throw EntityArgument.NO_ENTITIES_FOUND.create();
            }

            LOGGER.info("[jmvwp] create_entity name='{}' entities={} targets={} icon={} colorArg={} origin={} persistent={} announce={} payloadCount={}",
                    name, entities.size(), players.size(), icon, colorArg, origin, persistent, announce, payloads.size());

            for (ServerPlayer target : players) {
                JmvWbNetwork.sendToPlayer(target, new JmvWaypointActionS2CPacket(payloads, "create", announce));
            }

            if (lastDimRl != null) {
                String usedName = name != null ? name : "Entities";
                String bbId = cssSafe(usedName);
                if (bbId.length() > 64) {
                    bbId = bbId.substring(0, 64);
                }
                rememberWaypoint(usedName, bbId, lastDimRl, lastX, lastY, lastZ, rgb);
            }


            int count = payloads.size();
            ctx.getSource().sendSuccess(() -> Component.literal("Created " + count + " waypoint(s) for " + players.size() + " player(s)."), false);
            return count;
        } catch (CommandSyntaxException e) {
            LOGGER.error("[jmvwp] executeCreateEntity CommandSyntaxException: {}", e.getMessage());
            throw e;
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] executeCreateEntity unexpected error", t);
            throw t;
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildDeletePos() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("delete_pos");

        RequiredArgumentBuilder<CommandSourceStack, String> name = Commands.argument("wp_name", StringArgumentType.string());
        RequiredArgumentBuilder<CommandSourceStack, ?> pos = Commands.argument("wp_pos", Vec3Argument.vec3());

        RequiredArgumentBuilder<CommandSourceStack, ?> playersNoPos = Commands.argument("wp_players", EntityArgument.players());
        playersNoPos.executes(ctx -> executeDeletePos(ctx, false));
        playersNoPos.then(Commands.argument("wp_announce", BoolArgumentType.bool())
                .executes(ctx -> executeDeletePos(ctx, BoolArgumentType.getBool(ctx, "wp_announce"))));

        RequiredArgumentBuilder<CommandSourceStack, ?> playersWithPos = Commands.argument("wp_players", EntityArgument.players());
        playersWithPos.executes(ctx -> executeDeletePos(ctx, false));
        playersWithPos.then(Commands.argument("wp_announce", BoolArgumentType.bool())
                .executes(ctx -> executeDeletePos(ctx, BoolArgumentType.getBool(ctx, "wp_announce"))));

        pos.then(playersWithPos);
        name.then(pos);
        name.then(playersNoPos);
        root.then(name);

        LiteralArgumentBuilder<CommandSourceStack> kw = Commands.literal("name")
                .then(Commands.argument("wp_name", StringArgumentType.string())
                        .then(Commands.literal("pos")
                                .then(Commands.argument("wp_pos", Vec3Argument.vec3())
                                        .then(Commands.literal("players")
                                                .then(Commands.argument("wp_players", EntityArgument.players())
                                                        .executes(ctx -> executeDeletePos(ctx, false))
                                                        .then(Commands.literal("announce")
                                                                .then(Commands.argument("wp_announce", BoolArgumentType.bool())
                                                                        .executes(ctx -> executeDeletePos(ctx, BoolArgumentType.getBool(ctx, "wp_announce"))))))))));
        root.then(kw);
        return root;
    }

    private static int executeDeletePos(CommandContext<CommandSourceStack> ctx, boolean announce) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "wp_name");
        LOGGER.info("[jmvwp] executeDeletePos ENTER name='{}' source='{}'", name, ctx.getSource().getTextName());

        try {
            Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "wp_players");
            if (players.isEmpty()) {
                ctx.getSource().sendFailure(Component.literal("No target players found (your <players> selector matched nobody)."));
                return 0;
            }

            String origin = DEFAULT_ORIGIN;
            String json = "{" 
                    + "\"name\":\"" + escapeJson(name) + "\"," 
                    + "\"origin\":\"" + escapeJson(origin) + "\"" 
                    + "}";
            List<String> payloads = Collections.singletonList(json);

            LOGGER.info("[jmvwp] delete_pos name='{}' origin={} targets={} announce={} payload={}", name, origin, players.size(), announce, json);
            for (ServerPlayer target : players) {
                JmvWbNetwork.sendToPlayer(target, new JmvWaypointActionS2CPacket(payloads, "delete", announce));
            }

            LAST_WAYPOINTS.remove(name.toLowerCase(Locale.ROOT));


            ctx.getSource().sendSuccess(() -> Component.literal("Deleted waypoint '" + name + "' for " + players.size() + " player(s)."), false);
            return 1;
        } catch (CommandSyntaxException e) {
            LOGGER.error("[jmvwp] executeDeletePos CommandSyntaxException: {}", e.getMessage());
            throw e;
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] executeDeletePos unexpected error", t);
            throw t;
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildBillboards() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("billboard");

        root.then(Commands.literal("clear")
                .then(Commands.argument("bb_players", EntityArgument.players())
                        .executes(ctx -> {
                            Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "bb_players");
                            int sentCount = 0;
                            for (ServerPlayer target : players) {
                                if (sendBillboardPacket(target, JmvBillboardActionS2CPacket.clear(), true)) {
                                    sentCount++;
                                }
                            }
                            final int sentFinal = sentCount;
                            ctx.getSource().sendSuccess(() -> Component.literal("Sent billboard clear to " + sentFinal + " player(s)."), false);
                            return sentFinal;
                        })));

        root.then(Commands.literal("remove")
                .then(Commands.argument("bb_id", StringArgumentType.word())
                        .then(Commands.argument("bb_players", EntityArgument.players())
                                .executes(ctx -> {
                                    String id = StringArgumentType.getString(ctx, "bb_id");
                                    String pattern = "^" + java.util.regex.Pattern.quote(id) + "(_\\[.*\\])?$";
                                    Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "bb_players");
                                    int sentCount = 0;
                                    for (ServerPlayer target : players) {
                                        if (sendBillboardPacket(target, JmvBillboardActionS2CPacket.removeMatching(pattern), true)) {
                                            sentCount++;
                                        }
                                    }
                                    final int sentFinal = sentCount;
                                    ctx.getSource().sendSuccess(() -> Component.literal("Sent billboard remove matching '" + id + "' to " + sentFinal + " player(s)."), false);
                                    return sentFinal;
                                }))));

        root.then(Commands.literal("remove_all")
                .then(Commands.argument("bb_name", StringArgumentType.word())
                        .then(Commands.argument("bb_players", EntityArgument.players())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "bb_name");
                                    String pattern = "(?i).*" + java.util.regex.Pattern.quote(name) + ".*";
                                    Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "bb_players");
                                    int sentCount = 0;
                                    for (ServerPlayer target : players) {
                                        if (sendBillboardPacket(target, JmvBillboardActionS2CPacket.removeMatching(pattern), true)) {
                                            sentCount++;
                                        }
                                    }
                                    final int sentFinal = sentCount;
                                    ctx.getSource().sendSuccess(() -> Component.literal("Sent billboard remove_all '" + name + "' to " + sentFinal + " player(s)."), false);
                                    return sentFinal;
                                }))));

        root.then(Commands.literal("text")
                .then(buildBillboardTextIdBranch())
                .then(buildBillboardTextChain()));

        root.then(Commands.literal("texture")
                .then(buildBillboardTextureIdBranch())
                .then(buildBillboardTextureChain()));

        root.then(Commands.literal("waypoint")
                .then(Commands.argument("bb_wp_name", StringArgumentType.string())
                        .then(Commands.literal("text")
                                .then(buildWaypointTextChain())
                                .then(Commands.argument("bb_scale", FloatArgumentType.floatArg(0.01f, 1024.0f))
                                        .then(buildWaypointTextChain())))
                        .then(Commands.literal("texture")
                                .then(buildWaypointTextureChain())
                                .then(Commands.argument("bb_scale", FloatArgumentType.floatArg(0.01f, 1024.0f))
                                        .then(buildWaypointTextureChain())))));

        return root;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> buildBillboardTextIdBranch() {
        RequiredArgumentBuilder<CommandSourceStack, String> id = Commands.argument("bb_id", StringArgumentType.word());
        id.then(buildBillboardTextChain());
        id.then(Commands.argument("bb_scale", FloatArgumentType.floatArg(0.01f, 1024.0f))
                .then(buildBillboardTextChain()));
        return id;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> buildBillboardTextChain() {
        RequiredArgumentBuilder<CommandSourceStack, ?> pos = Commands.argument("bb_pos", Vec3Argument.vec3());
        RequiredArgumentBuilder<CommandSourceStack, ?> players = Commands.argument("bb_players", EntityArgument.players());

        players.then(Commands.literal("ttl")
                .then(Commands.argument("bb_ttl", IntegerArgumentType.integer(0, 86400))
                        .then(Commands.argument("bb_text", StringArgumentType.greedyString())
                                .executes(ctx -> executeBillboardText(ctx, IntegerArgumentType.getInteger(ctx, "bb_ttl"))))));
        players.then(Commands.argument("bb_text", StringArgumentType.greedyString())
                .executes(ctx -> executeBillboardText(ctx, 0)));

        pos.then(players);
        return pos;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> buildBillboardTextureIdBranch() {
        RequiredArgumentBuilder<CommandSourceStack, String> id = Commands.argument("bb_id", StringArgumentType.word());
        id.then(buildBillboardTextureChain());
        id.then(Commands.argument("bb_scale", FloatArgumentType.floatArg(0.01f, 1024.0f))
                .then(buildBillboardTextureChain()));
        return id;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> buildBillboardTextureChain() {
        RequiredArgumentBuilder<CommandSourceStack, ?> pos = Commands.argument("bb_pos", Vec3Argument.vec3());
        RequiredArgumentBuilder<CommandSourceStack, ?> players = Commands.argument("bb_players", EntityArgument.players());

        players.then(Commands.argument("bb_texture", StringArgumentType.string())
                .executes(ctx -> executeBillboardTexture(ctx, 0))
                .then(Commands.argument("bb_ttl", IntegerArgumentType.integer(0, 86400))
                        .executes(ctx -> executeBillboardTexture(ctx, IntegerArgumentType.getInteger(ctx, "bb_ttl")))));

        pos.then(players);
        return pos;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> buildWaypointTextChain() {
        RequiredArgumentBuilder<CommandSourceStack, ?> players = Commands.argument("bb_players", EntityArgument.players());
        players.then(Commands.literal("ttl")
                .then(Commands.argument("bb_ttl", IntegerArgumentType.integer(0, 86400))
                        .then(Commands.argument("bb_text", StringArgumentType.greedyString())
                                .executes(ctx -> executeWaypointBillboardText(ctx, IntegerArgumentType.getInteger(ctx, "bb_ttl"))))));
        players.then(Commands.argument("bb_text", StringArgumentType.greedyString())
                .executes(ctx -> executeWaypointBillboardText(ctx, 0)));
        return players;
    }

    private static ArgumentBuilder<CommandSourceStack, ?> buildWaypointTextureChain() {
        RequiredArgumentBuilder<CommandSourceStack, ?> players = Commands.argument("bb_players", EntityArgument.players());
        players.then(Commands.argument("bb_texture", StringArgumentType.string())
                .executes(ctx -> executeWaypointBillboardTexture(ctx, 0))
                .then(Commands.argument("bb_ttl", IntegerArgumentType.integer(0, 86400))
                        .executes(ctx -> executeWaypointBillboardTexture(ctx, IntegerArgumentType.getInteger(ctx, "bb_ttl")))));
        return players;
    }

    private static int executeBillboardText(CommandContext<CommandSourceStack> ctx, int ttlSeconds) throws CommandSyntaxException {
        String id = null;
        try {
            id = StringArgumentType.getString(ctx, "bb_id");
        } catch (IllegalArgumentException ignored) {
        }
        Vec3 pos = Vec3Argument.getVec3(ctx, "bb_pos");
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "bb_players");
        String text = StringArgumentType.getString(ctx, "bb_text");
        
        if (id == null) {
            BlockPos bp = BlockPos.containing(pos);
            id = String.format(Locale.ROOT, "[%d,%d,%d]", bp.getX(), bp.getY(), bp.getZ());
            if (text != null) {
                id += "_" + Integer.toHexString(text.hashCode());
            }
        } else {
            BlockPos bp = BlockPos.containing(pos);
            id += String.format(Locale.ROOT, "_[%d,%d,%d]", bp.getX(), bp.getY(), bp.getZ());
        }

        float scale = 1.0f;
        try {
            scale = FloatArgumentType.getFloat(ctx, "bb_scale");
        } catch (Throwable ignored) {
        }

        int ttlParsed = ttlSeconds;
        String textParsed = text;
        if (ttlParsed <= 0 && textParsed != null) {
            java.util.regex.Matcher mParen = java.util.regex.Pattern.compile("(?i)\\s*\\(ttl\\s+(\\d{1,5})\\)\\s*$").matcher(textParsed);
            if (mParen.find()) {
                try {
                    ttlParsed = Integer.parseInt(mParen.group(1));
                    textParsed = textParsed.substring(0, mParen.start()).trim();
                } catch (Throwable ignored) {
                }
            } else {
                java.util.regex.Matcher mTail = java.util.regex.Pattern.compile("(?i)\\s+ttl\\s+(\\d{1,5})\\s*$").matcher(textParsed);
                if (mTail.find()) {
                    try {
                        ttlParsed = Integer.parseInt(mTail.group(1));
                        textParsed = textParsed.substring(0, mTail.start()).trim();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        if (ttlParsed < 0) {
            ttlParsed = 0;
        } else if (ttlParsed > 86400) {
            ttlParsed = 86400;
        }

        if (players.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No target players found (your <players> selector matched nobody)."));
            return 0;
        }

        ResourceLocation dim = ctx.getSource().getLevel().dimension().location();
        int sent = 0;
        for (ServerPlayer target : players) {
            String expanded = expandBillboardText(textParsed, ctx.getSource(), target);
            if (sendBillboardPacket(target, JmvBillboardActionS2CPacket.upsertText(
                    id,
                    dim,
                    pos.x,
                    pos.y,
                    pos.z,
                    expanded,
                    0xFFFFFFFF,
                    scale,
                    1.5f,
                    ttlParsed
            ), true)) {
                sent++;
            }
        }

        final String finalId = id;
        final int sentFinal = sent;
        ctx.getSource().sendSuccess(() -> Component.literal("Sent billboard text '" + finalId + "' to " + sentFinal + " player(s)."), false);
        return sentFinal;
    }

    private static int executeWaypointBillboardText(CommandContext<CommandSourceStack> ctx, int ttlSeconds) throws CommandSyntaxException {
        String wpName = StringArgumentType.getString(ctx, "bb_wp_name");
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "bb_players");
        String text = StringArgumentType.getString(ctx, "bb_text");

        float scale = 1.0f;
        try {
            scale = FloatArgumentType.getFloat(ctx, "bb_scale");
        } catch (Throwable ignored) {
        }

        int ttlParsed = ttlSeconds;
        String textParsed = text;
        if (ttlParsed <= 0 && textParsed != null) {
            java.util.regex.Matcher mParen = java.util.regex.Pattern.compile("(?i)\\s*\\(ttl\\s+(\\d{1,5})\\)\\s*$").matcher(textParsed);
            if (mParen.find()) {
                try {
                    ttlParsed = Integer.parseInt(mParen.group(1));
                    textParsed = textParsed.substring(0, mParen.start()).trim();
                } catch (Throwable ignored) {
                }
            } else {
                java.util.regex.Matcher mTail = java.util.regex.Pattern.compile("(?i)\\s+ttl\\s+(\\d{1,5})\\s*$").matcher(textParsed);
                if (mTail.find()) {
                    try {
                        ttlParsed = Integer.parseInt(mTail.group(1));
                        textParsed = textParsed.substring(0, mTail.start()).trim();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        if (ttlParsed < 0) {
            ttlParsed = 0;
        } else if (ttlParsed > 86400) {
            ttlParsed = 86400;
        }

        if (players.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No target players found (your <players> selector matched nobody)."));
            return 0;
        }

        WaypointRecord record = findWaypointRecord(wpName);
        if (record == null) {
            ctx.getSource().sendFailure(Component.literal("No stored waypoint found for '" + wpName + "'. Create the waypoint first."));
            return 0;
        }

        int sent = 0;
        for (ServerPlayer target : players) {
            String expanded = expandBillboardText(textParsed, ctx.getSource(), target);
            if (sendBillboardPacket(target, JmvBillboardActionS2CPacket.upsertText(
                    record.billboardId,
                    record.dimension,
                    record.x,
                    record.y,
                    record.z,
                    expanded,
                    record.argb,
                    scale,
                    1.5f,
                    ttlParsed
            ), true)) {
                sent++;
            }
        }

        final int sentFinal = sent;
        ctx.getSource().sendSuccess(() -> Component.literal("Sent waypoint billboard text for '" + wpName + "' to " + sentFinal + " player(s)."), false);
        return sentFinal;
    }

    private static int executeWaypointBillboardTexture(CommandContext<CommandSourceStack> ctx, int ttlSeconds) throws CommandSyntaxException {
        String wpName = StringArgumentType.getString(ctx, "bb_wp_name");
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "bb_players");
        String texture = StringArgumentType.getString(ctx, "bb_texture");

        float scale = 1.0f;
        try {
            scale = FloatArgumentType.getFloat(ctx, "bb_scale");
        } catch (Throwable ignored) {
        }

        if (players.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No target players found (your <players> selector matched nobody)."));
            return 0;
        }

        WaypointRecord record = findWaypointRecord(wpName);
        if (record == null) {
            ctx.getSource().sendFailure(Component.literal("No stored waypoint found for '" + wpName + "'. Create the waypoint first."));
            return 0;
        }

        int sent = 0;
        for (ServerPlayer target : players) {
            if (sendBillboardPacket(target, JmvBillboardActionS2CPacket.upsertTexture(
                    record.billboardId,
                    record.dimension,
                    record.x,
                    record.y,
                    record.z,
                    texture,
                    record.argb,
                    scale,
                    1.5f,
                    ttlSeconds
            ), true)) {
                sent++;
            }
        }

        final int sentFinal = sent;
        ctx.getSource().sendSuccess(() -> Component.literal("Sent waypoint billboard texture for '" + wpName + "' to " + sentFinal + " player(s)."), false);
        return sentFinal;
    }

    private static int executeBillboardTexture(CommandContext<CommandSourceStack> ctx, int ttlSeconds) throws CommandSyntaxException {
        String id = null;
        try {
            id = StringArgumentType.getString(ctx, "bb_id");
        } catch (IllegalArgumentException ignored) {
        }
        Vec3 pos = Vec3Argument.getVec3(ctx, "bb_pos");
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "bb_players");
        String texture = StringArgumentType.getString(ctx, "bb_texture");
        
        if (id == null) {
            BlockPos bp = BlockPos.containing(pos);
            id = String.format(Locale.ROOT, "[%d,%d,%d]", bp.getX(), bp.getY(), bp.getZ());
            id += "_" + Integer.toHexString(texture.hashCode());
        } else {
            BlockPos bp = BlockPos.containing(pos);
            id += String.format(Locale.ROOT, "_[%d,%d,%d]", bp.getX(), bp.getY(), bp.getZ());
        }

        float scale = 1.0f;
        try {
            scale = FloatArgumentType.getFloat(ctx, "bb_scale");
        } catch (Throwable ignored) {
        }

        if (players.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No target players found (your <players> selector matched nobody)."));
            return 0;
        }

        ResourceLocation dim = ctx.getSource().getLevel().dimension().location();
        int sent = 0;
        for (ServerPlayer target : players) {
            if (sendBillboardPacket(target, JmvBillboardActionS2CPacket.upsertTexture(
                    id,
                    dim,
                    pos.x,
                    pos.y,
                    pos.z,
                    texture,
                    0xFFFFFFFF,
                    scale,
                    1.5f,
                    ttlSeconds
            ), true)) {
                sent++;
            }
        }

        final String finalId = id;
        final int sentFinal = sent;
        ctx.getSource().sendSuccess(() -> Component.literal("Sent billboard texture '" + finalId + "' to " + sentFinal + " player(s)."), false);
        return sentFinal;
    }

    private static boolean sendBillboardPacket(ServerPlayer target, JmvBillboardActionS2CPacket packet, boolean bypassRateLimit) {
        if (target == null || packet == null) {
            return false;
        }
        if (!bypassRateLimit && !canSendBillboardPacket(target)) {
            return false;
        }
        BILLBOARD_SEND_LAST_MS.put(target.getUUID(), System.currentTimeMillis());
        JmvWbNetwork.sendToPlayer(target, packet);
        return true;
    }

    private static String expandBillboardText(String template, CommandSourceStack commandSource, ServerPlayer target) {
        if (template == null) {
            return "";
        }

        String out = template;
        out = out.replaceAll("(?i)&([0-9a-fk-or])", "\u00A7$1");

        if (target != null) {
            out = out.replace("${name}", target.getGameProfile().getName());
            out = out.replace("${uuid}", target.getUUID().toString());
        }

        CommandSourceStack evalSource = commandSource;
        try {
            if (target != null) {
                evalSource = target.createCommandSourceStack();
            }
        } catch (Throwable ignored) {
        }

        try {
            java.util.regex.Pattern pScore = java.util.regex.Pattern.compile("\\$\\{score:([^}]+)\\}");
            java.util.regex.Matcher mScore = pScore.matcher(out);
            StringBuffer sbScore = new StringBuffer();
            while (mScore.find()) {
                String content = mScore.group(1).trim();
                String replacement = "-";

                String objName = content;
                Entity scoreHolder = target;

                int ofIdx = content.toLowerCase(Locale.ROOT).indexOf(" of ");
                if (ofIdx > 0) {
                    objName = content.substring(0, ofIdx).trim();
                    String selectorStr = content.substring(ofIdx + 4).trim();
                    try {
                        EntitySelector selector = EntityArgument.entity().parse(new StringReader(selectorStr));
                        scoreHolder = selector.findSingleEntity(evalSource);
                    } catch (Throwable t) {
                        LOGGER.warn("[jmvwp] Failed to resolve selector '{}': {}", selectorStr, t.getMessage());
                        scoreHolder = null;
                        replacement = "";
                    }
                }

                if (scoreHolder != null && !objName.isEmpty() && evalSource.getServer() != null) {
                    try {
                        Scoreboard board = evalSource.getServer().getScoreboard();
                        Objective obj = board.getObjective(objName);
                        if (obj != null) {
                            Score score = board.getOrCreatePlayerScore(scoreHolder.getScoreboardName(), obj);
                            int val = score.getScore();
                            LOGGER.info("[jmvwp] Resolved score for '{}' in obj '{}': {}", scoreHolder.getScoreboardName(), objName, val);
                            replacement = Integer.toString(val);
                        } else {
                            String available = board.getObjectiveNames().stream().limit(10).reduce((a, b) -> a + ", " + b).orElse("none");
                            LOGGER.warn("[jmvwp] Objective '{}' not found. Available: [{}]", objName, available);
                        }
                    } catch (Throwable ignored) {
                    }
                } else {
                }
                mScore.appendReplacement(sbScore, java.util.regex.Matcher.quoteReplacement(replacement));
            }
            mScore.appendTail(sbScore);
            out = sbScore.toString();
        } catch (Throwable ignored) {
        }

        try {
            java.util.regex.Pattern pNbt = java.util.regex.Pattern.compile("\\$\\{nbt:([^}]+)\\}");
            java.util.regex.Matcher mNbt = pNbt.matcher(out);
            StringBuffer sbNbt = new StringBuffer();
            while (mNbt.find()) {
                String content = mNbt.group(1).trim();
                String replacement = "";
                try {
                    StringReader reader = new StringReader(content);
                    String type = reader.readUnquotedString();
                    reader.skipWhitespace();

                    Tag found = null;
                    if ("entity".equalsIgnoreCase(type)) {
                        EntitySelector selector = EntityArgument.entity().parse(reader);
                        Entity e = selector.findSingleEntity(evalSource);
                        reader.skipWhitespace();
                        NbtPathArgument.NbtPath path = NbtPathArgument.nbtPath().parse(reader);
                        if (e != null) {
                            CompoundTag tag = new CompoundTag();
                            e.saveWithoutId(tag);
                            List<Tag> tags = path.get(tag);
                            if (!tags.isEmpty()) found = tags.get(0);
                        }
                    } else if ("block".equalsIgnoreCase(type)) {
                        net.minecraft.commands.arguments.coordinates.Coordinates coord = net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos().parse(reader);
                        BlockPos pos = coord.getBlockPos(evalSource);
                        reader.skipWhitespace();
                        NbtPathArgument.NbtPath path = NbtPathArgument.nbtPath().parse(reader);

                        BlockEntity be = evalSource.getLevel().getBlockEntity(pos);
                        if (be != null) {
                            CompoundTag tag = be.saveWithFullMetadata();
                            List<Tag> tags = path.get(tag);
                            if (!tags.isEmpty()) found = tags.get(0);
                        }
                    } else if ("storage".equalsIgnoreCase(type)) {
                         ResourceLocation id = ResourceLocationArgument.id().parse(reader);
                         reader.skipWhitespace();
                         NbtPathArgument.NbtPath path = NbtPathArgument.nbtPath().parse(reader);
                         CommandStorage storage = evalSource.getServer().getCommandStorage();
                         CompoundTag tag = storage.get(id);
                         List<Tag> tags = path.get(tag);
                         if (!tags.isEmpty()) found = tags.get(0);
                    }

                    if (found != null) {
                        replacement = found.getAsString();
                    }
                } catch (Throwable t) {
                }
                mNbt.appendReplacement(sbNbt, java.util.regex.Matcher.quoteReplacement(replacement));
            }
            mNbt.appendTail(sbNbt);
            out = sbNbt.toString();
        } catch (Throwable ignored) {
        }

        try {
            java.util.regex.Pattern pEnt = java.util.regex.Pattern.compile("\\$\\{e:([^}]{1,200})\\}");
            java.util.regex.Matcher mEnt = pEnt.matcher(out);
            StringBuffer sbEnt = new StringBuffer();
            int replaced = 0;
            while (mEnt.find() && replaced < 16) {
                String selectorText = mEnt.group(1);
                String replacement = "";
                try {
                    EntitySelector selector = EntityArgument.entities().parse(new StringReader(selectorText));
                    Collection<? extends Entity> entities = selector.findEntities(evalSource);
                    StringBuilder names = new StringBuilder();
                    int count = 0;
                    for (Entity e : entities) {
                        if (count >= 10) {
                            if (names.length() > 0) {
                                names.append(", ");
                            }
                            names.append("...");
                            break;
                        }
                        String n = e.getName().getString();
                        if (n.length() > 64) {
                            n = n.substring(0, 64);
                        }
                        if (names.length() > 0) {
                            names.append(", ");
                        }
                        names.append(n);
                        count++;
                    }
                    replacement = names.toString();
                } catch (Throwable ignored) {
                }
                if (replacement.length() > 256) {
                    replacement = replacement.substring(0, 256);
                }
                mEnt.appendReplacement(sbEnt, java.util.regex.Matcher.quoteReplacement(replacement));
                replaced++;
            }
            mEnt.appendTail(sbEnt);
            out = sbEnt.toString();
        } catch (Throwable ignored) {
        }



        if (out != null) {
            out = out.replaceAll("(?i)&([0-9a-fk-or])", "§$1");
        }

        if (out.length() > 512) {
            out = out.substring(0, 512);
        }
        return out;
    }

    private static boolean canSendBillboardPacket(ServerPlayer target) {
        if (target == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        UUID id = target.getUUID();
        Long last = BILLBOARD_SEND_LAST_MS.get(id);
        if (last != null && now - last < BILLBOARD_SEND_MIN_INTERVAL_MS) {
            return false;
        }
        BILLBOARD_SEND_LAST_MS.put(id, now);
        return true;
    }

    private static void rememberWaypoint(String name, String billboardId, ResourceLocation dimension, double x, double y, double z, int rgb) {
        if (name == null || dimension == null) {
            return;
        }
        String key = name.toLowerCase(Locale.ROOT);
        LAST_WAYPOINTS.put(key, new WaypointRecord(name, billboardId, dimension, x, y, z, rgb));
    }

    private static WaypointRecord findWaypointRecord(String name) {
        if (name == null) {
            return null;
        }
        return LAST_WAYPOINTS.get(name.toLowerCase(Locale.ROOT));
    }

    private static final class BillboardPayload {
        private final String id;
        private final ResourceLocation dimension;
        private final double x;
        private final double y;
        private final double z;

        private BillboardPayload(String id, ResourceLocation dimension, double x, double y, double z) {
            this.id = id;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private static final class WaypointRecord {
        private final String name;
        private final String billboardId;
        private final ResourceLocation dimension;
        private final double x;
        private final double y;
        private final double z;
        private final int argb;

        private WaypointRecord(String name, String billboardId, ResourceLocation dimension, double x, double y, double z, int rgb) {
            this.name = name;
            this.billboardId = billboardId;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.argb = 0xFF000000 | (rgb & 0xFFFFFF);
        }
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, ?>> T attachCreatePosOptionalArgs(T playersArg) {
        RequiredArgumentBuilder<CommandSourceStack, String> icon = Commands.argument("wp_icon", StringArgumentType.string());
        icon.executes(ctx -> executeCreatePos(ctx, StringArgumentType.getString(ctx, "wp_icon"), null, null, true, false));

        RequiredArgumentBuilder<CommandSourceStack, String> color = Commands.argument("wp_color", StringArgumentType.string());
        color.executes(ctx -> executeCreatePos(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), null, true, false));

        RequiredArgumentBuilder<CommandSourceStack, String> origin = Commands.argument("wp_origin", StringArgumentType.word());
        origin.executes(ctx -> executeCreatePos(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), StringArgumentType.getString(ctx, "wp_origin"), true, false));

        RequiredArgumentBuilder<CommandSourceStack, Boolean> persistent = Commands.argument("wp_persistent", BoolArgumentType.bool());
        persistent.executes(ctx -> executeCreatePos(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), StringArgumentType.getString(ctx, "wp_origin"), BoolArgumentType.getBool(ctx, "wp_persistent"), false));
        persistent.then(Commands.argument("wp_announce", BoolArgumentType.bool())
                .executes(ctx -> executeCreatePos(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), StringArgumentType.getString(ctx, "wp_origin"), BoolArgumentType.getBool(ctx, "wp_persistent"), BoolArgumentType.getBool(ctx, "wp_announce"))));

        origin.then(persistent);
        color.then(origin);
        icon.then(color);
        playersArg.then(icon);
        return playersArg;
    }

    private static <T extends ArgumentBuilder<CommandSourceStack, ?>> T attachCreateEntityOptionalArgs(T playersArg) {
        RequiredArgumentBuilder<CommandSourceStack, String> icon = Commands.argument("wp_icon", StringArgumentType.string());
        icon.executes(ctx -> executeCreateEntity(ctx, StringArgumentType.getString(ctx, "wp_icon"), null, null, true, false));

        RequiredArgumentBuilder<CommandSourceStack, String> color = Commands.argument("wp_color", StringArgumentType.string());
        color.executes(ctx -> executeCreateEntity(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), null, true, false));

        RequiredArgumentBuilder<CommandSourceStack, String> origin = Commands.argument("wp_origin", StringArgumentType.word());
        origin.executes(ctx -> executeCreateEntity(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), StringArgumentType.getString(ctx, "wp_origin"), true, false));

        RequiredArgumentBuilder<CommandSourceStack, Boolean> persistent = Commands.argument("wp_persistent", BoolArgumentType.bool());
        persistent.executes(ctx -> executeCreateEntity(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), StringArgumentType.getString(ctx, "wp_origin"), BoolArgumentType.getBool(ctx, "wp_persistent"), false));
        persistent.then(Commands.argument("wp_announce", BoolArgumentType.bool())
                .executes(ctx -> executeCreateEntity(ctx, StringArgumentType.getString(ctx, "wp_icon"), StringArgumentType.getString(ctx, "wp_color"), StringArgumentType.getString(ctx, "wp_origin"), BoolArgumentType.getBool(ctx, "wp_persistent"), BoolArgumentType.getBool(ctx, "wp_announce"))));

        origin.then(persistent);
        color.then(origin);
        icon.then(color);
        playersArg.then(icon);
        return playersArg;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildCreatePosKeywordBranch() {
        ArgumentBuilder<CommandSourceStack, ?> playersBranch = Commands.argument("wp_players", EntityArgument.players())
                .executes(ctx -> executeCreatePos(ctx, null, null, null, true, false));
        attachCreatePosOptionalArgs(playersBranch);

        return Commands.literal("name")
                .then(Commands.argument("wp_name", StringArgumentType.string())
                        .then(Commands.literal("pos")
                                .then(Commands.argument("wp_pos", Vec3Argument.vec3())
                                        .then(Commands.literal("players")
                                                .then(playersBranch)))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildCreateEntityKeywordBranch() {
        ArgumentBuilder<CommandSourceStack, ?> playersBranch = Commands.argument("wp_players", EntityArgument.players())
                .executes(ctx -> executeCreateEntity(ctx, null, null, null, true, false));
        attachCreateEntityOptionalArgs(playersBranch);

        return Commands.literal("name")
                .then(Commands.argument("wp_name", StringArgumentType.string())
                        .then(Commands.literal("entities")
                                .then(Commands.argument("wp_entities", EntityArgument.entities())
                                        .then(Commands.literal("players")
                                                .then(playersBranch)))));
    }

    private static String buildCreatePayloadJson(String name, BlockPos pos, String dimension, int rgb, String icon, String origin, boolean persistent) {
        int storedX = pos.getX();
        int storedZ = pos.getZ();
        if (dimension != null && "minecraft:the_nether".equalsIgnoreCase(dimension)) {
            storedX = storedX * 8;
            storedZ = storedZ * 8;
        }

        WaypointPayload payload = new WaypointPayload();
        payload.name = name;
        payload.x = storedX;
        payload.y = pos.getY();
        payload.z = storedZ;
        payload.id = buildId(name, pos, dimension, icon);
        payload.icon = icon;
        payload.enable = true;
        payload.type = "Normal";
        payload.origin = origin;
        
        int safeRgb = rgb & 0xFFFFFF;
        payload.color = safeRgb;
        payload.r = (safeRgb >>> 16) & 0xFF;
        payload.g = (safeRgb >>> 8) & 0xFF;
        payload.b = safeRgb & 0xFF;
        
        payload.persistent = persistent;
        payload.dimensions = Collections.singletonList(dimension);

        return GSON.toJson(payload);
    }

    private static String buildId(String name, BlockPos pos, String dimension, String contentHashSource) {
        int storedX = pos.getX();
        int storedZ = pos.getZ();
        if (dimension != null && "minecraft:the_nether".equalsIgnoreCase(dimension)) {
            storedX = storedX * 8;
            storedZ = storedZ * 8;
        }
        String raw = name + "_" + storedX + "," + pos.getY() + "," + storedZ;
        if (contentHashSource != null) {
            raw += "_" + Integer.toHexString(contentHashSource.hashCode());
        }
        return cssSafe(raw);
    }

    private static int parseRgb(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        String s = value.trim();
        if (s.isEmpty()) {
            return fallback;
        }

        try {
            if (s.startsWith("#")) {
                s = s.substring(1);
                return (int) Long.parseLong(s, 16) & 0xFFFFFF;
            }
            if (s.startsWith("0x") || s.startsWith("0X")) {
                s = s.substring(2);
                return (int) Long.parseLong(s, 16) & 0xFFFFFF;
            }
            if (s.length() == 6 && s.chars().allMatch(ch -> Character.digit(ch, 16) != -1)) {
                return (int) Long.parseLong(s, 16) & 0xFFFFFF;
            }
            return Integer.parseInt(s) & 0xFFFFFF;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String parseIcon(String value, String fallback) {
        String s = value == null ? "" : value.trim();
        if (s.isEmpty()) {
            return fallback;
        }
        String normalized = s.toLowerCase(Locale.ROOT);
        if (!normalized.contains(":")) {
            String mapped;
            switch (normalized) {
                case "waypoint":
                case "default":
                    mapped = "journeymap:ui/img/waypoint-icon.png";
                    break;
                case "death":
                case "deathpoint":
                    mapped = "journeymap:ui/img/waypoint-death-icon.png";
                    break;
                case "dot":
                    mapped = "journeymap:ui/img/marker-dot-32.png";
                    break;
                case "dot_arrow":
                case "dot-arrow":
                    mapped = "journeymap:ui/img/marker-dot-arrow-32.png";
                    break;
                case "chevron":
                    mapped = "journeymap:ui/img/marker-chevron-32.png";
                    break;
                case "grid":
                    mapped = "journeymap:ui/img/grid.png";
                    break;
                case "grid_region":
                case "grid-region":
                    mapped = "journeymap:ui/img/grid-region.png";
                    break;
                case "region":
                    mapped = "journeymap:ui/img/region.png";
                    break;
                default:
                    mapped = null;
                    break;
            }
            if (mapped == null) {
                return fallback;
            }
            ResourceLocation mappedRl = ResourceLocation.tryParse(mapped);
            return mappedRl == null ? fallback : mappedRl.toString();
        }
        ResourceLocation rl = ResourceLocation.tryParse(normalized);
        return rl == null ? fallback : rl.toString();
    }

    private static String parseOrigin(String originArg) {
        if (originArg == null || originArg.isBlank()) {
            return DEFAULT_ORIGIN;
        }
        String o = originArg.trim().toLowerCase(Locale.ROOT);
        if ("server".equals(o) || "command".equals(o) || "external".equals(o) || "external-force".equals(o) || "temp".equals(o)) {
            return o;
        }
        return DEFAULT_ORIGIN;
    }

    private static String cssSafe(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[^\\w\\p{L}]+", "-");
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static final class WaypointPayload {
        String id;
        String name;
        String icon;
        boolean enable;
        String type;
        String origin;
        int x;
        int y;
        int z;
        int r;
        int g;
        int b;
        Integer color;
        boolean persistent;
        List<String> dimensions;
    }
}
