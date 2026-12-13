package dev.aetherfall.lwe.ship.aero;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBehavior;
import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.rope_connector.RopeConnectorBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachment;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachmentPoint;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Corda com ponta solta (addon do Simulated, sem mixin).
 *
 * <p>No Simulated uma corda sempre liga dois blocos. Aqui a ponta livre é um <b>gancho</b>: um Rope Connector
 * montado como sub-level próprio do Sable, de um bloco só, preso ao fim da corda. Como é uma peça física, ele
 * pende, balança e desce junto quando o carretel solta corda.
 *
 * <ul>
 *   <li><b>Pegar:</b> clique direito com a mão vazia no gancho. Ele passa a seguir a mão (por uma mola; a corda
 *       continua puxando de verdade).</li>
 *   <li><b>Prender:</b> carregando o gancho, clique direito num Rope Connector livre (no chão, numa parede, em
 *       outra nave). A corda passa a ligar o carretel a esse conector e o gancho some.</li>
 *   <li><b>Soltar a ponta:</b> agachado, clique direito com a mão vazia num conector onde chega uma corda vinda de
 *       um carretel. A ponta vira gancho de novo, já na sua mão.</li>
 *   <li><b>Largar:</b> agachado, clique direito em qualquer bloco enquanto carrega o gancho.</li>
 * </ul>
 * Os NPCs usam as mesmas funções ({@link #carry}, {@link #tie}, {@link #release}, {@link #drop}).
 */
public final class FreeRope {
    private FreeRope() {}

    /** Quem carrega qual gancho (posição do gancho no plot do sub-level). */
    private static final Map<UUID, BlockPos> CARRIED = new HashMap<>();
    private static final Map<UUID, Entity> CARRIERS = new HashMap<>();

    // ------------------------------------------------------------------ registro dos ganchos

    public static final class HooksData extends SavedData {
        public static final String NAME = "livingworld_rope_hooks";
        final Set<BlockPos> hooks = new HashSet<>();

        static Factory<HooksData> factory() {
            return new Factory<>(HooksData::new, HooksData::load, null);
        }

        static HooksData load(CompoundTag tag, HolderLookup.Provider r) {
            HooksData d = new HooksData();
            for (Tag t : tag.getList("hooks", Tag.TAG_LONG)) d.hooks.add(BlockPos.of(((LongTag) t).getAsLong()));
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider r) {
            var l = new net.minecraft.nbt.ListTag();
            for (BlockPos p : hooks) l.add(LongTag.valueOf(p.asLong()));
            tag.put("hooks", l);
            return tag;
        }
    }

    private static HooksData data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(HooksData.factory(), HooksData.NAME);
    }

    /** É um gancho (ponta solta) vivo? Limpa do registro o que não existe mais. */
    public static boolean isHook(ServerLevel level, BlockPos plot) {
        HooksData d = data(level);
        if (!d.hooks.contains(plot)) return false;
        RopeStrandHolderBehavior b = behavior(level, plot);
        if (b == null || !b.isAttached()) {
            d.hooks.remove(plot);
            d.setDirty();
            return false;
        }
        return true;
    }

    /** Ganchos do mundo (para os NPCs acharem a ponta da corda da nave). */
    public static Set<BlockPos> hooks(ServerLevel level) {
        return Set.copyOf(data(level).hooks);
    }

    // ------------------------------------------------------------------ peças

    @Nullable
    static RopeStrandHolderBehavior behavior(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof RopeStrandHolderBlockEntity r ? r.getBehavior() : null;
    }

    /** Posição do gancho no mundo (o centro do bloco, levado do plot para onde o sub-level está). */
    public static Optional<Vec3> hookPos(ServerLevel level, BlockPos plot) {
        SubLevelAccess s = SableCompanion.INSTANCE.getContaining(level, plot);
        return s == null ? Optional.empty() : Optional.of(s.logicalPose().transformPosition(Vec3.atCenterOf(plot)));
    }

    /** Onde está um bloco no mundo, esteja ele num sub-level (nave) ou no chão. */
    public static Vec3 worldPos(ServerLevel level, BlockPos pos) {
        SubLevelAccess s = SableCompanion.INSTANCE.getContaining(level, pos);
        return s == null ? Vec3.atCenterOf(pos) : s.logicalPose().transformPosition(Vec3.atCenterOf(pos));
    }

    /** Carretel dono da corda que chega neste conector (ou nulo se não chega corda de carretel). */
    @Nullable
    static BlockPos ownerOf(ServerLevel level, RopeStrandHolderBehavior end) {
        ServerRopeStrand s = end.getAttachedStrand();
        if (s == null || end.ownsRope()) return null;
        RopeAttachment a = s.getAttachment(RopeAttachmentPoint.START);
        return a == null ? null : a.blockAttachment();
    }

    /** Onde chega a outra ponta da corda do carretel (gancho ou poste), ou nulo se o carretel não tem corda. */
    @Nullable
    public static BlockPos otherEnd(ServerLevel level, BlockPos winch) {
        RopeStrandHolderBehavior w = behavior(level, winch);
        ServerRopeStrand s = w == null ? null : w.getAttachedStrand();
        if (s == null) return null;
        RopeAttachment a = s.getAttachment(RopeAttachmentPoint.END);
        return a == null ? null : a.blockAttachment();
    }

    /**
     * Cria um gancho no bloco {@code at} (do mundo, precisa estar livre) preso à corda do carretel {@code winch}.
     * Devolve a posição do gancho no plot, ou nulo se não deu.
     */
    @Nullable
    public static BlockPos spawnHook(ServerLevel level, BlockPos winch, BlockPos at) {
        RopeStrandHolderBehavior w = behavior(level, winch);
        if (w == null) return null;
        BlockState hs = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:rope_connector")).defaultBlockState();
        if (hs.hasProperty(DirectionalBlock.FACING)) hs = hs.setValue(DirectionalBlock.FACING, Direction.UP);
        level.setBlock(at, hs, Block.UPDATE_ALL);
        List<BlockPos> blocks = List.of(at);
        ServerSubLevel sub;
        try {
            sub = SubLevelAssemblyHelper.assembleBlocks(level, at, blocks, BoundingBox3i.from(blocks));
        } catch (RuntimeException e) {
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return null;
        }
        if (sub == null) return null;
        BlockPos plot = BlockPos.containing(sub.logicalPose().transformPositionInverse(Vec3.atCenterOf(at)));
        RopeStrandHolderBehavior h = behavior(level, plot);
        if (h == null || !w.createRope(h, false)) {
            level.setBlock(plot, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            return null;
        }
        HooksData d = data(level);
        d.hooks.add(plot);
        d.setDirty();
        return plot;
    }

    /** Prende a ponta (gancho) num conector livre. A corda passa a ir do carretel até ele; o gancho some. */
    public static boolean tie(ServerLevel level, BlockPos hook, BlockPos connector) {
        if (!isHook(level, hook) || hook.equals(connector)) return false;
        RopeStrandHolderBehavior h = behavior(level, hook), target = behavior(level, connector);
        if (h == null || target == null || target.isAttached() || target.ownsRope()) return false;
        if (!(level.getBlockEntity(connector) instanceof RopeConnectorBlockEntity)) return false;
        BlockPos winch = ownerOf(level, h);
        RopeStrandHolderBehavior w = winch == null ? null : behavior(level, winch);
        if (w == null || !w.createRope(target, false)) return false; // createRope desfaz a corda antiga (a do gancho)
        forgetHook(level, hook);
        level.setBlock(hook, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        Vec3 at = worldPos(level, connector);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1f, 1f);
        return true;
    }

    /**
     * Solta a ponta presa num conector: ela vira gancho de novo, criado no bloco livre mais perto de {@code near}.
     * Devolve o gancho (no plot) ou nulo.
     */
    @Nullable
    public static BlockPos release(ServerLevel level, BlockPos connector, Vec3 near) {
        RopeStrandHolderBehavior end = behavior(level, connector);
        if (end == null || isHook(level, connector)) return null;
        BlockPos winch = ownerOf(level, end);
        if (winch == null) return null;
        BlockPos spot = freeSpot(level, BlockPos.containing(near));
        if (spot == null) return null;
        return spawnHook(level, winch, spot);
    }

    @Nullable
    private static BlockPos freeSpot(ServerLevel level, BlockPos near) {
        for (BlockPos p : BlockPos.withinManhattan(near, 2, 2, 2))
            if (level.getBlockState(p).isAir() && SableCompanion.INSTANCE.getContaining(level, p) == null) return p.immutable();
        return null;
    }

    private static void forgetHook(ServerLevel level, BlockPos hook) {
        HooksData d = data(level);
        if (d.hooks.remove(hook)) d.setDirty();
        CARRIED.values().removeIf(hook::equals);
    }

    // ------------------------------------------------------------------ carregar

    public static void carry(Entity who, BlockPos hook) {
        CARRIED.values().removeIf(hook::equals);
        CARRIED.put(who.getUUID(), hook);
        CARRIERS.put(who.getUUID(), who);
    }

    public static void drop(Entity who) {
        CARRIED.remove(who.getUUID());
        CARRIERS.remove(who.getUUID());
    }

    @Nullable
    public static BlockPos carried(Entity who) {
        return CARRIED.get(who.getUUID());
    }

    /** Onde a mão de quem carrega fica (o gancho é puxado para cá). */
    static Vec3 hand(Entity who) {
        if (who instanceof Player p) return p.getEyePosition().add(p.getLookAngle().scale(1.6)).add(0, -0.5, 0);
        Vec3 fwd = Vec3.directionFromRotation(0, who.getYRot());
        return who.position().add(0, who.getBbHeight() * 0.6, 0).add(fwd.scale(0.5));
    }

    /** A cada tick: o gancho carregado é puxado para a mão como por uma mola amortecida. */
    public static void tick(MinecraftServer server) {
        if (CARRIED.isEmpty()) return;
        Iterator<Map.Entry<UUID, BlockPos>> it = CARRIED.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Entity who = CARRIERS.get(e.getKey());
            if (who == null || !who.isAlive() || !(who.level() instanceof ServerLevel level)) {
                it.remove();
                CARRIERS.remove(e.getKey());
                continue;
            }
            BlockPos hook = e.getValue();
            SubLevelAccess s = SableCompanion.INSTANCE.getContaining(level, hook);
            if (!(s instanceof ServerSubLevel sub) || !isHook(level, hook)) {
                it.remove();
                CARRIERS.remove(e.getKey());
                continue;
            }
            Vec3 pos = sub.logicalPose().transformPosition(Vec3.atCenterOf(hook));
            Vec3 target = hand(who);
            Vec3 gap = target.subtract(pos);
            if (gap.length() > 10) { // a corda acabou ou o gancho enganchou: escapa da mão
                it.remove();
                CARRIERS.remove(e.getKey());
                if (who instanceof Player p) p.displayClientMessage(Component.literal("A corda escapou da mão"), true);
                continue;
            }
            Vec3 want = gap.scale(10);
            if (want.length() > 14) want = want.normalize().scale(14);
            RigidBodyHandle rb = RigidBodyHandle.of(sub);
            Vector3d v = rb.getLinearVelocity(new Vector3d());
            Vector3d w = rb.getAngularVelocity(new Vector3d());
            rb.addLinearAndAngularVelocity(new Vector3d(want.x - v.x, want.y - v.y, want.z - v.z), w.mul(-0.5));
        }
    }

    // ------------------------------------------------------------------ cliques do jogador

    public static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getLevel() instanceof ServerLevel level)) return;
        Player p = e.getEntity();
        if (!p.getMainHandItem().isEmpty()) return;
        BlockPos pos = e.getPos();
        BlockPos held = carried(p);
        if (held != null) {
            if (p.isShiftKeyDown()) {
                drop(p);
                p.displayClientMessage(Component.literal("Largou a ponta da corda"), true);
            } else if (tie(level, held, pos)) {
                drop(p);
                p.displayClientMessage(Component.literal("Corda presa"), true);
            } else {
                p.displayClientMessage(Component.literal("Só dá para prender num conector de corda livre"), true);
            }
            cancel(e);
            return;
        }
        if (isHook(level, pos)) {
            carry(p, pos);
            p.displayClientMessage(Component.literal("Pegou a ponta da corda"), true);
            cancel(e);
            return;
        }
        if (p.isShiftKeyDown()) {
            BlockPos hook = release(level, pos, hand(p));
            if (hook != null) {
                carry(p, hook);
                p.displayClientMessage(Component.literal("Soltou a ponta da corda"), true);
                cancel(e);
            }
        }
    }

    private static void cancel(PlayerInteractEvent.RightClickBlock e) {
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }
}
