package dev.aetherfall.golems.spell.command;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Andar: aponta o cajado e o golem anda naquela direção sozinho, até receber outro comando ou bater numa parede.
 * Em cima do golem, comanda o golem montado. Agachado, manda parar.
 */
public class CommandWalkSpell extends CommandSpell {
    private static final ResourceLocation ID = AetherGolems.id("command_walk");

    @Override
    public ResourceLocation getSpellResource() { return ID; }

    @Override
    public CastType getCastType() { return CastType.INSTANT; }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster, CastSource source, MagicData md) {
        if (level instanceof ServerLevel server) {
            List<GolemCoreEntity> golems = GolemCommands.chosen(server, caster, true);
            if (golems.isEmpty() && caster instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.aethergolems.no_golem"), true);
            }
            boolean stop = caster.isShiftKeyDown();
            for (GolemCoreEntity g : golems) {
                if (stop) g.brain().stop();
                else g.brain().walk(caster.getLookAngle());
            }
            if (caster instanceof ServerPlayer sp && !golems.isEmpty()) {
                sp.displayClientMessage(Component.translatable(stop ? "message.aethergolems.stop" : "message.aethergolems.walk"), true);
            }
        }
        super.onCast(level, spellLevel, caster, source, md);
    }
}
