package dev.arcanum.irons.client.color.spell;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

import java.util.Optional;
import java.util.WeakHashMap;

/** Identity comes from native payload map keys; neither the camera nor the local player is an owner fallback. */
public final class IronsableEffectOwners {
    private static final int MAX_STATES = 2048;
    private static final WeakHashMap<Object, Owner> OWNERS = new WeakHashMap<>();
    private static final ThreadLocal<ManaCastColor> DRAW_COLOR = new ThreadLocal<>();

    public static void remember(Object state, Object nativeKey) {
        if (!(nativeKey instanceof Integer key) || state == null) return;
        String cls = state.getClass().getName();
        boolean hash = cls.equals("com.ironsable.net.GlueState$Bond");
        if (!hash && !cls.equals("com.ironsable.net.ChainState$Chain")
                && !cls.equals("com.ironsable.net.GraspState$Grasp")
                && !cls.equals("com.ironsable.net.BarrierState$Barrier")) return;
        if (OWNERS.size() >= MAX_STATES) OWNERS.clear();
        Owner owner = new Owner(key, hash);
        owner.snapshot = SpellManaColorContext.current().filter(owner::matches).orElseGet(() -> owner.resolve().orElse(null));
        OWNERS.put(state, owner);
    }

    public static void select(Object state) {
        Owner owner = OWNERS.get(state);
        if (owner == null) { DRAW_COLOR.remove(); return; }
        if (owner.snapshot == null) owner.snapshot = owner.resolve().orElse(null);
        if (owner.snapshot == null) DRAW_COLOR.remove(); else DRAW_COLOR.set(owner.snapshot);
    }

    public static VertexConsumer color(VertexConsumer original) {
        ManaCastColor snapshot = DRAW_COLOR.get();
        return snapshot == null ? original : new SpellManaVertexConsumer(original, snapshot.rgb(), false);
    }

    public static VertexConsumer chain(VertexConsumer original) {
        ManaCastColor snapshot = DRAW_COLOR.get();
        if (snapshot == null) return original;
        var minecraft = Minecraft.getInstance();
        var sprite = minecraft.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS)
                .getSprite(ResourceLocation.withDefaultNamespace("block/chain"));
        return SpellManaBuffers.sprite(minecraft.renderBuffers().bufferSource(),
                RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS), sprite, snapshot);
    }

    public static Scope begin() {
        ManaCastColor previous = DRAW_COLOR.get();
        DRAW_COLOR.remove();
        return new Scope(previous);
    }

    public static void clear() { OWNERS.clear(); DRAW_COLOR.remove(); }

    public static final class Scope implements AutoCloseable {
        private final ManaCastColor previous;
        private boolean closed;
        private Scope(ManaCastColor previous) { this.previous = previous; }
        @Override public void close() {
            if (closed) return;
            closed = true;
            if (previous == null) DRAW_COLOR.remove(); else DRAW_COLOR.set(previous);
        }
    }

    private static final class Owner {
        private final int key;
        private final boolean hash;
        private ManaCastColor snapshot;
        Owner(int key, boolean hash) { this.key = key; this.hash = hash; }
        boolean matches(ManaCastColor color) {
            if (hash) return color.casterId().hashCode() == key;
            var level = Minecraft.getInstance().level;
            var caster = level == null ? null : level.getEntity(key);
            return caster != null && caster.getUUID().equals(color.casterId());
        }
        Optional<ManaCastColor> resolve() {
            if (hash) return SpellEffectColors.colorForCasterHash(key);
            var level = Minecraft.getInstance().level;
            var caster = level == null ? null : level.getEntity(key);
            return caster == null ? Optional.empty() : SpellEffectColors.colorForCaster(caster.getUUID());
        }
    }
    private IronsableEffectOwners() {}
}
