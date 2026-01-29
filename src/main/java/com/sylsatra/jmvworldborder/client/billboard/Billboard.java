package com.sylsatra.jmvworldborder.client.billboard;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

public final class Billboard {
    public enum Kind {
        TEXT,
        TEXTURE
    }

    public final String id;
    public final ResourceLocation dimension;
    public final double x;
    public final double y;
    public final double z;
    public final Kind kind;
    public final String text;
    public final ResourceLocation texture;
    public final int argb;
    public final float scale;
    public final float yOffset;
    public final long expiresAtMs;
    public final long lastUpdateMs;

    public final List<String> cachedLines;
    public final int cachedMaxLineWidth;

    public final int texWidth;
    public final int texHeight;

    public Billboard(String id,
                     ResourceLocation dimension,
                     double x,
                     double y,
                     double z,
                     Kind kind,
                     String text,
                     ResourceLocation texture,
                     int argb,
                     float scale,
                     float yOffset,
                     long expiresAtMs,
                     long lastUpdateMs,
                     List<String> cachedLines,
                     int cachedMaxLineWidth,
                     int texWidth,
                     int texHeight) {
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
        this.expiresAtMs = expiresAtMs;
        this.lastUpdateMs = lastUpdateMs;
        this.cachedLines = cachedLines;
        this.cachedMaxLineWidth = cachedMaxLineWidth;
        this.texWidth = texWidth;
        this.texHeight = texHeight;
    }
}
