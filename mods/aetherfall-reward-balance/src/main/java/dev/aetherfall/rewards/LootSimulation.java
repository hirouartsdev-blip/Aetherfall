package dev.aetherfall.rewards;
import static dev.aetherfall.rewards.RuntimeValidation.*;
import static dev.aetherfall.rewards.LootrAcceptance.*;
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.Vec3;
import java.util.*;
public final class LootSimulation {
    static void run(MinecraftServer server)throws Exception{
        var l=server.overworld();var p=AetherfallRewards.engine(server).policy();var player=player(server,ALICE,"RewardTestAlice");
        List<Map<String,Object>> registry=new ArrayList<>();
        for(var id:BuiltInRegistries.ITEM.keySet()){
            var item=BuiltInRegistries.ITEM.get(id);var stack=item.getDefaultInstance();if(stack.isEmpty())continue;
            var row=new LinkedHashMap<String,Object>();row.put("id",id.toString());row.put("class",item.getClass().getName());row.put("descriptionId",item.getDescriptionId());
            row.put("tier",p.classify(stack,l).tier().name());row.put("components",ItemStack.CODEC.encodeStart(l.registryAccess().createSerializationContext(JsonOps.INSTANCE),stack).result().orElse(JsonNull.INSTANCE));registry.add(row);
            row.put("attributes",stack.getAttributeModifiers().modifiers().stream().map(a->Map.of("id",BuiltInRegistries.ATTRIBUTE.getKey(a.attribute().value()).toString(),"amount",a.modifier().amount(),"operation",a.modifier().operation().name(),"slot",a.slot().getSerializedName())).toList());
            row.put("tags",stack.getTags().map(t->t.location().toString()).toList());
        }
        write("runtime-registry",registry);AetherfallRewards.LOG.info("Reward audit: {} real registered items",registry.size());
        List<List<ItemStack>> bank=new ArrayList<>();List<Map<String,Object>> rows=new ArrayList<>();Map<String,long[]> items=new TreeMap<>();Map<String,JsonElement> variants=new TreeMap<>();
        var tables=server.reloadableRegistries().get().registryOrThrow(Registries.LOOT_TABLE);var ids=new ArrayList<>(tables.keySet());ids.sort(Comparator.comparing(ResourceLocation::toString));write("loot-table-registry",ids.stream().map(Object::toString).toList());
        var engine=new RewardEngine(p,AetherfallRewards.engine(server).ledger(),new Random(271828));long[] totals=new long[10];
        Set<String> focus=Set.of("minecraft:chests/simple_dungeon","minecraft:chests/desert_pyramid","minecraft:chests/abandoned_mineshaft","minecraft:chests/shipwreck_treasure","minecraft:chests/stronghold_library","minecraft:chests/village/village_weaponsmith","minecraft:chests/ancient_city","artifacts:chests/campsite","wind_spellbooks:chests/windmill/windmill","irons_spellbooks:chests/generic_magic_treasure");
        for(var id:ids){var table=tables.get(id);boolean death=id.getPath().startsWith("entities/");boolean village=id.toString().startsWith("minecraft:chests/village/");
            if(id.getNamespace().equals("reward_validation")||id.toString().equals("aquamirae:stashes/pirate_pouch")||id.toString().equals("minecraft:entities/player")||!(id.getPath().startsWith("chests/")||death||id.getPath().startsWith("archaeology/")||id.getPath().startsWith("stashes/")))continue;
            int samples=focus.contains(id.toString())?4000:(village?2000:100);
            for(String worldTier:focus.contains(id.toString())?new String[]{"HAVEN","PINNACLE"}:new String[]{"HAVEN"})for(int luck:new int[]{0,5}){
                if(luck==5&&!focus.contains(id.toString()))continue;
                setWorldTier(player,worldTier);
                net.minecraft.world.entity.Entity entity=player;
                if(death){String path=id.getPath().substring(9).replace("_per_player_ominous","").replace("_per_player","").replace("_ominous","");var type=BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath(id.getNamespace(),path));try{entity=type==null?null:type.create(l);}catch(Exception ex){entity=null;}if(entity==null)entity=net.minecraft.world.entity.EntityType.ZOMBIE.create(l);}
                var builder=new LootParams.Builder(l).withLuck(luck);var allowed=table.getParamSet();
                // Untyped mod tables default to ALL in the data loader. Their actual caller still supplies a chest/death/gift context.
                if(allowed==LootContextParamSets.ALL_PARAMS)allowed=death?LootContextParamSets.ENTITY:id.getPath().startsWith("archaeology/")?LootContextParamSets.ARCHAEOLOGY:id.getPath().startsWith("stashes/")?LootContextParamSets.GIFT:LootContextParamSets.CHEST;
                if(allowed.isAllowed(LootContextParams.ORIGIN))builder.withParameter(LootContextParams.ORIGIN,new Vec3(0,100,0));if(allowed.isAllowed(LootContextParams.THIS_ENTITY))builder.withParameter(LootContextParams.THIS_ENTITY,entity);
                if(death){if(allowed.isAllowed(LootContextParams.DAMAGE_SOURCE))builder.withParameter(LootContextParams.DAMAGE_SOURCE,l.damageSources().playerAttack(player));if(allowed.isAllowed(LootContextParams.ATTACKING_ENTITY))builder.withParameter(LootContextParams.ATTACKING_ENTITY,player);if(allowed.isAllowed(LootContextParams.DIRECT_ATTACKING_ENTITY))builder.withParameter(LootContextParams.DIRECT_ATTACKING_ENTITY,player);if(allowed.isAllowed(LootContextParams.LAST_DAMAGE_PLAYER))builder.withParameter(LootContextParams.LAST_DAMAGE_PLAYER,player);}
                if(allowed.isAllowed(LootContextParams.TOOL))builder.withParameter(LootContextParams.TOOL,new ItemStack(net.minecraft.world.item.Items.BRUSH));
                LootParams params;try{params=builder.create(allowed);}catch(Exception ex){rows.add(Map.of("table",id.toString(),"luck",luck,"worldTier",worldTier,"samples",0,"error",ex.toString()));continue;}
                long[] counts=new long[10];String error="";
                for(int i=0;i<samples;i++){
                    List<ItemStack> before;RewardEngine.TEST_BYPASS.set(true);
                    try{before=table.getRandomItems(params,732432423L+i);}catch(Exception ex){error=ex.toString();break;}finally{RewardEngine.TEST_BYPASS.set(false);}
                    var after=new ArrayList<ItemStack>();for(var s:before)after.add(s.copy());engine.processList(after,l,new Vec3(0,100,0));
                    counts[0]++;counts[1]+=units(before,p,l,RewardPolicy.Tier.PROGRESSION);counts[2]+=units(after,p,l,RewardPolicy.Tier.PROGRESSION);
                    counts[3]+=units(before,p,l,RewardPolicy.Tier.STRONG);counts[4]+=units(after,p,l,RewardPolicy.Tier.STRONG);
                    counts[5]+=units(before,p,l,RewardPolicy.Tier.EXCEPTIONAL);counts[6]+=units(after,p,l,RewardPolicy.Tier.EXCEPTIONAL);
                    counts[7]+=count(before,"irons_spellbooks:arcane_essence");counts[8]+=count(before,"irons_spellbooks:cinder_essence");
                    check(count(before,"irons_spellbooks:arcane_essence")==count(after,"irons_spellbooks:arcane_essence"),"Paired arcane essence preservation");
                    check(count(before,"irons_spellbooks:cinder_essence")==count(after,"irons_spellbooks:cinder_essence"),"Paired cinder essence preservation");
                    if(after.isEmpty())counts[9]++;
                    for(var s:before){String key=BuiltInRegistries.ITEM.getKey(s.getItem())+"|"+p.classify(s,l).tier();items.computeIfAbsent(key,k->new long[2])[0]+=s.getCount();
                        if(!variants.containsKey(key))variants.put(key,ItemStack.CODEC.encodeStart(l.registryAccess().createSerializationContext(JsonOps.INSTANCE),s).result().orElse(JsonNull.INSTANCE));}
                    for(var s:after){String key=BuiltInRegistries.ITEM.getKey(s.getItem())+"|"+p.classify(s,l).tier();items.computeIfAbsent(key,k->new long[2])[1]+=s.getCount();}
                    if(!death&&bank.size()<10000&&focus.contains(id.toString())&&i%80==0)bank.add(before.stream().map(ItemStack::copy).toList());
                }
                for(int i=0;i<totals.length;i++)totals[i]+=counts[i];
                var row=new LinkedHashMap<String,Object>();row.put("table",id.toString());row.put("luck",luck);row.put("worldTier",worldTier);row.put("contextEntity",BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());row.put("samples",counts[0]);row.put("magicalBefore",counts[1]);row.put("magicalAfter",counts[2]);row.put("strongBefore",counts[3]);row.put("strongAfter",counts[4]);row.put("exceptionalBefore",counts[5]);row.put("exceptionalAfter",counts[6]);row.put("arcaneBeforeAndAfter",counts[7]);row.put("cinderBeforeAndAfter",counts[8]);row.put("emptyAfter",counts[9]);row.put("error",error);rows.add(row);
            }
            if(rows.size()%100==0){AetherfallRewards.LOG.info("Reward simulations: {} table/luck groups",rows.size());write("simulation-progress",Map.of("groups",rows.size(),"samples",totals[0]));}
        }
        write("loot-simulation",Map.of("method","Paired real table/GLM/Loot Integrations outputs, filtered once using independent seeded balance RNG; original loot RNG and essence draws unchanged.","rows",rows,"totals",totals,"itemUnits",items,"variantSamples",variants));
        check(!bank.isEmpty(),"Real combined loot bank generated");expeditions(l,p,bank);ContainerSimulation.run(server,bank);
    }
    @SuppressWarnings({"unchecked","rawtypes"})static void setWorldTier(net.minecraft.server.level.ServerPlayer player,String tier)throws Exception{
        if(!net.neoforged.fml.ModList.get().isLoaded("apotheosis"))return;
        var type=Class.forName("dev.shadowsoffire.apotheosis.tiers.WorldTier");var attachment=Class.forName("dev.shadowsoffire.apotheosis.Apoth$Attachments").getField("WORLD_TIER").get(null);
        // Set only the disposable actor's native data. The normal setter additionally sends client tutorials over a network.
        player.setData((net.neoforged.neoforge.attachment.AttachmentType)attachment,Enum.valueOf((Class)type,tier));
    }
    static void expeditions(ServerLevel l,RewardPolicy p,List<List<ItemStack>> bank)throws Exception{
        List<Map<String,Object>> rows=new ArrayList<>();var random=new Random(57721);
        try(var ledger=new BudgetJournal(OUT.resolve("expedition-simulation-"+UUID.randomUUID()+".journal"))){var e=new RewardEngine(p,ledger,random);
            for(int difficulty=1;difficulty<=5;difficulty++){
                int sum=0,strong=0,exceptional=0,maximum=0,empty=0;int[] histogram=new int[11];long before=0;
                for(int n=0;n<500;n++){
                    UUID id=UUID.randomUUID();int x=(difficulty*1000+n)*64;ledger.register(new BudgetJournal.Region(id,l.dimension().location().toString(),x,0,0,x+31,200,31,difficulty));
                    int rewards=0,better=0,best=0;
                    for(int chest=0;chest<10;chest++)for(int player=0;player<2;player++){
                        var loot=bank.get(random.nextInt(bank.size()));before+=units(loot,p,l,RewardPolicy.Tier.PROGRESSION);
                        for(var s:loot){var r=e.process(s.copy(),l,new Vec3(x+1,100,1),true);var tier=p.classify(r,l).tier();if(tier!=RewardPolicy.Tier.COMMON)rewards+=r.getCount();if(tier.ordinal()>=RewardPolicy.Tier.STRONG.ordinal())better+=r.getCount();if(tier==RewardPolicy.Tier.EXCEPTIONAL)best+=r.getCount();}
                    }
                    check(rewards<=10&&better<=5&&best<=2&&ledger.used(id)==rewards,"Two players and all sources share 10/5/2 unit caps");sum+=rewards;strong+=better;exceptional+=best;maximum=Math.max(maximum,rewards);if(rewards==0)empty++;histogram[rewards]++;
                }
                var row=new LinkedHashMap<String,Object>();row.put("difficulty",difficulty);row.put("expeditions",500);row.put("players",2);row.put("chests",10);row.put("beforeTotal",before);row.put("afterTotal",sum);row.put("strongTotal",strong);row.put("exceptionalTotal",exceptional);row.put("mean",sum/500.0);row.put("maximum",maximum);row.put("zeroRewards",empty);row.put("histogram",histogram);rows.add(row);
            }
        }write("expedition-simulation",rows);
    }
}
