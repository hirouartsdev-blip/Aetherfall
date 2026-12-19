package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.magic.SpellInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Magia simples, sem o Iron's Spells: o mago joga poções como a bruxa do jogo (dano, veneno, lentidão) e se cura com
 * regeneração. Serve para o mod funcionar sozinho; com o Iron's instalado, quem lança é o {@link IronsSpellcaster}.
 */
public final class PotionCaster implements Spellcaster {
    static final SpellInfo HARM = new SpellInfo("livingworld:potion_harm", "livingworld:potion", 0, 2, SpellInfo.Role.ATTACK),
            POISON = new SpellInfo("livingworld:potion_poison", "livingworld:potion", 0, 2, SpellInfo.Role.ATTACK),
            SLOW = new SpellInfo("livingworld:potion_slow", "livingworld:potion", 0, 2, SpellInfo.Role.ATTACK),
            MEND = new SpellInfo("livingworld:potion_mend", "livingworld:potion", 0, 2, SpellInfo.Role.SUPPORT);

    /**
     * Sem o Iron's a simulação não ensina nada (catálogo vazio). O mago lança estas sempre, mais fortes com o grau.
     */
    @Override public List<SpellInfo> catalog() { return List.of(); }

    /** O que o mago sem Iron's sabe: tudo, no nível do grau. */
    public static List<SpellInfo> builtin() { return List.of(HARM, POISON, SLOW, MEND); }

    @Override
    public boolean begin(CivilianBody mage, ServerLevel world, SpellInfo spell, int level, LivingEntity target) {
        if (spell == MEND && target != mage) {
            // Cura um aliado (o defensor do portão): poção de regeneração arremessada nele.
            ItemStack heal = new ItemStack(Items.SPLASH_POTION);
            heal.set(DataComponents.POTION_CONTENTS, new PotionContents(level >= 2 ? Potions.STRONG_REGENERATION : Potions.REGENERATION));
            ThrownPotion t = new ThrownPotion(world, mage);
            t.setItem(heal);
            double hx = target.getX() - mage.getX(), hy = target.getY() - mage.getY(), hz = target.getZ() - mage.getZ();
            double hf = Math.sqrt(hx * hx + hz * hz);
            t.shoot(hx, hy + hf * 0.2, hz, 0.75f, 4f);
            world.playSound(null, mage.getX(), mage.getY(), mage.getZ(), SoundEvents.WITCH_THROW, mage.getSoundSource(), 1f, 1f);
            world.addFreshEntity(t);
            return true;
        }
        if (spell == MEND) {
            mage.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, Math.min(1, level - 1)));
            world.playSound(null, mage.getX(), mage.getY(), mage.getZ(), SoundEvents.WITCH_DRINK, mage.getSoundSource(), 1f, 1f);
            return true;
        }
        net.minecraft.core.Holder<Potion> potion = spell == POISON ? Potions.POISON : spell == SLOW ? Potions.SLOWNESS
                // Morto-vivo (zumbi, esqueleto) se cura com poção de dano e se machuca com a de cura.
                : target.isInvertedHealAndHarm() ? (level >= 2 ? Potions.STRONG_HEALING : Potions.HEALING)
                : level >= 2 ? Potions.STRONG_HARMING : Potions.HARMING;
        ItemStack stack = new ItemStack(Items.SPLASH_POTION);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
        ThrownPotion thrown = new ThrownPotion(world, mage);
        thrown.setItem(stack);
        thrown.setXRot(thrown.getXRot() + 20f);
        double dx = target.getX() + target.getDeltaMovement().x - mage.getX();
        double dy = target.getEyeY() - 1.1 - mage.getY();
        double dz = target.getZ() + target.getDeltaMovement().z - mage.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (ShipLine.shipOf(mage) != null && flat > 10) {
            // A bordo de nave: arremesso longo (de amurada a amurada, até uns 56 blocos), com a curva calculada
            // como a de um canhão. O arremesso normal (0,75) não passava de 15 blocos e o mago nunca alcançava.
            double v = 2.0, g = 0.05, x = flat * 1.15; // 1,15: o ar freia a poção no caminho
            double disc = v * v * v * v - g * (g * x * x + 2 * dy * v * v);
            double ang = disc < 0 ? Math.PI / 4 : Math.atan((v * v - Math.sqrt(disc)) / (g * x));
            double t = flat / (v * Math.cos(ang));
            dx += target.getDeltaMovement().x * t;
            dz += target.getDeltaMovement().z * t;
            flat = Math.sqrt(dx * dx + dz * dz);
            thrown.shoot(dx, Math.tan(ang) * flat, dz, (float) v, 1.5f);
        } else thrown.shoot(dx, dy + flat * 0.2, dz, 0.75f, 8f);
        world.playSound(null, mage.getX(), mage.getY(), mage.getZ(), SoundEvents.WITCH_THROW, mage.getSoundSource(), 1f, 0.8f + mage.getRandom().nextFloat() * 0.4f);
        world.addFreshEntity(thrown);
        mage.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        return true;
    }

    @Override public boolean tick(CivilianBody mage, ServerLevel world, @Nullable LivingEntity target) { return false; }
    @Override public void cancel(CivilianBody mage, ServerLevel world) {}
    @Override public int cooldown(SpellInfo spell, int level) { return spell == MEND ? 200 : 60; }
}
