package dev.aetherfall.lwe.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;

/**
 * Villager com o corpo do jogador (pedido do dono, 2026-12-13): o modelo é o do próprio jogador
 * ({@link ModelLayers#PLAYER}), então tudo o que mexe no modelo do jogador vale para ele também:
 * <ul>
 *   <li>as poses do jogador: escudo levantado na frente do corpo, arco puxado, besta, luneta no olho, golpe de espada;</li>
 *   <li>pacotes de modelo animado aplicados pelo EMF (Entity Model Features), como FA+Player e Fresh Moves, que trocam
 *       o modelo do jogador quando o jogo o carrega (precisa conferir no jogo: depende de como cada pacote foi feito);</li>
 *   <li>o Better Mob Combat (no pack), que põe as animações do Better Combat em mobs com corpo de jogador;</li>
 *   <li>armaduras de qualquer mod, como no jogador.</li>
 * </ul>
 * A pele é a do Villager do pacote ativo, reorganizada no formato da pele do jogador ({@link #skin()}); a cabeça
 * verdadeira do Villager (com o nariz) vai por cima da cabeça do modelo e segue os movimentos dela. Nada é copiado:
 * as texturas do jogo e do pacote são lidas na hora.
 */
final class VillagerPlayerRenderer extends HumanoidMobRenderer<CivilianBody, PlayerModel<CivilianBody>> {
    static final ModelLayerLocation CAPE = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "villager_cape"), "main");
    private static final ResourceLocation CAPE_TEXTURE = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "textures/entity/villager_champion_cape.png");
    static final ModelLayerLocation HEAD = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "villager_head"), "main");
    /**
     * Quem é desenhado: Villager (com a roupa da planície por cima, braço + mão dos braços cruzados) ou Pillager (braços
     * retos próprios). Os dois têm a mesma cabeça de 8x10x8 com nariz e o mesmo manto.
     */
    enum Look {
        VILLAGER("textures/entity/villager/villager.png", "textures/entity/villager/type/plains.png", true),
        PILLAGER("textures/entity/illager/pillager.png", null, false);

        final ResourceLocation texture;
        @Nullable final ResourceLocation overlay;
        final boolean crossedArms;
        final ResourceLocation skin;
        boolean made;

        Look(String texture, @Nullable String overlay, boolean crossedArms) {
            this.texture = ResourceLocation.withDefaultNamespace(texture);
            this.overlay = overlay == null ? null : ResourceLocation.withDefaultNamespace(overlay);
            this.crossedArms = crossedArms;
            this.skin = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "dynamic/" + name().toLowerCase(java.util.Locale.ROOT) + "_player_skin");
        }
    }

    private final float scale;
    private final Look look;

    VillagerPlayerRenderer(EntityRendererProvider.Context ctx, float scale, boolean cape) {
        this(ctx, scale, cape, Look.VILLAGER);
    }

    VillagerPlayerRenderer(EntityRendererProvider.Context ctx, float scale, boolean cape, Look look) {
        super(ctx, new VillagerPlayerModel(ctx.bakeLayer(ModelLayers.PLAYER)), 0.5f * scale);
        this.scale = scale;
        this.look = look;
        if (cape) addLayer(new CapeLayer(this, ctx.bakeLayer(CAPE)));
        // Armadura com a cabeça do Villager (o capacete senta mais alto, como no Villager zumbi).
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.ZOMBIE_VILLAGER_INNER_ARMOR)),
                new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.ZOMBIE_VILLAGER_OUTER_ARMOR)), ctx.getModelManager()));
        addLayer(new HeadLayer(this, ctx.bakeLayer(HEAD), look));
        addLayer(new BackpackLayer(this));
    }

    /**
     * Mochila nas costas: quem desenha é o próprio Sophisticated Backpacks ({@code BackpackLayerRenderer.renderBackpack},
     * método público estático conferido com javap no jar 3.26.23), chamado por reflexão. Sem o mod, nada aparece.
     */
    static final class BackpackLayer extends RenderLayer<CivilianBody, PlayerModel<CivilianBody>> {
        private static java.lang.reflect.Method render;
        private static boolean missing;

        BackpackLayer(RenderLayerParent<CivilianBody, PlayerModel<CivilianBody>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buf, int light, CivilianBody e, float limb, float limbAmount,
                           float partial, float age, float headYaw, float headPitch) {
            var stack = e.backpack();
            if (stack.isEmpty() || e.isInvisible() || missing) return;
            try {
                if (render == null) render = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.client.render.BackpackLayerRenderer")
                        .getMethod("renderBackpack", net.minecraft.client.model.EntityModel.class, net.minecraft.world.entity.LivingEntity.class,
                                PoseStack.class, MultiBufferSource.class, int.class, net.minecraft.world.item.ItemStack.class, boolean.class);
                render.invoke(null, getParentModel(), e, pose, buf, light, stack,
                        !e.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty());
            } catch (ReflectiveOperationException | LinkageError ex) {
                missing = true;
                dev.aetherfall.lwe.LivingWorld.LOG.warn("Living World: não consegui desenhar a mochila do NPC: {}", ex.toString());
            }
        }
    }

    /** Cabeça do Villager (8x10x8 com o nariz), no mesmo arranjo de textura do Villager do jogo. */
    static LayerDefinition headLayer() {
        MeshDefinition mesh = new MeshDefinition();
        var head = mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -10, -4, 8, 10, 8), PartPose.ZERO);
        head.addOrReplaceChild("nose", CubeListBuilder.create().texOffs(24, 0).addBox(-1, -1, -6, 2, 4, 2), PartPose.offset(0, -2, 0));
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Capa (mesma forma da capa do jogador). */
    static LayerDefinition capeLayer() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("cloak", CubeListBuilder.create().texOffs(0, 0).addBox(-5, 0, -1, 10, 16, 1), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32);
    }

    /** Capa vermelha do Campeão: presa nas costas, abre para trás quando ele anda e corre. */
    static final class CapeLayer extends RenderLayer<CivilianBody, PlayerModel<CivilianBody>> {
        private final ModelPart cloak;

        CapeLayer(RenderLayerParent<CivilianBody, PlayerModel<CivilianBody>> parent, ModelPart root) {
            super(parent);
            this.cloak = root.getChild("cloak");
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buf, int light, CivilianBody e, float limb, float limbAmount,
                           float partial, float age, float headYaw, float headPitch) {
            if (e.isInvisible()) return;
            pose.pushPose();
            getParentModel().body.translateAndRotate(pose);
            pose.translate(0, 0, 0.14);
            float open = 6 + 40 * Math.min(1f, limbAmount) + 2 * net.minecraft.util.Mth.sin(age * 0.1f);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(open));
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
            cloak.render(pose, buf.getBuffer(RenderType.entityCutoutNoCull(CAPE_TEXTURE)), light, LivingEntityRendererAccess.overlay(e));
            pose.popPose();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(CivilianBody e) {
        return skin(look);
    }

    @Override
    protected void scale(CivilianBody e, PoseStack pose, float partial) {
        // O modelo do jogador tem 1,8 bloco; o Villager tem 1,95 (o Campeão é maior).
        float k = 0.9375f * 1.0833f * scale;
        // Sentado num assento: o quadril desce até o assento (aqui o eixo Y aponta para baixo). A mesma decisão do
        // modelo, tomada uma vez neste quadro (antes cada um decidia do seu jeito e, na beira, as pernas de sentado
        // apareciam em pé ou o corpo em pé afundava no chão).
        boolean seated = getModel() instanceof VillagerPlayerModel v ? v.seated : VillagerPlayerModel.seated(e);
        if (seated)
            pose.translate(0, 0.62 * k * (e.isChild() ? 0.6 : 1), 0);
        if (e.isChild()) k *= 0.6f; // criança da vila
        pose.scale(k, k, k);
    }

    @Override
    public void render(CivilianBody e, float yaw, float partial, PoseStack pose, MultiBufferSource buf, int light) {
        PlayerModel<CivilianBody> m = getModel();
        if (m instanceof VillagerPlayerModel v) v.seated = VillagerPlayerModel.seated(e);
        m.rightArmPose = armPose(e, InteractionHand.MAIN_HAND);
        m.leftArmPose = armPose(e, InteractionHand.OFF_HAND);
        // A cabeça do jogador some: no lugar dela vai a do Villager (HeadLayer).
        m.head.visible = false;
        m.hat.visible = false;
        super.render(e, yaw, partial, pose, buf, light);
    }

    /** Pose do braço como a do jogador. */
    static HumanoidModel.ArmPose armPose(CivilianBody e, InteractionHand hand) {
        ItemStack s = e.getItemInHand(hand);
        boolean main = hand == InteractionHand.MAIN_HAND;
        if (main && e.hands() == CivilianBody.HANDS_BOW) return HumanoidModel.ArmPose.BOW_AND_ARROW;
        if (main && e.hands() == CivilianBody.HANDS_CROSSBOW) return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        if (s.isEmpty()) return HumanoidModel.ArmPose.EMPTY;
        if (e.isUsingItem() && e.getUsedItemHand() == hand) {
            switch (s.getUseAnimation()) {
                case BLOCK: return HumanoidModel.ArmPose.BLOCK;
                case BOW: return HumanoidModel.ArmPose.BOW_AND_ARROW;
                case SPEAR: return HumanoidModel.ArmPose.THROW_SPEAR;
                case CROSSBOW: return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
                case SPYGLASS: return HumanoidModel.ArmPose.SPYGLASS;
                default: break;
            }
        }
        if (main && s.is(Items.SPYGLASS) && e.hands() == 0) return HumanoidModel.ArmPose.SPYGLASS;
        if (s.is(Items.CROSSBOW) && e.hands() == CivilianBody.HANDS_CROSSBOW) return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        return HumanoidModel.ArmPose.ITEM;
    }

    /** Cabeça do Villager presa na cabeça do modelo (segue o olhar e as animações). */
    static final class HeadLayer extends RenderLayer<CivilianBody, PlayerModel<CivilianBody>> {
        private final ModelPart head;
        private final Look look;

        HeadLayer(RenderLayerParent<CivilianBody, PlayerModel<CivilianBody>> parent, ModelPart root, Look look) {
            super(parent);
            this.head = root.getChild("head");
            this.look = look;
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buf, int light, CivilianBody e, float limb, float limbAmount,
                           float partial, float age, float headYaw, float headPitch) {
            if (e.isInvisible()) return;
            pose.pushPose();
            ModelPart parent = getParentModel().head;
            // Mesmo lugar e giro da cabeça do modelo (mesmo escondida), com a cabeça do Villager.
            head.copyFrom(parent);
            head.visible = true;
            int overlay = LivingEntityRendererAccess.overlay(e);
            head.render(pose, buf.getBuffer(RenderType.entityCutoutNoCull(look.texture)), light, overlay);
            if (look.overlay != null) head.render(pose, buf.getBuffer(RenderType.entityCutoutNoCull(look.overlay)), light, overlay);
            pose.popPose();
        }
    }

    /** Overlay de dano (vermelho ao apanhar), como o do próprio corpo. */
    static final class LivingEntityRendererAccess {
        static int overlay(CivilianBody e) {
            return OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(e.hurtTime > 0 || e.deathTime > 0));
        }
    }

    // ------------------------------------------------------------------ pele do Villager no formato do jogador

    static void clear() {
        for (Look l : Look.values()) {
            if (l.made) Minecraft.getInstance().getTextureManager().release(l.skin);
            l.made = false;
        }
    }

    /**
     * Pele do jogador (64x64) feita com a textura do Villager (ou do Pillager) do pacote ativo (com a roupa da planície por cima): corpo,
     * braços (braço + mão do Villager), pernas, e o manto nas camadas de cima (jaqueta e calça). A cabeça vai à parte.
     */
    static ResourceLocation skin(Look look) {
        if (look.made) return look.skin;
        try (NativeImage v = read(look.texture); NativeImage plains = look.overlay == null ? null : read(look.overlay)) {
            NativeImage out = new NativeImage(64, 64, true);
            out.fillRect(0, 0, 64, 64, 0);
            if (v != null) {
                NativeImage src = new NativeImage(64, 64, true);
                copyScaled(v, src);
                if (plains != null) over(plains, src);
                box(src, 0, 0, 8, 10, 8, out, 0, 0, 8, 8, 8);           // cabeça (reserva; a de verdade vai à parte)
                box(src, 16, 20, 8, 12, 6, out, 16, 16, 8, 12, 4);      // corpo
                box(src, 0, 38, 8, 12, 6, out, 16, 32, 8, 12, 4);       // manto, metade de cima (jaqueta)
                if (look.crossedArms) {
                    arm(src, out, 40, 16);                             // braço direito
                    arm(src, out, 32, 48);                             // braço esquerdo
                } else {
                    box(src, 40, 46, 4, 12, 4, out, 40, 16, 4, 12, 4); // braços retos do Pillager
                    box(src, 40, 46, 4, 12, 4, out, 32, 48, 4, 12, 4);
                }
                box(src, 0, 22, 4, 12, 4, out, 0, 16, 4, 12, 4);        // perna direita
                box(src, 0, 22, 4, 12, 4, out, 16, 48, 4, 12, 4);       // perna esquerda
                robeSkirt(src, out, 0, 32);                            // manto, metade de baixo (calças)
                robeSkirt(src, out, 0, 48);
                src.close();
            }
            Minecraft.getInstance().getTextureManager().register(look.skin, new DynamicTexture(out));
        }
        look.made = true;
        return look.skin;
    }

    /** Braço do jogador (4x12x4): 8 linhas do braço do Villager e 4 da mão. */
    private static void arm(NativeImage src, NativeImage out, int u, int v) {
        // Faces do lado: braço (44,22 4x8x4) em cima, mão (40,38: pedaço do meio dos braços cruzados) embaixo.
        int[][] arm = faces(44, 22, 4, 8, 4), hand = faces(40, 38, 4, 4, 4), dst = faces(u, v, 4, 12, 4);
        for (int f = 0; f < 4; f++) {
            blit(src, arm[f], out, new int[] {dst[f][0], dst[f][1], dst[f][2], 8});
            blit(src, hand[f], out, new int[] {dst[f][0], dst[f][1] + 8, dst[f][2], 4});
        }
        blit(src, arm[4], out, dst[4]);
        blit(src, hand[5], out, dst[5]);
    }

    /** Barra do manto (linhas 12 a 20) na camada de cima da perna, para o manto continuar abaixo da cintura. */
    private static void robeSkirt(NativeImage src, NativeImage out, int u, int v) {
        int[][] robe = faces(0, 38, 8, 20, 6), dst = faces(u, v, 4, 12, 4);
        for (int f = 0; f < 4; f++) {
            int[] s = robe[f];
            // Metade da largura da face (frente e costas) ou a face toda (lados), só as 8 linhas de baixo.
            int w = (f == 1 || f == 3) ? s[2] / 2 : s[2];
            blit(src, new int[] {s[0], s[1] + 12, w, 8}, out, new int[] {dst[f][0], dst[f][1], dst[f][2], 8});
        }
    }

    /** Faces de uma caixa no arranjo do Minecraft: lado, frente, outro lado, costas, cima, baixo ({x, y, largura, altura}). */
    private static int[][] faces(int u, int v, int w, int h, int d) {
        return new int[][] {
                {u, v + d, d, h}, {u + d, v + d, w, h}, {u + d + w, v + d, d, h}, {u + 2 * d + w, v + d, w, h},
                {u + d, v, w, d}, {u + d + w, v, w, d}};
    }

    private static void box(NativeImage src, int su, int sv, int sw, int sh, int sd, NativeImage out, int du, int dv, int dw, int dh, int dd) {
        int[][] a = faces(su, sv, sw, sh, sd), b = faces(du, dv, dw, dh, dd);
        for (int f = 0; f < 6; f++) blit(src, a[f], out, b[f]);
    }

    /** Copia um retângulo esticando (vizinho mais próximo). */
    private static void blit(NativeImage src, int[] s, NativeImage out, int[] d) {
        for (int y = 0; y < d[3]; y++) {
            for (int x = 0; x < d[2]; x++) {
                int sx = s[0] + x * s[2] / d[2], sy = s[1] + y * s[3] / d[3];
                out.setPixelRGBA(d[0] + x, d[1] + y, src.getPixelRGBA(sx, sy));
            }
        }
    }

    /** Pacote em alta resolução: reduz para 64x64. */
    private static void copyScaled(NativeImage from, NativeImage to) {
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++)
                to.setPixelRGBA(x, y, from.getPixelRGBA(x * from.getWidth() / 64, y * from.getHeight() / 64));
    }

    /** Põe {@code top} por cima de {@code base} (respeitando a transparência). */
    private static void over(NativeImage top, NativeImage base) {
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int c = top.getPixelRGBA(x * top.getWidth() / 64, y * top.getHeight() / 64);
                if (((c >>> 24) & 0xFF) > 127) base.setPixelRGBA(x, y, c);
            }
        }
    }

    @Nullable
    private static NativeImage read(ResourceLocation tex) {
        var res = Minecraft.getInstance().getResourceManager().getResource(tex);
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().open()) {
            return NativeImage.read(in);
        } catch (Exception ex) {
            LivingWorld.LOG.warn("Living World: não consegui ler a textura {}", tex, ex);
            return null;
        }
    }
}
