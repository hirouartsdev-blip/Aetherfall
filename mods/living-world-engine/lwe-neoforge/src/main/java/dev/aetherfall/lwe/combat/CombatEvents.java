package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.combat.formation.SquadManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.CombatStyle;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Liga o combate tático aos eventos do jogo. Tudo aqui só mexe em NPCs do Living World. */
public final class CombatEvents {
    /** Evita que o dano extra (golpe em área, habilidade da arma) dispare outro dano extra. */
    private static final ThreadLocal<Boolean> EXTRA = ThreadLocal.withInitial(() -> false);

    private CombatEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener(CombatEvents::onShieldBlock);
        bus.addListener(CombatEvents::onDamaged);
        bus.addListener(CombatEvents::onLeave);
        bus.addListener((LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel sl) {
                SquadManager.tick(sl);
                GateWar.tick(sl);
                dev.aetherfall.lwe.combat.raid.DungeonRaid.tick(sl);
                dev.aetherfall.lwe.combat.raid.AdventureScheduler.tick(sl);
                CombatStage.tick(sl);
            }
        });
        bus.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> CombatCommands.register(e.getDispatcher()));
    }

    /** Escudo do NPC bloqueou um golpe: machado (ou arma que desliga escudo) desliga por 5 s, como no jogador. */
    static void onShieldBlock(LivingShieldBlockEvent e) {
        if (!(e.getEntity() instanceof CivilianBody b) || b.level().isClientSide || !e.getBlocked()) return;
        var src = e.getDamageSource();
        if (src.is(DamageTypeTags.IS_PROJECTILE)) return;
        if (src.getDirectEntity() instanceof LivingEntity attacker && attacker.canDisableShield()) ShieldReflex.disable(b);
    }

    static void onDamaged(LivingDamageEvent.Post e) {
        if (EXTRA.get() || e.getEntity().level().isClientSide || e.getNewDamage() <= 0) return;
        var src = e.getSource();
        if (!(src.getEntity() instanceof CivilianBody attacker) || src.getDirectEntity() != attacker) return;
        if (src.is(DamageTypeTags.IS_PROJECTILE)) return;
        EXTRA.set(true);
        try {
            if (CombatRoles.style(attacker) == CombatStyle.BRUTE && attacker.isFighter())
                Brawlers.splash(attacker, e.getEntity(), e.getNewDamage());
            dev.aetherfall.lwe.compat.SimplySwordsCompat.postHit(attacker, e.getEntity(), e.getNewDamage());
        } finally {
            EXTRA.set(false);
        }
    }

    /**
     * Goblin com coisa catada saindo do mundo (longe dos jogadores): o que ele catou vai para a sacola da Persona
     * (como as flechas e a comida dela), nada se perde. Pôr um item no chão de um chunk que está descarregando não é
     * seguro, por isso vai para a sacola.
     */
    static void onLeave(EntityLeaveLevelEvent e) {
        if (!(e.getEntity() instanceof CivilianBody b) || e.getLevel().isClientSide() || !b.combat.carriesLoot) return;
        if (b.isDeadOrDying()) return; // morreu: o item cai pela chance de queda
        ItemStack s = b.getItemBySlot(EquipmentSlot.OFFHAND);
        b.combat.carriesLoot = false;
        if (s.isEmpty()) return;
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem());
        b.persona().ifPresent(p -> p.inventory().add(dev.aetherfall.lwe.sim.id.Key.of(id.getNamespace(), id.getPath()), s.getCount()));
        b.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
    }
}
