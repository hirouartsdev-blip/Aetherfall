package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Uma "página" da tela de conversa: quem fala (o corpo do NPC, que o cliente desenha ao vivo), o que
 * diz e as escolhas. O servidor monta a página juntando tudo o que a conversa diria no chat: as falas
 * viram o texto e os botões clicáveis ([Aceitar], [Pagar]...) viram botões da tela. Assim o mesmo
 * código serve para o chat (quem está sem a tela) e para a tela.
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class DialoguePage {
    /** Uma escolha: o texto do botão e o comando que roda (sem a barra). {@code tone}: 0 normal, 1 bom, 2 perigoso. */
    public record Option(String label, String command, int tone) {}

    public record Payload(int entity, String name, String subtitle, String mood, int moodColor, List<Component> lines,
                          List<Option> options) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "dialogue"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.entity);
            buf.writeUtf(p.name);
            buf.writeUtf(p.subtitle);
            buf.writeUtf(p.mood);
            buf.writeInt(p.moodColor);
            buf.writeVarInt(p.lines.size());
            for (Component c : p.lines) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, c);
            buf.writeVarInt(p.options.size());
            for (Option o : p.options) {
                buf.writeUtf(o.label);
                buf.writeUtf(o.command);
                buf.writeVarInt(o.tone);
            }
        }, buf -> {
            int e = buf.readVarInt();
            String n = buf.readUtf(), s = buf.readUtf(), m = buf.readUtf();
            int mc = buf.readInt();
            int nl = buf.readVarInt();
            List<Component> lines = new ArrayList<>(nl);
            for (int i = 0; i < nl; i++) lines.add(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf));
            int no = buf.readVarInt();
            List<Option> opts = new ArrayList<>(no);
            for (int i = 0; i < no; i++) opts.add(new Option(buf.readUtf(), buf.readUtf(), buf.readVarInt()));
            return new Payload(e, n, s, m, mc, lines, opts);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Quem abre a tela no cliente (posto pelo código do cliente). */
    public static Consumer<Payload> clientSink = p -> {};

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Payload.TYPE, Payload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientSink.accept(p)));
    }

    /** O jogador tem a tela (cliente com o mod)? Senão, tudo vai para o chat como antes. */
    public static boolean canShow(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(Payload.TYPE);
    }

    // ------------------------------------------------------------------ montar a página

    /** Página sendo montada para cada jogador (só durante uma conversa). */
    private static final Map<UUID, Builder> building = new HashMap<>();

    public static final class Builder {
        final int entity;
        final String name;
        String subtitle = "";
        String mood = "";
        int moodColor = 0xFFAAAAAA;
        final List<Component> lines = new ArrayList<>();
        final List<Option> options = new ArrayList<>();
        boolean closeOnly;

        Builder(int entity, String name) {
            this.entity = entity;
            this.name = name;
        }

        public Builder subtitle(String s) { subtitle = s; return this; }
        public Builder mood(String label, int color) { mood = label; moodColor = color; return this; }
        public Builder option(String label, String command, int tone) {
            for (Option o : options) if (o.command.equals(command)) return this;
            options.add(new Option(label, command, tone));
            return this;
        }
    }

    /** Começa uma página (a conversa abre a tela no fim, com {@link #finish}). */
    public static Optional<Builder> begin(ServerPlayer player, int entity, String npcName) {
        if (!canShow(player)) return Optional.empty();
        Builder b = new Builder(entity, npcName);
        building.put(player.getUUID(), b);
        return Optional.of(b);
    }

    public static Optional<Builder> current(ServerPlayer player) {
        return Optional.ofNullable(building.get(player.getUUID()));
    }

    /**
     * Uma mensagem da conversa: se há página sendo montada, entra nela (os botões viram escolhas);
     * senão vai para o chat. Devolve true se entrou na página.
     */
    static boolean add(ServerPlayer player, String speaker, Component message) {
        Builder b = building.get(player.getUUID());
        if (b == null) return false;
        MutableComponent text = Component.empty();
        List<Option> found = new ArrayList<>();
        message.visit((Style style, String part) -> {
            ClickEvent click = style.getClickEvent();
            if (click != null && click.getAction() == ClickEvent.Action.RUN_COMMAND) {
                String label = part.replace("[", "").replace("]", "").trim();
                int tone = style.getColor() != null && style.getColor().getValue() == 0xFF5555 ? 2
                        : style.getColor() != null && style.getColor().getValue() == 0x55FF55 ? 1 : 0;
                if (!label.isEmpty()) found.add(new Option(label, click.getValue().startsWith("/") ? click.getValue().substring(1) : click.getValue(), tone));
            } else {
                text.append(Component.literal(part).withStyle(style.withClickEvent(null).withHoverEvent(null)));
            }
            return Optional.empty();
        }, Style.EMPTY);
        String plain = text.getString().trim();
        if (!plain.isEmpty()) {
            if (speaker != null && !speaker.equals(b.name)) b.lines.add(Component.literal(speaker + ": ").withStyle(s -> s.withColor(0xE0C070)).append(text));
            else b.lines.add(text);
        }
        for (Option o : found) b.option(o.label, o.command, o.tone);
        return true;
    }

    /** Fecha a página e manda ao cliente (sem texto nenhum, não abre nada). */
    public static void finish(ServerPlayer player) {
        Builder b = building.remove(player.getUUID());
        if (b == null || b.lines.isEmpty() && b.options.isEmpty()) return;
        b.option("Até logo", "!fechar", 0);
        // Cada botão volta pela conversa, para a resposta aparecer na mesma tela.
        List<Option> opts = new ArrayList<>();
        for (Option o : b.options) {
            String c = o.command.startsWith("conversa ") || o.command.startsWith("!") ? o.command
                    : "conversa " + b.entity + " do " + o.command;
            opts.add(new Option(o.label, c, o.tone));
        }
        PacketDistributor.sendToPlayer(player, new Payload(b.entity, b.name, b.subtitle, b.mood, b.moodColor,
                List.copyOf(b.lines), opts));
    }

    /** Desiste da página (algo deu errado no meio). */
    public static void abort(ServerPlayer player) {
        building.remove(player.getUUID());
    }
}
