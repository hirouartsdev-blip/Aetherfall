package dev.arcanum.irons.tuning;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Server-authoritative pages and acknowledgements; a preview is never a save acknowledgement. */
public record TuningStatePayload(UUID requestId, Status status, String reason, UUID sessionToken,
                                 UUID bookId, int revision, ResourceLocation selectedSpell,
                                 List<SpellPage> pages, String bookName, boolean equipped) implements CustomPacketPayload {
    public enum Status { OPENED, PREVIEWED, SAVED, CLOSED, REJECTED, EQUIPPED }
    public TuningStatePayload(UUID requestId, Status status, String reason, UUID sessionToken, UUID bookId,
                              int revision, ResourceLocation selectedSpell, List<SpellPage> pages) {
        this(requestId, status, reason, sessionToken, bookId, revision, selectedSpell, pages, "", false);
    }
    public record ParameterDescriptor(String key, double min, double max, double step,
                                      double defaultValue, String unit, String label, String help) {
        public ParameterDescriptor(String key, double min, double max, double step, double defaultValue, String unit) {
            this(key, min, max, step, defaultValue, unit, "", "");
        }
    }
    public record SpellPage(int slot, ResourceLocation spellId, int level, boolean locked, boolean editable,
                            SpellParameters parameters, List<ParameterDescriptor> descriptors, int quotedCost) {
        public SpellPage { descriptors = List.copyOf(descriptors); }
    }
    public TuningStatePayload { pages = List.copyOf(pages); }
    public static final Type<TuningStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "tuning_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TuningStatePayload> STREAM_CODEC = StreamCodec.of(
            (b, p) -> {
                b.writeUUID(p.requestId); b.writeEnum(p.status); b.writeUtf(p.reason, 128);
                b.writeUUID(p.sessionToken); b.writeUUID(p.bookId); b.writeVarInt(p.revision);
                b.writeResourceLocation(p.selectedSpell); b.writeUtf(p.bookName, 256); b.writeBoolean(p.equipped);
                b.writeVarInt(p.pages.size());
                for (SpellPage page : p.pages) {
                    b.writeVarInt(page.slot); b.writeResourceLocation(page.spellId); b.writeVarInt(page.level);
                    b.writeBoolean(page.locked); b.writeBoolean(page.editable);
                    SpellParameters.STREAM_CODEC.encode(b, page.parameters); b.writeVarInt(page.descriptors.size());
                    for (ParameterDescriptor d : page.descriptors) {
                        b.writeUtf(d.key, 32); b.writeDouble(d.min); b.writeDouble(d.max); b.writeDouble(d.step);
                        b.writeDouble(d.defaultValue); b.writeUtf(d.unit, 32); b.writeUtf(d.label, 128); b.writeUtf(d.help, 512);
                    }
                    b.writeVarInt(page.quotedCost);
                }
            }, b -> {
                UUID request = b.readUUID(); Status status = b.readEnum(Status.class); String reason = b.readUtf(128);
                UUID session = b.readUUID(), book = b.readUUID(); int revision = b.readVarInt();
                ResourceLocation selected = b.readResourceLocation(); String name = b.readUtf(256); boolean equipped = b.readBoolean();
                int count = bounded(b.readVarInt(), BookSpellTuning.MAX_SPELLS);
                List<SpellPage> pages = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int slot = b.readVarInt(); ResourceLocation id = b.readResourceLocation(); int level = b.readVarInt();
                    boolean locked = b.readBoolean(), editable = b.readBoolean();
                    SpellParameters params = SpellParameters.STREAM_CODEC.decode(b);
                    int descriptors = bounded(b.readVarInt(), SpellParameters.MAX_PARAMETERS);
                    List<ParameterDescriptor> list = new ArrayList<>(descriptors);
                    for (int j = 0; j < descriptors; j++) {
                        var d = new ParameterDescriptor(b.readUtf(32), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readUtf(32), b.readUtf(128), b.readUtf(512));
                        if (!Double.isFinite(d.min) || !Double.isFinite(d.max) || !Double.isFinite(d.step)
                                || !Double.isFinite(d.defaultValue) || d.min > d.max || d.step <= 0) throw new DecoderException("Invalid tuning descriptor");
                        list.add(d);
                    }
                    int cost = b.readVarInt();
                    if (slot < 0 || level < 1 || cost < 0) throw new DecoderException("Invalid tuning page");
                    pages.add(new SpellPage(slot, id, level, locked, editable, params, list, cost));
                }
                if (revision < 0) throw new DecoderException("Invalid tuning revision");
                return new TuningStatePayload(request, status, reason, session, book, revision, selected, pages, name, equipped);
            });
    private static int bounded(int value, int max) {
        if (value < 0 || value > max) throw new DecoderException("Invalid tuning list size");
        return value;
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
