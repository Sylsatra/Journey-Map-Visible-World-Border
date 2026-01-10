package com.sylsatra.jmvworldborder;

import com.sylsatra.jmvworldborder.network.JmvWbNetwork;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(JmvWorldBorderMod.MOD_ID)
public final class JmvWorldBorderMod {
    public static final String MOD_ID = "jmvworldborder";
    private static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    public JmvWorldBorderMod() {
        LOGGER.info("[jmvwp] {} loaded", MOD_ID);
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        modEventBus.addListener(this::onCommonSetup);
    }

    private void onCommonSetup(final FMLCommonSetupEvent event) {
        LOGGER.info("[jmvwp] Common setup: registering network packets");
        event.enqueueWork(JmvWbNetwork::init);
    }
}
