package com.sylsatra.jmvworldborder.client.billboard;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sylsatra.jmvworldborder.JmvWorldBorderMod;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.Camera;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@Mod.EventBusSubscriber(modid = JmvWorldBorderMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BillboardRenderHandler {
    private BillboardRenderHandler() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (!BillboardManager.enabled) {
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();
        Vector3f camLookF = camera.getLookVector();
        Vec3 camLook = new Vec3(camLookF.x(), camLookF.y(), camLookF.z());

        ResourceLocation dim = mc.level.dimension().location();
        int maxDistance = BillboardManager.maxRenderDistanceBlocks;
        double maxDistSq = maxDistance > 0 ? (double) maxDistance * (double) maxDistance : Double.POSITIVE_INFINITY;

        float fovDegrees = mc.options.fov().get();
        float threshold;
        if (BillboardManager.requireDirectLook) {
            threshold = Mth.cos(2.0f * ((float) Math.PI / 180.0f));
        } else {
            float halfFov = fovDegrees * 0.5f;
            float margin = 5.0f;
            threshold = Mth.cos((halfFov + margin) * ((float) Math.PI / 180.0f));
        }

        List<Candidate> candidates = new ArrayList<>();
        for (Billboard bb : BillboardManager.snapshot()) {
            if (bb.dimension == null || !bb.dimension.equals(dim)) {
                continue;
            }
            double dx = bb.x - camPos.x;
            double dy = (bb.y + bb.yOffset) - camPos.y;
            double dz = bb.z - camPos.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > maxDistSq) {
                continue;
            }

            Vec3 dir = new Vec3(dx, dy, dz);
            double len = dir.length();
            if (len < 0.0001) {
                continue;
            }
            Vec3 unit = dir.scale(1.0 / len);
            double dot = camLook.dot(unit);
            if (dot < threshold) {
                continue;
            }

            candidates.add(new Candidate(bb, distSq));
        }

        if (candidates.isEmpty()) {
            return;
        }

        candidates.sort(Comparator.comparingDouble(c -> c.distSq));
        int limit = Math.min(BillboardManager.maxRenderedPerFrame, candidates.size());

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Font font = mc.font;

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);

        for (int i = 0; i < limit; i++) {
            Billboard bb = candidates.get(i).billboard;
            poseStack.pushPose();

            double rx = bb.x - camPos.x;
            double ry = (bb.y + bb.yOffset) - camPos.y;
            double rz = bb.z - camPos.z;
            poseStack.translate(rx, ry, rz);

            poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
            poseStack.scale(-0.025f * bb.scale, -0.025f * bb.scale, 0.025f * bb.scale);

            if (bb.kind == Billboard.Kind.TEXT) {
                renderText(font, poseStack, buffers, bb);
            } else if (bb.kind == Billboard.Kind.TEXTURE && bb.texture != null) {
                renderTexture(poseStack, buffers, bb);
            }

            poseStack.popPose();
        }

        buffers.endBatch();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static float getFovDegrees(Minecraft mc, Camera camera, float partialTick) {
        try {
            return mc.options.fov().get();
        } catch (Throwable ignored) {
            return 90.0f;
        }
    }

    private static void renderText(Font font, PoseStack poseStack, MultiBufferSource buffers, Billboard bb) {
        if (bb.cachedLines == null || bb.cachedLines.isEmpty()) {
            return;
        }

        int a = (bb.argb >>> 24) & 0xFF;
        int r = (bb.argb >>> 16) & 0xFF;
        int g = (bb.argb >>> 8) & 0xFF;
        int b = bb.argb & 0xFF;
        int color = (a << 24) | (r << 16) | (g << 8) | b;

        int lineHeight = font.lineHeight;
        int totalHeight = bb.cachedLines.size() * lineHeight;
        int yStart = -totalHeight / 2;

        for (int i = 0; i < bb.cachedLines.size(); i++) {
            String line = bb.cachedLines.get(i);
            int w = font.width(line);
            float x = -w / 2.0f;
            float y = yStart + (i * lineHeight);
            font.drawInBatch(line, x, y, color, false, poseStack.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
        }
    }

    private static void renderTexture(PoseStack poseStack, MultiBufferSource buffers, Billboard bb) {
        ResourceLocation texture = bb.texture != null ? bb.texture : ResourceLocation.withDefaultNamespace("textures/misc/white.png");

        VertexConsumer vc = buffers.getBuffer(RenderType.textSeeThrough(texture));

        float halfW = 8.0f;
        float halfH = 8.0f;

        if (bb.texWidth > 0 && bb.texHeight > 0) {
            if (bb.texWidth >= bb.texHeight) {
                float ratio = (float) bb.texHeight / (float) bb.texWidth;
                halfH = 8.0f * ratio;
            } else {
                float ratio = (float) bb.texWidth / (float) bb.texHeight;
                halfW = 8.0f * ratio;
            }
        }

        int a = (bb.argb >>> 24) & 0xFF;
        int r = (bb.argb >>> 16) & 0xFF;
        int g = (bb.argb >>> 8) & 0xFF;
        int b = bb.argb & 0xFF;

        Matrix4f mat = poseStack.last().pose();

        int light = LightTexture.FULL_BRIGHT;

        vc.vertex(mat, -halfW, -halfH, 0.0f).color(r, g, b, a).uv(0.0f, 0.0f).uv2(light).endVertex();
        vc.vertex(mat, -halfW, halfH, 0.0f).color(r, g, b, a).uv(0.0f, 1.0f).uv2(light).endVertex();
        vc.vertex(mat, halfW, halfH, 0.0f).color(r, g, b, a).uv(1.0f, 1.0f).uv2(light).endVertex();
        vc.vertex(mat, halfW, -halfH, 0.0f).color(r, g, b, a).uv(1.0f, 0.0f).uv2(light).endVertex();
    }

    private static final class Candidate {
        private final Billboard billboard;
        private final double distSq;

        private Candidate(Billboard billboard, double distSq) {
            this.billboard = billboard;
            this.distSq = distSq;
        }
    }
}
