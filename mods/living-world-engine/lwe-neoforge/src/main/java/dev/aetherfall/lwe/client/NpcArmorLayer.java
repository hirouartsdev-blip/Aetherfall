package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.ItemArmorGeoLayer;

/**
 * Armadura vestida pelos NPCs, desenhada nos ossos dos modelos GeckoLib (Goblin, Ogro, Villager, Pillager, Campeão).
 *
 * <p>Usa a camada de armadura do próprio GeckoLib ({@link ItemArmorGeoLayer}), que:
 * <ul>
 *   <li>desenha armaduras comuns (ferro, malha, couro...) com a textura do item;</li>
 *   <li>pergunta ao NeoForge se o item tem modelo próprio (armaduras de outros mods com modelo 3D, inclusive as feitas
 *       com GeckoLib, como as do Fantasy Armor e do Knight Quest) e usa esse modelo;</li>
 *   <li>estica cada peça para caber no primeiro cubo do osso (o capacete do Ogro fica do tamanho da cabeça dele).</li>
 * </ul>
 *
 * <p>Os nomes dos ossos são os mesmos nos cinco modelos: {@code head}, {@code torso}, {@code hips}, {@code arm_r},
 * {@code forearm_r}, {@code arm_l}, {@code forearm_l}, {@code leg_r}, {@code leg_l}. O braço tem dois ossos (braço e
 * antebraço) e cada um recebe a manga inteira encolhida até o seu tamanho. A perna é um osso só, e calça e bota caem
 * no mesmo osso: por isso as botas vêm numa segunda camada ({@code boots = true}), desenhada depois da calça.
 *
 * <p>Limitações conhecidas: peças extras de armaduras de outros mods que não ficam presas a uma das seis partes do
 * corpo do jogador (capas, asas...) podem não aparecer; e uma peça muito diferente do corpo humano pode ficar
 * esticada. Isso depende do modelo de cada mod e só dá para conferir olhando.
 */
final class NpcArmorLayer extends ItemArmorGeoLayer<CivilianBody> {
    private final boolean boots;

    NpcArmorLayer(GeoRenderer<CivilianBody> renderer, boolean boots) {
        super(renderer);
        this.boots = boots;
    }

    @Override
    @Nullable
    protected ItemStack getArmorItemForBone(GeoBone bone, CivilianBody entity) {
        // O Campeão tem a armadura no próprio modelo (pintada com a cor do material): não desenha a peça por cima.
        if (entity.getType() == dev.aetherfall.lwe.entity.LweEntities.VILLAGER_CHAMPION.get()
                || entity.getType() == dev.aetherfall.lwe.entity.LweEntities.VILLAGER_GUARD.get()) return null;
        // Ogro: o corpo é diferente demais do humano; as peças comuns ficam espalhadas (vista nas fotos de 2026-12-13).
        // Precisa de armadura própria, como a do Campeão. Até lá, protegido "por dentro", sem aparecer.
        if (entity.getType() == dev.aetherfall.lwe.entity.LweEntities.OGRE.get()) return null;
        // Villager: o manto cobre as pernas; calça e bota esticadas sobre a perna inteira apareciam por cima do manto.
        if (entity.getType() == dev.aetherfall.lwe.entity.LweEntities.VILLAGER.get()
                && (bone.getName().startsWith("leg_") || bone.getName().equals("hips"))) return null;
        // Osso sem cubo (o quadril do Villager, coberto pelo manto) não tem tamanho para a peça se ajustar.
        if (bone.getCubes().isEmpty()) return null;
        ItemStack stack = boots
                ? switch (bone.getName()) {
                    case "leg_r", "leg_l" -> bootsStack;
                    default -> null;
                }
                : switch (bone.getName()) {
                    case "head" -> helmetStack;
                    case "torso", "arm_r", "arm_l", "forearm_r", "forearm_l" -> chestplateStack;
                    case "hips", "leg_r", "leg_l" -> leggingsStack;
                    default -> null;
                };
        return stack == null || stack.isEmpty() ? null : stack;
    }

    @Override
    protected EquipmentSlot getEquipmentSlotForBone(GeoBone bone, ItemStack stack, CivilianBody entity) {
        if (boots) return EquipmentSlot.FEET;
        return switch (bone.getName()) {
            case "head" -> EquipmentSlot.HEAD;
            case "hips", "leg_r", "leg_l" -> EquipmentSlot.LEGS;
            default -> EquipmentSlot.CHEST;
        };
    }

    @Override
    protected ModelPart getModelPartForBone(GeoBone bone, EquipmentSlot slot, ItemStack stack, CivilianBody entity, HumanoidModel<?> base) {
        return switch (bone.getName()) {
            case "head" -> base.head;
            case "arm_r", "forearm_r" -> base.rightArm;
            case "arm_l", "forearm_l" -> base.leftArm;
            case "leg_r" -> base.rightLeg;
            case "leg_l" -> base.leftLeg;
            default -> base.body;
        };
    }
}
