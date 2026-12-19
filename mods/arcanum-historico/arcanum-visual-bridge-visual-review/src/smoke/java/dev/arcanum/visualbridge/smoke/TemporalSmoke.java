package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import dev.arcanum.visualbridge.common.spell.EffectTemporalStasis;
import dev.arcanum.visualbridge.progression.*;
import dev.arcanum.visualbridge.visual.GlyphSemantics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.nio.file.*;
import java.util.*;

/** New disposable world; native Ars resolve/cost and external Chronomancy clock. */
public final class TemporalSmoke {
    private final String world = "arcanum-time-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 360_000_000_000L;
    private final List<String> failures = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Map<String,Object> observations = new LinkedHashMap<>();
    private boolean requested, setup, finished;
    private volatile boolean prepared, done;
    private volatile int ticks;
    private Path directory;
    private ServerPlayer player;
    private LivingEntity target;
    private int frozenTick, resumedTick, pending;
    private float beforeHealth;
    private double accumulated;
    public TemporalSmoke() {
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener(this::server);
    }
    private void client(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) { check(false,"Temporal smoke timeout"); finish(mc); return; }
            if (!requested && (mc.screen instanceof AccessibilityOnboardingScreen || mc.screen instanceof TitleScreen)) {
                directory=mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs","visual-smoke"))) throw new IllegalStateException("Unsafe temporal test directory");
                if (mc.screen instanceof AccessibilityOnboardingScreen screen) { screen.onClose(); return; }
                mc.options.pauseOnLostFocus=false; mc.options.hideGui=true;
                mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5);
                GameRules rules=new GameRules(); rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0,null);
                requested=true;
                mc.createWorldOpenFlows().createFreshLevel(world,new LevelSettings(world,GameType.CREATIVE,false,Difficulty.NORMAL,true,rules,WorldDataConfiguration.DEFAULT),
                        new WorldOptions(23537L,false,false),r->r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);
            }
            if (requested && !setup && mc.player!=null && mc.getSingleplayerServer()!=null) {
                setup=true; UUID id=mc.player.getUUID(); var server=mc.getSingleplayerServer();
                server.execute(()->prepare(server.getPlayerList().getPlayer(id)));
            }
            if (prepared && ticks>=40 && !observations.containsKey("captureRequested")) {
                observations.put("captureRequested",true); pending++;
                Screenshot.grab(mc.gameDirectory,"temporal-stasis.png",mc.getMainRenderTarget(),m->pending--);
            }
            if (done && pending==0) finish(mc);
        } catch(Throwable error) { check(false,error.toString()); finish(mc); }
    }
    private void prepare(ServerPlayer p) {
        try {
            player=p;
            ManaOrigins.get(p.getServer()).set(p.getUUID(),new ManaOrigin(2500,0xd4b5fa,GlyphSemantics.Element.TIME,false,ManaTier.NORMAL));
            p.setGameMode(GameType.CREATIVE); p.teleportTo(.5,81,.5); p.connection.teleport(.5,81,.5,0,0);
            p.getAbilities().flying=true; p.onUpdateAbilities();
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(ItemsRegistry.CREATIVE_SPELLBOOK.get()));
            for(int x=-4;x<=4;x++) for(int z=-3;z<=9;z++) p.serverLevel().setBlock(new BlockPos(x,80,z),Blocks.SMOOTH_STONE.defaultBlockState(),3);
            var cow=EntityType.COW.create(p.serverLevel()); if(cow==null) throw new IllegalStateException("No cow fixture");
            cow.setNoAi(true); cow.moveTo(.5,81,5.5,0,0); p.serverLevel().addFreshEntity(cow); target=cow;
            beforeHealth=cow.getHealth();
            check(EffectTemporalStasis.chronomancyAvailable(),"Installed Chronomancy local API unavailable");
            prepared=true;
        } catch(Throwable error) { check(false,error.toString()); done=true; }
    }
    private void server(ServerTickEvent.Post event) {
        if(!prepared||done||finished) return;
        try {
            ticks++;
            var holder=BuiltInRegistries.MOB_EFFECT.getHolder(EffectTemporalStasis.STASIS_EFFECT).orElseThrow();
            if(ticks==20) {
                double debit=resolve(); check(target.hasEffect(holder),"Native Ars resolve did not apply Chronomancy stasis");
                observations.put("nativeResolveDebit",debit); frozenTick=target.tickCount;
            }
            if(ticks==35) {
                check(target.tickCount==frozenTick,"Stasis did not pause native entity ticks");
                target.hurt(player.damageSources().playerAttack(player),2);
                accumulated=buffered(); check(accumulated>0,"Native stasis did not buffer actual incoming damage");
                check(target.getHealth()==beforeHealth,"Buffered damage was applied before stasis ended");
            }
            if(ticks==40) {
                double debit=resolve(); check(buffered()==accumulated,"Reapplication erased native accumulated damage");
                observations.put("reapplicationDebitAndRetainedDamage",List.of(debit,accumulated));
            }
            if(ticks==95) {
                check(!target.hasEffect(holder),"Native external-clock expiry failed");
                check(Math.abs(beforeHealth-target.getHealth()-accumulated)<.001,"Native expiry did not release buffered damage");
                resumedTick=target.tickCount;
            }
            if(ticks==110) {
                check(target.tickCount>resumedTick,"Entity ticks did not resume after stasis");
                observations.put("healthBeforeAfter",List.of(beforeHealth,target.getHealth()));
                observations.put("nativeTickPauseResume",true); observations.put("nativeExpiryAndDamageRelease",true);
                player.getServer().saveEverything(false,true,true); done=true;
            }
        } catch(Throwable error) { check(false,error.toString()); done=true; }
    }
    private double resolve() {
        var spell=new Spell(MethodTouch.INSTANCE,EffectTemporalStasis.INSTANCE);
        var resolver=new SpellResolver(SpellContext.fromEntity(spell,player,player.getMainHandItem()));
        var mana=CapabilityRegistry.getMana(player); mana.setMaxMana(2500); mana.setMana(2500);
        check(resolver.canCast(player),"Native Ars mana/tier validation denied funded fixture");
        check(!resolver.postEvent().isCanceled(),"Native cast event cancelled temporal fixture");
        double expected=resolver.getExpendedCost(),before=mana.getCurrentMana();
        resolver.expendMana(); resolver.onResolveEffect(player.serverLevel(),new EntityHitResult(target));
        double debit=before-mana.getCurrentMana();
        check(Math.abs(debit-expected)<.001 && debit>0,"Temporal cast did not pay native Ars cost once"); return debit;
    }
    private double buffered() throws ReflectiveOperationException {
        return ((Number)Class.forName("com.chronomancy.effect.TemporalStasisEvents").getMethod("getAccumulatedDamage",LivingEntity.class).invoke(null,target)).doubleValue();
    }
    private void check(boolean pass,String message) { if(!pass&&!failures.contains(message)) failures.add(message); }
    private void finish(Minecraft mc) {
        if(finished) return; finished=true;
        try { if(directory!=null) Files.writeString(directory.resolve("temporal-smoke-report.json"),new GsonBuilder().setPrettyPrinting().create().toJson(
                Map.of("status",done&&failures.isEmpty()?"PASS":"FAIL","world",world,"observations",observations,"failures",failures,
                        "scope","Integrated server native Ars targeted resolve, native mana once, native Chronomancy freeze/expiry/damage buffer, no reinitialization. No absent-mod fallback or two-client multiplayer validation."))); }
        catch(Exception error) { error.printStackTrace(); }
        dev.arcanum.visualbridge.ArcanumVisualBridge.LOGGER.info("AVB_TEMPORAL_SMOKE_RESULT: {} {}",done&&failures.isEmpty()?"PASS":"FAIL",failures); mc.stop();
    }
}
