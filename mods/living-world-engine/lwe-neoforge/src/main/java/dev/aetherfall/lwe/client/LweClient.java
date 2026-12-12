package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.entity.CivilianBody;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.LweEntities;
import dev.aetherfall.lwe.entity.PersonaBody;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Apresentação no cliente. Goblins e Ogros usam modelos próprios (GeckoLib); as espécies que
 * ainda não têm modelo usam o corpo de teste com o modelo humanoide do próprio Minecraft.
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID, value = Dist.CLIENT)
public final class LweClient {
    private static final ResourceLocation PLACEHOLDER = ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");

    private LweClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LweEntities.PERSONA_BODY.get(), PersonaBodyRenderer::new);
        event.registerEntityRenderer(LweEntities.GOBLIN.get(), ctx -> new CivilianRenderer(ctx, "goblin", 0.45f));
        event.registerEntityRenderer(LweEntities.OGRE.get(), ctx -> new CivilianRenderer(ctx, "ogre", 0.9f));
        event.registerEntityRenderer(LweEntities.CANNONBALL.get(), ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 1.4f, false));
    }

    /** Modelo, textura e animações em assets/livingworld/{geo,textures,animations}/entity/<nome>. */
    static final class CivilianRenderer extends GeoEntityRenderer<CivilianBody> {
        CivilianRenderer(EntityRendererProvider.Context ctx, String name, float shadow) {
            super(ctx, new DefaultedEntityGeoModel<>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, name), true));
            this.shadowRadius = shadow;
        }
    }

    static final class PersonaBodyRenderer extends HumanoidMobRenderer<PersonaBody, HumanoidModel<PersonaBody>> {
        PersonaBodyRenderer(EntityRendererProvider.Context ctx) {
            super(ctx, new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER)), 0.5f);
        }

        @Override
        public ResourceLocation getTextureLocation(PersonaBody entity) {
            return PLACEHOLDER;
        }
    }
}
