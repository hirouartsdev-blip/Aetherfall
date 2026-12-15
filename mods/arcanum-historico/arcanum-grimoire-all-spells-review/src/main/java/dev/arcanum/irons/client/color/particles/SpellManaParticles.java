package dev.arcanum.irons.client.color.particles;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.arcanum.irons.manacolor.particles.SpellManaParticleNetwork;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** GPU hue filter on the original live atlas: animation, alpha, lighting and particle motion remain native. */
public final class SpellManaParticles {
    private static ShaderInstance shader;
    private static final Map<Key, ParticleRenderType> TYPES = new LinkedHashMap<>();
    public static void register(IEventBus bus) {
        bus.addListener((RegisterShadersEvent event) -> {
            try { shaders(event); }
            catch (IOException error) { throw new IllegalStateException("Could not load the spell mana particle shader", error); }
        });
        SpellManaParticleNetwork.CLIENT_PARTICLES = payload -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level == null || minecraft.getConnection() == null
                    || !minecraft.level.dimension().location().equals(payload.dimension())) return;
            try (var ignored = SpellManaColorContext.push(payload.color())) {
                minecraft.getConnection().handleParticleEvent(payload.particles());
            }
        };
    }
    private static void shaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("arcanum", "mana_spell_particle"), DefaultVertexFormat.PARTICLE),
                loaded -> { shader = loaded; TYPES.clear(); });
    }
    public static ParticleRenderType renderType(ParticleRenderType nativeType, int rgb) {
        if (shader == null || rgb < 0 || (nativeType != ParticleRenderType.PARTICLE_SHEET_OPAQUE
                && nativeType != ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT && nativeType != ParticleRenderType.PARTICLE_SHEET_LIT)) return nativeType;
        Key key = new Key(nativeType, rgb);
        ParticleRenderType cached = TYPES.get(key);
        if (cached != null) return cached;
        // Personal palettes have eleven colors; bound custom render groups even for externally supplied colors.
        if (TYPES.size() >= 96) return nativeType;
        ParticleRenderType filtered = new ParticleRenderType() {
            @Override public BufferBuilder begin(Tesselator tesselator, TextureManager textures) {
                BufferBuilder builder = nativeType.begin(tesselator, textures);
                var tint = shader.getUniform("ManaTint");
                if (tint != null) tint.set((rgb >>> 16 & 255) / 255f, (rgb >>> 8 & 255) / 255f, (rgb & 255) / 255f);
                RenderSystem.setShader(() -> shader);
                return builder;
            }
            @Override public boolean isTranslucent() { return nativeType.isTranslucent(); }
            @Override public String toString() { return "ARCANUM_MANA_" + nativeType + "_" + Integer.toHexString(rgb); }
        };
        TYPES.put(key, filtered);
        return filtered;
    }
    private record Key(ParticleRenderType nativeType, int rgb) { }
    private SpellManaParticles() { }
}
