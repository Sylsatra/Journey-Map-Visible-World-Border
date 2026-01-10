package com.sylsatra.jmvworldborder.journeymap;

import com.sylsatra.jmvworldborder.JmvWorldBorderMod;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import journeymap.client.api.IClientAPI;
import journeymap.client.api.display.Context;
import journeymap.client.api.display.PolygonOverlay;
import journeymap.client.api.model.MapPolygon;
import journeymap.client.api.model.ShapeProperties;
import journeymap.client.api.util.UIState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;

import com.sylsatra.jmvworldborder.journeymap.DirectionLineMode;

public final class WorldBorderOverlayController {
    private final IClientAPI api;

    private PolygonOverlay outsideCurrent;
    private PolygonOverlay outsideFinal;
    private PolygonOverlay currentBorderLine;
    private PolygonOverlay finalBorderLine;
    private PolygonOverlay directionLine;
    private final List<PolygonOverlay> directionPulses = new ArrayList<>();

    private String lastBorderKey;
    private String lastDirectionKey;
    private long lastPulseUpdateMs;
    private long lastBorderRefreshMs;
    private long lastOverlayReshowMs;
    private int overlaySerial;

    public WorldBorderOverlayController(IClientAPI api) {
        this.api = api;
    }

    public void clear() {
        clearBorder();
        clearDirectionLine();
        lastBorderKey = null;
    }

    private void clearBorder() {
        if (outsideCurrent != null) {
            api.remove(outsideCurrent);
            outsideCurrent = null;
        }
        if (outsideFinal != null) {
            api.remove(outsideFinal);
            outsideFinal = null;
        }
        if (currentBorderLine != null) {
            api.remove(currentBorderLine);
            currentBorderLine = null;
        }
        if (finalBorderLine != null) {
            api.remove(finalBorderLine);
            finalBorderLine = null;
        }
    }

    private void clearDirectionLine() {
        if (directionLine != null) {
            api.remove(directionLine);
            directionLine = null;
        }
        if (!directionPulses.isEmpty()) {
            for (PolygonOverlay overlay : directionPulses) {
                api.remove(overlay);
            }
            directionPulses.clear();
        }
        lastDirectionKey = null;
        lastPulseUpdateMs = 0L;
    }

    public void onDisplayUpdate(UIState uiState) {
        if (uiState == null || !uiState.active) {
            return;
        }

        JmvWbOptions.initOnce();
        if (!JmvWbOptions.enabled.get()) {
            clear();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        if (!mc.level.dimension().equals(uiState.dimension)) {
            return;
        }

        WorldBorder border = mc.level.getWorldBorder();
        double centerX = border.getCenterX();
        double centerZ = border.getCenterZ();
        double currentSize = border.getSize();
        double targetSize = border.getLerpTarget();

        Rect currentRect = Rect.fromBorder(centerX, centerZ, currentSize);
        Rect targetRect = Rect.fromBorder(centerX, centerZ, targetSize);

        Rect viewRect = Rect.fromAabbOrFallback(uiState.blockBounds, Rect.union(currentRect, targetRect)).expand(64);

        String borderKey = uiState.dimension.location()
                + ";" + centerX + ";" + centerZ
                + ";" + currentSize + ";" + targetSize
                + ";" + boundsKey(uiState.blockBounds)
                + ";" + JmvWbOptions.shadeOutsideCurrent.get() + ";" + JmvWbOptions.outsideOpacity.get()
                + ";" + JmvWbOptions.shadeOutsideFinal.get() + ";" + JmvWbOptions.finalOpacity.get()
                + ";" + JmvWbOptions.currentBorderLineEnabled.get() + ";" + JmvWbOptions.currentBorderLineOpacity.get() + ";" + JmvWbOptions.currentBorderLineWidth.get()
                + ";" + JmvWbOptions.finalBorderLineEnabled.get() + ";" + JmvWbOptions.finalBorderLineOpacity.get() + ";" + JmvWbOptions.finalBorderLineWidth.get();
        boolean borderChanged = !borderKey.equals(lastBorderKey);
        if (borderChanged) {
            lastBorderKey = borderKey;
            clearBorder();
        }

        int y = 0;

        double px = mc.player != null ? mc.player.getX() : centerX;
        double pz = mc.player != null ? mc.player.getZ() : centerZ;

        if (borderChanged && JmvWbOptions.shadeOutsideCurrent.get()) {
            Rect insideView = Rect.intersection(viewRect, currentRect);
            if (insideView != null && insideView.equals(viewRect)) {
            } else {
                ShapeProperties props = new ShapeProperties()
                        .setFillColor(0xFF0000)
                        .setFillOpacity(JmvWbOptions.outsideOpacity.get())
                        .setStrokeOpacity(0.0f)
                        .setStrokeWidth(0.0f);

                if (insideView == null) {
                    outsideCurrent = new PolygonOverlay(
                            JmvWorldBorderMod.MOD_ID,
                            "outside-current-" + (overlaySerial++),
                            uiState.dimension,
                            props,
                            viewRect.toPerimeterPolygon(y, px, pz)
                    );
                } else {
                    outsideCurrent = new PolygonOverlay(
                            JmvWorldBorderMod.MOD_ID,
                            "outside-current-" + (overlaySerial++),
                            uiState.dimension,
                            props,
                            viewRect.toPerimeterPolygon(y, px, pz),
                            List.of(insideView.toCounterClockwisePolygon(y))
                    );
                }
                outsideCurrent.setActiveUIs(EnumSet.of(Context.UI.Minimap, Context.UI.Fullscreen));
                outsideCurrent.setDisplayOrder(-100);

                try {
                    api.show(outsideCurrent);
                } catch (Exception ignored) {
                }
            }
        }

        if (borderChanged && JmvWbOptions.shadeOutsideFinal.get()) {
            if (targetSize >= currentSize) {
            } else {
                Rect inTarget = Rect.intersection(viewRect, targetRect);
                if (inTarget == null) {
                } else {
                    ShapeProperties props = new ShapeProperties()
                            .setFillColor(0xA0A0A0)
                            .setFillOpacity(JmvWbOptions.finalOpacity.get())
                            .setStrokeOpacity(0.0f)
                            .setStrokeWidth(0.0f);

                    outsideFinal = new PolygonOverlay(
                            JmvWorldBorderMod.MOD_ID,
                            "outside-final-" + (overlaySerial++),
                            uiState.dimension,
                            props,
                            inTarget.toPerimeterPolygon(y, px, pz)
                    );
                    outsideFinal.setActiveUIs(EnumSet.of(Context.UI.Minimap, Context.UI.Fullscreen));
                    outsideFinal.setDisplayOrder(-99);

                    try {
                        api.show(outsideFinal);
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        if (borderChanged && JmvWbOptions.currentBorderLineEnabled.get()) {
            ShapeProperties props = new ShapeProperties()
                    .setStrokeColor(0xFF0000)
                    .setStrokeOpacity(JmvWbOptions.currentBorderLineOpacity.get())
                    .setStrokeWidth((float)Math.max(1, JmvWbOptions.currentBorderLineWidth.get()))
                    .setFillOpacity(0.0f);

            currentBorderLine = new PolygonOverlay(
                    JmvWorldBorderMod.MOD_ID,
                    "current-border-line-" + (overlaySerial++),
                    uiState.dimension,
                    props,
                    currentRect.toPerimeterPolygon(y, px, pz)
            );
            currentBorderLine.setActiveUIs(EnumSet.of(Context.UI.Minimap, Context.UI.Fullscreen));
            currentBorderLine.setDisplayOrder(-95);

            try {
                api.show(currentBorderLine);
            } catch (Exception ignored) {
            }
        }

        if (borderChanged && JmvWbOptions.finalBorderLineEnabled.get()) {
            ShapeProperties props = new ShapeProperties()
                    .setStrokeColor(0xA0A0A0)
                    .setStrokeOpacity(JmvWbOptions.finalBorderLineOpacity.get())
                    .setStrokeWidth((float)Math.max(1, JmvWbOptions.finalBorderLineWidth.get()))
                    .setFillOpacity(0.0f);

            finalBorderLine = new PolygonOverlay(
                    JmvWorldBorderMod.MOD_ID,
                    "final-border-line-" + (overlaySerial++),
                    uiState.dimension,
                    props,
                    targetRect.toPerimeterPolygon(y, px, pz)
            );
            finalBorderLine.setActiveUIs(EnumSet.of(Context.UI.Minimap, Context.UI.Fullscreen));
            finalBorderLine.setDisplayOrder(-94);

            try {
                api.show(finalBorderLine);
            } catch (Exception ignored) {
            }
        }

        updateDirectionLine(mc, uiState, targetRect, centerX, centerZ);
    }

    private void reshowOverlays() {
        tryShow(outsideCurrent);
        tryShow(outsideFinal);
        tryShow(currentBorderLine);
        tryShow(finalBorderLine);
        tryShow(directionLine);
        if (!directionPulses.isEmpty()) {
            for (PolygonOverlay overlay : directionPulses) {
                tryShow(overlay);
            }
        }
    }

    private void tryShow(PolygonOverlay overlay) {
        if (overlay == null) {
            return;
        }
        try {
            api.show(overlay);
        } catch (Exception ignored) {
        }
    }

    public void onAnimationTick(UIState uiState) {
        if (uiState == null || !uiState.active) {
            return;
        }

        JmvWbOptions.initOnce();
        if (!JmvWbOptions.enabled.get()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        if (!mc.level.dimension().equals(uiState.dimension)) {
            return;
        }

        WorldBorder border = mc.level.getWorldBorder();
        double centerX = border.getCenterX();
        double centerZ = border.getCenterZ();
        double targetSize = border.getLerpTarget();
        Rect targetRect = Rect.fromBorder(centerX, centerZ, targetSize);

        long now = System.currentTimeMillis();
        if (now - lastBorderRefreshMs > 750L) {
            lastBorderRefreshMs = now;
            onDisplayUpdate(uiState);
        }

        if (now - lastOverlayReshowMs > 1000L) {
            lastOverlayReshowMs = now;
            reshowOverlays();
        }

        updateDirectionLine(mc, uiState, targetRect, centerX, centerZ);
    }

    private static String boundsKey(AABB aabb) {
        if (aabb == null) {
            return "null";
        }
        return Mth.floor(aabb.minX) + "," + Mth.floor(aabb.minZ) + "," + Mth.floor(aabb.maxX) + "," + Mth.floor(aabb.maxZ);
    }

    private static BlockPos intersectRectEdgeAlongRay(Rect rect, double ax, double az, double tx, double tz, int y) {
        double dx = tx - ax;
        double dz = tz - az;
        if (Math.abs(dx) < 1.0E-9 && Math.abs(dz) < 1.0E-9) {
            return rect.closestPointOnEdge(ax, az, y);
        }

        double bestT = Double.POSITIVE_INFINITY;

        if (Math.abs(dx) >= 1.0E-9) {
            double t1 = (rect.minX - ax) / dx;
            double z1 = az + t1 * dz;
            if (t1 > 0.0 && z1 >= rect.minZ && z1 <= rect.maxZ) {
                bestT = t1;
            }

            double t2 = (rect.maxX - ax) / dx;
            double z2 = az + t2 * dz;
            if (t2 > 0.0 && z2 >= rect.minZ && z2 <= rect.maxZ) {
                bestT = Math.min(bestT, t2);
            }
        }

        if (Math.abs(dz) >= 1.0E-9) {
            double t3 = (rect.minZ - az) / dz;
            double x3 = ax + t3 * dx;
            if (t3 > 0.0 && x3 >= rect.minX && x3 <= rect.maxX) {
                bestT = Math.min(bestT, t3);
            }

            double t4 = (rect.maxZ - az) / dz;
            double x4 = ax + t4 * dx;
            if (t4 > 0.0 && x4 >= rect.minX && x4 <= rect.maxX) {
                bestT = Math.min(bestT, t4);
            }
        }

        if (!Double.isFinite(bestT)) {
            return rect.closestPointOnEdge(ax, az, y);
        }

        double ix = ax + bestT * dx;
        double iz = az + bestT * dz;
        return new BlockPos(Mth.floor(ix), y, Mth.floor(iz));
    }

    private void updateDirectionLine(Minecraft mc, UIState uiState, Rect targetRect, double centerX, double centerZ) {
        if (!JmvWbOptions.directionLineEnabled.get() || mc.player == null) {
            clearDirectionLine();
            return;
        }

        double px = mc.player.getX();
        double pz = mc.player.getZ();

        if (targetRect.contains(px, pz)) {
            clearDirectionLine();
            return;
        }

        int widthBlocks = Math.max(1, JmvWbOptions.directionLineWidthBlocks.get());
        int color = JmvWbOptions.getDirectionLineColor();
        float opacity = JmvWbOptions.directionLineOpacity.get();

        double ax = px;
        double az = pz;
        double bx;
        double bz;
        if (JmvWbOptions.directionLineMode.get() == DirectionLineMode.CENTER) {
            BlockPos b = intersectRectEdgeAlongRay(targetRect, px, pz, centerX, centerZ, 0);
            bx = b.getX();
            bz = b.getZ();
        } else {
            BlockPos b = targetRect.closestPointOnEdge(px, pz, 0);
            bx = b.getX();
            bz = b.getZ();
        }

        String staticKey = uiState.dimension.location() + ";" + Mth.floor(ax) + ";" + Mth.floor(az) + ";" + Mth.floor(bx) + ";" + Mth.floor(bz) + ";" + widthBlocks + ";" + color + ";" + opacity + ";" + JmvWbOptions.directionLineMode.get();
        if (!staticKey.equals(lastDirectionKey)) {
            lastDirectionKey = staticKey;

            if (directionLine != null) {
                api.remove(directionLine);
                directionLine = null;
            }

            if (!directionPulses.isEmpty()) {
                for (PolygonOverlay overlay : directionPulses) {
                    api.remove(overlay);
                }
                directionPulses.clear();
            }
            lastPulseUpdateMs = 0L;

            ShapeProperties props = new ShapeProperties()
                    .setFillColor(color)
                    .setFillOpacity(opacity * 0.25f)
                    .setStrokeOpacity(0.0f)
                    .setStrokeWidth(0.0f);

            directionLine = new PolygonOverlay(
                    JmvWorldBorderMod.MOD_ID,
                    "direction-line-" + (overlaySerial++),
                    uiState.dimension,
                    props,
                    thinQuad(ax, az, bx, bz, widthBlocks)
            );
            directionLine.setActiveUIs(EnumSet.of(Context.UI.Minimap, Context.UI.Fullscreen));
            directionLine.setDisplayOrder(-98);

            try {
                api.show(directionLine);
            } catch (Exception ignored) {
            }
        }

        long now = System.currentTimeMillis();
        if (now - lastPulseUpdateMs < 50L) {
            return;
        }
        lastPulseUpdateMs = now;

        double dx = bx - ax;
        double dz = bz - az;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0) {
            return;
        }
        double ux = dx / len;
        double uz = dz / len;

        double minCycle = 56.0;
        double cycle = Math.max(minCycle, len / 24.0);
        double dashLen = Math.min(42.0, cycle * 0.65);
        double speed = 90.0;
        double phaseDist = (now / 1000.0 * speed) % cycle;

        int maxDashes = 24;
        ensurePulsePool(uiState, maxDashes, widthBlocks, color);
        for (int i = 0; i < maxDashes; i++) {
            PolygonOverlay dash = directionPulses.get(i);
            ShapeProperties props = dash.getShapeProperties();

            double start = i * cycle + phaseDist - cycle;
            double end = start + dashLen;

            if (end <= 0.0 || start >= len) {
                props.setFillOpacity(0.0f);
                dash.flagForRerender();
                continue;
            }

            double s = Math.max(0.0, start);
            double e = Math.min(len, end);
            if (e <= s) {
                props.setFillOpacity(0.0f);
                dash.flagForRerender();
                continue;
            }

            double sx = ax + ux * s;
            double sz = az + uz * s;
            double ex = ax + ux * e;
            double ez = az + uz * e;

            float t = (float)(s / len);
            float localOpacity = opacity * (0.35f + 0.65f * t);

            props.setFillColor(color);
            props.setFillOpacity(localOpacity);
            dash.setOuterArea(thinQuad(sx, sz, ex, ez, widthBlocks));
            dash.flagForRerender();
        }
    }

    private void ensurePulsePool(UIState uiState, int count, int widthBlocks, int color) {
        if (directionPulses.size() == count) {
            return;
        }

        if (!directionPulses.isEmpty()) {
            for (PolygonOverlay overlay : directionPulses) {
                api.remove(overlay);
            }
            directionPulses.clear();
        }

        for (int i = 0; i < count; i++) {
            ShapeProperties props = new ShapeProperties()
                    .setFillColor(color)
                    .setFillOpacity(0.0f)
                    .setStrokeOpacity(0.0f)
                    .setStrokeWidth(0.0f);

            PolygonOverlay dash = new PolygonOverlay(
                    JmvWorldBorderMod.MOD_ID,
                    "direction-pulse-" + (overlaySerial++),
                    uiState.dimension,
                    props,
                    thinQuad(0.0, 0.0, 0.0, 0.0, widthBlocks)
            );
            dash.setActiveUIs(EnumSet.of(Context.UI.Minimap, Context.UI.Fullscreen));
            dash.setDisplayOrder(-97);

            try {
                api.show(dash);
                directionPulses.add(dash);
            } catch (Exception ignored) {
            }
        }
    }

    private static MapPolygon thinQuad(double ax, double az, double bx, double bz, int widthBlocks) {
        double dx = bx - ax;
        double dz = bz - az;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.001) {
            len = 1.0;
        }

        double nx = -dz / len;
        double nz = dx / len;
        double half = widthBlocks / 2.0;

        BlockPos p1 = new BlockPos(Mth.floor(ax + nx * half), 0, Mth.floor(az + nz * half));
        BlockPos p2 = new BlockPos(Mth.floor(ax - nx * half), 0, Mth.floor(az - nz * half));
        BlockPos p3 = new BlockPos(Mth.floor(bx - nx * half), 0, Mth.floor(bz - nz * half));
        BlockPos p4 = new BlockPos(Mth.floor(bx + nx * half), 0, Mth.floor(bz + nz * half));

        return new MapPolygon(Arrays.asList(p1, p2, p3, p4));
    }

    private static MapPolygon thinQuad(BlockPos a, BlockPos b, int widthBlocks) {
        double ax = a.getX();
        double az = a.getZ();
        double bx = b.getX();
        double bz = b.getZ();

        double dx = bx - ax;
        double dz = bz - az;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.001) {
            len = 1.0;
        }

        double nx = -dz / len;
        double nz = dx / len;
        double half = widthBlocks / 2.0;

        BlockPos p1 = new BlockPos(Mth.floor(ax + nx * half), 0, Mth.floor(az + nz * half));
        BlockPos p2 = new BlockPos(Mth.floor(ax - nx * half), 0, Mth.floor(az - nz * half));
        BlockPos p3 = new BlockPos(Mth.floor(bx - nx * half), 0, Mth.floor(bz - nz * half));
        BlockPos p4 = new BlockPos(Mth.floor(bx + nx * half), 0, Mth.floor(bz + nz * half));

        return new MapPolygon(Arrays.asList(p1, p2, p3, p4));
    }

    private record Rect(int minX, int minZ, int maxX, int maxZ) {
        static Rect fromBorder(double centerX, double centerZ, double size) {
            double half = size / 2.0;
            int minX = Mth.floor(centerX - half);
            int maxX = Mth.floor(centerX + half);
            int minZ = Mth.floor(centerZ - half);
            int maxZ = Mth.floor(centerZ + half);
            return new Rect(minX, minZ, maxX, maxZ);
        }

        static Rect fromAabbOrFallback(AABB aabb, Rect fallback) {
            if (aabb == null) {
                return fallback;
            }
            int minX = Mth.floor(aabb.minX);
            int minZ = Mth.floor(aabb.minZ);
            int maxX = Mth.floor(aabb.maxX);
            int maxZ = Mth.floor(aabb.maxZ);
            return new Rect(minX, minZ, maxX, maxZ);
        }

        static Rect union(Rect a, Rect b) {
            return new Rect(
                    Math.min(a.minX, b.minX),
                    Math.min(a.minZ, b.minZ),
                    Math.max(a.maxX, b.maxX),
                    Math.max(a.maxZ, b.maxZ)
            );
        }

        static Rect intersection(Rect a, Rect b) {
            int minX = Math.max(a.minX, b.minX);
            int minZ = Math.max(a.minZ, b.minZ);
            int maxX = Math.min(a.maxX, b.maxX);
            int maxZ = Math.min(a.maxZ, b.maxZ);
            if (minX > maxX || minZ > maxZ) {
                return null;
            }
            return new Rect(minX, minZ, maxX, maxZ);
        }

        Rect expand(int blocks) {
            return new Rect(minX - blocks, minZ - blocks, maxX + blocks, maxZ + blocks);
        }

        boolean contains(double x, double z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        BlockPos closestPointOnEdge(double x, double z, int y) {
            double clampedX = Mth.clamp(x, (double)minX, (double)maxX);
            double clampedZ = Mth.clamp(z, (double)minZ, (double)maxZ);

            double distMinX = Math.abs(clampedX - (double)minX);
            double distMaxX = Math.abs((double)maxX - clampedX);
            double distMinZ = Math.abs(clampedZ - (double)minZ);
            double distMaxZ = Math.abs((double)maxZ - clampedZ);

            double d = Math.min(Math.min(distMinX, distMaxX), Math.min(distMinZ, distMaxZ));
            if (d == distMinX) {
                clampedX = minX;
            } else if (d == distMaxX) {
                clampedX = maxX;
            } else if (d == distMinZ) {
                clampedZ = minZ;
            } else {
                clampedZ = maxZ;
            }

            return new BlockPos(Mth.floor(clampedX), y, Mth.floor(clampedZ));
        }

        MapPolygon toClockwisePolygon(int y) {
            List<BlockPos> points = new ArrayList<>(4);
            points.add(new BlockPos(minX, y, minZ));
            points.add(new BlockPos(minX, y, maxZ));
            points.add(new BlockPos(maxX, y, maxZ));
            points.add(new BlockPos(maxX, y, minZ));
            return new MapPolygon(points);
        }

        MapPolygon toCounterClockwisePolygon(int y) {
            List<BlockPos> points = new ArrayList<>(4);
            points.add(new BlockPos(minX, y, minZ));
            points.add(new BlockPos(maxX, y, minZ));
            points.add(new BlockPos(maxX, y, maxZ));
            points.add(new BlockPos(minX, y, maxZ));
            return new MapPolygon(points);
        }

        MapPolygon toPerimeterPolygon(int y, double nearX, double nearZ) {
            BlockPos start = closestPointOnEdge(nearX, nearZ, y);
            BlockPos nw = new BlockPos(minX, y, minZ);
            BlockPos ne = new BlockPos(maxX, y, minZ);
            BlockPos se = new BlockPos(maxX, y, maxZ);
            BlockPos sw = new BlockPos(minX, y, maxZ);

            List<BlockPos> points = new ArrayList<>(6);
            points.add(start);

            if (start.getZ() == minZ) {
                points.add(ne);
                points.add(se);
                points.add(sw);
                points.add(nw);
            } else if (start.getX() == maxX) {
                points.add(se);
                points.add(sw);
                points.add(nw);
                points.add(ne);
            } else if (start.getZ() == maxZ) {
                points.add(sw);
                points.add(nw);
                points.add(ne);
                points.add(se);
            } else {
                points.add(nw);
                points.add(ne);
                points.add(se);
                points.add(sw);
            }

            while (points.size() > 1 && points.get(points.size() - 1).equals(points.get(0))) {
                points.remove(points.size() - 1);
            }
            return new MapPolygon(points);
        }
    }
}
