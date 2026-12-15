package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.nativetuning.*;
import dev.arcanum.irons.tuning.*;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Exercises the actual native payment/event/dispatcher, not a duplicate test implementation. */
public final class NativeLifecycleRuntimeAcceptance {
    private static int checks;
    public static void run(ServerLevel world) throws Exception {
        checks = 0;
        var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "EditorLifecycle"));
        var other = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "EditorOther"));
        var spawn = world.getSharedSpawnPos().above(25);
        world.getChunkAt(spawn); player.setPos(spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5); other.setPos(player.position());
        player.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(10000);
        var magic = MagicData.getPlayerMagicData(player); magic.setServerPlayer(player);
        var firebolt = SpellRegistry.getSpell("irons_spellbooks:firebolt");
        var book = equip(player, firebolt, Map.of("damage",2.0));
        List<AbstractMagicProjectile> projectiles = new ArrayList<>();
        List<Entity> allEffects = new ArrayList<>();
        int[] events = {0}, debits = {0}; boolean[] cancel = {false}, reenter = {true};
        Consumer<EntityJoinLevelEvent> join = e -> {
            if (e.getEntity() instanceof AbstractMagicProjectile p && p.getOwner() == player) projectiles.add(p);
            if (e.getEntity().getType().builtInRegistryHolder().key().location().getNamespace().equals("irons_spellbooks")) allEffects.add(e.getEntity());
        };
        Consumer<SpellOnCastEvent> cast = e -> {
            if (e.getEntity() != player) return; events[0]++;
            if (reenter[0]) firebolt.onCast(world, 1, player, CastSource.SCROLL, magic);
        };
        Consumer<ChangeManaEvent> mana = e -> {
            if (e.getEntity() == player && e.getNewMana() < e.getOldMana()) {
                debits[0]++; if (cancel[0]) e.setCanceled(true);
                if (reenter[0]) firebolt.onCast(world,1,player,CastSource.SCROLL,magic);
            }
        };
        NeoForge.EVENT_BUS.addListener(join); NeoForge.EVENT_BUS.addListener(cast); NeoForge.EVENT_BUS.addListener(mana);
        try {
            magic.setMana(1000);
            int quote = TuningCatalog.quote(firebolt.getSpellResource(), firebolt.getManaCost(1), new SpellParameters(Map.of("damage",2.0)));
            require(quote == firebolt.getManaCost(1)*2, "damage2× quote doubles native mana");
            require(start(player,firebolt), "edited native spell starts");
            var frozen = TuningService.currentCast(player);
            require(frozen.bookId().equals(book.get(ArcanumTuningComponents.SPELL_TUNING.get()).bookId()), "physical equipped book snapshot");
            finishTimer(magic); firebolt.castSpell(world,1,player,CastSource.SPELLBOOK,false);
            require(events[0] == 1 && debits[0] == 1 && projectiles.size() == 1, "one event/debit/effect despite two direct event reentries");
            require(magic.getMana() == 1000-quote, "native debit equals displayed quote");
            var projectile = projectiles.getFirst();
            Method damageGetter = firebolt.getClass().getDeclaredMethod("getDamage", int.class, net.minecraft.world.entity.LivingEntity.class);
            damageGetter.setAccessible(true); float originalDamage = ((Number)damageGetter.invoke(firebolt,1,player)).floatValue();
            require(close(projectile.getDamage(),originalDamage*2), "native projectile actual damage doubled once");
            firebolt.onServerCastComplete(world,1,player,magic,false); NativeTuningCasts.finish(player,frozen);
            book.set(ArcanumTuningComponents.SPELL_TUNING.get(),book.get(ArcanumTuningComponents.SPELL_TUNING.get()).withSpell(firebolt.getSpellResource(),new SpellParameters(Map.of("damage",.5))));
            require(close(projectile.getDamage(),originalDamage*2), "editing after launch does not change existing effect");
            CompoundTag saved = projectile.saveWithoutId(new CompoundTag());
            var replica = new io.redspace.ironsspellbooks.entity.spells.firebolt.FireboltProjectile(world,player); replica.load(saved);
            require(close(replica.getDamage(),originalDamage*2), "native entity persistence retains damage");
            reset(player); magic.setMana(1000); cancel[0] = true; int baseline=projectiles.size();
            require(start(player,firebolt), "cancel-payment setup"); finishTimer(magic); firebolt.castSpell(world,1,player,CastSource.SPELLBOOK,false);
            require(magic.getMana() == 1000 && projectiles.size() == baseline && TuningService.currentCast(player)==null,
                    "cancelled native debit grants no effect and clears snapshot");
            cancel[0]=false; reenter[0]=false; reset(player);
            require(start(player,firebolt), "next cast has no stale rejection"); finishTimer(magic); firebolt.castSpell(world,1,player,CastSource.SPELLBOOK,false);
            require(projectiles.size()==baseline+1 && close(projectiles.getLast().getDamage(),originalDamage*.5), "new edit applies on next paid cast");
            reset(player);
            try (var ignored=NativeTuningContext.open(frozen)) {
                require(NativeTuningContext.multiplier("irons_spellbooks:firebolt","damage",other)==1, "another player cannot use frozen damage");
                firebolt.onCast(world,1,other,CastSource.SCROLL,MagicData.getPlayerMagicData(other));
                require(NativeTuningContext.current()==frozen,"unrelated callback restores original context");
            }
            // Real MagicManager channel callbacks and its ten-tick debit cadence.
            var blaze = SpellRegistry.getSpell("irons_spellbooks:blaze_storm");
            equip(player,blaze,Map.of("damage",2.0)); reset(player); magic.setMana(1000);
            require(start(player,blaze),"continuous cast starts"); var channel=TuningService.currentCast(player);
            Method tick=MagicManager.class.getDeclaredMethod("lambda$tick$0",boolean.class,Player.class); tick.setAccessible(true);
            var manager=new MagicManager(); int beforeDebits=debits[0],beforeEvents=events[0];
            for(int i=0;i<20;i++) tick.invoke(manager,false,player);
            require(debits[0]-beforeDebits==2 && events[0]-beforeEvents==2,"channel retains native one debit/event per ten ticks");
            require(TuningService.currentCast(player)==channel && magic.isCasting(),"channel parameters retained between installments");
            require(magic.getMana()==1000-2*channel.manaCost(),"channel installments use quoted price");
            Utils.serverSideCancelCast(player,false);
            require(TuningService.currentCast(player)==null && !magic.isCasting(),"native cancellation releases channel snapshot");
            // Actual native recast uses parameters frozen at its first successful paid cast.
            var blast=SpellRegistry.getSpell("irons_spellbooks:eldritch_blast");
            var values=new HashMap<>(TuningCatalog.defaults(blast.getSpellResource()).values()); values.put("damage",2.0);
            var recastBook=equip(player,blast,values); reset(player); magic.setMana(1000);
            require(start(player,blast),"initial recast spell starts"); var first=TuningService.currentCast(player);
            finishTimer(magic); blast.castSpell(world,1,player,CastSource.SPELLBOOK,false);
            require(magic.getPlayerRecasts().hasRecastForSpell(blast.getSpellId()),"native recast created");
            float paidBalance=magic.getMana(); blast.onServerCastComplete(world,1,player,magic,false); NativeTuningCasts.finish(player,first);
            values.put("damage",.5); recastBook.set(ArcanumTuningComponents.SPELL_TUNING.get(),recastBook.get(ArcanumTuningComponents.SPELL_TUNING.get()).withSpell(blast.getSpellResource(),new SpellParameters(values)));
            require(start(player,blast),"native second recast starts after edit");
            var second=TuningService.currentCast(player);
            require(second.parameters().getOrDefault("damage",1)==2,"recast keeps original strength after book edit");
            finishTimer(magic); blast.castSpell(world,1,player,CastSource.SPELLBOOK,false);
            require(magic.getMana()==paidBalance,"native recast remains free without duplicate debit");
            reset(player);
            LogUtils.getLogger().info("ARCANUM_EDITOR_LIFECYCLE PASS checks={} paidQuote=true directReentryBlocked=true frozenEntity=true channelCadence=true recastFrozen=true",checks);
        } finally {
            NeoForge.EVENT_BUS.unregister(join); NeoForge.EVENT_BUS.unregister(cast); NeoForge.EVENT_BUS.unregister(mana);
            allEffects.forEach(Entity::discard); reset(player);
        }
    }
    private static ItemStack equip(FakePlayer player,AbstractSpell spell,Map<String,Double> values) {
        ItemStack book=ArcanumItems.pilotGrimoire(); var slots=ISpellContainer.get(book).mutableCopy();
        slots.removeSpellAtIndex(0); slots.addSpellAtIndex(spell,1,0,true); ISpellContainer.set(book,slots.toImmutable());
        book.set(ArcanumTuningComponents.SPELL_TUNING.get(),TuningService.initializeBook(book).withSpell(spell.getSpellResource(),new SpellParameters(values)));
        Utils.setPlayerSpellbookStack(player,book); return book;
    }
    private static boolean start(FakePlayer player,AbstractSpell spell) { return spell.attemptInitiateCast(ItemStack.EMPTY,1,player.level(),player,CastSource.SPELLBOOK,false,"spellbook"); }
    private static void finishTimer(MagicData magic) { while(magic.getCastDurationRemaining()>0) magic.handleCastDuration(); }
    private static void reset(FakePlayer player) { var magic=MagicData.getPlayerMagicData(player); magic.resetCastingState(); TuningService.clearPlayer(player.getUUID()); magic.getPlayerCooldowns().clearCooldowns(); }
    private static boolean close(double a,double b) { return Math.abs(a-b)<.0001; }
    private static void require(boolean value,String message) { checks++; if(!value) throw new IllegalStateException("Lifecycle: "+message); }
}
