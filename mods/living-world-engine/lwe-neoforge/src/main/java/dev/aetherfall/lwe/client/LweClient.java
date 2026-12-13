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
        // Guarda Villager: modelo próprio com a armadura desenhada (art/guard.py).
        event.registerEntityRenderer(LweEntities.VILLAGER_GUARD.get(), ctx -> new CivilianRenderer(ctx, "villager_guard", 0.5f));
        event.registerEntityRenderer(LweEntities.NPC_BOBBER.get(), NpcBobberRenderer::new);
        event.registerEntityRenderer(LweEntities.CANNONBALL.get(), ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 1.4f, false));
    }

    /** Modelo, textura e animações em assets/livingworld/{geo,textures,animations}/entity/<nome>. */
    static final class CivilianRenderer extends GeoEntityRenderer<CivilianBody> {
        private final float grip;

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
                    lookoutArms(this, e);
                }
            });
            this.shadowRadius = shadow;
            // Distância do cotovelo até o meio da mão, em blocos, por modelo.
            this.grip = switch (name) {
                case "ogre" -> 0.95f;
                case "goblin" -> 0.24f;
                case "villager_champion" -> 0.38f;
                case "villager_guard" -> 0.33f;
                case "pillager" -> 0.30f;
                default -> 0.33f;
            };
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
            // Campeão: a armadura faz parte do modelo; a segunda textura (só o metal) é pintada com a cor do material
            // que ele veste. Trocou de ferro para diamante, os detalhes mudam de cor junto.
            if ("villager_champion".equals(name) || "villager_guard".equals(name)) {
                ResourceLocation metal = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "textures/entity/" + name + "_armor.png");
                addRenderLayer(new software.bernie.geckolib.renderer.layer.GeoRenderLayer<>(this) {
                    @Override
                    public void render(com.mojang.blaze3d.vertex.PoseStack pose, CivilianBody e, software.bernie.geckolib.cache.object.BakedGeoModel model,
                                       net.minecraft.client.renderer.RenderType type, net.minecraft.client.renderer.MultiBufferSource buf,
                                       com.mojang.blaze3d.vertex.VertexConsumer vc, float partial, int light, int overlayTex) {
                        var rt = net.minecraft.client.renderer.RenderType.entityCutoutNoCull(metal);
                        getRenderer().reRender(model, pose, buf, e, rt, buf.getBuffer(rt), partial, light, overlayTex, metalColor(e));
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
                    boolean left = "forearm_l".equals(bone.getName());
                    // Do cotovelo até a mão (cada modelo tem o antebraço de um tamanho), depois a pose de item na mão do
                    // Minecraft. O escudo tem um encaixe próprio; na mão esquerda o item é desenhado espelhado.
                    // Escudo do lado de fora do braço (antes atravessava o corpo).
                    if (left && stack.getItem() instanceof net.minecraft.world.item.ShieldItem) pose.translate(0.14, 0, 0);
                    pose.translate(0, -grip, -0.05);
                    // Pescando, os antebraços sobem até o peito: a vara inclina de volta para a frente, apontando a água.
                    if (stack.is(net.minecraft.world.item.Items.FISHING_ROD) && e.hands() == CivilianBody.HANDS_FISH)
                        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-60));
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
                    if (stack.getItem() instanceof net.minecraft.world.item.ShieldItem) {
                        if (left) {
                            pose.translate(0, 0.125, 0.25);
                            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
                        } else {
                            pose.translate(0, 0.125, -0.25);
                        }
                    }
                    net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(e, stack,
                            getTransformTypeForStack(bone, stack, e), left, pose, buf, e.level(), light, overlay, e.getId());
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

    /**
     * Cor do metal da armadura do Campeão, pelo peitoral que ele veste (ou o capacete). Material de outro mod ou nenhuma
     * peça: ferro. A textura do metal é cinza; esta cor multiplica.
     */
    static int metalColor(CivilianBody e) {
        var stack = e.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
        if (stack.isEmpty()) stack = e.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        if (stack.getItem() instanceof net.minecraft.world.item.ArmorItem ai) {
            var m = ai.getMaterial();
            if (m.is(net.minecraft.world.item.ArmorMaterials.LEATHER)) return 0xFFA9764A;
            if (m.is(net.minecraft.world.item.ArmorMaterials.CHAIN)) return 0xFFA4A8AE;
            if (m.is(net.minecraft.world.item.ArmorMaterials.GOLD)) return 0xFFF7CF45;
            if (m.is(net.minecraft.world.item.ArmorMaterials.DIAMOND)) return 0xFF5EE4DA;
            if (m.is(net.minecraft.world.item.ArmorMaterials.NETHERITE)) return 0xFF5A4E55;
        }
        return 0xFFE2E2E2; // ferro
    }

    /**
     * Vigia (por cima da animação, seguindo o olhar): luneta no olho como a do jogador; arco puxado (braço esquerdo
     * esticado segurando o arco, direito puxando a corda); besta apontada com as duas mãos. Valores em graus no sentido
     * dos arquivos de animação (X negativo = braço para a frente/para cima; Y positivo no braço direito = para dentro).
     */
    static void lookoutArms(software.bernie.geckolib.model.GeoModel<CivilianBody> model, CivilianBody e) {
        float pitch = e.getXRot(); // positivo = olhando para baixo
        byte hands = e.hands();
        if (hands == CivilianBody.HANDS_BOW) {
            addRot(model, "arm_r", -90 + pitch, -6, 0);
            addRot(model, "forearm_r", -40, 0, 0);
            addRot(model, "arm_l", -90 + pitch, 25, 0);
        } else if (hands == CivilianBody.HANDS_CROSSBOW) {
            addRot(model, "arm_r", -85 + pitch, -18, 0);
            addRot(model, "arm_l", -85 + pitch, 35, 0);
            addRot(model, "forearm_l", -10, 0, 0);
        } else if (hands == 0 && e.getMainHandItem().is(net.minecraft.world.item.Items.SPYGLASS)) {
            addRot(model, "arm_r", -110 + pitch, -15, 0);
            addRot(model, "forearm_r", -55, 0, 0);
        }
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
