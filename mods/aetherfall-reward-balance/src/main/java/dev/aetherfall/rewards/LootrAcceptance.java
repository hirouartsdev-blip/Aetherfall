package dev.aetherfall.rewards;
import static dev.aetherfall.rewards.RuntimeValidation.*;
import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.phys.Vec3;
import noobanidus.mods.lootr.common.api.LootrAPI;
import noobanidus.mods.lootr.common.api.data.ILootrInfoProvider;
import noobanidus.mods.lootr.common.api.data.inventory.ILootrInventory;
import java.nio.file.*;
import java.util.*;
public final class LootrAcceptance {
    static final UUID DUNGEON=UUID.fromString("e68126b1-1e17-4000-8000-000000000001"),ALICE=UUID.fromString("e68126b1-1e17-4000-8000-000000000002"),BOB=UUID.fromString("e68126b1-1e17-4000-8000-000000000003"),CAROL=UUID.fromString("e68126b1-1e17-4000-8000-000000000004");
    static final BlockPos CHEST=new BlockPos(100,100,100),OLD=new BlockPos(500,100,100);
    static final ResourceKey<LootTable> MIXED=ResourceKey.create(Registries.LOOT_TABLE,ResourceLocation.parse("reward_validation:mixed"));
    static ServerPlayer player(MinecraftServer server,UUID id,String name){
        var profile=new GameProfile(id,name);var p=new ServerPlayer(server,server.overworld(),profile,ClientInformation.createDefault());
        p.connection=new ServerGamePacketListenerImpl(server,new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(profile,false));p.setPos(100.5,101,100.5);return p;
    }
    static List<ItemStack> snapshot(Container c){List<ItemStack> r=new ArrayList<>();for(int i=0;i<c.getContainerSize();i++)r.add(c.getItem(i).copy());return r;}
    static String encoded(Container c,ServerLevel level){var a=new JsonArray();for(var s:snapshot(c))a.add(s.isEmpty()?JsonNull.INSTANCE:ItemStack.CODEC.encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE),s).getOrThrow());return a.toString();}
    static boolean sameContents(String a,String b){return JsonParser.parseString(a).equals(JsonParser.parseString(b));}
    static List<ItemStack> flatten(List<ItemStack> loot){var all=new ArrayList<ItemStack>();for(var stack:loot){all.add(stack);var c=stack.get(net.minecraft.core.component.DataComponents.CONTAINER);if(c!=null)all.addAll(flatten(c.stream().toList()));var b=stack.get(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS);if(b!=null)all.addAll(flatten(b.itemCopyStream().toList()));}return all;}
    static int count(List<ItemStack> loot,String id){return flatten(loot).stream().filter(s->BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(id)).mapToInt(ItemStack::getCount).sum();}
    static int units(List<ItemStack> loot,RewardPolicy p,ServerLevel l,RewardPolicy.Tier min){return flatten(loot).stream().filter(s->p.classify(s,l).tier().ordinal()>=min.ordinal()).mapToInt(ItemStack::getCount).sum();}
    static ILootrInfoProvider chest(ServerLevel level,BlockPos pos){
        var b=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("lootr:lootr_chest"));check(!b.defaultBlockState().isAir(),"Real Lootr chest registry");
        level.setBlockAndUpdate(pos,b.defaultBlockState());var be=level.getBlockEntity(pos);check(be instanceof ILootrInfoProvider,"Actual Lootr provider");
        ((RandomizableContainerBlockEntity)be).setLootTable(MIXED,7324234L);be.setChanged();return (ILootrInfoProvider)be;
    }
    static void first(MinecraftServer server)throws Exception{
        var l=server.overworld();var e=AetherfallRewards.engine(server);var p=e.policy();
        var alice=player(server,ALICE,"RewardTestAlice");var bob=player(server,BOB,"RewardTestBob");
        check(!LootrAPI.isFakePlayer(alice)&&!LootrAPI.isFakePlayer(bob),"Simulated ServerPlayers use real Lootr generation");
        check(!LootrAPI.isTeamLoot()&&LootrAPI.getLootSeed(12345L)!=12345L,"Individual inventories and randomized seeds");
        var q=p.json();for(var v:q.getAsJsonObject("retention").entrySet())for(int i=0;i<6;i++)v.getValue().getAsJsonArray().set(i,new JsonPrimitive(1));
        var guaranteed=new RewardEngine(new RewardPolicy(q),e.ledger(),new Random(94835));
        e.ledger().register(new BudgetJournal.Region(DUNGEON,l.dimension().location().toString(),90,80,90,120,140,120,5));
        var state=new JsonObject();
        AetherfallRewards.withTestEngine(server,guaranteed,()->{
            var provider=chest(l,CHEST);var a=LootrAPI.getInventory(provider,alice);var b=LootrAPI.getInventory(provider,bob);
            check(a!=null&&b!=null&&a!=b,"Two independent inventories in the same chest");
            int all=units(snapshot(a),p,l,RewardPolicy.Tier.PROGRESSION)+units(snapshot(b),p,l,RewardPolicy.Tier.PROGRESSION);
            int strong=units(snapshot(a),p,l,RewardPolicy.Tier.STRONG)+units(snapshot(b),p,l,RewardPolicy.Tier.STRONG);
            int exceptional=units(snapshot(a),p,l,RewardPolicy.Tier.EXCEPTIONAL)+units(snapshot(b),p,l,RewardPolicy.Tier.EXCEPTIONAL);
            check(all==10&&strong<=5&&exceptional<=2&&e.ledger().used(DUNGEON)==10,"Shared 10/5/2 quality caps across players and nested tables");
            for(var c:List.of(a,b)){
                check(count(snapshot(c),"irons_spellbooks:arcane_essence")==12,"Arcane essence exact quantity");
                check(count(snapshot(c),"irons_spellbooks:cinder_essence")==7,"Cinder essence exact quantity");
                check(count(snapshot(c),"minecraft:bread")==9,"Common food survives exhausted cap");
            }
            check(encoded(a,l).equals(encoded(LootrAPI.getInventory(provider,alice),l)),"Reopen never regenerates");
            var accepted=snapshot(a).stream().filter(RewardEngine::marked).findFirst().orElseThrow();
            check(!guaranteed.process(accepted.copy(),l,CHEST.getCenter(),true).isEmpty()&&e.ledger().used(DUNGEON)==10,"Stack copy is not charged again");
            state.addProperty("aliceInventory",encoded(a,l));state.addProperty("bobInventory",encoded(b,l));
            var old=chest(l,OLD);RewardEngine.TEST_BYPASS.set(true);ILootrInventory previous;
            try{previous=LootrAPI.getInventory(old,alice);}finally{RewardEngine.TEST_BYPASS.set(false);}
            String before=encoded(previous,l);check(units(snapshot(previous),p,l,RewardPolicy.Tier.PROGRESSION)>10,"Preexisting unbalanced fixture");
            check(before.equals(encoded(LootrAPI.getInventory(old,alice),l)),"Existing unmarked loot remains intact");state.addProperty("oldInventory",before);
            var params=new LootParams.Builder(l).withParameter(LootContextParams.ORIGIN,new Vec3(800,100,800)).withParameter(LootContextParams.THIS_ENTITY,alice).create(LootContextParamSets.CHEST);
            var output=server.reloadableRegistries().getLootTable(MIXED).getRandomItems(params,1234L);
            check(count(output,"artifacts:aqua_dashers")>=4,"Loot Integrations really injects an extra item");
            check(output.stream().filter(s->p.classify(s,l).tier()!=RewardPolicy.Tier.COMMON).allMatch(RewardEngine::marked),"Final filter follows Loot Integrations and GLMs");
        });
        write("phase1-state",state);write("lootr-phase1",Map.of("status","PASS","checks",checks,"participants","Two simulated ServerPlayer identities using actual Lootr APIs; no connected graphical clients"));
    }
    static void restart(MinecraftServer server)throws Exception{
        var state=JsonParser.parseString(Files.readString(OUT.resolve("phase1-state.json"))).getAsJsonObject();var l=server.overworld();var e=AetherfallRewards.engine(server);
        var a=player(server,ALICE,"RewardTestAlice");var b=player(server,BOB,"RewardTestBob");var c=player(server,CAROL,"RewardTestCarol");
        check(e.ledger().used(DUNGEON)==10&&e.ledger().strongUsed(DUNGEON)<=5&&e.ledger().exceptionalUsed(DUNGEON)<=2,"Actual process restart retains quality budgets");
        var provider=(ILootrInfoProvider)l.getBlockEntity(CHEST);check(provider!=null,"Chest persisted");
        check(sameContents(state.get("aliceInventory").getAsString(),encoded(LootrAPI.getInventory(provider,a),l)),"Alice reconnect inventory");
        check(sameContents(state.get("bobInventory").getAsString(),encoded(LootrAPI.getInventory(provider,b),l)),"Bob reconnect inventory");
        var third=LootrAPI.getInventory(provider,c);check(units(snapshot(third),e.policy(),l,RewardPolicy.Tier.PROGRESSION)==0,"Third player cannot reset shared cap");
        check(count(snapshot(third),"irons_spellbooks:arcane_essence")==12&&count(snapshot(third),"irons_spellbooks:cinder_essence")==7,"Essences unchanged after restart");
        String observed=encoded(LootrAPI.getInventory((ILootrInfoProvider)l.getBlockEntity(OLD),a),l);write("restart-observed",Map.of("oldInventory",observed));
        check(sameContents(state.get("oldInventory").getAsString(),observed),"Existing unmarked inventory survives restart");
        write("lootr-restart",Map.of("status","PASS","checks",checks));
    }
}
