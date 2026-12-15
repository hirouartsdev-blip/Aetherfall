package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.manabirth.ManaBirthController;
import dev.arcanum.irons.manabirth.ManaBirthDistribution;
import dev.arcanum.irons.manabirth.ManaBirthProfiles;
import dev.arcanum.irons.manafamiliar.ManaFamiliarController;
import dev.arcanum.irons.manafamiliar.ManaFamiliarPreferenceStore;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.Random;
import java.util.UUID;

/** Development-only, actual native attributes/events and save-owned profile acceptance. */
@EventBusSubscriber(modid = "arcanum")
public final class ManaBirthRuntimeProbe {
    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.manaBirthProbe")) return;
        try {
            var server = event.getServer();
            var world = server.overworld();
            var store = ManaBirthProfiles.get(server);
            var noMana = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "NoManaBirthProbe"));
            var d = ManaBirthDistribution.DEFAULT;
            var onlyNone = new ManaBirthDistribution(1, 0, 0, 0, 0, d.weak(), d.common(), d.high(), d.exceptional());
            var noManaProfile = store.ensure(noMana.getUUID(), false, 100, onlyNone, new Random(1)).orElseThrow();
            var damage = noMana.getAttribute(Attributes.ATTACK_DAMAGE);
            var speed = noMana.getAttribute(Attributes.MOVEMENT_SPEED);
            double beforeDamage = damage.getValue(), beforeSpeed = speed.getValue();
            ManaBirthController.apply(noMana, noManaProfile);
            require(!ManaBirthController.hasMana(noMana), "NO_MANA identity is authoritative");
            require(close(damage.getValue(), beforeDamage * 1.30), "physical damage compensation is 30 percent");
            require(close(speed.getValue(), beforeSpeed * 1.15), "movement compensation is 15 percent");
            double appliedDamage = damage.getValue(), appliedSpeed = speed.getValue();
            for (int i = 0; i < 8; i++) ManaBirthController.apply(noMana, noManaProfile);
            require(close(damage.getValue(), appliedDamage) && close(speed.getValue(), appliedSpeed), "reapplying does not stack bonuses");
            var reserve = noMana.getAttribute(AttributeRegistry.MAX_MANA);
            reserve.addTransientModifier(new AttributeModifier(ResourceLocation.fromNamespaceAndPath("arcanum", "probe_mana_gear"),
                    600, AttributeModifier.Operation.ADD_VALUE));
            require(reserve.getValue() == 0, "equipment cannot give born NO_MANA a usable reserve");
            MagicData magic = MagicData.getPlayerMagicData(noMana);
            magic.setServerPlayer(noMana);
            magic.setMana(500);
            require(magic.getMana() == 0, "mana changes cannot refill a NO_MANA reserve");
            var fireball = SpellRegistry.FIREBALL_SPELL.get();
            for (CastSource source : new CastSource[]{CastSource.SPELLBOOK, CastSource.SCROLL}) {
                var preCast = new SpellPreCastEvent(noMana, fireball.getSpellId(), 1, fireball.getSchoolType(), source);
                NeoForge.EVENT_BUS.post(preCast);
                require(preCast.isCanceled(), "NO_MANA is blocked for " + source);
            }
            var preferences = ManaFamiliarPreferenceStore.get(server);
            preferences.setEligible(noMana.getUUID(), false);
            require(!preferences.preferenceFor(noMana.getUUID()).orElseThrow().eligible(), "NO_MANA has no familiar");
            ManaFamiliarController.snapshot(noMana).ifPresent(snapshot -> require(!snapshot.eligible(), "NO_MANA client snapshot has no familiar"));
            var clone = new FakePlayer(world, new GameProfile(noMana.getUUID(), "NoManaCloneProbe"));
            ManaBirthController.clonePlayer(new PlayerEvent.Clone(clone, noMana, true));
            require(ManaBirthController.profileFor(clone).orElseThrow().equals(noManaProfile), "death preserves exact birth identity");
            require(close(clone.getAttributeValue(Attributes.ATTACK_DAMAGE), appliedDamage), "death clone receives compensation exactly once");
            require(close(clone.getAttributeValue(Attributes.MOVEMENT_SPEED), appliedSpeed), "death clone preserves speed compensation");
            var manaUser = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "CommonManaBirthProbe"));
            var exactCommon = new ManaBirthDistribution(0, 0, 1, 0, 0, d.weak(),
                    new ManaBirthDistribution.Range(163, 163), d.high(), d.exceptional());
            var ordinary = store.ensure(manaUser.getUUID(), false, 100, exactCommon, new Random(2)).orElseThrow();
            ManaBirthController.apply(manaUser, ordinary);
            require(ManaBirthController.hasMana(manaUser) && manaUser.getAttributeValue(AttributeRegistry.MAX_MANA) == 163,
                    "birth potential becomes the actual native reserve");
            require(!manaUser.getAttribute(Attributes.ATTACK_DAMAGE).hasModifier(ManaBirthController.PHYSICAL_DAMAGE),
                    "mana user does not get physical compensation");
            var allowed = new SpellPreCastEvent(manaUser, fireball.getSpellId(), 1, fireball.getSchoolType(), CastSource.SCROLL);
            NeoForge.EVENT_BUS.post(allowed);
            require(!allowed.isCanceled(), "ordinary mana user retains native casting permissions");
            require(ManaBirthController.pointGainMultiplier() == 1.5, "point compensation is 50 percent");
            LogUtils.getLogger().info("ARCANUM_MANA_BIRTH PASS nativeReserve=true physicalBonuses=true idempotent=true gearCannotGrantMana=true castingBlocked=true noFamiliar=true clone=true points=1.5");
        } catch (Throwable failure) {
            LogUtils.getLogger().error("ARCANUM_MANA_BIRTH FAIL", failure);
        } finally {
            event.getServer().execute(() -> event.getServer().halt(false));
        }
    }

    private static boolean close(double a, double b) { return Math.abs(a - b) < 1e-7; }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private ManaBirthRuntimeProbe() {}
}
