package com.sylsatra.jmvworldborder.client.billboard;

import com.sylsatra.jmvworldborder.network.packet.JmvBillboardActionS2CPacket;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.resources.ResourceLocation;

public final class BillboardManager {
    public static boolean enabled = true;
    public static boolean requireDirectLook = false;

    public static int maxRenderDistanceBlocks = 256;
    public static int maxRenderedPerFrame = 64;

    public static int maxTextChars = 512;
    public static int maxTextLines = 16;
    public static int maxTextureWidth = 4096;
    public static int maxTextureHeight = 4096;

    private static final long MIN_UPDATE_INTERVAL_MS = 50;
    private static final int MAX_TOTAL_BILLBOARDS = 2000;

    private static final Map<String, Billboard> BILLBOARDS = new HashMap<>();
    private static final Map<ResourceLocation, TextureCheck> TEXTURE_CHECK_CACHE = new HashMap<>();

    private BillboardManager() {
    }

    public static void handlePacket(JmvBillboardActionS2CPacket msg) {
        if (msg == null) {
            return;
        }
        if (msg.getAction() == JmvBillboardActionS2CPacket.Action.CLEAR) {
            BILLBOARDS.clear();
            return;
        }
        if (msg.getAction() == JmvBillboardActionS2CPacket.Action.REMOVE) {
            if (msg.getId() != null) {
                BILLBOARDS.remove(msg.getId());
            }
            return;
        }
        if (msg.getAction() == JmvBillboardActionS2CPacket.Action.REMOVE_MATCHING) {
            String patternText = msg.getId();
            if (patternText == null || patternText.isBlank()) {
                return;
            }
            java.util.regex.Pattern pattern;
            try {
                pattern = java.util.regex.Pattern.compile(patternText);
            } catch (Throwable ignored) {
                return;
            }
            if (BILLBOARDS.isEmpty()) {
                return;
            }
            for (String id : new ArrayList<>(BILLBOARDS.keySet())) {
                try {
                    if (id != null && pattern.matcher(id).matches()) {
                        BILLBOARDS.remove(id);
                    }
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        if (msg.getAction() != JmvBillboardActionS2CPacket.Action.UPSERT) {
            return;
        }

        String id = msg.getId();
        if (id == null || id.isBlank()) {
            return;
        }

        long now = System.currentTimeMillis();
        Billboard existing = BILLBOARDS.get(id);
        if (existing != null && now - existing.lastUpdateMs < MIN_UPDATE_INTERVAL_MS) {
            return;
        }

        ResourceLocation dim = msg.getDimension();
        if (dim == null) {
            return;
        }

        Billboard.Kind kind;
        String text = null;
        ResourceLocation texture = null;
        if (msg.getKind() == JmvBillboardActionS2CPacket.Kind.TEXT) {
            kind = Billboard.Kind.TEXT;
            text = msg.getText();
            if (text == null) {
                text = "";
            }
            text = clampText(text);
        } else if (msg.getKind() == JmvBillboardActionS2CPacket.Kind.TEXTURE) {
            kind = Billboard.Kind.TEXTURE;
            String s = msg.getTexture();
            if (s == null || s.isBlank()) {
                return;
            }
            texture = ResourceLocation.tryParse(s);
            if (texture == null) {
                return;
            }
            texture = resolveTextureLocation(texture);
            if (texture == null) {
                return;
            }
            if (!isTextureAllowed(texture)) {
                return;
            }
        } else {
            return;
        }

        float scale = msg.getScale();
        if (!(scale > 0)) {
            scale = 1.0f;
        }

        float yOffset = msg.getYOffset();
        if (Float.isNaN(yOffset) || Float.isInfinite(yOffset)) {
            yOffset = 0.0f;
        }

        int ttlSeconds = msg.getTtlSeconds();
        long expiresAtMs = ttlSeconds > 0 ? now + (ttlSeconds * 1000L) : 0L;

        List<String> lines = Collections.emptyList();
        int maxLineWidth = 0;
        if (kind == Billboard.Kind.TEXT) {
            TextCache cache = buildTextCache(text);
            lines = cache.lines;
            maxLineWidth = cache.maxWidth;
        }

        int texW = -1;
        int texH = -1;
        if (kind == Billboard.Kind.TEXTURE && texture != null) {
            TextureCheck check = TEXTURE_CHECK_CACHE.get(texture);
            if (check != null && check.allowed) {
                texW = check.width;
                texH = check.height;
            }
        }

        Billboard bb = new Billboard(
                id,
                dim,
                msg.getX(),
                msg.getY(),
                msg.getZ(),
                kind,
                text,
                texture,
                msg.getArgb(),
                scale,
                yOffset,
                expiresAtMs,
                now,
                lines,
                maxLineWidth,
                texW,
                texH
        );

        if (BILLBOARDS.size() >= MAX_TOTAL_BILLBOARDS && !BILLBOARDS.containsKey(id)) {
            evictOldest();
        }
        BILLBOARDS.put(id, bb);
    }

    public static List<Billboard> snapshot() {
        if (BILLBOARDS.isEmpty()) {
            return Collections.emptyList();
        }
        return new ArrayList<>(BILLBOARDS.values());
    }

    public static void onClientTick() {
        if (BILLBOARDS.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Billboard>> it = BILLBOARDS.entrySet().iterator();
        while (it.hasNext()) {
            Billboard bb = it.next().getValue();
            if (bb.expiresAtMs > 0 && now >= bb.expiresAtMs) {
                it.remove();
            }
        }
    }

    private static String clampText(String text) {
        String t = text;
        if (t.length() > maxTextChars) {
            t = t.substring(0, maxTextChars);
        }
        return t;
    }

    private static TextCache buildTextCache(String text) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;

        List<String> out = new ArrayList<>();
        int maxWidth = 0;

        if (text == null || text.isEmpty()) {
            return new TextCache(out, 0);
        }

        String[] rawLines = text.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1);
        for (String raw : rawLines) {
            if (out.size() >= maxTextLines) {
                break;
            }
            String line = raw;
            if (line.length() > maxTextChars) {
                line = line.substring(0, maxTextChars);
            }
            out.add(line);
            maxWidth = Math.max(maxWidth, font.width(line));
        }

        return new TextCache(out, maxWidth);
    }

    private static boolean isTextureAllowed(ResourceLocation rl) {
        TextureCheck cached = TEXTURE_CHECK_CACHE.get(rl);
        if (cached != null) {
            return cached.allowed;
        }

        boolean allowed = false;
        int w = -1;
        int h = -1;

        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getResourceManager() == null) {
                TEXTURE_CHECK_CACHE.put(rl, new TextureCheck(false, -1, -1));
                return false;
            }
            var resOpt = mc.getResourceManager().getResource(rl);
            if (resOpt.isEmpty()) {
                TEXTURE_CHECK_CACHE.put(rl, new TextureCheck(false, -1, -1));
                return false;
            }

            try (InputStream in = resOpt.get().open()) {
                NativeImage img = NativeImage.read(in);
                try {
                    w = img.getWidth();
                    h = img.getHeight();
                    allowed = (w > 0 && h > 0 && w <= maxTextureWidth && h <= maxTextureHeight);
                } finally {
                    img.close();
                }
            }
        } catch (Throwable ignored) {
            allowed = false;
        }

        TEXTURE_CHECK_CACHE.put(rl, new TextureCheck(allowed, w, h));
        return allowed;
    }

    private static ResourceLocation resolveTextureLocation(ResourceLocation rl) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getResourceManager() == null) {
                return rl;
            }
            if (mc.getResourceManager().getResource(rl).isPresent()) {
                return rl;
            }

            if ("minecraft".equals(rl.getNamespace())) {
                String p = rl.getPath();
                if (p.endsWith("textures/item/compass.png")) {
                    ResourceLocation alt = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/item/compass_00.png");
                    if (mc.getResourceManager().getResource(alt).isPresent()) {
                        return alt;
                    }
                }
                if (p.endsWith("textures/item/clock.png")) {
                    ResourceLocation alt = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/item/clock_00.png");
                    if (mc.getResourceManager().getResource(alt).isPresent()) {
                        return alt;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return rl;
    }

    private static void evictOldest() {
        if (BILLBOARDS.isEmpty()) {
            return;
        }
        String oldestId = null;
        long oldestTs = Long.MAX_VALUE;
        for (Billboard bb : BILLBOARDS.values()) {
            if (bb.lastUpdateMs < oldestTs) {
                oldestTs = bb.lastUpdateMs;
                oldestId = bb.id;
            }
        }
        if (oldestId != null) {
            BILLBOARDS.remove(oldestId);
        }
    }

    public static final class TextureCheck {
        public final boolean allowed;
        public final int width;
        public final int height;

        public TextureCheck(boolean allowed, int width, int height) {
            this.allowed = allowed;
            this.width = width;
            this.height = height;
        }
    }

    private static final class TextCache {
        private final List<String> lines;
        private final int maxWidth;

        private TextCache(List<String> lines, int maxWidth) {
            this.lines = Objects.requireNonNull(lines);
            this.maxWidth = maxWidth;
        }
    }
}
