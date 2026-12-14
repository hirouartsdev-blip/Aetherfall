package dev.arcanum.irons.staffs.client;

import dev.arcanum.irons.staffs.ArcaneStaffItem;
import dev.arcanum.irons.staffs.StaffCastPayload;
import dev.arcanum.irons.staffs.StaffGlow;
import dev.arcanum.irons.staffs.StaffGlowServer;
import dev.arcanum.irons.staffs.StaffsNetwork;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Brilho e giro dos cajados, todo no cliente: uma janela por criatura. Acende quando o servidor avisa que ela lançou
 * uma magia, e fica aceso enquanto o Iron's diz que ela está conjurando (magias longas e contínuas).
 */
public final class StaffGlowClient {
    private static final Map<Integer, StaffGlow> GLOW = new HashMap<>();

    static void register() {
        StaffsNetwork.CLIENT_CAST = StaffGlowClient::receive;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
    }

    private static void receive(StaffCastPayload p) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        GLOW.put(p.entity(), StaffGlowServer.extended(GLOW.get(p.entity()), mc.level.getGameTime(), StaffGlowServer.castTicks()));
    }

    private static void tick() {
        var mc = Minecraft.getInstance();
        if (mc.level == null) { GLOW.clear(); return; }
        long now = mc.level.getGameTime();
        for (Player p : mc.level.players()) {
            if (!holdsStaff(p)) continue;
            SyncedSpellData d = ClientMagicData.getSyncedSpellData(p);
            boolean casting = (d != null && d.isCasting()) || (p == mc.player && ClientMagicData.isCasting());
            if (casting) GLOW.put(p.getId(), StaffGlowServer.extended(GLOW.get(p.getId()), now, StaffGlowServer.channelTicks()));
        }
        // esquece janelas velhas de quem sumiu
        GLOW.entrySet().removeIf(en -> now - en.getValue().until() > 20 * 60 && mc.level.getEntity(en.getKey()) == null);
    }

    private static boolean holdsStaff(LivingEntity e) {
        return e.getMainHandItem().getItem() instanceof ArcaneStaffItem || e.getOffhandItem().getItem() instanceof ArcaneStaffItem;
    }

    /** A janela de quem segura este item (no chão, no inventário ou sem dono: nenhuma, só o giro lento). */
    public static @Nullable StaffGlow glowFor(ItemStack stack, ItemDisplayContext ctx) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        for (Player p : mc.level.players()) {
            if (p.getMainHandItem() == stack || p.getOffhandItem() == stack) return GLOW.get(p.getId());
        }
        if (mc.player != null && (ctx.firstPerson() || ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)
                && holdsStaff(mc.player)) {
            ItemStack main = mc.player.getMainHandItem(), off = mc.player.getOffhandItem();
            if (ItemStack.isSameItem(main, stack) || ItemStack.isSameItem(off, stack)) return GLOW.get(mc.player.getId());
        }
        return null;
    }

    private StaffGlowClient() { }
}
