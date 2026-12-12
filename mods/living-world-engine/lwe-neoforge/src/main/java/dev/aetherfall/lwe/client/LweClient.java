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
        // Villager e Pillager: modelo com a mesma forma dos do Minecraft e as texturas do próprio jogo
        // (referenciadas, não copiadas). O Villager leva por cima a roupa da planície, como o vanilla.
        event.registerEntityRenderer(LweEntities.VILLAGER.get(), ctx -> new CivilianRenderer(ctx, "villager", 0.5f,
                ResourceLocation.withDefaultNamespace("textures/entity/villager/villager.png"),
                ResourceLocation.withDefaultNamespace("textures/entity/villager/type/plains.png")));
        event.registerEntityRenderer(LweEntities.PILLAGER.get(), ctx -> new CivilianRenderer(ctx, "pillager", 0.5f,
                ResourceLocation.withDefaultNamespace("textures/entity/illager/pillager.png"), null));
        event.registerEntityRenderer(LweEntities.CANNONBALL.get(), ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 1.4f, false));
    }

    /** Modelo, textura e animações em assets/livingworld/{geo,textures,animations}/entity/<nome>. */
    static final class CivilianRenderer extends GeoEntityRenderer<CivilianBody> {
        CivilianRenderer(EntityRendererProvider.Context ctx, String name, float shadow) {
            this(ctx, name, shadow, null, null);
        }

        CivilianRenderer(EntityRendererProvider.Context ctx, String name, float shadow,
                         @org.jetbrains.annotations.Nullable ResourceLocation texture, @org.jetbrains.annotations.Nullable ResourceLocation overlay) {
            super(ctx, new DefaultedEntityGeoModel<CivilianBody>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, name), true) {
                @Override
                public ResourceLocation getTextureResource(CivilianBody e) {
                    return texture != null ? texture : super.getTextureResource(e);
                }
            });
            this.shadowRadius = shadow;
            if (overlay != null) {
                addRenderLayer(new software.bernie.geckolib.renderer.layer.GeoRenderLayer<>(this) {
                    @Override
                    public void render(com.mojang.blaze3d.vertex.PoseStack pose, CivilianBody e, software.bernie.geckolib.cache.object.BakedGeoModel model,
                                       net.minecraft.client.renderer.RenderType type, net.minecraft.client.renderer.MultiBufferSource buf,
                                       com.mojang.blaze3d.vertex.VertexConsumer vc, float partial, int light, int overlayTex) {
                        var rt = net.minecraft.client.renderer.RenderType.entityCutoutNoCull(overlay);
                        getRenderer().reRender(model, pose, buf, e, rt, buf.getBuffer(rt), partial, light, overlayTex, -1);
                    }
                });
            }
            // O que o NPC tem na mão direita (luneta do vigia, ferramenta…) aparece na mão do modelo.
            addRenderLayer(new software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer<>(this,
                    (bone, e) -> "forearm_r".equals(bone.getName()) ? e.getMainHandItem() : null, (bone, e) -> null) {
                @Override
                protected net.minecraft.world.item.ItemDisplayContext getTransformTypeForStack(software.bernie.geckolib.cache.object.GeoBone bone,
                        net.minecraft.world.item.ItemStack stack, CivilianBody e) {
                    return net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
                }

                @Override
                protected void renderStackForBone(com.mojang.blaze3d.vertex.PoseStack pose, software.bernie.geckolib.cache.object.GeoBone bone,
                        net.minecraft.world.item.ItemStack stack, CivilianBody e, net.minecraft.client.renderer.MultiBufferSource buf,
                        float partial, int light, int overlay) {
                    // Do cotovelo até a mão, depois a mesma pose de item na mão do Minecraft.
                    pose.translate(0, -0.3, -0.05);
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
                    super.renderStackForBone(pose, bone, stack, e, buf, partial, light, overlay);
                }
            });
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
