package com.sylsatra.jmvworldborder.network.packet;

import com.sylsatra.jmvworldborder.client.billboard.BillboardManager;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

public final class JmvBillboardActionS2CPacket {
    public enum Action {
        UPSERT,
        REMOVE,
        REMOVE_MATCHING,
        CLEAR
    }

    public enum Kind {
        TEXT,
        TEXTURE
    }

    private static final int MAX_ID_LEN = 64;
    private static final int MAX_TEXT_LEN = 512;
    private static final int MAX_RL_LEN = 256;
    private static final int MAX_PATTERN_LEN = 256;

    private final Action action;

    private final String id;
    private final ResourceLocation dimension;
    private final double x;
    private final double y;
    private final double z;
    private final Kind kind;
    private final String text;
    private final String texture;
    private final int argb;
    private final float scale;
    private final float yOffset;
    private final int ttlSeconds;

    private JmvBillboardActionS2CPacket(Action action,
                                       String id,
                                       ResourceLocation dimension,
                                       double x,
                                       double y,
                                       double z,
                                       Kind kind,
                                       String text,
                                       String texture,
                                       int argb,
                                       float scale,
                                       float yOffset,
                                       int ttlSeconds) {
        this.action = action;
        this.id = id;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.kind = kind;
        this.text = text;
        this.texture = texture;
        this.argb = argb;
        this.scale = scale;
        this.yOffset = yOffset;
        this.ttlSeconds = ttlSeconds;
    }

    public static JmvBillboardActionS2CPacket upsertText(String id, ResourceLocation dimension, double x, double y, double z, String text, int argb, float scale, float yOffset, int ttlSeconds) {
        return new JmvBillboardActionS2CPacket(Action.UPSERT, id, dimension, x, y, z, Kind.TEXT, text, null, argb, scale, yOffset, ttlSeconds);
    }

    public static JmvBillboardActionS2CPacket upsertTexture(String id, ResourceLocation dimension, double x, double y, double z, String texture, int argb, float scale, float yOffset, int ttlSeconds) {
        return new JmvBillboardActionS2CPacket(Action.UPSERT, id, dimension, x, y, z, Kind.TEXTURE, null, texture, argb, scale, yOffset, ttlSeconds);
    }

    public static JmvBillboardActionS2CPacket remove(String id) {
        return new JmvBillboardActionS2CPacket(Action.REMOVE, id, null, 0, 0, 0, null, null, null, 0, 0, 0, 0);
    }

    public static JmvBillboardActionS2CPacket removeMatching(String pattern) {
        return new JmvBillboardActionS2CPacket(Action.REMOVE_MATCHING, pattern, null, 0, 0, 0, null, null, null, 0, 0, 0, 0);
    }

    public static JmvBillboardActionS2CPacket clear() {
        return new JmvBillboardActionS2CPacket(Action.CLEAR, null, null, 0, 0, 0, null, null, null, 0, 0, 0, 0);
    }

    public static void encode(JmvBillboardActionS2CPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.action);
        if (msg.action == Action.REMOVE) {
            buf.writeUtf(msg.id, MAX_ID_LEN);
            return;
        }
        if (msg.action == Action.REMOVE_MATCHING) {
            buf.writeUtf(msg.id != null ? msg.id : "", MAX_PATTERN_LEN);
            return;
        }
        if (msg.action == Action.CLEAR) {
            return;
        }

        buf.writeUtf(msg.id, MAX_ID_LEN);
        buf.writeResourceLocation(msg.dimension);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeEnum(msg.kind);
        if (msg.kind == Kind.TEXT) {
            buf.writeUtf(msg.text != null ? msg.text : "", MAX_TEXT_LEN);
        } else {
            buf.writeUtf(msg.texture != null ? msg.texture : "", MAX_RL_LEN);
        }
        buf.writeInt(msg.argb);
        buf.writeFloat(msg.scale);
        buf.writeFloat(msg.yOffset);
        buf.writeVarInt(msg.ttlSeconds);
    }

    public static JmvBillboardActionS2CPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        if (action == Action.REMOVE) {
            String id = buf.readUtf(MAX_ID_LEN);
            return remove(id);
        }
        if (action == Action.REMOVE_MATCHING) {
            String pattern = buf.readUtf(MAX_PATTERN_LEN);
            return removeMatching(pattern);
        }
        if (action == Action.CLEAR) {
            return clear();
        }

        String id = buf.readUtf(MAX_ID_LEN);
        ResourceLocation dimension = buf.readResourceLocation();
        double x = buf.readDouble();
        double y = buf.readDouble();
        double z = buf.readDouble();
        Kind kind = buf.readEnum(Kind.class);
        String text = null;
        String texture = null;
        if (kind == Kind.TEXT) {
            text = buf.readUtf(MAX_TEXT_LEN);
        } else {
            texture = buf.readUtf(MAX_RL_LEN);
        }
        int argb = buf.readInt();
        float scale = buf.readFloat();
        float yOffset = buf.readFloat();
        int ttlSeconds = buf.readVarInt();
        return new JmvBillboardActionS2CPacket(Action.UPSERT, id, dimension, x, y, z, kind, text, texture, argb, scale, yOffset, ttlSeconds);
    }

    public static void handle(JmvBillboardActionS2CPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> BillboardManager.handlePacket(msg));
        ctx.setPacketHandled(true);
    }

    public Action getAction() {
        return action;
    }

    public String getId() {
        return id;
    }

    public ResourceLocation getDimension() {
        return dimension;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getZ() {
        return z;
    }

    public Kind getKind() {
        return kind;
    }

    public String getText() {
        return text;
    }

    public String getTexture() {
        return texture;
    }

    public int getArgb() {
        return argb;
    }

    public float getScale() {
        return scale;
    }

    public float getYOffset() {
        return yOffset;
    }

    public int getTtlSeconds() {
        return ttlSeconds;
    }
}
