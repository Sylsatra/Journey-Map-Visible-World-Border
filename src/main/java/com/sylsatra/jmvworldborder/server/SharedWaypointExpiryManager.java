package com.sylsatra.jmvworldborder.server;

import com.sylsatra.jmvworldborder.network.JmvWbNetwork;
import com.sylsatra.jmvworldborder.network.packet.JmvWaypointActionS2CPacket;
import java.util.Collections;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

@Mod.EventBusSubscriber(modid = com.sylsatra.jmvworldborder.JmvWorldBorderMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SharedWaypointExpiryManager {
    private static final ConcurrentHashMap<String, Expiry> EXPIRIES = new ConcurrentHashMap<>();

    private SharedWaypointExpiryManager() {
    }

    public static void scheduleExpire(int ttlSeconds, String waypointId, Collection<ServerPlayer> targets) {
        if (ttlSeconds <= 0) {
            return;
        }
        if (targets == null || targets.isEmpty()) {
            return;
        }

        long expiresAt = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(ttlSeconds);
        String key = key(waypointId);
        Set<UUID> uuids = new HashSet<>();
        for (ServerPlayer target : targets) {
            uuids.add(target.getUUID());
        }
        EXPIRIES.put(key, new Expiry(expiresAt, waypointId, uuids));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (EXPIRIES.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        for (Expiry expiry : EXPIRIES.values()) {
            if (expiry.expiresAtMillis > now) {
                continue;
            }

            String k = key(expiry.waypointId);
            if (EXPIRIES.remove(k, expiry)) {
                expireNow(expiry);
            }
        }
    }

    private static void expireNow(Expiry expiry) {
        if (ServerLifecycleHooks.getCurrentServer() == null) {
            return;
        }

        String json = "{\"id\":\"" + escapeJson(expiry.waypointId) + "\"}";
        JmvWaypointActionS2CPacket packet = new JmvWaypointActionS2CPacket(Collections.singletonList(json), "delete", false);

        for (UUID uuid : expiry.recipientUuids) {
            ServerPlayer player = ServerLifecycleHooks.getCurrentServer().getPlayerList().getPlayer(uuid);
            if (player == null) {
                continue;
            }
            JmvWbNetwork.sendToPlayer(player, packet);
        }
    }

    private static String key(String waypointId) {
        return waypointId;
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record Expiry(long expiresAtMillis, String waypointId, Set<UUID> recipientUuids) {
    }
}
