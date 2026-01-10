package com.sylsatra.jmvworldborder.network.packet;

import com.sylsatra.jmvworldborder.network.JmvWbNetwork;
import com.sylsatra.jmvworldborder.network.Audience;
import com.sylsatra.jmvworldborder.server.SharedWaypointExpiryManager;
import java.awt.Color;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.scores.Team;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.server.ServerLifecycleHooks;
import net.minecraft.network.FriendlyByteBuf;

import java.util.function.Supplier;

public final class PlaceSharedWaypointC2SPacket {
    private final BlockPos pos;
    private final ResourceLocation dimension;
    private final String name;
    private final int rgb;
    private final Audience audience;
    private final int ttlSeconds;

    private static final String DEFAULT_ICON = "journeymap:ui/img/waypoint-icon.png";
    private static final String ORIGIN = "external-force";

    public PlaceSharedWaypointC2SPacket(BlockPos pos, ResourceLocation dimension, String name, int rgb, Audience audience, int ttlSeconds) {
        this.pos = pos;
        this.dimension = dimension;
        this.name = name;
        this.rgb = rgb;
        this.audience = audience;
        this.ttlSeconds = ttlSeconds;
    }

    public static void encode(PlaceSharedWaypointC2SPacket msg, FriendlyByteBuf buf) {
        buf.writeBlockPos(msg.pos);
        buf.writeResourceLocation(msg.dimension);
        buf.writeUtf(msg.name);
        buf.writeInt(msg.rgb);
        buf.writeEnum(msg.audience);
        buf.writeVarInt(msg.ttlSeconds);
    }

    public static PlaceSharedWaypointC2SPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        ResourceLocation dim = buf.readResourceLocation();
        String name = buf.readUtf();
        int rgb = buf.readInt();
        Audience audience = buf.readEnum(Audience.class);
        int ttlSeconds = buf.readVarInt();
        return new PlaceSharedWaypointC2SPacket(pos, dim, name, rgb, audience, ttlSeconds);
    }

    public static void handle(PlaceSharedWaypointC2SPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender == null) {
                return;
            }

            ResourceKey<Level> senderDim = sender.level().dimension();
            ResourceLocation targetDimId = msg.dimension != null ? msg.dimension : senderDim.location();
            Team senderTeam = sender.getTeam();

            List<ServerPlayer> targets = Objects.requireNonNull(ServerLifecycleHooks.getCurrentServer())
                    .getPlayerList()
                    .getPlayers()
                    .stream()
                    .filter(p -> p.level().dimension().location().equals(targetDimId))
                    .collect(Collectors.toList());

            if (msg.audience == Audience.TEAM) {
                if (senderTeam == null) {
                    targets = List.of(sender);
                } else {
                    targets = targets.stream().filter(p -> Objects.equals(senderTeam, p.getTeam())).collect(Collectors.toList());
                }
            }

            String dim = targetDimId.toString();
            String json = buildCreatePayloadJson(msg.name, msg.pos, dim, msg.rgb, DEFAULT_ICON, ORIGIN, false);
            String id = extractIdFromPayload(json);

            for (ServerPlayer target : targets) {
                JmvWbNetwork.sendToPlayer(target, new JmvWaypointActionS2CPacket(Collections.singletonList(json), "create", false));
            }

            if (id != null) {
                SharedWaypointExpiryManager.scheduleExpire(msg.ttlSeconds, id, targets);
            }
        });
        ctx.setPacketHandled(true);
    }

    private static String buildCreatePayloadJson(String name, BlockPos pos, String dimension, int rgb, String icon, String origin, boolean persistent) {
        int storedX = pos.getX();
        int storedZ = pos.getZ();
        if (dimension != null && "minecraft:the_nether".equalsIgnoreCase(dimension)) {
            storedX = storedX * 8;
            storedZ = storedZ * 8;
        }

        Color color = new Color(rgb & 0xFFFFFF);
        String id = name + "_" + storedX + "," + pos.getY() + "," + storedZ;

        return "{"
                + "\"id\":\"" + escapeJson(id) + "\""
                + ",\"name\":\"" + escapeJson(name) + "\""
                + ",\"icon\":\"" + escapeJson(icon) + "\""
                + ",\"enable\":true"
                + ",\"type\":\"Normal\""
                + ",\"origin\":\"" + escapeJson(origin) + "\""
                + ",\"x\":" + storedX
                + ",\"y\":" + pos.getY()
                + ",\"z\":" + storedZ
                + ",\"r\":" + color.getRed()
                + ",\"g\":" + color.getGreen()
                + ",\"b\":" + color.getBlue()
                + ",\"persistent\":" + (persistent ? "true" : "false")
                + ",\"dimensions\":[\"" + escapeJson(dimension) + "\"]"
                + "}";
    }

    private static String extractIdFromPayload(String json) {
        if (json == null) {
            return null;
        }
        int idx = json.indexOf("\"id\":\"");
        if (idx < 0) {
            return null;
        }
        int start = idx + "\"id\":\"".length();
        int end = json.indexOf('"', start);
        if (end < 0) {
            return null;
        }
        return json.substring(start, end);
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
