package dev.aetherfall.lwe.combat;

import net.minecraft.world.entity.Entity;

/** Dono de uma invocação pelo Iron's Spells. Só é carregada com o Iron's instalado. */
final class IronsOwner {
    private IronsOwner() {}

    static Entity of(Entity summon) {
        return io.redspace.ironsspellbooks.capabilities.magic.SummonManager.getOwner(summon);
    }
}
