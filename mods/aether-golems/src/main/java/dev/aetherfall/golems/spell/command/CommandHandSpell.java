package dev.aetherfall.golems.spell.command;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.golem.GolemBrain;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.Comparator;

/**
 * Mão: o golem que você olha (ou o mais perto) vem até você, ajoelha e espalma a mão no chão na sua frente.
 * Suba nela e ele levanta devagar até deixar o braço reto na altura do ombro, como uma ponte até o ombro.
 * Agachado: ele abaixa com as duas mãos no chão e fica assim (rampa para subir) até o próximo comando;
 * agachado de novo, levanta.
 */
public class CommandHandSpell extends CommandSpell {
    private static final ResourceLocation ID = AetherGolems.id("command_hand");

    @Override
    public ResourceLocation getSpellResource() { return ID; }

    @Override
    public CastType getCastType() { return CastType.INSTANT; }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster, CastSource source, MagicData md) {
        if (level instanceof ServerLevel server) {
            GolemCoreEntity g = GolemCommands.lookedAt(server, caster);
            if (g == null) {
                g = GolemCommands.owned(server, caster).stream().filter(c -> c.getBody().isAwake())
                        .min(Comparator.comparingDouble(c -> c.distanceToSqr(caster))).orElse(null);
            }
            if (g == null) {
                if (caster instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.aethergolems.no_golem"), true);
            } else if (caster.isShiftKeyDown()) {
                boolean down = g.brain().mode() != GolemBrain.Mode.KNEEL;
                if (down) g.brain().kneel(); else g.brain().stop();
                if (caster instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable(down ? "message.aethergolems.kneel" : "message.aethergolems.stand"), true);
                }
            } else {
                g.brain().offerHand(caster);
                server.sendParticles(ParticleTypes.HAPPY_VILLAGER, caster.getX(), caster.getY() + 0.2, caster.getZ(), 12, 0.6, 0.1, 0.6, 0);
                if (caster instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable("message.aethergolems.hand"), true);
            }
        }
        super.onCast(level, spellLevel, caster, source, md);
    }
}
