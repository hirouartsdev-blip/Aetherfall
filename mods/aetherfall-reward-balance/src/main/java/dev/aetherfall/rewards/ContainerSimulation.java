package dev.aetherfall.rewards;
import static dev.aetherfall.rewards.RuntimeValidation.*;
import static dev.aetherfall.rewards.LootrAcceptance.*;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Method;
import java.util.*;
/** Actual vanilla fill/split methods and actual Simply Swords post-fill pity, with paired original inventories. */
public final class ContainerSimulation {
    @SuppressWarnings("unchecked")static SimpleContainer fill(List<ItemStack> source,long seed)throws Exception{
        var container=new SimpleContainer(27);var random=RandomSource.create(seed);var loot=new ObjectArrayList<ItemStack>();source.forEach(s->loot.add(s.copy()));
        var slotsMethod=LootTable.class.getDeclaredMethod("getAvailableSlots",Container.class,RandomSource.class);slotsMethod.setAccessible(true);
        var split=LootTable.class.getDeclaredMethod("shuffleAndSplitItems",ObjectArrayList.class,int.class,RandomSource.class);split.setAccessible(true);
        var slots=(List<Integer>)slotsMethod.invoke(LootTable.EMPTY,container,random);split.invoke(LootTable.EMPTY,loot,slots.size(),random);
        for(var stack:loot){if(slots.isEmpty())break;container.setItem(slots.removeLast(),stack);}return container;
    }
    static void run(MinecraftServer server,List<List<ItemStack>> bank)throws Exception{
        var level=server.overworld();var policy=AetherfallRewards.engine(server).policy();var baseline=player(server,UUID.randomUUID(),"PityBefore");var afterPlayer=player(server,UUID.randomUUID(),"PityAfter");
        var manager=Class.forName("net.sweenus.simplyswords.loot.PityLootManager");var apply=manager.getMethod("applyGeneratedContainerLoot",Container.class,ResourceKey.class,Player.class,BlockPos.class,Level.class);
        var beforeState=baseline.getClass().getMethod("simplyswords$getPityState").invoke(baseline);var afterState=afterPlayer.getClass().getMethod("simplyswords$getPityState").invoke(afterPlayer);var stateType=beforeState.getClass();
        var uniqueMisses=stateType.getMethod("uniqueMisses");var tabletMisses=stateType.getMethod("tabletMisses");
        var table=ResourceKey.create(Registries.LOOT_TABLE,ResourceLocation.parse("minecraft:chests/simple_dungeon"));var selector=new Random(90210);long[] total=new long[10];
        var engine=new RewardEngine(policy,AetherfallRewards.engine(server).ledger(),new Random(413));
        AetherfallRewards.withTestEngine(server,engine,()->{try{
            for(int i=0;i<20000;i++){
                var source=bank.get(selector.nextInt(bank.size()));var before=fill(source,47329L+i);var after=fill(source,47329L+i);FillAccounting.capture(after);
                boolean[] slots=new boolean[27];Arrays.fill(slots,true);FillAccounting.filter(after,slots,level,Vec3.ZERO,false);
                long seed=939334L+i;var pos=new BlockPos(100000+i*64,100,0);baseline.getRandom().setSeed(seed);afterPlayer.getRandom().setSeed(seed);
                RewardEngine.TEST_BYPASS.set(true);try{apply.invoke(null,before,table,baseline,pos,level);}finally{RewardEngine.TEST_BYPASS.set(false);}
                apply.invoke(null,after,table,afterPlayer,pos,level);
                check(uniqueMisses.invoke(beforeState).equals(uniqueMisses.invoke(afterState))&&tabletMisses.invoke(beforeState).equals(tabletMisses.invoke(afterState)),"Native pity progression remains paired after rejected rewards");
                var a=snapshot(before);var b=snapshot(after);check(count(a,"irons_spellbooks:arcane_essence")==count(b,"irons_spellbooks:arcane_essence"),"Actual final-container arcane essence equality");check(count(a,"irons_spellbooks:cinder_essence")==count(b,"irons_spellbooks:cinder_essence"),"Actual final-container cinder essence equality");
                total[0]++;total[1]+=units(a,policy,level,RewardPolicy.Tier.PROGRESSION);total[2]+=units(b,policy,level,RewardPolicy.Tier.PROGRESSION);total[3]+=units(a,policy,level,RewardPolicy.Tier.STRONG);total[4]+=units(b,policy,level,RewardPolicy.Tier.STRONG);total[5]+=units(a,policy,level,RewardPolicy.Tier.EXCEPTIONAL);total[6]+=units(b,policy,level,RewardPolicy.Tier.EXCEPTIONAL);total[7]+=count(a,"irons_spellbooks:arcane_essence");total[8]+=count(a,"irons_spellbooks:cinder_essence");if(b.stream().allMatch(ItemStack::isEmpty))total[9]++;
            }
        }catch(Exception ex){throw new RuntimeException(ex);}});
        write("container-pity-simulation",Map.of("samples",total[0],"totals",total,"method","Paired real mixed loot outputs, actual vanilla slot/shuffle/split methods, actual Simply Swords post-fill pity in distinct credited regions. One eligible dungeon table is used for the pity stage; this is a stress benchmark, not a natural world-frequency model.","bothEssencesFinalInventories","IDENTICAL in every paired sample","pityCounters","IDENTICAL in every paired sample"));
    }
}
