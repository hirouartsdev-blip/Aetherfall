package dev.aetherfall.lwe.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Textura do guarda Villager e do Campeão, montada no jogo a partir das texturas do pacote ativo (pedido do dono:
 * armadura com cara de Minecraft, no estilo do Whimscape que ele usa, e o rosto do Villager sem mudança).
 *
 * <p>Folha de 128x128 (o arranjo que {@code art/armored_villagers.py} usa nos modelos):
 * <ul>
 *   <li>(0, 0): textura do Villager do jogo ({@code minecraft:textures/entity/villager/villager.png}) com a roupa da
 *       planície por cima, como o Villager comum;</li>
 *   <li>(64, 0): camada 1 da armadura: capacete do capacete vestido, peito e braços do peitoral, botas das botas;</li>
 *   <li>(64, 32): camada 2 (calça) da calça vestida;</li>
 *   <li>(0, 64): enfeites nossos ({@code livingworld:textures/entity/<modelo>_extra.png}).</li>
 * </ul>
 * Sem a peça, aquela parte fica transparente (o guarda sem capacete aparece sem capacete). Couro tingido usa a cor do
 * item. Armadura de outro mod que tenha textura no formato do Minecraft também aparece (só a textura: modelos 3D próprios
 * de outros mods não).
 *
 * <p>Nada é copiado para o mod: as texturas do Minecraft e do pacote (Whimscape é "todos os direitos reservados") são
 * lidas do jogo na hora, como o próprio jogo faz. Cada combinação de peças é montada uma vez e guardada; trocar de
 * pacote de texturas (F3+T) apaga tudo e monta de novo.
 */
final class VillagerArmorAtlas {
    private static final ResourceLocation VILLAGER = ResourceLocation.withDefaultNamespace("textures/entity/villager/villager.png");
    private static final ResourceLocation PLAINS = ResourceLocation.withDefaultNamespace("textures/entity/villager/type/plains.png");
    private static final Map<String, ResourceLocation> MADE = new HashMap<>();
    private static int next;

    private VillagerArmorAtlas() {}

    /** Apaga as texturas montadas (troca de pacote de texturas). */
    static void clear() {
        var tm = Minecraft.getInstance().getTextureManager();
        for (ResourceLocation loc : MADE.values()) tm.release(loc);
        MADE.clear();
    }

    /** Textura montada para o modelo {@code model} com o que {@code e} está vestindo. */
    static ResourceLocation texture(String model, CivilianBody e) {
        ItemStack head = e.getItemBySlot(EquipmentSlot.HEAD), chest = e.getItemBySlot(EquipmentSlot.CHEST),
                legs = e.getItemBySlot(EquipmentSlot.LEGS), feet = e.getItemBySlot(EquipmentSlot.FEET);
        String key = model + "|" + id(head) + "|" + id(chest) + "|" + id(legs) + "|" + id(feet);
        ResourceLocation done = MADE.get(key);
        if (done != null) return done;
        ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "dynamic/" + model + "_" + (next++));
        try (NativeImage sheet = new NativeImage(128, 128, true)) {
            sheet.fillRect(0, 0, 128, 128, 0);
            paste(sheet, VILLAGER, 0, 0, 0, 0, 64, 64, -1, false);
            paste(sheet, PLAINS, 0, 0, 0, 0, 64, 64, -1, true);
            armor(sheet, head, false, 0, 0, 32, 16, 64, 0);       // capacete
            armor(sheet, chest, false, 16, 16, 40, 16, 64 + 16, 16); // peito e braços
            armor(sheet, feet, false, 0, 16, 16, 16, 64, 16);     // botas
            armor(sheet, legs, true, 0, 0, 64, 32, 64, 32);       // calça (camada 2 inteira)
            paste(sheet, ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "textures/entity/" + model + "_extra.png"),
                    0, 0, 0, 64, 128, 64, -1, false);
            NativeImage copy = new NativeImage(128, 128, true);
            copy.copyFrom(sheet);
            Minecraft.getInstance().getTextureManager().register(loc, new DynamicTexture(copy));
        }
        MADE.put(key, loc);
        return loc;
    }

    /**
     * Goblin e Ogro: a textura aprovada deles ({@code livingworld:textures/entity/<nome>.png}, 128 de largura e
     * {@code height} de altura) com as camadas da armadura vestida logo abaixo (camada 1 em (0, height), camada 2 em
     * (64, height)), no arranjo que {@code art/goblin.py} e {@code art/ogre.py} usam nas peças de armadura.
     */
    static ResourceLocation creature(String model, int height, CivilianBody e) {
        ItemStack head = e.getItemBySlot(EquipmentSlot.HEAD), chest = e.getItemBySlot(EquipmentSlot.CHEST),
                legs = e.getItemBySlot(EquipmentSlot.LEGS), feet = e.getItemBySlot(EquipmentSlot.FEET);
        String key = model + "|" + id(head) + "|" + id(chest) + "|" + id(legs) + "|" + id(feet);
        ResourceLocation done = MADE.get(key);
        if (done != null) return done;
        ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "dynamic/" + model + "_" + (next++));
        try (NativeImage sheet = new NativeImage(128, height + 32, true)) {
            sheet.fillRect(0, 0, 128, height + 32, 0);
            paste(sheet, ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "textures/entity/" + model + ".png"), 0, 0, 0, 0, 128, height, -1, false);
            armor(sheet, head, false, 0, 0, 32, 16, 0, height);
            armor(sheet, chest, false, 16, 16, 40, 16, 16, height + 16);
            armor(sheet, feet, false, 0, 16, 16, 16, 0, height + 16);
            armor(sheet, legs, true, 0, 0, 64, 32, 64, height);
            NativeImage copy = new NativeImage(128, height + 32, true);
            copy.copyFrom(sheet);
            Minecraft.getInstance().getTextureManager().register(loc, new DynamicTexture(copy));
        }
        MADE.put(key, loc);
        return loc;
    }

    private static String id(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof ArmorItem)) return "-";
        return s.getItem().toString() + "#" + DyedItemColor.getOrDefault(s, 0);
    }

    /** Copia a parte {@code (sx, sy, w, h)} das camadas da peça (tingindo as tingíveis) para {@code (dx, dy)}. */
    private static void armor(NativeImage sheet, ItemStack stack, boolean inner, int sx, int sy, int w, int h, int dx, int dy) {
        if (stack.isEmpty() || !(stack.getItem() instanceof ArmorItem ai)) return;
        List<ArmorMaterial.Layer> layers = ai.getMaterial().value().layers();
        boolean first = true;
        for (ArmorMaterial.Layer layer : layers) {
            int tint = layer.dyeable() ? DyedItemColor.getOrDefault(stack, DyedItemColor.LEATHER_COLOR) : -1;
            paste(sheet, layer.texture(inner), sx, sy, dx, dy, w, h, tint, !first);
            first = false;
        }
    }

    /**
     * Copia um retângulo de uma textura do jogo. {@code tint} (0xRRGGBB, ou -1) multiplica a cor; {@code over} = por
     * cima do que já está (respeita a transparência), senão substitui. Textura que falta é ignorada.
     */
    private static void paste(NativeImage sheet, ResourceLocation tex, int sx, int sy, int dx, int dy, int w, int h, int tint, boolean over) {
        try (NativeImage src = read(tex)) {
            if (src == null) return;
            // Pacotes em alta resolução: a textura pode ser 2x, 4x... maior; lê na mesma proporção.
            float k = src.getWidth() / (float) widthOf(tex, src);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int px = (int) ((sx + x) * k), py = (int) ((sy + y) * k);
                    if (px >= src.getWidth() || py >= src.getHeight()) continue;
                    int c = src.getPixelRGBA(px, py); // formato ABGR
                    if (tint != -1) c = multiply(c, tint);
                    int a = (c >>> 24) & 0xFF;
                    if (over && a == 0) continue;
                    sheet.setPixelRGBA(dx + x, dy + y, over && a < 255 ? blend(sheet.getPixelRGBA(dx + x, dy + y), c) : c);
                }
            }
        }
    }

    /** Largura "normal" da textura (64 para Villager e armaduras; 128 para os nossos enfeites). */
    private static int widthOf(ResourceLocation tex, NativeImage src) {
        return tex.getNamespace().equals(LivingWorld.MOD_ID) ? 128 : 64;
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

    private static int multiply(int abgr, int rgb) {
        int r = (abgr & 0xFF) * ((rgb >> 16) & 0xFF) / 255;
        int g = ((abgr >> 8) & 0xFF) * ((rgb >> 8) & 0xFF) / 255;
        int b = ((abgr >> 16) & 0xFF) * (rgb & 0xFF) / 255;
        return (abgr & 0xFF000000) | (b << 16) | (g << 8) | r;
    }

    private static int blend(int under, int over) {
        int a = (over >>> 24) & 0xFF;
        int r = ((over & 0xFF) * a + (under & 0xFF) * (255 - a)) / 255;
        int g = (((over >> 8) & 0xFF) * a + ((under >> 8) & 0xFF) * (255 - a)) / 255;
        int b = (((over >> 16) & 0xFF) * a + ((under >> 16) & 0xFF) * (255 - a)) / 255;
        int ao = Math.max(a, (under >>> 24) & 0xFF);
        return (ao << 24) | (b << 16) | (g << 8) | r;
    }
}
