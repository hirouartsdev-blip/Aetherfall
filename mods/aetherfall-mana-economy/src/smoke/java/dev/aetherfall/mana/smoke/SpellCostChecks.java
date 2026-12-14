package dev.aetherfall.mana.smoke;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import dev.aetherfall.mana.ManaEconomy;
import dev.aetherfall.mana.cost.SpellCosts;
import dev.arcanum.irons.tuning.FireballManaCost;
import dev.arcanum.irons.tuning.FireballTuning;
import dev.arcanum.irons.tuning.IronManaCostContext;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.MagicHelper;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Exercises transformed real spells, native payment and event modifiers inside the copied profile. */
public final class SpellCostChecks {
    private static int assertions;
    private static final List<String> PASSES=new ArrayList<>();
    public static int run(MinecraftServer server) throws Exception {
        assertions=0;PASSES.clear();
        var expected=SpellCosts.configuredCosts();
        var baseline=JsonParser.parseString(Files.readString(Path.of("../audit/runtime-spells-baseline.json"))).getAsJsonArray();
        check(expected.size()==220,"Explicit catalogue covers all 220 installed spells");
        int checked=0;
        var checkedIds=new java.util.HashSet<String>();
        for(var rowElement:baseline) {
            var row=rowElement.getAsJsonObject();String id=row.get("id").getAsString();
            checkedIds.add(id);
            var spell=SpellRegistry.getSpell(id);var levels=expected.get(id);
            check(levels!=null,"Registered spell has individually proposed costs: "+id);
            for(var oldElement:row.getAsJsonArray("costByLevel")) {
                int level=oldElement.getAsJsonObject().get("level").getAsInt();
                int proposed=levels[Math.clamp(level-1,0,levels.length-1)];
                check(spell.getManaCost(level)==proposed,"Runtime quote "+id+" level "+level+" = "+proposed);checked++;
            }
            check(spell.getCastType().name().equals(row.get("castType").getAsString()),"Native cast type retained: "+id);
        }
        // Iron's enabled-spell view omits deprecated registered spells. Keep
        // complete quote coverage even when a baseline exports only that view.
        for(var id:expected.keySet()) if(!checkedIds.contains(id)) {
            check(id.equals("irons_spellbooks:cloud_of_regeneration"),"Only native deprecated Cloud is absent from an enabled-only baseline");
            var spell=SpellRegistry.getSpell(id);var levels=expected.get(id);
            check(!spell.isEnabled(),"Native deprecated Cloud of Regeneration remains disabled");
            check(spell.getDefaultConfig().maxLevel==levels.length,"Disabled spell retains its native five-level catalogue");
            for(int i=0;i<levels.length;i++) {
                check(spell.getManaCost(i+1)==levels[i],"Runtime disabled-spell quote "+id+" level "+(i+1)+" = "+levels[i]);checked++;
            }
        }
        check(checked==1353,"All 1353 native level quotes verified, including five Chronomancy overrides");
        var fireball=SpellRegistry.getSpell("irons_spellbooks:fireball");
        check(fireball.getManaCost(1)==10,"Fireball native base is ten");
        int tuned=FireballManaCost.calculate(fireball.getManaCost(1),new FireballTuning(2,1,1));
        check(tuned==25,"Arcanum area tuning computes 25 from new ten-point base");
        try(var scope=IronManaCostContext.open(fireball.getSpellId(),1,tuned)) {
            check(fireball.getManaCost(1)==25,"Matching Arcanum snapshot quote stays authoritative");
            check(fireball.getManaCost(2)==expected.get(fireball.getSpellId())[1],"Snapshot does not leak to another level");
            check(SpellRegistry.getSpell("irons_spellbooks:firebolt").getManaCost(1)==2,"Snapshot does not leak to another spell");
        }
        check(fireball.getManaCost(1)==10,"Closing Arcanum scope restores base quote");
        AtomicLong now=new AtomicLong(System.currentTimeMillis());ManaEconomy.testClock(now::get);
        var player=ManaTestPlayers.create(server,"SpellCostActor",400);player.setGameMode(GameType.SURVIVAL);
        long originalGameTime=server.overworld().getGameTime();
        var magic=MagicData.getPlayerMagicData(player);var simple=SpellRegistry.getSpell("irons_spellbooks:firebolt");
        boolean swordsBefore=ServerConfigs.SWORDS_CONSUME_MANA.get();ServerConfigs.SWORDS_CONSUME_MANA.set(true);
        int[] mode={1},debits={0},casts={0};
        Consumer<SpellOnCastEvent> multiplier=e->{
            if(e.getEntity()==player&&e.getSpellId().equals(simple.getSpellId())) { casts[0]++;e.setManaCost(e.getManaCost()*mode[0]); }
        };
        Consumer<ChangeManaEvent> payments=e->{if(e.getEntity()==player&&e.getNewMana()<e.getOldMana())debits[0]++;};
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,multiplier);NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,payments);
        try {
            magic.setMana(100);debits[0]=0;casts[0]=0;
            simple.castSpell(player.level(),1,player,CastSource.SWORD,false);
            equal(magic.getMana(),98,"Native SWORD cast pays new cost exactly once");
            check(debits[0]==1&&casts[0]==1,"Simple cast emits one debit and one native cast event");
            for(int factor:new int[]{2,3}) {
                mode[0]=factor;magic.setMana(100);debits[0]=0;casts[0]=0;
                simple.castSpell(player.level(),1,player,CastSource.SWORD,false);
                equal(magic.getMana(),100-2*factor,"Native SpellOnCastEvent x"+factor+" modifier preserved");
                check(debits[0]==1&&casts[0]==1,"Modifier x"+factor+" causes one native debit, no replacement debit");
            }
            mode[0]=1;magic.setMana(100);debits[0]=0;
            simple.castSpell(player.level(),1,player,CastSource.SCROLL,false);
            equal(magic.getMana(),100,"Native scroll casting remains mana-free");check(debits[0]==0,"Scroll emits no mana debit");
            magic.setMana(100);debits[0]=0;
            try(var scope=IronManaCostContext.open(simple.getSpellId(),1,7)) {
                simple.castSpell(player.level(),1,player,CastSource.SWORD,false);
            }
            equal(magic.getMana(),93,"Native payment honors authoritative Arcanum scoped quote");check(debits[0]==1,"Scoped quote is not charged twice");
            var channel=SpellRegistry.getSpell("irons_spellbooks:fire_breath");
            check(channel.getCastType()==CastType.CONTINUOUS&&channel.getManaCost(1)==2,"Channel costs two per pulse");
            magic.setMana(100);debits[0]=0;magic.initiateCast(channel,1,20,CastSource.SWORD,"mainhand");
            for(int tick=0;tick<11;tick++) ((MagicManager)MagicHelper.MAGIC_MANAGER).tick(player.level());
            equal(magic.getMana(),96,"Native ten-tick dispatcher charges two pulses totaling four mana");
            check(debits[0]==2,"Two continuous pulses cause two, not four, debits");
            channel.onServerCastComplete(player.level(),1,player,magic,true);
            var recast=SpellRegistry.getSpell("irons_spellbooks:raise_hell");
            magic.setMana(200);debits[0]=0;
            recast.castSpell(player.level(),2,player,CastSource.SWORD,false);
            check(magic.getPlayerRecasts().hasRecastForSpell(recast),"Native level-two spell actually creates its own recast");
            equal(magic.getMana(),150,"Initial native Raise Hell cast pays fifty");
            recast.castSpell(player.level(),2,player,CastSource.SWORD,false);
            equal(magic.getMana(),150,"Native follow-up recast remains free");
            check(debits[0]==1,"Initial and follow-up recast together cause a single debit");
            check(SpellRegistry.getSpell("arcane_ward:mana_transfer").getManaCost(1)==0,"Ward transfer has no duplicate casting fee");
            mode[0]=3;magic.setMana(5);debits[0]=0;
            simple.castSpell(player.level(),1,player,CastSource.SWORD,false);
            equal(magic.getMana(),5,"Unaffordable event-modified SWORD cost cannot drain partial reserve");
            check(debits[0]==0,"Unaffordable SWORD cost emits zero debits");
            mode[0]=1;
            AssertionError discountFailure=null;
            try {verifyNativeDiscount(player,magic);}catch(AssertionError failure){discountFailure=failure;}
            verifyTunedBooks(player,magic);
            if(discountFailure!=null)throw discountFailure;
            captureEffectMetrics(player);
            Files.writeString(Path.of("../audit/runtime-spell-cost-tests.json"),new GsonBuilder().setPrettyPrinting().create().toJson(PASSES));
            return assertions;
        } finally {
            NeoForge.EVENT_BUS.unregister(multiplier);NeoForge.EVENT_BUS.unregister(payments);
            ServerConfigs.SWORDS_CONSUME_MANA.set(swordsBefore);ManaEconomy.close(player);ManaEconomy.testClock(System::currentTimeMillis);
            ((net.minecraft.world.level.storage.ServerLevelData)server.overworld().getLevelData()).setGameTime(originalGameTime);
        }
    }
    private static void verifyNativeDiscount(net.minecraft.server.level.ServerPlayer player,MagicData magic) {
        var sword=new net.minecraft.world.item.ItemStack(io.redspace.ironsspellbooks.registries.ItemRegistry.PYRIUM_STAFF.get());
        sword.set(dev.shadowsoffire.apotheosis.Apoth.Components.RARITY,
                dev.shadowsoffire.apotheosis.loot.RarityRegistry.INSTANCE.holder(net.minecraft.resources.ResourceLocation.parse("apotheosis:mythic")));
        var affix=dev.shadowsoffire.apotheosis.affix.AffixRegistry.INSTANCE.holder(net.minecraft.resources.ResourceLocation.parse("irons_apothic:elemental/school_fire/mana_cost"));
        check(affix.isBound(),"Actual Fire school mana-cost affix loaded");
        dev.shadowsoffire.apotheosis.affix.AffixHelper.setAffixes(sword,dev.shadowsoffire.apotheosis.affix.ItemAffixes.EMPTY.toBuilder().put(affix,1).build());
        var old=player.getMainHandItem();player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sword);
        var channel=SpellRegistry.getSpell("irons_spellbooks:fire_breath");magic.setMana(100);
        magic.initiateCast(channel,1,20,CastSource.SWORD,"mainhand");
        try {
            var handler=new dev.muon.irons_apothic.affix.AffixEventHandler();
            var direct=new ChangeManaEvent(player,magic,100,98);handler.onChangeMana(direct);
            var bus=new ChangeManaEvent(player,magic,100,98);NeoForge.EVENT_BUS.post(bus);
            var debug=new com.google.gson.JsonObject();debug.addProperty("school",channel.getSchoolType().getId().toString());debug.addProperty("directNativeResult",direct.getNewMana());debug.addProperty("busResult",bus.getNewMana());debug.addProperty("externalActive",ManaEconomy.externalActive(player));debug.addProperty("arcanumFrozen",dev.aetherfall.mana.ManaPaymentContext.frozen(player));debug.addProperty("affixes",dev.shadowsoffire.apotheosis.affix.AffixHelper.getAffixes(sword).toString());
            debug.addProperty("isCastingBefore",magic.isCasting());debug.addProperty("castId",magic.getCastingSpellId());
            try {
                var reduction=handler.getClass().getDeclaredMethod("getManaCostReduction",net.minecraft.world.item.ItemStack.class,io.redspace.ironsspellbooks.api.spells.SchoolType.class);
                reduction.setAccessible(true);debug.addProperty("privateNativeReduction",(Number)reduction.invoke(handler,sword,channel.getSchoolType()));
                var entries=new com.google.gson.JsonArray();for(var entry:dev.shadowsoffire.apotheosis.affix.AffixHelper.getAffixes(sword).values()) {
                    var r=new com.google.gson.JsonObject();r.addProperty("valid",entry.isValid());r.addProperty("level",entry.level());r.addProperty("rarity",String.valueOf(entry.getRarity()));r.addProperty("affixClass",entry.getAffix().getClass().getName());entries.add(r);
                }debug.add("resolvedAffixInstances",entries);
            } catch(ReflectiveOperationException failure){debug.addProperty("privateProbeFailure",failure.toString());}
            channel.castSpell(player.level(),1,player,CastSource.SWORD,false);
            debug.addProperty("actualAfterNativeCast",magic.getMana());
            try{Files.writeString(Path.of("../audit/affix-cast-probe.json"),new GsonBuilder().setPrettyPrinting().create().toJson(debug));}catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
            check(magic.getMana()>98&&magic.getMana()<100,"Actual native mana-cost affix reduces a real SWORD channel debit without granting it free: "+debug);
        } finally {channel.onServerCastComplete(player.level(),1,player,magic,true);player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,old);}
    }
    private static void verifyTunedBooks(net.minecraft.server.level.ServerPlayer player,MagicData magic) throws Exception {
        magic.resetCastingState();dev.arcanum.irons.tuning.TuningService.clearPlayer(player.getUUID());
        dev.arcanum.irons.manacolor.ManaColorProfileStore.get(player.getServer()).setColor(player.getUUID(),0x57C7FF);
        var fireball=SpellRegistry.getSpell("irons_spellbooks:fireball");
        var simple=SpellRegistry.getSpell("irons_spellbooks:firebolt");
        var channel=SpellRegistry.getSpell("irons_spellbooks:fire_breath");
        var firebook=configureBook(player,dev.arcanum.irons.item.ArcanumItems.pilotGrimoire(),fireball,
                new dev.arcanum.irons.tuning.SpellParameters(java.util.Map.of("size",2d,"speed",1d,"range",1d)));
        magic.setMana(100);castBook(player,fireball,magic);
        equal(magic.getMana(),75,"Real Curios Arcanum grimoire pays frozen tuned Fireball25");
        int[] finalFactor={2};
        Consumer<SpellOnCastEvent> finalServerPrice=e->{if(e.getEntity()==player&&e.getSpellId().equals(fireball.getSpellId()))e.setManaCost(e.getManaCost()*finalFactor[0]);};
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL,finalServerPrice);
        try {
            for(int factor:new int[]{2,3}) {
                finalFactor[0]=factor;magic.setMana(100);castBook(player,fireball,magic);
                equal(magic.getMana(),100-25*factor,"Arcanum Fireball guard accepts authoritative server event x"+factor+" once");
            }
            finalFactor[0]=3;magic.setMana(30);castBook(player,fireball,magic);
            equal(magic.getMana(),30,"Tuned Fireball final price75 rejects insufficient thirty without partial debit");
        } finally {NeoForge.EVENT_BUS.unregister(finalServerPrice);}
        var ring=new net.minecraft.world.item.ItemStack(com.chronomancy.registry.ChronoItemRegistry.GEMINATED_RING.get());
        var stored=io.redspace.ironsspellbooks.api.spells.ISpellContainer.create(1,true,true).mutableCopy();
        check(stored.addSpellAtIndex(simple,1,0,true),"Native Geminated ring stores the actual Firebolt spell");
        io.redspace.ironsspellbooks.api.spells.ISpellContainer.set(ring,stored.toImmutable());
        var ringSpell=com.chronomancy.item.GeminatedRingItem.storedSpell(ring);
        check(ringSpell!=null&&ringSpell.getSpell()==simple,"Native GeminatedRingItem reads back the matching stored INSTANT spell");
        var inventory=top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).orElseThrow();
        var rings=inventory.getStacksHandler("ring").orElseThrow().getStacks();
        var oldRing=rings.getStackInSlot(0);rings.setStackInSlot(0,ring);
        try {
            check(rings.getStackInSlot(0).is(com.chronomancy.registry.ChronoItemRegistry.GEMINATED_RING.get()),"Actual Geminated Ring is present in the physical Curios slot");
            advanceCuriosFrame(player);
            check(inventory.findFirstCurio(com.chronomancy.registry.ChronoItemRegistry.GEMINATED_RING.get()).isPresent(),"Actual Geminated Ring equipped in Curios ring slot");
            configureBook(player,dev.arcanum.irons.item.ArcanumItems.pilotGrimoire(),simple,
                    new dev.arcanum.irons.tuning.SpellParameters(java.util.Map.of("damage",2d)));
            magic.setMana(100);castBook(player,simple,magic);
            equal(magic.getMana(),88,"Equipped native Geminated Ring multiplies tuned Firebolt4 by3 and pays twelve");
            com.chronomancy.item.GeminatedRingEvents.onServerStopping(new net.neoforged.neoforge.event.server.ServerStoppingEvent(player.getServer()));
        } finally {rings.setStackInSlot(0,oldRing);advanceCuriosFrame(player);}
        var timeless=new net.minecraft.world.item.ItemStack(com.chronomancy.registry.ChronoItemRegistry.BOOK_OF_TIME_MANAGMENT.get());
        configureBook(player,timeless,channel,new dev.arcanum.irons.tuning.SpellParameters(java.util.Map.of("damage",2d)));
        check(com.chronomancy.item.ChronoCurioEvents.wearsTimelessBook(player),"Actual Book of Time Management equipped as Curios spellbook");
        check(com.chronomancy.item.TimelessBookCasting.accelerates(channel),"Native timeless book accelerates selected channel");
        magic.setMana(100);beginBook(player,channel,magic);
        channel.castSpell(player.level(),1,player,CastSource.SPELLBOOK,false);
        equal(magic.getMana(),92,"Equipped native timeless book multiplies tuned channel4 by2 and pays eight per pulse");
        channel.onServerCastComplete(player.level(),1,player,magic,true);
        dev.arcanum.irons.tuning.TuningService.clearPlayer(player.getUUID());
        io.redspace.ironsspellbooks.api.util.Utils.setPlayerSpellbookStack(player,net.minecraft.world.item.ItemStack.EMPTY);
    }
    private static net.minecraft.world.item.ItemStack configureBook(net.minecraft.server.level.ServerPlayer player,net.minecraft.world.item.ItemStack book,
            io.redspace.ironsspellbooks.api.spells.AbstractSpell spell,dev.arcanum.irons.tuning.SpellParameters params) {
        MagicData.getPlayerMagicData(player).getSyncedData().learnSpell(spell,false);
        var container=io.redspace.ironsspellbooks.api.spells.ISpellContainer.create(8,true,true).mutableCopy();
        check(container.addSpellAtIndex(spell,1,0,true),"Populate real native book with "+spell.getSpellId());
        io.redspace.ironsspellbooks.api.spells.ISpellContainer.set(book,container.toImmutable());
        var tuning=dev.arcanum.irons.tuning.TuningService.initializeBook(book).withSpell(spell.getSpellResource(),params);
        book.set(dev.arcanum.irons.tuning.ArcanumTuningComponents.SPELL_TUNING.get(),tuning);
        io.redspace.ironsspellbooks.api.util.Utils.setPlayerSpellbookStack(player,book);
        advanceCuriosFrame(player);
        check(io.redspace.ironsspellbooks.api.util.Utils.getPlayerSpellbookStack(player)==book,"Exact tuned book installed in Curios");
        return book;
    }
    private static void advanceCuriosFrame(net.minecraft.server.level.ServerPlayer player) {
        // Curios 9.5.1 caches findFirstCurio(Item), including Optional.empty,
        // for exactly one level gameTime. Simulate the next equipment frame,
        // without advancing the separate wall clock used by mana accounting.
        ((net.minecraft.world.level.storage.ServerLevelData)player.level().getLevelData())
                .setGameTime(player.level().getGameTime()+1);
    }
    private static void castBook(net.minecraft.server.level.ServerPlayer player,io.redspace.ironsspellbooks.api.spells.AbstractSpell spell,MagicData magic) {
        beginBook(player,spell,magic);
        while(magic.getCastDurationRemaining()>0)magic.handleCastDuration();
        spell.castSpell(player.level(),1,player,CastSource.SPELLBOOK,false);
        spell.onServerCastComplete(player.level(),1,player,magic,false);
    }
    private static void beginBook(net.minecraft.server.level.ServerPlayer player,io.redspace.ironsspellbooks.api.spells.AbstractSpell spell,MagicData magic) {
        magic.resetCastingState();dev.arcanum.irons.tuning.TuningService.clearPlayer(player.getUUID());
        magic.getPlayerCooldowns().removeCooldown(spell.getSpellId());
        var basic=spell.canBeCastedBy(1,CastSource.SPELLBOOK,magic,player);
        var book=io.redspace.ironsspellbooks.api.util.Utils.getPlayerSpellbookStack(player);
        var accessible=dev.arcanum.irons.tuning.TuningSpellAccess.resolve(player,book,spell.getSpellResource(),1);
        boolean castingBefore=magic.isCasting();
        boolean initiated=spell.attemptInitiateCast(net.minecraft.world.item.ItemStack.EMPTY,1,player.level(),player,CastSource.SPELLBOOK,false,"spellbook");
        var debug=new com.google.gson.JsonObject();debug.addProperty("spell",spell.getSpellId());debug.addProperty("initiation",initiated);debug.addProperty("baseCastResult",String.valueOf(basic));debug.addProperty("baseResultMessage",basic.message==null?"none":basic.message.getString());debug.addProperty("accessibleLevel",accessible==null?-1:accessible.getLevel());debug.addProperty("isCastingBefore",castingBefore);debug.addProperty("isCasting",magic.isCasting());debug.addProperty("mana",magic.getMana());debug.addProperty("birthHasMana",dev.arcanum.irons.manabirth.ManaBirthController.hasMana(player));
        try{Files.writeString(Path.of("../audit/book-init-probe.json"),new GsonBuilder().setPrettyPrinting().create().toJson(debug));}catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
        check(initiated,"Real tuned book begins "+spell.getSpellId()+": "+debug);
    }
    private static void captureEffectMetrics(net.minecraft.server.level.ServerPlayer player) throws Exception {
        var rows=new com.google.gson.JsonArray();
        var names=java.util.Set.of("getDamage","getRadius","getDuration","getRange","getDistance","getSummonCount","getProjectileCount","getHealing","getCount","getWidth","getDepth","getAmplifier","getSpeed","getRecastCount","calculateRewindSeconds");
        for(var spell:SpellRegistry.getEnabledSpells()) {
            var row=new com.google.gson.JsonObject();row.addProperty("id",spell.getSpellId());var values=new com.google.gson.JsonObject();
            java.lang.reflect.Method[] methods;
            try {methods=spell.getClass().getDeclaredMethods();}
            catch(LinkageError|RuntimeException unavailable){row.addProperty("classReflectionUnavailable",unavailable.toString());rows.add(row);continue;}
            for(var method:methods) {
                if(!names.contains(method.getName())||!Number.class.isAssignableFrom(wrap(method.getReturnType())))continue;
                var params=method.getParameterTypes();Object[] args;
                if(params.length==1&&params[0]==int.class)args=new Object[]{1};
                else if(params.length==2&&params[0]==int.class&&net.minecraft.world.entity.LivingEntity.class.isAssignableFrom(params[1]))args=new Object[]{1,player};
                else continue;
                try {method.setAccessible(true);Number value=(Number)method.invoke(spell,args);if(Double.isFinite(value.doubleValue()))values.addProperty(method.getName(),value);}
                catch(ReflectiveOperationException|RuntimeException|LinkageError unsupported){row.addProperty(method.getName()+"_unavailable",unsupported.getClass().getSimpleName());}
            }
            row.add("levelOneRawNativeValuesUnmodifiedEquipment",values);rows.add(row);
        }
        Files.writeString(Path.of("../audit/runtime-spell-effects.json"),new GsonBuilder().setPrettyPrinting().create().toJson(rows));
    }
    private static Class<?> wrap(Class<?> c){return c==int.class?Integer.class:c==float.class?Float.class:c==double.class?Double.class:c==long.class?Long.class:c;}
    private static void equal(double a,double b,String label){check(Math.abs(a-b)<0.0001,label+" ("+a+" == "+b+")");}
    private static void check(boolean value,String label){if(!value)throw new AssertionError(label);assertions++;PASSES.add(label);}
    private SpellCostChecks(){}
}
