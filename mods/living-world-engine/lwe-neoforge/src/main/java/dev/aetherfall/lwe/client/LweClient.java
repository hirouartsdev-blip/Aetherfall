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
        // Campeão Villager: modelo e textura próprios (arte original, gerada por art/champion.py).
        event.registerEntityRenderer(LweEntities.VILLAGER_CHAMPION.get(), ctx -> new CivilianRenderer(ctx, "villager_champion", 0.7f));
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

                @Override
                public void setCustomAnimations(CivilianBody e, long id, software.bernie.geckolib.animation.AnimationState<CivilianBody> state) {
                    super.setCustomAnimations(e, id, state);
                    if (e.hands() == CivilianBody.HANDS_HELM) steerArms(this, e, state.getPartialTick());
                    if (e.isBlocking() || (e.isUsingItem() && e.getUseItem().is(net.minecraft.world.item.Items.SHIELD))) shieldArm(this);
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
            // Armadura vestida (ver NpcArmorLayer): primeiro capacete, peito e calça; depois as botas por cima da calça.
            addRenderLayer(new NpcArmorLayer(this, false));
            addRenderLayer(new NpcArmorLayer(this, true));
            // O que o NPC tem nas mãos (luneta do vigia, ferramenta, espada; escudo na esquerda) aparece no modelo.
            addRenderLayer(new software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer<>(this,
                    (bone, e) -> "forearm_r".equals(bone.getName()) ? e.getMainHandItem()
                            : "forearm_l".equals(bone.getName()) && !e.getOffhandItem().isEmpty() ? e.getOffhandItem() : null,
                    (bone, e) -> null) {
                @Override
                protected net.minecraft.world.item.ItemDisplayContext getTransformTypeForStack(software.bernie.geckolib.cache.object.GeoBone bone,
                        net.minecraft.world.item.ItemStack stack, CivilianBody e) {
                    return "forearm_l".equals(bone.getName()) ? net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                            : net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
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

    /**
     * Capitão no timão: por cima da pose "helm" (mãos no aro, respirando), os braços giram com o volante. Visto pelo
     * capitão, o timão positivo gira o aro no sentido anti-horário: a mão esquerda desce e a direita sobe, e as duas
     * escorregam juntas para a esquerda pelo aro; o tronco e o olhar acompanham um pouco. O ângulo chega já suavizado
     * (ver {@link CivilianBody#helmTurn}), então o giro começa e termina devagar.
     */
    static void steerArms(software.bernie.geckolib.model.GeoModel<CivilianBody> model, CivilianBody e, float partial) {
        float c = -e.helmTurn(partial) * e.helmGrip(partial); // positivo = horário para o capitão (virar à direita)
        if (Math.abs(c) < 1e-4f) return;
        // Valores em graus no mesmo sentido dos arquivos de animação (X negativo = braço para a frente/para cima).
        // Braços retos, como os do jogador: giram inteiros, sem dobrar o cotovelo.
        addRot(model, "arm_r", 16 * c, -8 * c, 0);
        addRot(model, "arm_l", -16 * c, -8 * c, 0);
        addRot(model, "torso", 0, -4 * c, 0);
    }

    /** Escudo levantado: braço esquerdo na frente do peito, antebraço dobrado para cima. */
    static void shieldArm(software.bernie.geckolib.model.GeoModel<CivilianBody> model) {
        addRot(model, "arm_l", -50, -25, 0);
        addRot(model, "forearm_l", -35, 0, 0);
    }

    /** Soma uma rotação (graus, convenção do arquivo .animation.json: o GeckoLib inverte X e Y ao carregar). */
    private static void addRot(software.bernie.geckolib.model.GeoModel<CivilianBody> model, String name, float x, float y, float z) {
        software.bernie.geckolib.cache.object.GeoBone b = model.getAnimationProcessor().getBone(name);
        if (b == null) return;
        float d = net.minecraft.util.Mth.DEG_TO_RAD;
        b.setRotX(b.getRotX() - x * d);
        b.setRotY(b.getRotY() - y * d);
        b.setRotZ(b.getRotZ() + z * d);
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
