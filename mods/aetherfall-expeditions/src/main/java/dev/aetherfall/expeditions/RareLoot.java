package dev.aetherfall.expeditions;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import com.mojang.logging.LogUtils;

public final class RareLoot {
    public static final ThreadLocal<Integer> DEPTH=ThreadLocal.withInitial(()->0);
    public static final ThreadLocal<Boolean> LOOTR=ThreadLocal.withInitial(()->false);
    private static final Map<Path,Map<UUID,Integer>> JOURNALS=new HashMap<>();
    public static boolean isRare(ItemStack stack){
        if(stack.isEmpty())return false;
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(id.toString().equals("irons_spellbooks:arcane_essence")||id.toString().equals("irons_spellbooks:cinder_essence"))return false;
        if(ExpeditionConfig.RARE_IDS.get().contains(id.toString()))return true;
        for(String tag:ExpeditionConfig.RARE_TAGS.get()){var key=ResourceLocation.tryParse(tag);if(key!=null && stack.is(TagKey.create(Registries.ITEM,key)))return true;}
        for(var component:stack.getComponents().keySet()){
            var key=BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(component);if(key!=null && ExpeditionConfig.RARE_COMPONENTS.get().contains(key.toString()))return true;
        }
        if(ExpeditionConfig.RARE_NAMESPACES.get().contains(id.getNamespace())){
            return stack.isDamageableItem() || stack.getMaxStackSize()==1;
        }
        return false;
    }
    public static synchronized int reserve(ServerLevel level,ExpeditionData.Instance i,int requested){
        if(!i.open()||requested<=0)return 0;
        var file=level.getServer().getWorldPath(LevelResource.ROOT).resolve("data/aetherfall-expeditions-rare.ledger").toAbsolutePath().normalize();
        try {
            Map<UUID,Integer> ledger=JOURNALS.get(file);
            if(ledger==null){ledger=new HashMap<>();if(Files.exists(file))for(var line:Files.readAllLines(file,StandardCharsets.UTF_8)){
                if(line.isBlank())continue;var p=line.split(" ");if(p.length!=2)throw new IOException("Registro incompleto de loot; restaurar backup antes de liberar raros");ledger.merge(UUID.fromString(p[0]),Integer.parseInt(p[1]),Math::max);
            }JOURNALS.put(file,ledger);}
            int spent=Math.max(i.rareSpent,ledger.getOrDefault(i.id,0));
            int cap=switch(i.difficulty){case 1->1;case 2->2;case 3->3;default->5;};int granted=Math.min(requested,Math.max(0,Math.min(5,cap)-spent));
            if(granted==0){i.rareSpent=spent;return 0;}
            Files.createDirectories(file.getParent());
            // Reserve durably BEFORE exposing the stack. A crash may consume a reward, never replenish it.
            try(var channel=FileChannel.open(file,StandardOpenOption.CREATE,StandardOpenOption.WRITE,StandardOpenOption.APPEND)){
                var bytes=ByteBuffer.wrap((i.id+" "+(spent+granted)+"\n").getBytes(StandardCharsets.UTF_8));while(bytes.hasRemaining())channel.write(bytes);channel.force(true);
            }
            ledger.put(i.id,spent+granted);i.rareSpent=spent+granted;ExpeditionData.get(level.getServer()).setDirty();return granted;
        }catch(Exception e){LogUtils.getLogger().error("Expedition rare ledger failed; rare rewards denied",e);return 0;}
    }
    public static void filter(ServerLevel level,BlockPos origin,List<ItemStack> list){
        if(!level.dimension().equals(ExpeditionService.VOID))return;
        var i=ExpeditionService.at(level.getServer(),origin);
        for(var stack:list)filterStack(level,i,stack,0);
        list.removeIf(ItemStack::isEmpty);
    }
    private static void filterStack(ServerLevel level,ExpeditionData.Instance i,ItemStack stack,int depth){
        if(stack.isEmpty())return;
        if(isRare(stack)){
            int eligible=0;if(i!=null&&i.open()&&qualityAllowed(stack,i.difficulty)){
                double chance=switch(i.difficulty){case 1->.08;case 2->.15;case 3->.28;default->.45;};
                for(int n=0;n<Math.min(5,stack.getCount());n++)if(level.random.nextDouble()<chance)eligible++;
            }
            stack.setCount(i==null?0:reserve(level,i,eligible));
        }
        if(stack.isEmpty())return;
        var contents=stack.get(net.minecraft.core.component.DataComponents.CONTAINER);
        if(contents!=null){
            if(depth>=16)stack.set(net.minecraft.core.component.DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.EMPTY);
            else{
                var children=net.minecraft.core.NonNullList.withSize(256,ItemStack.EMPTY);contents.copyInto(children);
                for(int slot=0;slot<children.size();slot++){var child=children.get(slot).copy();filterStack(level,i,child,depth+1);children.set(slot,child);}
                stack.set(net.minecraft.core.component.DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.fromItems(children));
            }
        }
        var bundle=stack.get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);
        if(bundle!=null){
            var children=new ArrayList<ItemStack>();if(depth<16)for(var original:bundle.itemsCopy()){var child=original.copy();filterStack(level,i,child,depth+1);if(!child.isEmpty())children.add(child);}
            stack.set(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS,new net.minecraft.world.item.component.BundleContents(children));
        }
    }
    public static boolean qualityAllowed(ItemStack stack,int difficulty){
        int d=Math.max(1,Math.min(4,difficulty));var limits=ExpeditionConfig.MAX_QUALITY.get();int limit=limits.size()==4?limits.get(d-1):new int[]{1,2,3,5}[d-1];return quality(stack)<=limit;
    }
    public static int quality(ItemStack stack){
        int tier=stack.getRarity().ordinal();
        var spells=io.redspace.ironsspellbooks.api.spells.ISpellContainer.get(stack);if(spells!=null)for(var spell:spells.getAllSpells())if(spell!=null&&spell.getLevel()>0)tier=Math.max(tier,spell.getSpell().getRarity(spell.getLevel()).ordinal());
        if(net.neoforged.fml.ModList.get().isLoaded("apotheosis")){
            var rarity=stack.get(dev.shadowsoffire.apotheosis.Apoth.Components.RARITY);
            if(rarity!=null)tier=Math.max(tier,switch(rarity.getId().getPath()){case "common"->0;case "uncommon"->1;case "rare"->2;case "epic"->3;case "mythic"->4;default->5;});
            if(stack.getItem() instanceof dev.shadowsoffire.apotheosis.socket.gem.GemItem)tier=Math.max(tier,dev.shadowsoffire.apotheosis.socket.gem.GemItem.getPurity(stack).ordinal());
        }
        return tier;
    }
    public static void generated(LootContext context,List<ItemStack> items){
        if(LOOTR.get())return;
        var entity=context.getParamOrNull(LootContextParams.THIS_ENTITY);
        // Living drops are filtered after all mods have appended their hard-coded drops.
        if(entity instanceof LivingEntity && context.hasParam(LootContextParams.DAMAGE_SOURCE))return;
        var origin=context.getParamOrNull(LootContextParams.ORIGIN);
        if(origin!=null){
            var pos=BlockPos.containing(origin);filter(context.getLevel(),pos,items);
            if(context.getLevel().dimension().equals(ExpeditionService.VOID)){
                var be=context.getLevel().getBlockEntity(pos);if(be!=null){be.getPersistentData().putBoolean("aetherfall_rare_filtered",true);be.setChanged();}
            }
        }
    }
    public static void container(ServerLevel level,BlockPos pos,Container c){
        var items=new ArrayList<ItemStack>();for(int n=0;n<c.getContainerSize();n++)items.add(c.getItem(n));
        // Preserve slots: filter works on stack objects, not on the container layout.
        filter(level,pos,items);c.setChanged();
    }
    public static synchronized void clearCache(){JOURNALS.clear();}
}
