package com.sylsatra.jmvworldborder.network;

import com.sylsatra.jmvworldborder.JmvWorldBorderMod;
import com.sylsatra.jmvworldborder.network.packet.JmvBillboardActionS2CPacket;
import com.sylsatra.jmvworldborder.network.packet.JmvWaypointActionS2CPacket;
import com.sylsatra.jmvworldborder.network.packet.PlaceSharedWaypointC2SPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class JmvWbNetwork {
    private static final String PROTOCOL_VERSION = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(JmvWorldBorderMod.MOD_ID, "main"))
            .networkProtocolVersion(() -> PROTOCOL_VERSION)
            .clientAcceptedVersions(PROTOCOL_VERSION::equals)
            .serverAcceptedVersions(PROTOCOL_VERSION::equals)
            .simpleChannel();

    private static int packetId = 0;

    private JmvWbNetwork() {
    }

    public static void init() {
        CHANNEL.messageBuilder(PlaceSharedWaypointC2SPacket.class, packetId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(PlaceSharedWaypointC2SPacket::encode)
                .decoder(PlaceSharedWaypointC2SPacket::decode)
                .consumerMainThread(PlaceSharedWaypointC2SPacket::handle)
                .add();

        CHANNEL.messageBuilder(JmvWaypointActionS2CPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(JmvWaypointActionS2CPacket::encode)
                .decoder(JmvWaypointActionS2CPacket::decode)
                .consumerMainThread(JmvWaypointActionS2CPacket::handle)
                .add();

        CHANNEL.messageBuilder(JmvBillboardActionS2CPacket.class, packetId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(JmvBillboardActionS2CPacket::encode)
                .decoder(JmvBillboardActionS2CPacket::decode)
                .consumerMainThread(JmvBillboardActionS2CPacket::handle)
                .add();
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
