package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.core.LweServer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/**
 * Corpo temporário de uma Persona. NÃO é salvo com o chunk ({@link #shouldBeSaved()} é falso):
 * a Persona é a fonte da verdade, então não existe risco de corpos duplicados depois de
 * reiniciar, nem de perder o NPC se a entidade sumir.
 */
public class PersonaBody extends PathfinderMob {
    private UUID personaId;
    private boolean deathHandled;

    public PersonaBody(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.25);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.6));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    public Optional<UUID> personaId() {
        return Optional.ofNullable(personaId);
    }

    public void bind(UUID persona) {
        this.personaId = persona;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof Player player) {
            LweServer.get().flatMap(LweServer::embodiment).ifPresent(m -> m.onHurtByPlayer(this, player));
        }
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && !deathHandled) {
            deathHandled = true;
            LweServer.get().flatMap(LweServer::embodiment).ifPresent(m -> m.onBodyDied(this, source));
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!level().isClientSide && !deathHandled) {
            LweServer.get().flatMap(LweServer::embodiment).ifPresent(m -> m.onBodyRemoved(this, reason));
        }
    }
}
