package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Pacotes da conversa. O servidor manda o que mostrar ({@link Page}) e quando fechar ({@link Close}); o cliente
 * manda a escolha do jogador ({@link Choose}). O canal é opcional: cliente sem o mod não recebe nada, e o servidor
 * nem começa conversa com quem não tem o canal (falha fechada).
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class ConvoNet {
    /** Uma fala na tela. {@code npc = false}: fala do jogador (a opção que ele escolheu). */
    public record Line(boolean npc, String text) {}

    /** Uma opção. {@code item}: id do item para mostrar o ícone (vazio se não tem). */
    public record Choice(String id, String label, String item) {}

    /**
     * O que mostrar agora.
     *
     * @param entity  número da entidade do NPC no cliente (para a câmera virar para ele)
     * @param closing última página: o NPC encerrou; o cliente mostra e fecha sem mandar nada
     */
    public record Page(long session, int entity, String npcName, String subtitle, String mood, int moodColor, List<Line> lines,
                       List<Choice> choices, boolean closing) implements CustomPacketPayload {
        public static final Type<Page> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "convo_page"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Page> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeLong(p.session);
            buf.writeVarInt(p.entity);
            buf.writeUtf(p.npcName, 256);
            buf.writeUtf(p.subtitle, 256);
            buf.writeUtf(p.mood, 64);
            buf.writeInt(p.moodColor);
            buf.writeVarInt(p.lines.size());
            for (Line l : p.lines) {
                buf.writeBoolean(l.npc);
                buf.writeUtf(l.text, 2048);
            }
            buf.writeVarInt(p.choices.size());
            for (Choice c : p.choices) {
                buf.writeUtf(c.id, 64);
                buf.writeUtf(c.label, 512);
                buf.writeUtf(c.item, 256);
            }
            buf.writeBoolean(p.closing);
        }, buf -> {
            long s = buf.readLong();
            int e = buf.readVarInt();
            String name = buf.readUtf(256);
            String sub = buf.readUtf(256);
            String mood = buf.readUtf(64);
            int moodColor = buf.readInt();
            int n = Math.min(buf.readVarInt(), 64);
            List<Line> lines = new ArrayList<>(n);
            for (int i = 0; i < n; i++) lines.add(new Line(buf.readBoolean(), buf.readUtf(2048)));
            int m = Math.min(buf.readVarInt(), 32);
            List<Choice> ch = new ArrayList<>(m);
            for (int i = 0; i < m; i++) ch.add(new Choice(buf.readUtf(64), buf.readUtf(512), buf.readUtf(256)));
            return new Page(s, e, name, sub, mood, moodColor, lines, ch, buf.readBoolean());
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Fecha a conversa já (segurança: o NPC sumiu, erro...). */
    public record Close(long session) implements CustomPacketPayload {
        public static final Type<Close> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "convo_close"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Close> CODEC =
                StreamCodec.of((buf, c) -> buf.writeLong(c.session), buf -> new Close(buf.readLong()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** O jogador escolheu uma opção. {@code seq} cresce a cada escolha (pacote repetido é ignorado no servidor). */
    public record Choose(long session, int seq, String id) implements CustomPacketPayload {
        public static final Type<Choose> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "convo_choose"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = StreamCodec.of((buf, c) -> {
            buf.writeLong(c.session);
            buf.writeVarInt(c.seq);
            buf.writeUtf(c.id, 64);
        }, buf -> new Choose(buf.readLong(), buf.readVarInt(), buf.readUtf(64)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Ids especiais de escolha: o jogador saiu ("Deixa pra lá", tecla Esc) e a tela falhou. */
    public static final String LEAVE = "leave", FAIL = "__fail";

    /** Quem recebe no cliente (posto pelo código de cliente; no servidor dedicado não faz nada). */
    public static Consumer<Page> clientPage = p -> {};
    public static Consumer<Close> clientClose = c -> {};

    private ConvoNet() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1").optional();
        r.playToClient(Page.TYPE, Page.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientPage.accept(p)));
        r.playToClient(Close.TYPE, Close.CODEC, (c, ctx) -> ctx.enqueueWork(() -> clientClose.accept(c)));
        r.playToServer(Choose.TYPE, Choose.CODEC, (c, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp) Conversations.onChoose(sp, c);
        }));
    }

    /** O cliente deste jogador sabe mostrar a conversa? */
    static boolean canShow(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(Page.TYPE);
    }

    static void send(ServerPlayer player, CustomPacketPayload p) {
        PacketDistributor.sendToPlayer(player, p);
    }
}
