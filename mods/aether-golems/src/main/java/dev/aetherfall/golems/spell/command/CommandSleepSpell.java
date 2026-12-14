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
 * Dormir/Acordar. Olhando para um golem: alterna só ele. Sem mirar: se algum dos seus estiver acordado, todos
 * dormem; se todos estiverem dormindo, todos acordam (bom para preparar vários antes de uma luta de chefe).
 * Dormindo, o golem vira um monte de blocos e não gasta mana.
 */
public class CommandSleepSpell extends CommandSpell {
    private static final ResourceLocation ID = AetherGolems.id("command_sleep");

    @Override
    public ResourceLocation getSpellResource() { return ID; }

    @Override
    public CastType getCastType() { return CastType.INSTANT; }

    @Override
    public void onCast(Level level, int spellLevel, LivingEntity caster, CastSource source, MagicData md) {
        if (level instanceof ServerLevel server) {
            GolemCoreEntity aimed = GolemCommands.lookedAt(server, caster);
            List<GolemCoreEntity> golems = aimed != null ? List.of(aimed) : GolemCommands.owned(server, caster);
            boolean anyAwake = golems.stream().anyMatch(g -> g.getBody().isAwake());
            for (GolemCoreEntity g : golems) {
                if (anyAwake) g.sleepGolem();
                else g.wakeGolem();
            }
            if (caster instanceof ServerPlayer sp) {
                String key = golems.isEmpty() ? "message.aethergolems.no_golem"
                        : anyAwake ? "message.aethergolems.sleep" : "message.aethergolems.wake";
                sp.displayClientMessage(Component.translatable(key, golems.size()), true);
            }
        }
        super.onCast(level, spellLevel, caster, source, md);
    }
}
