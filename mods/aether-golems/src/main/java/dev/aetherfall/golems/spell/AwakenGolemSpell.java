package dev.aetherfall.golems.spell;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Despertar Golem: consome um Totem da Imortalidade, que vira o núcleo de um golem no ponto para onde
 * o mago está olhando. É uma magia de <b>segurar</b>: enquanto o botão fica apertado ela gasta mana a cada meio
 * segundo e o golem que vai nascer cresce; ao soltar (ou quando a mana acaba, ou no tempo máximo) ele é invocado
 * do tamanho que chegou. Um toque rápido faz um golem pequeno; segurar até o fim, o golem grande O golem serve a quem o despertou.
 */
public class AwakenGolemSpell extends AbstractSpell {
    private final ResourceLocation id;
    private final dev.aetherfall.golems.golem.GolemKind kind;
    private static final double RANGE = 24.0;

    private final DefaultConfig defaultConfig;

    /** Despertar Golem (pedra, evocação). */
    public AwakenGolemSpell() {
        this("awaken_golem", dev.aetherfall.golems.golem.GolemKind.STONE, SchoolRegistry.EVOCATION_RESOURCE);
    }

    public AwakenGolemSpell(String name, dev.aetherfall.golems.golem.GolemKind kind, ResourceLocation school) {
        this.id = AetherGolems.id(name);
        this.kind = kind;
        this.defaultConfig = new DefaultConfig()
                .setMinRarity(SpellRarity.EPIC)
                .setSchoolResource(school)
                .setMaxLevel(5)
                .setCooldownSeconds(kind.grows() ? 90 : 300)
                .build();
        // custo a cada meio segundo segurando (o total depende de quanto tempo segura)
        this.baseManaCost = kind.grows() ? 14 : 18;
        this.manaCostPerLevel = 3;
        this.baseSpellPower = 1;
        this.spellPowerPerLevel = 1;
        this.castTime = CHARGE_TICKS; // tempo máximo segurando (depois disso invoca sozinho no tamanho máximo)
    }

    @Override
    public ResourceLocation getSpellResource() { return id; }

    public dev.aetherfall.golems.golem.GolemKind kind() { return kind; }

    @Override
    public DefaultConfig getDefaultConfig() { return defaultConfig; }

    @Override
    public CastType getCastType() { return CastType.CONTINUOUS; }

    @Override
    public Optional<SoundEvent> getCastStartSound() { return Optional.of(SoundEvents.EVOKER_PREPARE_SUMMON); }

    @Override
    public Optional<SoundEvent> getCastFinishSound() {
        return Optional.empty(); // o som toca quando o golem nasce, não a cada pulso da carga
    }

    @Override
    public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        Component size = Component.translatable("ui.aethergolems.charge_size", height(MIN_SCALE), height(maxScale(spellLevel)), CHARGE_TICKS / 20);
        if (kind.grows()) return List.of(Component.translatable("ui.aethergolems.lifetime", (int) coreMana(spellLevel)), size.copy());
        return List.of(Component.translatable("ui.aethergolems.core_mana", (int) coreMana(spellLevel)), size.copy());
    }

    /** Golem de pedra: mana do núcleo. Golem da natureza: segundos de vida (ele é temporário). */
    private double coreMana(int spellLevel) {
        if (kind.grows()) return GolemConfig.NATURE_LIFETIME.get() + GolemConfig.NATURE_LIFETIME_PER_LEVEL.get() * (spellLevel - 1);
        return GolemConfig.BASE_MANA.get() + GolemConfig.MANA_PER_LEVEL.get() * (spellLevel - 1);
    }

    @Override
    public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity entity, MagicData magicData) {
        if (findTotem(entity) == null) {
            if (entity instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable(kind.grows() ? "message.aethergolems.need_seed" : "message.aethergolems.need_totem"), true);
            }
            return false;
        }
        if (findGround(level, entity) == null) {
            if (entity instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.aethergolems.no_ground"), true);
            }
            return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- carga

    /** Segurando no máximo 6 s; pulsos de carga a cada 10 ticks (o Iron's cobra a mana em cada um). */
    public static final int CHARGE_TICKS = 120;
    private static final int PULSES = CHARGE_TICKS / 10;
    /** Menor golem: ~6 blocos de altura. */
    public static final double MIN_SCALE = 0.3;

    /** Maior tamanho pelo nível da magia: nível 1 chega a 4/5 do golem grande, o nível 3 é ele, o nível 5 passa um pouco. */
    public static double maxScale(int spellLevel) {
        return Math.min(dev.aetherfall.golems.golem.GolemShape.MAX_SCALE, 0.8 + 0.1 * (spellLevel - 1));
    }

    /** Altura do golem (blocos) num tamanho. */
    private static int height(double scale) {
        return (int) Math.round(21 * scale);
    }

    private static final class Charge {
        int pulses;
        @Nullable Vec3 ground;
        float yaw;
    }

    private static final Map<UUID, Charge> CHARGES = new HashMap<>();

    private static double scaleFor(int pulses, int spellLevel) {
        double f = Math.min(1.0, Math.max(0, pulses - 1) / (double) (PULSES - 1));
        f = Math.sqrt(f); // cresce rápido no começo e devagar perto do máximo
        return MIN_SCALE + (maxScale(spellLevel) - MIN_SCALE) * f;
    }

    /** Cada pulso (a cada meio segundo segurando, mana já cobrada pelo Iron's): o golem a nascer cresce. */
    @Override
    public void onCast(Level level, int spellLevel, LivingEntity entity, CastSource castSource, MagicData magicData) {
        if (level instanceof ServerLevel server) {
            Charge c = CHARGES.computeIfAbsent(entity.getUUID(), k -> new Charge());
            if (c.ground == null) {
                c.ground = findGround(level, entity);
                c.yaw = entity.getYRot() + 180f;
            }
            c.pulses++;
            double scale = scaleFor(c.pulses, spellLevel);
            if (c.ground != null) chargeEffects(server, c.ground, scale, c.pulses);
            if (entity instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.aethergolems.charging", height(scale),
                        (int) Math.round(100 * (scale - MIN_SCALE) / (maxScale(spellLevel) - MIN_SCALE))), true);
            }
        }
        super.onCast(level, spellLevel, entity, castSource, magicData);
    }

    /** Soltou o botão, acabou a mana ou chegou no máximo: o golem nasce do tamanho que a carga chegou. */
    @Override
    public void onServerCastComplete(Level level, int spellLevel, LivingEntity entity, MagicData playerMagicData, boolean cancelled) {
        Charge c = CHARGES.remove(entity.getUUID());
        if (level instanceof ServerLevel server && c != null && c.pulses > 0) {
            Vec3 ground = c.ground != null ? c.ground : findGround(level, entity);
            if (ground != null) summon(server, entity, spellLevel, scaleFor(c.pulses, spellLevel), ground, c.yaw);
        }
        super.onServerCastComplete(level, spellLevel, entity, playerMagicData, cancelled);
    }

    /** Círculo no chão do tamanho do golem e uma coluna de pó subindo até a altura que ele vai ter. */
    private void chargeEffects(ServerLevel server, Vec3 g, double scale, int pulse) {
        double r = 2.5 + 5.5 * scale;
        int n = (int) (24 + 40 * scale);
        var dust = kind.grows() ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ENCHANT;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            server.sendParticles(dust, g.x + Math.cos(a) * r, g.y + 0.15, g.z + Math.sin(a) * r, 1, 0, 0.05, 0, 0);
        }
        double h = 21 * scale;
        for (int i = 0; i < 12; i++) {
            double y = g.y + h * i / 11.0;
            server.sendParticles(kind.grows() ? ParticleTypes.SPORE_BLOSSOM_AIR : ParticleTypes.ASH, g.x, y, g.z, 3, 0.6 * scale, 0.2, 0.6 * scale, 0);
        }
        server.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, g.x, g.y + h, g.z, 4, 0.3, 0.1, 0.3, 0.01);
        server.playSound(null, g.x, g.y, g.z, SoundEvents.AMETHYST_BLOCK_RESONATE, net.minecraft.sounds.SoundSource.PLAYERS,
                0.8f, (float) (1.6 - 0.9 * scale));
        if (pulse % 2 == 0) {
            server.playSound(null, g.x, g.y, g.z, SoundEvents.GRAVEL_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 0.6f + (float) scale, 0.6f);
        }
    }

    /** Invoca o golem agora, no tamanho dado (também usado pelos testes). */
    public @Nullable GolemCoreEntity summon(ServerLevel server, LivingEntity entity, int spellLevel, double scale, @Nullable Vec3 ground, float yaw) {
        ItemStack totem = findTotem(entity);
        if (ground == null) ground = findGround(server, entity);
        if (totem == null || ground == null) {
            if (entity instanceof ServerPlayer sp) sp.displayClientMessage(Component.translatable(
                    totem == null ? (kind.grows() ? "message.aethergolems.need_seed" : "message.aethergolems.need_totem") : "message.aethergolems.no_ground"), true);
            return null;
        }
        if (!(entity instanceof Player p && p.getAbilities().instabuild)) totem.shrink(1);

        // o núcleo fica no centro do tronco: os pés tocam o chão
        double feet = dev.aetherfall.golems.golem.GolemShape.of(scale).feetY();
        Vec3 root = ground.add(0, -feet, 0);
        // golem menor guarda menos mana no núcleo (ele também gasta menos andando)
        float mana = (float) (coreMana(spellLevel) * (kind.grows() ? 1.0 : 0.4 + 0.6 * Math.min(1, scale)));
        GolemCoreEntity core = GolemCoreEntity.create(server, root, yaw, mana, entity, kind, scale);
        server.addFreshEntity(core);
        AetherGolems.LOGGER.info("[golem] invocado com escala {} ({} blocos de altura, {} blocos de corpo)",
                String.format("%.2f", scale), height(scale), core.getBody().shape().totalBlocks());

        if (kind.grows()) {
            core.getBody().setWood(dev.aetherfall.golems.golem.GolemKind.woodFor(server.getBiome(net.minecraft.core.BlockPos.containing(ground))));
            server.sendParticles(ParticleTypes.HAPPY_VILLAGER, ground.x, ground.y + 0.3, ground.z, 60, 2.0, 0.3, 2.0, 0);
            server.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, ground.x, ground.y + 1, ground.z, 40, 3.0, 1.0, 3.0, 0);
        } else {
            server.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, ground.x, ground.y + 0.5, ground.z, 80, 0.6, 0.3, 0.6, 0.5);
        }
        server.playSound(null, ground.x, ground.y, ground.z, kind.grows() ? SoundEvents.BONE_MEAL_USE : SoundEvents.TOTEM_USE,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 1.0f);
        server.playSound(null, ground.x, ground.y, ground.z, SoundEvents.WARDEN_EMERGE,
                net.minecraft.sounds.SoundSource.HOSTILE, (float) (0.6 + scale), (float) (1.3 - 0.6 * scale));
        return core;
    }

    /**
     * O que a magia consome: Totem da Imortalidade (golem de pedra, vira o núcleo) ou Semente Ancestral (golem da
     * natureza). Na mão ou em qualquer lugar do inventário.
     */
    private @Nullable ItemStack findTotem(LivingEntity entity) {
        net.minecraft.world.item.Item need = kind.grows() ? AetherGolems.ANCIENT_SEED.get() : Items.TOTEM_OF_UNDYING;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = entity.getItemInHand(hand);
            if (s.is(need)) return s;
        }
        if (entity instanceof Player p) {
            for (ItemStack s : p.getInventory().items) if (s.is(need)) return s;
        }
        return null;
    }

    /** Ponto do chão (topo do bloco) para onde o mago olha. */
    private static @Nullable Vec3 findGround(Level level, LivingEntity entity) {
        Vec3 eye = entity.getEyePosition();
        Vec3 end = eye.add(entity.getLookAngle().scale(RANGE));
        BlockHitResult hit = dev.aetherfall.golems.golem.GolemCombat.clipWorld(level, new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        if (hit.getType() != HitResult.Type.BLOCK) {
            // olhando para o ar: procura o chão embaixo do ponto final
            BlockHitResult down = dev.aetherfall.golems.golem.GolemCombat.clipWorld(level, new ClipContext(end, end.add(0, -RANGE, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
            if (down.getType() != HitResult.Type.BLOCK) return null;
            hit = down;
        }
        var top = hit.getBlockPos();
        // sobe até achar ar (se acertou a lateral de um morro)
        for (int i = 0; i < 8 && !level.getBlockState(top.above()).isAir(); i++) top = top.above();
        return new Vec3(top.getX() + 0.5, top.getY() + 1.0, top.getZ() + 0.5);
    }
}
