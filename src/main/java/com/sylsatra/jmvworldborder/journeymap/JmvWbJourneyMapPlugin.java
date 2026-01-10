package com.sylsatra.jmvworldborder.journeymap;

import com.sylsatra.jmvworldborder.JmvWorldBorderMod;
import com.sylsatra.jmvworldborder.client.JmvWbClientTickHandler;
import com.sylsatra.jmvworldborder.network.JmvWbNetwork;
import com.sylsatra.jmvworldborder.network.packet.PlaceSharedWaypointC2SPacket;
import java.util.EnumSet;
import journeymap.client.api.ClientPlugin;
import journeymap.client.api.IClientAPI;
import journeymap.client.api.IClientPlugin;
import journeymap.client.api.event.ClientEvent;
import journeymap.client.api.event.DisplayUpdateEvent;
import journeymap.client.api.event.FullscreenMapEvent;
import journeymap.client.api.event.RegistryEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;

@ClientPlugin
public final class JmvWbJourneyMapPlugin implements IClientPlugin {
    private IClientAPI api;
    private WorldBorderOverlayController overlays;

    @Override
    public void initialize(IClientAPI api) {
        this.api = api;
        this.overlays = new WorldBorderOverlayController(api);
        JmvWbClientTickHandler.install(api, overlays);

        api.subscribe(getModId(), EnumSet.of(
                ClientEvent.Type.REGISTRY,
                ClientEvent.Type.DISPLAY_UPDATE,
                ClientEvent.Type.MAP_CLICKED
        ));
    }

    @Override
    public String getModId() {
        return JmvWorldBorderMod.MOD_ID;
    }

    @Override
    public void onEvent(ClientEvent event) {
        if (event instanceof RegistryEvent registryEvent) {
            if (registryEvent.getRegistryType() == RegistryEvent.RegistryType.OPTIONS) {
                JmvWbOptions.initOnce();
            }
            return;
        }

        if (event instanceof DisplayUpdateEvent displayUpdateEvent) {
            overlays.onDisplayUpdate(displayUpdateEvent.uiState);
            return;
        }

        if (event instanceof FullscreenMapEvent.ClickEvent clickEvent) {
            if (clickEvent.getStage() != FullscreenMapEvent.Stage.PRE) {
                return;
            }
            if (clickEvent.getButton() != 2) {
                return;
            }

            JmvWbOptions.initOnce();
            if (!JmvWbOptions.clickToPlaceEnabled.get()) {
                return;
            }

            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return;
            }

            String name = buildMarkerName();
            int rgb = JmvWbOptions.getClickToPlaceColor();
            int ttlSeconds = resolveTtlSeconds();
            ResourceLocation dim = clickEvent.getLevel().location();

            JmvWbNetwork.sendToServer(new PlaceSharedWaypointC2SPacket(
                    clickEvent.getLocation(),
                    dim,
                    name,
                    rgb,
                    JmvWbOptions.clickToPlaceAudience.get(),
                    ttlSeconds
            ));
        }
    }

    private static String buildMarkerName() {
        String unique = Long.toString(System.nanoTime(), 36);
        return MARKER_GLYPH + encodeInvisible(unique);
    }

    private static int resolveTtlSeconds() {
        boolean ctrl = Screen.hasControlDown();
        boolean shift = Screen.hasShiftDown();
        if (ctrl) {
            return JmvWbOptions.clickToPlaceCtrlTtlSeconds.get();
        }
        if (shift) {
            return JmvWbOptions.clickToPlaceShiftTtlSeconds.get();
        }
        return JmvWbOptions.clickToPlaceTtlSeconds.get();
    }

    private static String encodeInvisible(String value) {
        StringBuilder sb = new StringBuilder(value.length() * 4);
        for (char ch : value.toCharArray()) {
            appendNibble(sb, (ch >> 4) & 0xF);
            appendNibble(sb, ch & 0xF);
        }
        return sb.toString();
    }

    private static void appendNibble(StringBuilder sb, int nibble) {
        sb.append(ZERO_WIDTH_DIGITS[nibble / ZERO_WIDTH_DIGITS.length]);
        sb.append(ZERO_WIDTH_DIGITS[nibble % ZERO_WIDTH_DIGITS.length]);
    }

    private static final String MARKER_GLYPH = "\u2691";
    private static final char[] ZERO_WIDTH_DIGITS = {'\u200B', '\u200C', '\u200D', '\uFEFF'};
}
