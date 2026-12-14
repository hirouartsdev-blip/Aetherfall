package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.magic.SpellInfo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Quem sabe lançar as magias do servidor: o Iron's Spells, se estiver instalado ({@link IronsSpellcaster}), ou as
 * poções do jogo ({@link PotionCaster}). Só o lado do servidor chama isto.
 */
public interface Spellcaster {
    /** As magias que existem no servidor, para a simulação ensinar aos magos. */
    List<SpellInfo> catalog();

    /** Começa a lançar {@code spell} no nível {@code level}, mirando {@code target} (pode ser o próprio mago). */
    boolean begin(CivilianBody mage, ServerLevel world, SpellInfo spell, int level, LivingEntity target);

    /** Um tick da magia em andamento. Devolve se ainda está lançando. */
    boolean tick(CivilianBody mage, ServerLevel world, @Nullable LivingEntity target);

    /** Interrompe a magia em andamento (alvo sumiu, mago fugiu). */
    void cancel(CivilianBody mage, ServerLevel world);

    /** Mana que a magia gasta nesse nível (9.1). */
    default int manaCost(SpellInfo spell, int level) { return 20; }

    /** Espera, em ticks, até poder lançar a mesma magia de novo. */
    int cooldown(SpellInfo spell, int level);

    static Spellcaster get() { return Holder.CASTER; }

    final class Holder {
        private Holder() {}
        static final Spellcaster CASTER = net.neoforged.fml.ModList.get().isLoaded("irons_spellbooks")
                ? IronsSpellcaster.create() : new PotionCaster();
    }
}
