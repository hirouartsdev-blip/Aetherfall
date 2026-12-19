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

    /** Better Mob Combat e Player Animator instalados (golpes do Better Combat nos modelos GeckoLib). */
    static final boolean COMBAT_ANIM = net.neoforged.fml.ModList.get().isLoaded("better_mob_combat_reimagined")
            && net.neoforged.fml.ModList.get().isLoaded("playeranimator");

    private LweClient() {}

    @SubscribeEvent
    public static void setup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(EmfCompat::register);
        FarShipsClient.init();
        ConvoClient.init();
    }

    /** Troca de pacote de texturas: as texturas montadas do guarda e do Campeão são refeitas. */
    @SubscribeEvent
    public static void reloadListeners(net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm -> {
            VillagerArmorAtlas.clear();
            VillagerPlayerRenderer.clear();
        });
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(VillagerPlayerRenderer.HEAD, VillagerPlayerRenderer::headLayer);
        event.registerLayerDefinition(VillagerPlayerRenderer.CAPE, VillagerPlayerRenderer::capeLayer);
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(LweEntities.PERSONA_BODY.get(), PersonaBodyRenderer::new);
        event.registerEntityRenderer(LweEntities.GOBLIN.get(), ctx -> new CivilianRenderer(ctx, "goblin", 0.45f));
        event.registerEntityRenderer(LweEntities.OGRE.get(), ctx -> new CivilianRenderer(ctx, "ogre", 0.9f));
        // Villager e Pillager: modelo com a mesma forma dos do Minecraft e as texturas do próprio jogo
        // (referenciadas, não copiadas). O Villager leva por cima a roupa da planície, como o vanilla.
        // Villager: corpo do jogador com a cabeça e a pele do Villager do pacote ativo (VillagerPlayerRenderer).
        event.registerEntityRenderer(LweEntities.VILLAGER.get(), ctx -> new VillagerPlayerRenderer(ctx, 1.0f, false));
        // Pillager: corpo do jogador com a cabeça e a pele do Pillager do pacote ativo (golpes do Better Combat, besta).
        event.registerEntityRenderer(LweEntities.PILLAGER.get(), ctx -> new VillagerPlayerRenderer(ctx, 1.0f, false, VillagerPlayerRenderer.Look.PILLAGER));
        // Campeão Villager: mesmo rosto do Villager, corpo mais largo, armadura do jogo e capa (art/armored_villagers.py).
        // Campeão: o mesmo corpo de jogador com cabeça de Villager, 15% maior e com capa.
        event.registerEntityRenderer(LweEntities.VILLAGER_CHAMPION.get(), ctx -> new VillagerPlayerRenderer(ctx, 1.15f, true));
        // Guarda Villager: corpo de Villager com a armadura do jogo vestida (art/armored_villagers.py).
        // Teste do dono (2026-12-13): guarda com o corpo do jogador e a cabeça do Villager (poses do jogador, EMF/FA,
        // Better Mob Combat). O modelo GeckoLib (art/armored_villagers.py) continua no mod como alternativa.
        event.registerEntityRenderer(LweEntities.VILLAGER_GUARD.get(), ctx -> new VillagerPlayerRenderer(ctx, 1.0f, false));
        event.registerEntityRenderer(LweEntities.NPC_BOBBER.get(), NpcBobberRenderer::new);
        event.registerEntityRenderer(LweEntities.CANNONBALL.get(), ctx -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(ctx, 1.4f, false));
    }

    /** Modelo, textura e animações em assets/livingworld/{geo,textures,animations}/entity/<nome>. */
    static final class CivilianRenderer extends GeoEntityRenderer<CivilianBody> {
        private final float grip;
        private final boolean big;

        /** Criança da vila: o mesmo corpo, menor (item 2.2). */
        @Override
        public void preRender(com.mojang.blaze3d.vertex.PoseStack pose, CivilianBody e, software.bernie.geckolib.cache.object.BakedGeoModel model,
                              net.minecraft.client.renderer.MultiBufferSource buf, com.mojang.blaze3d.vertex.VertexConsumer buffer,
                              boolean isReRender, float partial, int light, int overlay, int colour) {
            super.preRender(pose, e, model, buf, buffer, isReRender, partial, light, overlay, colour);
            if (!isReRender && e.isChild()) pose.scale(0.6f, 0.6f, 0.6f);
        }

        CivilianRenderer(EntityRendererProvider.Context ctx, String name, float shadow) {
            this(ctx, name, shadow, null, null);
        }

        CivilianRenderer(EntityRendererProvider.Context ctx, String name, float shadow,
                         @org.jetbrains.annotations.Nullable ResourceLocation texture, @org.jetbrains.annotations.Nullable ResourceLocation overlay) {
            super(ctx, new DefaultedEntityGeoModel<CivilianBody>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, name), true) {
                @Override
                public ResourceLocation getTextureResource(CivilianBody e) {
                    // Guarda e Campeão: textura montada com o Villager e a armadura vestida (VillagerArmorAtlas).
                    if (name.equals("villager_guard") || name.equals("villager_champion")) return VillagerArmorAtlas.texture(name, e);
                    // Goblin e Ogro: a textura aprovada com a armadura vestida embaixo (peças sob medida no modelo).
                    if (name.equals("goblin")) return VillagerArmorAtlas.creature(name, 64, e);
                    if (name.equals("ogre")) return VillagerArmorAtlas.creature(name, 128, e);
                    return texture != null ? texture : super.getTextureResource(e);
                }

                @Override
                public void setCustomAnimations(CivilianBody e, long id, software.bernie.geckolib.animation.AnimationState<CivilianBody> state) {
                    super.setCustomAnimations(e, id, state);
                    if (e.hands() == CivilianBody.HANDS_HELM) steerArms(this, e, state.getPartialTick());
                    if (e.isBlocking() || (e.isUsingItem() && e.getUseItem().is(net.minecraft.world.item.Items.SHIELD))) shieldArm(this);
                    lookoutArms(this, e);
                    // Com o Better Mob Combat no pack: o golpe do Better Combat nos ossos do Goblin e do Ogro.
                    if (COMBAT_ANIM) CombatAnimCompat.apply(this, e, state.getPartialTick());
                }
            });
            this.shadowRadius = shadow;
            // Distância do cotovelo até o meio da mão, em blocos, por modelo.
            this.big = name.equals("ogre");
            this.grip = switch (name) {
                case "ogre" -> 0.95f;
                case "goblin" -> 0.24f;
                case "villager_champion" -> 0.31f;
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
                    pose.translate(0, -grip, -0.05);
                    // Pescando, os antebraços sobem até o peito: a vara inclina de volta para a frente, apontando a água.
                    if (stack.is(net.minecraft.world.item.Items.FISHING_ROD) && e.hands() == CivilianBody.HANDS_FISH)
                        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-60));
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
                    // Escudo na mão esquerda: a pose de mão esquerda do próprio Minecraft já o deixa em pé, do lado de fora
                    // do braço (conferido nas fotos de teste de 2026-12-13; os ajustes extras o punham entre as pernas).
                    if (!left && stack.getItem() instanceof net.minecraft.world.item.ShieldItem) pose.translate(0, 0.125, -0.25);
                    // Só segurando, o escudo fica de lado, apontando para a frente, como o do jogador (o dono escolheu esta
                    // posição na foto de 2026-12-13). Levantado para defender: ver shieldArm.
                    // Ogro: a arma cresce junto com a mão dele (pedido do dono: "machadão, martelão grande").
                    if (big && !(stack.getItem() instanceof net.minecraft.world.item.ShieldItem)) pose.scale(1.6f, 1.6f, 1.6f);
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
