package dev.aetherfall.lwe.economy;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.Prices;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.DepotService;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * O depósito físico da vila (item 3.1). Os baús e barris que a obra pôs dentro das construções da vila são o
 * depósito: abrir um mostra o estoque da vila (o mesmo que os moradores usam). O jogador pode deixar coisas (doação)
 * ou levar (roubo). Quem viu lembra; o guarda avisa ou persegue (ver {@link DepotService}).
 *
 * <p>Baú com coisas dentro (de um jogador, por exemplo) abre normalmente: só o baú vazio da obra vira depósito.
 * Um jogador por vez mexe no depósito de cada vila.
 */
public final class Depot {
    /** Raio em que os moradores veem o jogador mexer no depósito. */
    static final double SEE = 16;
    /** Raio em que os guardas da vila respondem a um roubo. */
    static final double GUARDS = 40;

    private static final Map<WorldSim, DepotService> SERVICES = new WeakHashMap<>();
    /** Vila → jogador mexendo agora. */
    private static final Map<UUID, UUID> OPEN = new HashMap<>();

    private Depot() {}

    static DepotService service(WorldSim sim) {
        DepotService d = SERVICES.computeIfAbsent(sim, s -> new DepotService(s, new Prices(s.tradeDefinitions(), s.catalog())));
        d.setPrices(sim.caravans().prices());
        return d;
    }

    /** A vila dona do baú nesta posição (dentro do lote de uma construção dela), se houver. */
    public static Optional<Settlement> settlementAt(WorldSim sim, Level level, BlockPos pos) {
        Key dim = DimensionKeys.dimension(level);
        for (Settlement s : sim.communities().settlements()) {
            if (!s.center().dimension().equals(dim)) continue;
            if (s.center().horizontalDistance(new dev.aetherfall.lwe.sim.space.Location(dim, pos.getX(), pos.getY(), pos.getZ()))
                    > s.radius() + 64) continue;
            for (Building b : s.buildings()) {
                if (b.placed() <= 0 || b.y() == Building.UNSITED) continue;
                if (pos.getX() < b.x() || pos.getX() >= b.x() + b.sizeX() || pos.getZ() < b.z() || pos.getZ() >= b.z() + b.sizeZ()) continue;
                if (pos.getY() < b.y() - 3 || pos.getY() > b.y() + 32) continue;
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    /** Clique com o botão direito num baú ou barril. */
    public static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        Level level = e.getLevel();
        if (level.isClientSide || !(e.getEntity() instanceof ServerPlayer player) || player.isSpectator()) return;
        if (!EconomyConfigFile.DEPOT_ENABLED.get()) return;
        BlockPos pos = e.getPos();
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof ChestBlock) && !(st.getBlock() instanceof BarrelBlock)) return;
        if (player.isShiftKeyDown() && !player.getMainHandItem().isEmpty()) return; // colocar bloco em cima
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        if (level.getBlockEntity(pos) instanceof Container c && !c.isEmpty()) return; // baú de verdade, com coisas
        Optional<Settlement> s = settlementAt(sim, level, pos);
        if (s.isEmpty()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        open(player, (ServerLevel) level, pos, s.get(), sim);
    }

    static void open(ServerPlayer player, ServerLevel level, BlockPos pos, Settlement s, WorldSim sim) {
        UUID busy = OPEN.get(s.id());
        if (busy != null && !busy.equals(player.getUUID()) && level.getServer().getPlayerList().getPlayer(busy) != null
                && level.getServer().getPlayerList().getPlayer(busy).containerMenu instanceof Menu) {
            player.displayClientMessage(Component.literal("Alguém já está mexendo no depósito de " + s.name() + "."), true);
            return;
        }
        OPEN.put(s.id(), player.getUUID());
        Session session = new Session(player, level, pos, s, sim);
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new Menu(id, inv, session),
                Component.literal("Depósito de " + s.name())));
    }

    // ------------------------------------------------------------------ sessão

    /** Uma visita ao depósito: mantém o baú virtual e o estoque iguais e anota o que entrou e saiu. */
    static final class Session {
        final ServerPlayer player;
        final ServerLevel level;
        final BlockPos pos;
        final Settlement settlement;
        final WorldSim sim;
        final DepotService depot;
        final SimpleContainer box;
        /** O que o baú mostra agora (por item). */
        final Map<Key, Integer> shown = new HashMap<>();
        /** Saldo da visita: positivo deixou, negativo levou. */
        final Map<Key, Integer> moved = new LinkedHashMap<>();
        boolean syncing;

        Session(ServerPlayer player, ServerLevel level, BlockPos pos, Settlement s, WorldSim sim) {
            this.player = player;
            this.level = level;
            this.pos = pos;
            this.settlement = s;
            this.sim = sim;
            this.depot = service(sim);
            this.box = new SimpleContainer(54) {
                @Override
                public void setChanged() {
                    super.setChanged();
                    sync();
                }
            };
            fill();
        }

        /** Põe no baú as pilhas do estoque (as maiores primeiro; cabem 54). */
        void fill() {
            syncing = true;
            try {
                List<Map.Entry<Key, Integer>> items = new ArrayList<>(settlement.stockpile().asMap().entrySet());
                items.sort(Comparator.comparingInt((Map.Entry<Key, Integer> x) -> -x.getValue()));
                int slot = 0;
                shown.clear();
                for (var e : items) {
                    Item item = item(e.getKey());
                    if (item == Items.AIR) continue;
                    int left = e.getValue();
                    while (left > 0 && slot < box.getContainerSize()) {
                        int n = Math.min(left, item.getDefaultMaxStackSize());
                        box.setItem(slot++, new ItemStack(item, n));
                        shown.merge(e.getKey(), n, Integer::sum);
                        left -= n;
                    }
                }
            } finally {
                syncing = false;
            }
        }

        long now() { return level.getServer().overworld().getGameTime(); }

        /** O baú mudou: aplica a diferença no estoque da vila. */
        void sync() {
            if (syncing) return;
            syncing = true;
            try {
                Map<Key, Integer> counts = new HashMap<>();
                for (int i = 0; i < box.getContainerSize(); i++) {
                    ItemStack st = box.getItem(i);
                    if (st.isEmpty()) continue;
                    if (!st.isComponentsPatchEmpty()) {
                        // Item encantado, com nome, com coisas dentro: o estoque só guarda itens comuns.
                        box.setItem(i, ItemStack.EMPTY);
                        player.getInventory().placeItemBackInInventory(st);
                        player.displayClientMessage(Component.literal("O depósito só guarda itens comuns."), true);
                        continue;
                    }
                    counts.merge(key(st.getItem()), st.getCount(), Integer::sum);
                }
                java.util.Set<Key> all = new java.util.HashSet<>(counts.keySet());
                all.addAll(shown.keySet());
                long now = now();
                for (Key k : all) {
                    int delta = counts.getOrDefault(k, 0) - shown.getOrDefault(k, 0);
                    if (delta > 0) {
                        int in = depot.put(settlement, k, delta, now);
                        if (in < delta) {
                            giveBack(k, delta - in);
                            player.displayClientMessage(Component.literal("O depósito de " + settlement.name() + " está cheio."), true);
                        }
                        if (in > 0) moved.merge(k, in, Integer::sum);
                        shown.merge(k, in, Integer::sum);
                    } else if (delta < 0) {
                        int out = depot.take(settlement, k, -delta, now);
                        if (out > 0) moved.merge(k, -out, Integer::sum);
                        shown.merge(k, delta, Integer::sum);
                    }
                }
                moved.values().removeIf(v -> v == 0);
            } finally {
                syncing = false;
            }
        }

        /** Tira do baú {@code n} itens que não couberam no estoque e devolve ao jogador. */
        private void giveBack(Key k, int n) {
            Item item = item(k);
            for (int i = box.getContainerSize() - 1; i >= 0 && n > 0; i--) {
                ItemStack st = box.getItem(i);
                if (st.isEmpty() || st.getItem() != item || !st.isComponentsPatchEmpty()) continue;
                int take = Math.min(n, st.getCount());
                st.shrink(take);
                box.setItem(i, st.isEmpty() ? ItemStack.EMPTY : st);
                player.getInventory().placeItemBackInInventory(new ItemStack(item, take));
                n -= take;
            }
        }

        /** Fechou o baú: quem viu lembra; o guarda reage. */
        void close() {
            OPEN.remove(settlement.id(), player.getUUID());
            if (moved.isEmpty()) return;
            List<CivilianBody> seers = seers();
            List<Persona> witnesses = new ArrayList<>();
            List<CivilianBody> guards = new ArrayList<>();
            for (CivilianBody b : seers) {
                b.persona().filter(Persona::alive).ifPresent(witnesses::add);
                if (b.isFighter()) guards.add(b);
            }
            if (guards.isEmpty() && !witnesses.isEmpty()) guards.addAll(guardsNear()); // quem viu chama o guarda
            var where = DimensionKeys.location(level, Vec3.atCenterOf(pos));
            var out = depot.settle(settlement, player.getUUID(), moved, witnesses, !guards.isEmpty(), where, now());
            react(out, seers, guards);
        }

        private void react(DepotService.Outcome out, List<CivilianBody> seers, List<CivilianBody> guards) {
            CivilianBody guard = nearest(guards);
            switch (out.reaction()) {
                case WARN -> {
                    if (guard == null) break;
                    guard.getNavigation().moveTo(player, 1.0);
                    say(guard, "Ei! Eu vi você mexendo no depósito. Devolva o que levou, ou vai se ver com a guarda.");
                }
                case CHASE -> {
                    if (guard != null) say(guard, "Ladrão! Peguem!");
                    for (CivilianBody g : guards) g.engage(player);
                    for (CivilianBody g : guardsNear()) g.engage(player);
                }
                case FORGIVEN -> {
                    if (guard != null) say(guard, "Está bem. Obrigado por devolver.");
                }
                case NONE -> { }
            }
            if (out.givenValue() > 0.5f && out.reaction() != DepotService.Reaction.FORGIVEN) {
                if (!seers.isEmpty()) say(nearest(seers), out.givenValue() >= 20 ? "Que presente generoso! Obrigado." : "Obrigado pela ajuda!");
                else player.displayClientMessage(Component.literal("Ninguém viu você deixar isso."), true);
            }
            if (out.takenValue() > 0 && !out.seen()) player.displayClientMessage(Component.literal("Ninguém viu."), true);
        }

        /** Moradores (com corpo) que estão perto e enxergam o jogador. */
        private List<CivilianBody> seers() {
            List<CivilianBody> out = new ArrayList<>();
            for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, player.getBoundingBox().inflate(SEE, 6, SEE))) {
                if (!b.isAlive() || b.persona().isEmpty()) continue;
                Persona p = b.persona().get();
                boolean ours = p.home().filter(settlement.id()::equals).isPresent()
                        || p.faction().isPresent() && p.faction().equals(settlement.faction());
                if (ours && b.hasLineOfSight(player)) out.add(b);
            }
            return out;
        }

        /** Guardas da vila perto, mesmo sem ver (alguém gritou). */
        private List<CivilianBody> guardsNear() {
            List<CivilianBody> out = new ArrayList<>();
            for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, player.getBoundingBox().inflate(GUARDS, 12, GUARDS))) {
                if (!b.isAlive() || !b.isFighter() || b.isLookout()) continue;
                if (b.persona().flatMap(Persona::home).filter(settlement.id()::equals).isPresent()) out.add(b);
            }
            return out;
        }

        private CivilianBody nearest(List<CivilianBody> list) {
            CivilianBody best = null;
            double bd = Double.MAX_VALUE;
            for (CivilianBody b : list) {
                double d = b.distanceToSqr(player);
                if (d < bd) { bd = d; best = b; }
            }
            return best;
        }

        private void say(CivilianBody who, String text) {
            if (who == null) return;
            Component msg = Component.literal("<" + who.getName().getString() + "> " + text);
            for (ServerPlayer p : level.players()) if (p.distanceToSqr(who) < 32 * 32) p.sendSystemMessage(msg);
        }
    }

    /** O baú da tela: 6 fileiras, como um baú duplo. */
    static final class Menu extends ChestMenu {
        private final Session session;

        Menu(int id, Inventory inv, Session session) {
            super(MenuType.GENERIC_9x6, id, inv, session.box, 6);
            this.session = session;
        }

        @Override
        public boolean stillValid(Player p) {
            return p.isAlive() && p.distanceToSqr(Vec3.atCenterOf(session.pos)) < 64
                    && session.level.getBlockState(session.pos).getBlock() instanceof ChestBlock
                    || session.level.getBlockState(session.pos).getBlock() instanceof BarrelBlock && p.distanceToSqr(Vec3.atCenterOf(session.pos)) < 64;
        }

        @Override
        public void removed(Player p) {
            super.removed(p);
            session.sync();
            session.close();
        }
    }

    static Item item(Key k) {
        ResourceLocation id = ResourceLocation.tryBuild(k.namespace(), k.path());
        return id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
    }

    static Key key(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return new Key(id.getNamespace(), id.getPath());
    }
}
