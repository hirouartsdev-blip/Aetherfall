package dev.aetherfall.lwe.sim.magic;

/**
 * Uma magia que existe no servidor (lida do Iron's Spells e dos addons pelo lado do jogo).
 *
 * @param id       id da magia, ex. {@code irons_spellbooks:fireball}
 * @param school   escola, ex. {@code irons_spellbooks:fire}
 * @param rarity   raridade mínima: 0 comum, 1 incomum, 2 rara, 3 épica, 4 lendária
 * @param maxLevel nível máximo da magia
 * @param role     para que o mago usa a magia
 */
public record SpellInfo(String id, String school, int rarity, int maxLevel, Role role) {
    public enum Role {
        /** Fere o inimigo (projétil, raio, área). */
        ATTACK,
        /** Cura ou fortalece a si mesmo ou aliados. */
        SUPPORT,
        /** Protege (escudo, barreira, armadura de magia). */
        DEFENSE,
        /** Invoca ajudantes. */
        SUMMON,
        /** Move o mago (teletransporte, investida): o mago NPC ainda não usa, então não aprende. */
        MOVE,
        /** Não serve em luta (luz, visão, utilidades): o mago não aprende. */
        UTILITY
    }

    public SpellInfo {
        rarity = Math.max(0, Math.min(4, rarity));
        maxLevel = Math.max(1, maxLevel);
    }
}
