package dev.arcanum.visualbridge.progression;

import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.hollingsworth.arsnouveau.common.event.ManaCapEvents;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.common.BridgeItems;
import dev.arcanum.visualbridge.network.DebugActionPayload;
import dev.arcanum.visualbridge.network.DebugStatePayload;
import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Operator-only test instrument; leaves birth reserve/tier and native talents intact. */
public final class DebugController {
    public static final ResourceLocation BONUS = ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "debug_mana_bonus");
    public static boolean authorized(ServerPlayer p) {
        return p.hasPermissions(2) && (p.getMainHandItem().is(BridgeItems.DEBUG_COMPASS.get())
                || p.getOffhandItem().is(BridgeItems.DEBUG_COMPASS.get()));
    }
    public static void open(ServerPlayer player) {
        if (!authorized(player)) { player.sendSystemMessage(Component.literal("A bússola de teste exige permissão de operador.")); return; }
        var attribute = player.getAttribute(PerkAttributes.MAX_MANA);
        var modifier = attribute == null ? null : attribute.getModifier(BONUS);
        PacketDistributor.sendToPlayer(player, new DebugStatePayload(ManaProfileController.snapshot(player), modifier == null ? 0 : (int)modifier.amount()));
    }
    public static void handle(DebugActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> { if (context.player() instanceof ServerPlayer p) apply(p, payload); });
    }
    public static boolean apply(ServerPlayer player, DebugActionPayload payload) {
        if (!authorized(player) || !player.isAlive() || player.isSpectator()) return false;
        var origins = ManaOrigins.get(player.getServer()); var origin = origins.ensure(player.getUUID());
        int v = payload.value();
        switch (payload.action()) {
            case 0 -> {
                if (v < 0 || v >= Element.values().length) return false;
                origins.set(player.getUUID(), new ManaOrigin(origin.birthMana(), origin.color(), Element.values()[v], origin.spiritVisible(), origin.tier()));
            }
            case 1 -> {
                if (v < 0 || v >= ManaOrigin.PALETTE.length) return false;
                origins.set(player.getUUID(), new ManaOrigin(origin.birthMana(), ManaOrigin.PALETTE[v], origin.affinity(), origin.spiritVisible(), origin.tier()));
            }
            case 2 -> {
                if (!origin.hasMana() || v < -origin.birthMana() + 1 || v > 1_000_000) return false;
                var attribute = player.getAttribute(PerkAttributes.MAX_MANA);
                if (attribute == null) return false;
                attribute.removeModifier(BONUS);
                if (v != 0) attribute.addPermanentModifier(new AttributeModifier(BONUS, v, AttributeModifier.Operation.ADD_VALUE));
            }
            case 3 -> { if (!origin.hasMana()) return false; var mana = CapabilityRegistry.getMana(player); mana.setMana(mana.getMaxMana()); }
            case 4 -> { ManaProfileController.reveal(player); }
            case 5 -> { ManaProfileController.toggle(player); }
            case 6 -> { }
            default -> { return false; }
        }
        ManaCapEvents.syncPlayerEvent(player); ManaProfileController.sync(player); open(player); return true;
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcanum").then(Commands.literal("debug")
                .requires(source -> source.hasPermission(2)).executes(context -> {
                    var p = context.getSource().getPlayerOrException(); var stack = BridgeItems.DEBUG_COMPASS.toStack();
                    if (!p.getInventory().add(stack)) p.drop(stack, false);
                    p.sendSystemMessage(Component.literal("Bússola de teste recebida. Segure e use com botão direito."));
                    return 1;
                })));
    }
    private DebugController() {}
}
