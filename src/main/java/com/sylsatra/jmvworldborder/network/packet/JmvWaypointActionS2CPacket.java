package com.sylsatra.jmvworldborder.network.packet;

import com.sylsatra.jmvworldborder.client.JmvWaypointClientHandler;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public final class JmvWaypointActionS2CPacket {
    private final List<String> waypointJsons;
    private final String action;
    private final boolean announce;

    public JmvWaypointActionS2CPacket(List<String> waypointJsons, String action, boolean announce) {
        this.waypointJsons = waypointJsons;
        this.action = action;
        this.announce = announce;
    }

    public static void encode(JmvWaypointActionS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.waypointJsons.size());
        for (String json : msg.waypointJsons) {
            buf.writeUtf(json);
        }
        buf.writeUtf(msg.action);
        buf.writeBoolean(msg.announce);
    }

    public static JmvWaypointActionS2CPacket decode(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<String> waypointJsons = new ArrayList<>(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            waypointJsons.add(buf.readUtf());
        }
        String action = buf.readUtf();
        boolean announce = buf.readBoolean();
        return new JmvWaypointActionS2CPacket(waypointJsons, action, announce);
    }

    public static void handle(JmvWaypointActionS2CPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> JmvWaypointClientHandler.handleWaypointAction(msg.waypointJsons, msg.action, msg.announce));
        ctx.setPacketHandled(true);
    }
}
