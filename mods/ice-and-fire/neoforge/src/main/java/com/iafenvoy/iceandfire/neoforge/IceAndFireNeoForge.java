package com.iafenvoy.iceandfire.neoforge;

import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.iceandfire.IceAndFireClient;
import com.iafenvoy.iceandfire.command.PixieDebugCommand;
import com.iafenvoy.iceandfire.entity.ai.HiroDragonEcologyManager;
import com.iafenvoy.iceandfire.command.DragonDebugCommand;
import com.iafenvoy.iceandfire.neoforge.compat.IceAndFireArsNouveauCompat;
import com.iafenvoy.iceandfire.neoforge.compat.curios.CuriosRegistry;
import com.iafenvoy.iceandfire.registry.IafAttributes;
import com.iafenvoy.iceandfire.registry.IafEntities;
import com.iafenvoy.iceandfire.registry.IafItems;
import com.iafenvoy.integration.IntegrationExecutor;
import dev.architectury.platform.Platform;
import net.minecraft.entity.EntityType;
import net.minecraft.potion.Potions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(IceAndFire.MOD_ID)
@EventBusSubscriber
public final class IceAndFireNeoForge {
    public IceAndFireNeoForge(IEventBus modBus) {
        IafAttachments.REGISTRY.register(modBus);
        IceAndFire.init();
        if (Platform.getEnv() == Dist.CLIENT)
            IceAndFireClient.init();
    }

    @SubscribeEvent
    public static void init(FMLCommonSetupEvent event) {
        event.enqueueWork(IceAndFire::process);
        IntegrationExecutor.runWhenLoad("ars_nouveau", () -> IceAndFireArsNouveauCompat::init);
        IntegrationExecutor.runWhenLoad("curios", () -> CuriosRegistry::registerItems);
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        PixieDebugCommand.register(event.getDispatcher());
        DragonDebugCommand.register(event.getDispatcher());
    }


    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        HiroDragonEcologyManager.serverTick(event.getServer());
    }

    @SubscribeEvent
    public static void registerBrewing(RegisterBrewingRecipesEvent event) {
        event.getBuilder().registerPotionRecipe(Potions.WATER, IafItems.SHINY_SCALES.get(), Potions.WATER_BREATHING);
    }

    //Attribute Fix
    @SubscribeEvent
    public static void modifyDefaultAttributes(EntityAttributeModificationEvent event) {
        event.add(IafEntities.FIRE_DRAGON.get(), IafAttributes.DRAGON_FORGE_SPEED, 0.025);
        event.add(IafEntities.ICE_DRAGON.get(), IafAttributes.DRAGON_FORGE_SPEED, 0.025);
        event.add(IafEntities.LIGHTNING_DRAGON.get(), IafAttributes.DRAGON_FORGE_SPEED, 0.025);
    }
}
