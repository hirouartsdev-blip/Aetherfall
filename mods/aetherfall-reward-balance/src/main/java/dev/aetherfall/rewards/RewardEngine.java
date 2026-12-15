package dev.aetherfall.rewards;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.random.RandomGenerator;
import dev.aetherfall.rewards.RewardPolicy.Tier;

public final class RewardEngine {
    public static final String RECEIPT="aetherfall_rewards:generated_v1";
    public static final ThreadLocal<Integer> DEPTH=ThreadLocal.withInitial(()->0);
    public static final ThreadLocal<Boolean> TEST_BYPASS=ThreadLocal.withInitial(()->false);
    public static final ThreadLocal<Boolean> STOCK_GENERATION=ThreadLocal.withInitial(()->false);
    public static final ThreadLocal<Vec3> STOCK_POSITION=new ThreadLocal<>();
    public static final ThreadLocal<Boolean> PREPARED_BOSS_DROPS=ThreadLocal.withInitial(()->false);
    private static final Set<String> AFFIX_COMPONENTS=Set.of("rarity","affixes","affix_name","sockets","socketed_gems","durability_bonus","name","item_name");
    private final RewardPolicy policy;
    private final BudgetJournal ledger;
    private final RandomGenerator random;
    public RewardEngine(RewardPolicy policy,BudgetJournal ledger,RandomGenerator random){this.policy=policy;this.ledger=ledger;this.random=random;}
    public RewardPolicy policy(){return policy;}
    public BudgetJournal ledger(){return ledger;}
    public static boolean marked(ItemStack stack){return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).contains(RECEIPT);}
    public ItemStack process(ItemStack source,ServerLevel level,Vec3 origin,boolean rollRarity) {
        return processInternal(source,level,origin==null&&STOCK_GENERATION.get()?STOCK_POSITION.get():origin,rollRarity,!STOCK_GENERATION.get(),true);
    }
    public ItemStack prepareStock(ItemStack source,ServerLevel level,Vec3 origin) {
        return clearReceipts(processInternal(source,level,origin,true,false,false));
    }
    private ItemStack processInternal(ItemStack source,ServerLevel level,Vec3 origin,boolean rollRarity,boolean budget,boolean stamp) {
        if(Boolean.getBoolean("aetherfall.rewards.testMode")&&TEST_BYPASS.get())return source;
        if(source.isEmpty()||RewardPolicy.PROTECTED.contains(BuiltInRegistries.ITEM.getKey(source.getItem()).toString())||marked(source))return source;
        source=DeferredRewards.bind(this,source,level,origin);
        source=contents(source,child->processInternal(child,level,origin,rollRarity,budget,stamp));
        var quality=policy.classify(source,level);Tier tier=quality.tier();
        if(tier==Tier.COMMON)return source;
        if(ledger.failed())return ItemStack.EMPTY;
        UUID forced=DeferredRewards.FORCED.get();
        if(forced==null&&!ExternalExpeditions.prepare(this,level,origin))return ItemStack.EMPTY;
        if(forced==null&&origin==null&&ledger.regions().stream().anyMatch(r->r.dimension().equals(level.dimension().location().toString())))return ItemStack.EMPTY;
        var expedition=forced!=null?ledger.region(forced):(origin==null?Optional.<BudgetJournal.Region>empty():ledger.resolve(level.dimension().location().toString(),origin.x,origin.y,origin.z));
        if(forced!=null&&expedition.isEmpty())return ItemStack.EMPTY;
        int difficulty=expedition.map(BudgetJournal.Region::difficulty).orElse(0);
        int count=0;
        for(int i=0;i<source.getCount();i++)if(!rollRarity||random.nextDouble()<policy.probability(tier,difficulty))count++;
        UUID tx=UUID.randomUUID();
        if(budget&&count>0&&expedition.isPresent()) {
            try { count=ledger.claim(expedition.get().id(),tx,count,tier.ordinal()-1,policy.cap(),policy.strongCap(),policy.exceptionalCap(),policy.lesserCap()); }
            catch(Exception ex) { AetherfallRewards.LOG.error("Reward budget failed closed",ex);count=0; }
        }
        if(count==0) {
            // A converted ordinary weapon remains ordinary loot when the affix roll is rejected.
            if(quality.affixOnly()) {
                ItemStack plain=source.copy();
                for(var key:BuiltInRegistries.DATA_COMPONENT_TYPE.keySet())if(key.getNamespace().equals("apotheosis")&&AFFIX_COMPONENTS.contains(key.getPath()))plain.remove(BuiltInRegistries.DATA_COMPONENT_TYPE.get(key));
                plain.remove(DataComponents.ENCHANTMENTS);plain.remove(DataComponents.STORED_ENCHANTMENTS);
                return policy.classify(plain,level).tier()==Tier.COMMON?plain:ItemStack.EMPTY;
            }
            return ItemStack.EMPTY;
        }
        ItemStack result=source.copyWithCount(count);
        if(stamp)CustomData.update(DataComponents.CUSTOM_DATA,result,tag->tag.putString(RECEIPT,tx.toString()));
        return result;
    }
    public static ItemStack contents(ItemStack source,java.util.function.UnaryOperator<ItemStack> operation) {
        if(source.isEmpty())return source;
        ItemStack result=source;
        var container=source.get(DataComponents.CONTAINER);
        if(container!=null){var values=new ArrayList<ItemStack>();for(int i=0;i<container.getSlots();i++)values.add(operation.apply(container.getStackInSlot(i).copy()));result=result.copy();result.set(DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.fromItems(values));}
        var bundle=source.get(DataComponents.BUNDLE_CONTENTS);
        if(bundle!=null){var values=new ArrayList<ItemStack>();for(var child:bundle.itemsCopy()){var changed=operation.apply(child);if(!changed.isEmpty())values.add(changed);}if(result==source)result=result.copy();result.set(DataComponents.BUNDLE_CONTENTS,new net.minecraft.world.item.component.BundleContents(values));}
        return result;
    }
    public static ItemStack clearReceipts(ItemStack source) {
        if(RewardPolicy.PROTECTED.contains(BuiltInRegistries.ITEM.getKey(source.getItem()).toString()))return source;
        ItemStack result=contents(source,RewardEngine::clearReceipts);if(result.isEmpty())return result;
        if(marked(result)||result.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).contains(TradeDelivery.DELIVERY)){
            result=result.copy();CustomData.update(DataComponents.CUSTOM_DATA,result,t->{t.remove(RECEIPT);t.remove(TradeDelivery.DELIVERY);});
        }return result;
    }
    public RewardPolicy.Tier maximumTier(ItemStack stack,ServerLevel level){
        var tier=new RewardPolicy.Tier[]{policy.classify(stack,level).tier()};
        contents(stack,child->{var t=maximumTier(child,level);if(t.ordinal()>tier[0].ordinal())tier[0]=t;return child;});return tier[0];
    }
    public boolean canDeliverAll(ItemStack stack,ServerLevel level,Vec3 origin){
        int[] need=new int[3];countNeeded(stack,level,need);if(need[0]==0)return true;if(ledger.failed())return false;
        UUID forced=DeferredRewards.FORCED.get();if(forced==null&&!ExternalExpeditions.prepare(this,level,origin))return false;
        var region=forced==null?ledger.resolve(level.dimension().location().toString(),origin.x,origin.y,origin.z):ledger.region(forced);
        if(region.isEmpty())return forced==null;var id=region.get().id();
        return need[0]<=policy.cap()-ledger.used(id)&&need[1]<=policy.strongCap()-ledger.strongUsed(id)&&need[2]<=policy.exceptionalCap()-ledger.exceptionalUsed(id)&&(need[0]-need[1])<=policy.lesserCap()-(ledger.used(id)-ledger.strongUsed(id));
    }
    private void countNeeded(ItemStack stack,ServerLevel level,int[] need){
        if(stack.isEmpty()||marked(stack))return;var tier=policy.classify(stack,level).tier();if(tier!=Tier.COMMON){need[0]+=stack.getCount();if(tier.ordinal()>=Tier.STRONG.ordinal())need[1]+=stack.getCount();if(tier==Tier.EXCEPTIONAL)need[2]+=stack.getCount();}
        contents(stack,child->{countNeeded(child,level,need);return child;});
    }
    public void processList(List<ItemStack> loot,ServerLevel level,Vec3 origin) {
        ListIterator<ItemStack> it=loot.listIterator();
        while(it.hasNext()) {var result=process(it.next(),level,origin,true);if(result.isEmpty())it.remove();else it.set(result);}
    }
    /** Offer selection only. No accounting, stamping, fallback draws, or rerolls. */
    public boolean admitOffer(ItemStack stack,ServerLevel level,Vec3 origin) {
        var tier=policy.classify(stack,level).tier();if(tier==Tier.COMMON)return true;
        if(!ExternalExpeditions.prepare(this,level,origin))return false;
        int difficulty=ledger.resolve(level.dimension().location().toString(),origin.x,origin.y,origin.z).map(BudgetJournal.Region::difficulty).orElse(0);
        return random.nextDouble()<policy.probability(tier,difficulty);
    }
}
