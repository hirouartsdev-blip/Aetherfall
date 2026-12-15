package dev.aetherfall.expeditions;

import java.util.*;
import com.mojang.brigadier.arguments.*;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.*;
import net.neoforged.neoforge.event.entity.*;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class ExpeditionEvents {
    @SubscribeEvent public void tick(ServerTickEvent.Post e){ExpeditionService.get(e.getServer()).tick();}
    @SubscribeEvent public void stop(ServerStoppedEvent e){ExpeditionService.stop(e.getServer());}
    @SubscribeEvent public void login(PlayerEvent.PlayerLoggedInEvent e){if(e.getEntity() instanceof ServerPlayer p)ExpeditionService.get(p.getServer()).login(p);}
    @SubscribeEvent public void respawn(PlayerEvent.PlayerRespawnEvent e){if(e.getEntity() instanceof ServerPlayer p)ExpeditionService.get(p.getServer()).login(p);}
    @SubscribeEvent(priority=EventPriority.LOWEST) public void opened(PlayerContainerEvent.Open e){
        if(!(e.getEntity().level() instanceof ServerLevel l)||!l.dimension().equals(ExpeditionService.VOID))return;
        if(e.getContainer() instanceof net.minecraft.world.inventory.ChestMenu menu)filterFixed(l,menu.getContainer());
    }
    private void filterFixed(ServerLevel level,net.minecraft.world.Container c){
        if(c instanceof noobanidus.mods.lootr.common.api.data.inventory.ILootrInventory)return;
        if(c instanceof net.minecraft.world.level.block.entity.BlockEntity be && !be.getPersistentData().getBoolean("aetherfall_rare_filtered")){
            RareLoot.container(level,be.getBlockPos(),c);be.getPersistentData().putBoolean("aetherfall_rare_filtered",true);be.setChanged();
        }
    }
    @SubscribeEvent public void travel(EntityTravelToDimensionEvent e){
        if(ExpeditionService.AUTHORIZED.get())return;
        if(e.getDimension().equals(ExpeditionService.VOID)||e.getEntity().level().dimension().equals(ExpeditionService.VOID))e.setCanceled(true);
    }
    @SubscribeEvent public void teleport(EntityTeleportEvent e){
        if(ExpeditionService.AUTHORIZED.get()||!(e.getEntity().level() instanceof ServerLevel l)||!l.dimension().equals(ExpeditionService.VOID))return;
        var i=ExpeditionService.at(l.getServer(),e.getEntity().blockPosition());
        if(i==null||!i.open()||!i.contains(net.minecraft.core.BlockPos.containing(e.getTargetX(),e.getTargetY(),e.getTargetZ())))e.setCanceled(true);
    }
    @SubscribeEvent public void placed(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent e){
        if(!(e.getEntity() instanceof Player)||!(e.getLevel() instanceof ServerLevel l)||!l.dimension().equals(ExpeditionService.VOID))return;
        var i=ExpeditionService.at(l.getServer(),e.getPos());if(i==null||!i.open()){e.setCanceled(true);return;}
        var be=l.getBlockEntity(e.getPos());if(be!=null){be.getPersistentData().putBoolean("aetherfall_rare_filtered",true);be.setChanged();}
    }
    @SubscribeEvent public void join(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel l)||!l.dimension().equals(ExpeditionService.VOID))return;
        var entity=e.getEntity();var i=ExpeditionService.at(l.getServer(),entity.blockPosition());if(i==null)return;
        if(i.preparing()&&entity instanceof net.minecraft.world.entity.item.ItemEntity item&&ExpeditionService.preparationDebris(i,item)){e.setCanceled(true);return;}
        var key=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        // A body spawned below the kill plane is moved to the expedition entrance, not left in the void.
        if(ExpeditionService.remains(entity) && entity.getY()<i.bounds.minY()-4)entity.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(i.entry));
        if(entity instanceof LivingEntity living && entity instanceof Enemy && !(entity instanceof OwnableEntity owner && owner.getOwnerUUID()!=null) && !entity.getPersistentData().getBoolean("aetherfall_scaled")){
            var hp=living.getAttribute(Attributes.MAX_HEALTH);var attack=living.getAttribute(Attributes.ATTACK_DAMAGE);
            if(hp!=null)hp.setBaseValue(hp.getBaseValue()*(1+.35*(i.difficulty-1)));if(attack!=null)attack.setBaseValue(attack.getBaseValue()*(1+.18*(i.difficulty-1)));living.setHealth(living.getMaxHealth());entity.getPersistentData().putBoolean("aetherfall_scaled",true);
        }
    }
    @SubscribeEvent public void commands(RegisterCommandsEvent e){
        e.getDispatcher().register(Commands.literal("expedicao").requires(s->s.hasPermission(2))
            .then(Commands.literal("testar").executes(c->testPortal(c.getSource(),1))
                .then(Commands.argument("dificuldade",IntegerArgumentType.integer(1,4)).executes(c->testPortal(c.getSource(),IntegerArgumentType.getInteger(c,"dificuldade")))))
            .then(Commands.literal("status").executes(c->{var d=ExpeditionData.get(c.getSource().getServer());for(var i:d.instances.values())c.getSource().sendSuccess(()->Component.literal(i.id+" | "+i.structure+" | "+i.state+" | raros "+i.rareSpent+"/5 | "+Math.max(0,(i.expires-System.currentTimeMillis())/1000)+"s | "+i.error),false);return d.instances.size();}))
            .then(Commands.literal("criar").then(Commands.argument("estrutura",net.minecraft.commands.arguments.ResourceLocationArgument.id()).suggests((c,b)->{b.suggest("dungeoncrawl:dungeon");b.suggest("dungeons_arise:bandit_towers");return b.buildFuture();}).then(Commands.argument("dificuldade",IntegerArgumentType.integer(1,4)).executes(c->{
                try{var p=c.getSource().getPlayerOrException();if(p.level()!=p.getServer().overworld())throw new IllegalArgumentException("Use o comando no mundo normal.");var i=ExpeditionService.get(c.getSource().getServer()).createManual(net.minecraft.commands.arguments.ResourceLocationArgument.getId(c,"estrutura").toString(),IntegerArgumentType.getInteger(c,"dificuldade"),p.blockPosition(),p.getUUID());portalReply(c.getSource(),i);return 1;}catch(Exception x){c.getSource().sendFailure(Component.literal(String.valueOf(x.getMessage())));return 0;}
            }))))
            .then(Commands.literal("fechar").then(Commands.argument("id",StringArgumentType.word()).executes(c->{var i=lookup(c.getSource().getServer(),StringArgumentType.getString(c,"id"));if(i==null)return 0;i.retryRequested=false;ExpeditionService.get(c.getSource().getServer()).close(i,"Administrador");return 1;})))
            .then(Commands.literal("retomar_limpeza").then(Commands.argument("id",StringArgumentType.word()).executes(c->{var i=lookup(c.getSource().getServer(),StringArgumentType.getString(c,"id"));if(i==null)return 0;i.error="";i.cleanupBlocked=false;ExpeditionService.get(c.getSource().getServer()).close(i,"Retomada apos inspecao administrativa");return 1;})))
            .then(Commands.literal("debug").then(Commands.argument("id",StringArgumentType.word()).executes(c->{var i=lookup(c.getSource().getServer(),StringArgumentType.getString(c,"id"));if(i==null)return 0;c.getSource().sendSuccess(()->Component.literal("Origem "+i.origin+" | entrada "+i.entry+" | final "+i.end+" | bounds "+i.bounds+" | chunks "+i.cursor+" | limpeza "+i.scanCursor+" | aberto "+i.opened+" | prazo "+i.expires),false);return 1;}))));
    }
    private static int testPortal(net.minecraft.commands.CommandSourceStack source,int difficulty){
        try{var i=ExpeditionService.get(source.getServer()).testPortal(source.getPlayerOrException(),difficulty);portalReply(source,i);return 1;}
        catch(Exception failure){source.sendFailure(Component.literal(String.valueOf(failure.getMessage())));return 0;}
    }
    private static void portalReply(net.minecraft.commands.CommandSourceStack source,ExpeditionData.Instance i){
        source.sendSuccess(()->Component.literal(i.open()?"Portal pronto em "+i.origin.toShortString()+". Entre para acessar a dungeon."
            :"Portal em "+i.origin.toShortString()+". "+ExpeditionService.preparationText(i)+". A passagem libera quando a dungeon estiver pronta."),false);
    }
    private static ExpeditionData.Instance lookup(net.minecraft.server.MinecraftServer s,String id){try{return ExpeditionData.get(s).instances.get(UUID.fromString(id));}catch(IllegalArgumentException e){return null;}}
}
