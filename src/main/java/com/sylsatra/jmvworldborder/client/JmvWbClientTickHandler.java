package com.sylsatra.jmvworldborder.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.sylsatra.jmvworldborder.JmvWorldBorderMod;
import com.sylsatra.jmvworldborder.client.billboard.BillboardManager;
import com.sylsatra.jmvworldborder.journeymap.WorldBorderOverlayController;
import journeymap.client.api.IClientAPI;
import journeymap.client.api.display.Context;
import journeymap.client.api.util.UIState;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod.EventBusSubscriber(modid = JmvWorldBorderMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class JmvWbClientTickHandler {
    private static final Logger LOGGER = LogManager.getLogger(JmvWorldBorderMod.MOD_ID);
    private static final AtomicInteger CLIENT_CHAT_EVENT_COUNTER = new AtomicInteger(0);
    private static volatile IClientAPI api;
    private static volatile WorldBorderOverlayController overlays;

    private JmvWbClientTickHandler() {
    }

    public static void install(IClientAPI api, WorldBorderOverlayController overlays) {
        JmvWbClientTickHandler.api = api;
        JmvWbClientTickHandler.overlays = overlays;
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        try {
            CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
            CommandNode<CommandSourceStack> root = dispatcher.getRoot();

            CommandNode<CommandSourceStack> jmvwp = null;
            for (CommandNode<CommandSourceStack> child : root.getChildren()) {
                if ("jmvwp".equals(child.getName())) {
                    jmvwp = child;
                    break;
                }
            }

            if (jmvwp == null) {
                LOGGER.info("[jmvwp] Client commands: no 'jmvwp' root registered");
                return;
            }

            StringBuilder children = new StringBuilder();
            for (CommandNode<CommandSourceStack> child : jmvwp.getChildren()) {
                if (children.length() > 0) {
                    children.append(", ");
                }
                children.append(child.getName());
            }
            LOGGER.info("[jmvwp] Client commands: found 'jmvwp' root with subcommands: {}", children);
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] Failed to log client commands", t);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onClientChat(ClientChatEvent event) {
        try {
            int idx = CLIENT_CHAT_EVENT_COUNTER.getAndIncrement();
            String orig = event.getOriginalMessage();
            String msg = event.getMessage();

            boolean isJmv = isJmvwp(orig) || isJmvwp(msg);
            if (isJmv || idx < 10) {
                LOGGER.info("[jmvwp] ClientChatEvent(#{}): canceled={} original='{}' message='{}'", idx, event.isCanceled(), orig, msg);
            }
        } catch (Throwable t) {
            LOGGER.error("[jmvwp] ClientChatEvent logger failed", t);
        }
    }

    private static boolean isJmvwp(String s) {
        if (s == null) {
            return false;
        }
        String t = s.trim();
        if (t.startsWith("/")) {
            t = t.substring(1);
        }
        return t.startsWith("jmvwp");
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        BillboardManager.onClientTick();

        IClientAPI a = api;
        WorldBorderOverlayController o = overlays;
        if (a == null || o == null) {
            return;
        }

        UIState minimap = a.getUIState(Context.UI.Minimap);
        if (minimap != null) {
            o.onAnimationTick(minimap);
        }

        UIState fullscreen = a.getUIState(Context.UI.Fullscreen);
        if (fullscreen != null) {
            o.onAnimationTick(fullscreen);
        }
    }
}
