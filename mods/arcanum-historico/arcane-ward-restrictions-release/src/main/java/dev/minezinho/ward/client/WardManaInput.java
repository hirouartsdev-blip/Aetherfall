package dev.minezinho.ward.client;

import dev.minezinho.ward.WardNetwork;
import dev.minezinho.ward.spell.ManaTransferHold;
import dev.minezinho.ward.spell.WardSpells;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import io.redspace.ironsspellbooks.player.KeyMappings;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Holds the native Iron's selected-spell key, including its configured context and modifiers. */
final class WardManaInput {
    private static Object world;
    private static boolean holding;
    private static InteractionHand hand=InteractionHand.MAIN_HAND;
    private static int heartbeat;
    static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        if(world!=mc.level){world=mc.level;holding=false;heartbeat=0;}
        if(mc.level==null||mc.player==null||mc.getConnection()==null)return;
        InteractionHand selected=mc.screen==null&&mc.isWindowActive()&&mc.player.isAlive()
            &&KeyMappings.SPELLBOOK_CAST_ACTIVE_KEYMAP.isDown()?ManaTransferHold.holdingHand(mc.player):null;
        boolean down=selected!=null;
        if(holding&&(!down||selected!=hand)){
            PacketDistributor.sendToServer(new WardNetwork.Held(false,hand));
            WardVisuals.stopTransfer(mc.player.getUUID());holding=false;heartbeat=0;
        }
        if(down&&(!holding||++heartbeat>=10)){
            hand=selected;holding=true;heartbeat=0;
            PacketDistributor.sendToServer(new WardNetwork.Held(true,hand));
        }
    }
    static void use(InputEvent.InteractionKeyMappingTriggered event){
        var mc=Minecraft.getInstance();
        if(!event.isUseItem()||mc.player==null)return;
        // A learned main-hand scroll consumes vanilla's use action before its offhand pass.
        // Prioritize the study item through vanilla's own use packet in that one combination.
        if(event.getHand()==InteractionHand.MAIN_HAND&&mc.gameMode!=null&&mc.screen==null
            &&ManaTransferHold.studyHand(mc.player)==InteractionHand.OFF_HAND
            &&ManaTransferHold.isTransferScroll(mc.player.getMainHandItem())
            &&(ClientMagicData.isCasting()||WardSpells.MANA_TRANSFER.get().isLearned(mc.player))){
            event.setCanceled(true);event.setSwingHand(false);
            var result=mc.gameMode.useItem(mc.player,InteractionHand.OFF_HAND);
            if(result.shouldSwing())mc.player.swing(InteractionHand.OFF_HAND);
            return;
        }
        // Only consume vanilla item use when the user deliberately bound Iron's cast to that same key.
        // With another cast key, right-click keeps its ordinary block/item/study behavior.
        if(KeyMappings.SPELLBOOK_CAST_ACTIVE_KEYMAP.getKey().equals(mc.options.keyUse.getKey())
            &&KeyMappings.SPELLBOOK_CAST_ACTIVE_KEYMAP.isDown()&&ManaTransferHold.holdingHand(mc.player)!=null){
            event.setCanceled(true);event.setSwingHand(false);
        }
    }
    private WardManaInput(){}
}
