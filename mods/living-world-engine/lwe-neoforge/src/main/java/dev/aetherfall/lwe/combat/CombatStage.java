package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Luta encenada para teste (comando {@code /lwe combat stage} e GameTests): cria acampamentos de mentira, lutadores
 * com corpo e põe as facções em guerra. {@link #clear} desfaz tudo (apaga os lutadores e os acampamentos e devolve a
 * diplomacia como estava). Só para mundo de teste.
 */
public final class CombatStage {
    public static final Key GUILD = Key.lwe("merchant_guild"), LEGION = Key.lwe("pillager_legion"), CLAN = Key.lwe("mossfang_clan");

    /** Um lado da luta. */
    public record Side(Settlement home, List<CivilianBody> bodies) {}

    private static final List<Settlement> camps = new ArrayList<>();
    private static final List<Persona> people = new ArrayList<>();
    private static final Map<String, DiplomacyTable.Relation> saved = new HashMap<>();
    private static final Map<String, Key[]> savedPairs = new HashMap<>();

    private CombatStage() {}

    static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    @org.jetbrains.annotations.Nullable private static Vec3 lastCenter;
    @org.jetbrains.annotations.Nullable private static ServerLevel lastLevel;

    /**
     * Limpa o campo de batalha (até 80 blocos do centro): flechas, itens caídos, experiência, golems e pedaços de golem
     * (Aether Golems) e invocações de magia (Iron's). Jogadores e NPCs de verdade ficam.
     */
    public static int sweep(ServerLevel level, Vec3 center) {
        var box = new net.minecraft.world.phys.AABB(center, center).inflate(80, 40, 80);
        int n = 0;
        for (var e : level.getEntities((net.minecraft.world.entity.Entity) null, box, e -> {
            if (e instanceof net.minecraft.world.entity.player.Player || e instanceof dev.aetherfall.lwe.entity.PersonaBody) return false;
            if (e instanceof net.minecraft.world.entity.projectile.Projectile || e instanceof net.minecraft.world.entity.item.ItemEntity
                    || e instanceof net.minecraft.world.entity.ExperienceOrb) return true;
            String ns = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace();
            return ns.equals("aethergolems") || ns.equals("irons_spellbooks") || ns.equals("sable");
        })) {
            e.discard();
            n++;
        }
        return n;
    }

    /** Acampamento de mentira de uma facção, no nível dado (o nível manda no material da armadura). */
    public static Settlement camp(ServerLevel level, Key faction, Vec3 at, String name, SettlementTier tier) {
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(faction), DimensionKeys.location(level, at), 24, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        s.setTier(tier);
        camps.add(s);
        return s;
    }

    /** Um lutador com corpo, já no chão em {@code at}. */
    public static CivilianBody fighter(ServerLevel level, Settlement home, Key species, String job, Vec3 at, int veterancy) {
        return fighter(level, home, species, job, at, veterancy, null);
    }

    /**
     * Um lutador com corpo; {@code crossbow} diz se ele tem que ser besteiro ou não (nulo: tanto faz). Quem é besteiro
     * depende da Persona; para acertar, sorteia de novo até dar o pedido (no máximo 40 vezes).
     */
    public static CivilianBody fighter(ServerLevel level, Settlement home, Key species, String job, Vec3 at, int veterancy,
                                       @org.jetbrains.annotations.Nullable Boolean crossbow) {
        Persona p = null;
        String name = name(species, job);
        for (int tries = 0; tries < 40; tries++) {
            p = sim().createPersona(name, species, home.faction(), DimensionKeys.location(level, at), level.getGameTime()).orElseThrow();
            if (crossbow == null || CombatRoles.crossbowmanById(p.id(), species, job) == crossbow) break;
            sim().personas().remove(p.id());
        }
        if (!sim().assignProfession(p, Key.lwe(job))) throw new IllegalStateException("profissão recusada: " + job + " para " + species);
        sim().moveIn(home, p);
        if (veterancy > 0) p.addVeterancy(veterancy);
        people.add(p);
        bodies().pin(p.id());
        CivilianBody b = (CivilianBody) bodies().embodyAt(level, p, at).orElseThrow();
        b.equipNow(); // já nasce armado
        return b;
    }

    private static int named;

    /** Nome de quem luta na encenação (para a fala do líder e o registro). */
    static String name(Key species, String job) {
        String[] v = {"Bento", "Caio", "Davi", "Elias", "Fábio", "Gil", "Hugo", "Ivo"};
        String[] p = {"Vorg", "Ragan", "Mordo", "Krell", "Sarn", "Dask", "Torv", "Hesk"};
        String[] g = {"Grub", "Snik", "Zug", "Mik", "Rat", "Fizz", "Nob", "Gax"};
        int i = named++ % 8;
        return switch (species.path()) {
            case "illager" -> (job.equals("scout") ? "Besteiro " : job.equals("evoker") ? "Evocador " : "Soldado ") + p[i];
            case "goblin" -> g[i];
            case "ogre" -> "Brutag";
            default -> (job.equals("champion") ? "Capitão " : job.equals("mage") ? "Mago " : "Guarda ") + v[i];
        };
    }

    /** Põe as civilizações das duas facções em guerra (guarda como estava para {@link #clear}). */
    public static void war(Key factionA, Key factionB, long now) {
        var defs = sim().definitions();
        Key a = defs.faction(factionA).flatMap(f -> f.civilization()).orElseThrow();
        Key b = defs.faction(factionB).flatMap(f -> f.civilization()).orElseThrow();
        String k = a + "|" + b;
        if (!saved.containsKey(k)) {
            saved.put(k, sim().diplomacy().get(a, b, defs));
            savedPairs.put(k, new Key[] {a, b});
        }
        sim().diplomacy().set(a, b, DiplomaticStatus.WAR, -100, now);
    }

    /** Chão em (x, z). */
    public static Vec3 ground(ServerLevel level, double x, double z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        return new Vec3(x, y, z);
    }

    /**
     * 6 guardas Villager (um Campeão e veteranos) contra 6 Pillagers (2 besteiros) frente a frente, a 20 blocos um do
     * outro, com {@code center} no meio. Villager a oeste, Pillager a leste.
     */
    public static List<Side> villagersVsPillagers(ServerLevel level, Vec3 center) {
        sweep(level, center);
        lastCenter = center;
        lastLevel = level;
        long now = level.getGameTime();
        war(GUILD, LEGION, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Vila da Encenação", SettlementTier.VILLAGE);
        Settlement p = camp(level, LEGION, center.add(40, 0, 0), "Posto da Encenação", SettlementTier.VILLAGE);
        List<CivilianBody> vs = new ArrayList<>(), ps = new ArrayList<>();
        String[] vjobs = {"champion", "guard", "guard", "guard", "guard", "guard"};
        int[] vvet = {12, 12, 4, 4, 0, 0};
        // Um besteiro (o último) e o resto de escudo.
        for (int i = 0; i < 6; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), vjobs[i], ground(level, center.x - 11 - (i % 2) * 2, center.z + (i / 2 - 1) * 2.5),
                    vvet[i], i == 0 ? null : i == 5));
        String[] pjobs = {"soldier", "soldier", "soldier", "soldier", "scout", "scout"};
        int[] pvet = {12, 4, 4, 0, 0, 0};
        for (int i = 0; i < 6; i++)
            ps.add(fighter(level, p, Key.lwe("illager"), pjobs[i], ground(level, center.x + 11 + (i % 2) * 2, center.z + (i / 2 - 1) * 2.5),
                    pvet[i], i >= 4 ? null : false));
        // Começam afastados (22 blocos, além do que os olhos deles alcançam) e já sabendo do inimigo: cada lado forma
        // a linha e avança, em vez de se trombar de surpresa.
        engageAll(vs, ps);
        return List.of(new Side(v, vs), new Side(p, ps));
    }

    /**
     * Campeão com arma única (para ver o Simply Swords na tela): um Campeão Elite de uma Cidade, que ganha a arma única
     * (Stars Edge, Sunfire, Hearthflame ou Frostfall), e 2 guardas, contra 5 soldados Pillager veteranos de uma Cidade
     * (armas brutas de diamante do Simply Swords). Sem o Simply Swords, todos usam armas comuns.
     */
    public static List<Side> champion(ServerLevel level, Vec3 center) {
        long now = level.getGameTime();
        war(GUILD, LEGION, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Cidade da Encenação", SettlementTier.TOWN);
        Settlement p = camp(level, LEGION, center.add(40, 0, 0), "Forte da Encenação", SettlementTier.TOWN);
        List<CivilianBody> vs = new ArrayList<>(), ps = new ArrayList<>();
        vs.add(fighter(level, v, Key.lwe("villager"), "champion", ground(level, center.x - 6, center.z), 30, null));
        for (int i = 0; i < 2; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, center.x - 8, center.z + (i == 0 ? -2.5 : 2.5)), 4, false));
        for (int i = 0; i < 5; i++)
            ps.add(fighter(level, p, Key.lwe("illager"), "soldier", ground(level, center.x + 6 + (i % 2) * 2, center.z + (i - 2) * 2), 12, false));
        hold(level, vs, ps, 60);
        lastChampion.clear();
        lastChampion.addAll(vs);
        lastChampion.addAll(ps);
        return List.of(new Side(v, vs), new Side(p, ps));
    }

    /**
     * Bando Goblin que perde a coragem (para ver a fuga): 7 Goblins, sem Ogro, contra o Campeão e 5 guardas. Quando o
     * bando perde 40% de quem começou, ou fica em menos gente, foge gritando.
     */
    public static List<Side> goblinRout(ServerLevel level, Vec3 center) {
        long now = level.getGameTime();
        war(GUILD, CLAN, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Vila da Encenação", SettlementTier.VILLAGE);
        Settlement g = camp(level, CLAN, center.add(40, 0, 0), "Toca da Encenação", SettlementTier.VILLAGE);
        List<CivilianBody> vs = new ArrayList<>(), gs = new ArrayList<>();
        vs.add(fighter(level, v, Key.lwe("villager"), "champion", ground(level, center.x - 6, center.z), 12, null));
        for (int i = 0; i < 5; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, center.x - 8 - (i / 3) * 2, center.z + (i % 3 - 1) * 2.5), 4, false));
        for (int i = 0; i < 7; i++)
            gs.add(fighter(level, g, Key.lwe("goblin"), "warrior", ground(level, center.x + 6 + (i % 4), center.z + (i / 4 - 0.5) * 3 + (i % 2)), 0));
        hold(level, vs, gs, 60);
        return List.of(new Side(v, vs), new Side(g, gs));
    }

    /**
     * Cerco (para ver o portão na tela): muro de pedra de 4 blocos com portão de 3 (portões de cerca fechados), rampas
     * por dentro e lugares de tiro em cima. Dentro: 4 guardas, 2 besteiros e 1 mago. Fora: 2 Ogros e 6 Goblins. O
     * muro vai de leste a oeste no meio da cena; a vila fica ao norte.
     */
    public static List<Side> siege(ServerLevel level, Vec3 center) {
        long now = level.getGameTime();
        war(GUILD, CLAN, now);
        Settlement v = camp(level, GUILD, center.add(0, 0, -40), "Vila da Encenação", SettlementTier.TOWN);
        Settlement g = camp(level, CLAN, center.add(0, 0, 40), "Toca da Encenação", SettlementTier.VILLAGE);
        int cx = (int) Math.floor(center.x), cz = (int) Math.floor(center.z), y = (int) center.y;
        var wall = net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState();
        List<net.minecraft.core.BlockPos> gateBlocks = new ArrayList<>();
        for (int x = cx - 12; x <= cx + 12; x++)
            for (int k = 0; k < 4; k++) {
                var pos = new net.minecraft.core.BlockPos(x, y + k, cz);
                if (Math.abs(x - cx) <= 1 && k < 2) {
                    place(level, pos, net.minecraft.world.level.block.Blocks.OAK_FENCE_GATE.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, net.minecraft.core.Direction.SOUTH));
                    gateBlocks.add(pos);
                } else place(level, pos, wall);
            }
        // Rampas por dentro (norte do muro), dos dois lados do portão.
        List<dev.aetherfall.lwe.combat.site.DefenseSite.Stairs> stairs = new ArrayList<>();
        for (int side : new int[] {-1, 1}) {
            for (int i = 1; i <= 4; i++)
                for (int k = 0; k < i; k++) place(level, new net.minecraft.core.BlockPos(cx + side * (4 + i), y + k, cz - 1), wall);
            stairs.add(new dev.aetherfall.lwe.combat.site.DefenseSite.Stairs(new net.minecraft.core.BlockPos(cx + side * 4, y, cz - 1),
                    new net.minecraft.core.BlockPos(cx + side * 8, y + 4, cz - 1)));
        }
        List<dev.aetherfall.lwe.combat.site.DefenseSite.FiringSpot> spots = new ArrayList<>();
        for (int x = cx - 11; x <= cx + 11; x++)
            if (Math.abs(x - cx) >= 2)
                spots.add(new dev.aetherfall.lwe.combat.site.DefenseSite.FiringSpot(new net.minecraft.core.BlockPos(x, y + 4, cz),
                        net.minecraft.core.Direction.SOUTH));
        var gate = new dev.aetherfall.lwe.combat.site.GateInfo("encenacao/portao", new net.minecraft.core.BlockPos(cx, y, cz),
                net.minecraft.core.Direction.SOUTH, 3, gateBlocks);
        dev.aetherfall.lwe.combat.site.DefenseSites.register(v.id(), new dev.aetherfall.lwe.combat.site.DefenseSite(v.id(),
                level.dimension(), List.of(gate), spots, stairs, List.of()));
        sieged.add(v.id());
        List<CivilianBody> vs = new ArrayList<>(), gs = new ArrayList<>();
        for (int i = 0; i < 4; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, cx - 3 + i * 2, cz - 6), i == 0 ? 5 : 0, false));
        for (int i = 0; i < 2; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, cx - 6 + i * 12, cz - 8), 0, true));
        vs.add(fighter(level, v, Key.lwe("villager"), "mage", ground(level, cx, cz - 9), 0));
        for (int i = 0; i < 2; i++)
            gs.add(fighter(level, g, Key.lwe("ogre"), "warrior", ground(level, cx - 2 + i * 4, cz + 14), 4));
        for (int i = 0; i < 6; i++)
            gs.add(fighter(level, g, Key.lwe("goblin"), "warrior", ground(level, cx - 5 + i * 2, cz + 17), 0));
        hold(level, vs, gs, 60);
        return List.of(new Side(v, vs), new Side(g, gs));
    }

    /**
     * Masmorra para ver os aventureiros: sala de pedregulho musgoso com 2 zumbis e um baú (peitoral de diamante, espada
     * encantada, capacete amaldiçoado, pão e ouro). 3 guardas da vila entram, lutam, abrem o baú, vestem o que serve e
     * voltam. Quem carrega o saque ganha mochila (com o Sophisticated Backpacks).
     */
    public static List<Side> dungeon(ServerLevel level, Vec3 center) {
        long now = level.getGameTime();
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Vila da Encenação", SettlementTier.VILLAGE);
        v.stockpile().setSlots(Math.max(8, v.stockpile().slots()));
        int cx = (int) Math.floor(center.x), cz = (int) Math.floor(center.z), y = (int) center.y;
        var wall = net.minecraft.world.level.block.Blocks.MOSSY_COBBLESTONE.defaultBlockState();
        for (int x = cx; x <= cx + 8; x++)
            for (int z = cz - 4; z <= cz + 4; z++)
                for (int k = 0; k <= 4; k++) {
                    boolean shell = x == cx || x == cx + 8 || Math.abs(z - cz) == 4 || k == 4;
                    boolean door = x == cx && Math.abs(z - cz) <= 1 && k <= 2;
                    var pos = new net.minecraft.core.BlockPos(x, y + k, z);
                    if (shell && !door) place(level, pos, wall);
                    else if (!shell) place(level, pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
        var chestPos = new net.minecraft.core.BlockPos(cx + 6, y, cz + 2);
        place(level, chestPos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        place(level, new net.minecraft.core.BlockPos(cx + 6, y + 3, cz), net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
        if (level.getBlockEntity(chestPos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
            var reg = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
            sword.enchant(reg.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 3);
            var helmet = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET);
            helmet.enchant(reg.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.BINDING_CURSE), 1);
            chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
            chest.setItem(4, sword);
            chest.setItem(8, helmet);
            chest.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 12));
            chest.setItem(20, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_INGOT, 7));
        }
        for (int i = 0; i < 2; i++) {
            var z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            if (z != null) {
                z.moveTo(cx + 5.5, y, cz - 2 + i * 2 + 0.5, 0, 0);
                z.setPersistenceRequired();
                level.addFreshEntity(z);
            }
        }
        List<CivilianBody> vs = new ArrayList<>();
        for (int i = 0; i < 3; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, cx - 8, cz - 2 + i * 2), 4, false));
        var t = new dev.aetherfall.lwe.combat.raid.DungeonRaid.Target("encenacao/masmorra", v.id(), level.dimension(),
                net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(new net.minecraft.core.BlockPos(cx, y, cz - 4),
                        new net.minecraft.core.BlockPos(cx + 8, y + 4, cz + 4)), List.of(), List.of(new net.minecraft.core.BlockPos(cx, y, cz)));
        dev.aetherfall.lwe.combat.raid.DungeonRaid.request(level, t, dev.aetherfall.lwe.sim.combat.RaidRules.Mode.ADVENTURE, true);
        return List.of(new Side(v, vs));
    }

    /**
     * Vila de aventureiros onde o comando foi chamado (nível Cidade, 4 guardas veteranos, tochas no estoque), que manda o
     * grupo à masmorra mais perto (Dungeon Crawl ou outra da configuração), como a vila faria sozinha.
     */
    public static List<Side> adventure(ServerLevel level, Vec3 at) {
        Settlement v = camp(level, GUILD, at, "Vila dos Aventureiros", SettlementTier.TOWN);
        v.stockpile().setSlots(Math.max(8, v.stockpile().slots()));
        v.stockpile().add(Key.of("minecraft", "torch"), 16);
        v.stockpile().add(Key.of("minecraft", "cobblestone"), 64);
        List<CivilianBody> vs = new ArrayList<>();
        for (int i = 0; i < 4; i++) vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, at.x + (i - 1.5) * 2, at.z + 2), 12, false));
        // Quem manda sair é o comando "/lwe combat adventure [explore|seal]" (ou a vila, no tempo dela).
        return List.of(new Side(v, vs));
    }

    private static final List<java.util.UUID> sieged = new ArrayList<>();

    private static void place(ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        level.setBlockAndUpdate(pos, state);
        placed.add(pos);
    }

    private static final List<CivilianBody> lastChampion = new ArrayList<>();

    /** O que cada um da cena do Campeão tem na mão (para o comando mostrar). */
    public static List<String> lastChampionWeapons() {
        List<String> out = new ArrayList<>();
        for (CivilianBody b : lastChampion)
            out.add(b.getName().getString() + ": " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(b.getMainHandItem().getItem()));
        return out;
    }

    /**
     * Batalha grande (pedido do dono): de cada lado 10 espadachins com escudo e 5 atiradores (Villager com arco,
     * Pillager com besta). Começam a 24 blocos, em duas filas de espadas e os atiradores atrás.
     */
    public static List<Side> battle(ServerLevel level, Vec3 center) {
        return battle(level, center, false);
    }

    /**
     * A mesma batalha, com os exércitos a 50 blocos (eles se enxergam até 70 em campo aberto). Com {@code mages}, um
     * mago de cada lado: o Villager é golemante (desperta o Golem da Natureza do Aether Golems) e o Pillager lança o
     * Zoltraak (raio do Aether Golems). Precisa do Iron's Spells e do Aether Golems; sem eles, os magos usam o que têm.
     */
    public static List<Side> battle(ServerLevel level, Vec3 center, boolean mages) {
        return battle(level, center, mages, dev.aetherfall.lwe.sim.combat.Posture.MEET);
    }

    /**
     * A batalha com postura: {@code villagers} é o que os Villagers fazem; os Pillagers fazem o contrário. DEFEND: a vila
     * segura a posição e os Pillagers vêm (cerco); ATTACK: os Villagers vão ao posto Pillager; MEET: encontro, os dois
     * avançam.
     */
    public static List<Side> battle(ServerLevel level, Vec3 center, boolean mages, dev.aetherfall.lwe.sim.combat.Posture villagers) {
        var pillagers = switch (villagers) {
            case DEFEND -> dev.aetherfall.lwe.sim.combat.Posture.ATTACK;
            case ATTACK -> dev.aetherfall.lwe.sim.combat.Posture.DEFEND;
            case MEET -> dev.aetherfall.lwe.sim.combat.Posture.MEET;
        };
        sweep(level, center);
        lastCenter = center;
        lastLevel = level;
        long now = level.getGameTime();
        war(GUILD, LEGION, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Vila da Encenação", SettlementTier.VILLAGE);
        Settlement p = camp(level, LEGION, center.add(40, 0, 0), "Posto da Encenação", SettlementTier.VILLAGE);
        List<CivilianBody> vs = new ArrayList<>(), ps = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            int dir = side == 0 ? -1 : 1;
            Settlement home = side == 0 ? v : p;
            Key species = Key.lwe(side == 0 ? "villager" : "illager");
            String sword = side == 0 ? "guard" : "soldier", shooter = side == 0 ? "guard" : "scout";
            List<CivilianBody> out = side == 0 ? vs : ps;
            for (int i = 0; i < 10; i++) {
                double x = center.x + dir * (25 + (i / 5) * 2), z = center.z + (i % 5 - 2) * 2;
                // O primeiro tem mais experiência: é o líder (patente maior), sem passar de Soldado (arma de uma mão).
                out.add(fighter(level, home, species, sword, ground(level, x, z), i == 0 ? 5 : 0, false));
            }
            // Atiradores num pequeno morro atrás das espadas: atiram de cima, por cima da parede.
            hill(level, center.x + dir * 31, center.z, dir);
            for (int i = 0; i < 5; i++)
                out.add(fighter(level, home, species, shooter, ground(level, center.x + dir * 31.5, center.z + (i - 2) * 2.5), 0, true));
            if (mages) out.add(mage(level, home, side == 0, ground(level, center.x + dir * 28.5, center.z + 6)));
            for (CivilianBody c : out) order(c, side == 0 ? villagers : pillagers);
        }
        hold(level, vs, ps, 60);
        return List.of(new Side(v, vs), new Side(p, ps));
    }

    /**
     * Ataque Goblin: 8 Goblins em bando e 2 Ogros contra 6 guardas Villager de escudo e 2 arqueiros num morro. Os
     * Goblins e Ogros não fazem formação (enxame e investida); os Villagers fazem.
     */
    public static List<Side> goblinRaid(ServerLevel level, Vec3 center) {
        sweep(level, center);
        lastCenter = center;
        lastLevel = level;
        long now = level.getGameTime();
        war(GUILD, CLAN, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Vila da Encenação", SettlementTier.VILLAGE);
        Settlement g = camp(level, CLAN, center.add(40, 0, 0), "Toca da Encenação", SettlementTier.VILLAGE);
        List<CivilianBody> vs = new ArrayList<>(), gs = new ArrayList<>();
        for (int i = 0; i < 6; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, center.x - 10 - (i / 3) * 2, center.z + (i % 3 - 1) * 2.5),
                    i == 0 ? 5 : 0, false));
        hill(level, center.x - 17, center.z, -1);
        for (int i = 0; i < 2; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, center.x - 17.5, center.z + (i - 0.5) * 3), 0, true));
        for (int i = 0; i < 8; i++)
            gs.add(fighter(level, g, Key.lwe("goblin"), "warrior", ground(level, center.x + 10 + (i % 4), center.z + (i / 4 - 0.5) * 3 + (i % 2)), 0));
        gs.add(fighter(level, g, Key.lwe("ogre"), "warrior", ground(level, center.x + 15, center.z - 3), 4));
        gs.add(fighter(level, g, Key.lwe("ogre"), "warrior", ground(level, center.x + 15, center.z + 3), 4));
        hold(level, vs, gs, 60);
        return List.of(new Side(v, vs), new Side(g, gs));
    }

    /**
     * Mago da encenação, grau Mago (arcana 50). Villager: golemante, com 2 Sementes Ancestrais no estoque da vila.
     * Pillager (evocador): sabe o Zoltraak.
     */
    static CivilianBody mage(ServerLevel level, Settlement home, boolean golemancer, Vec3 at) {
        Key species = Key.lwe(golemancer ? "villager" : "illager");
        CivilianBody b = fighter(level, home, species, golemancer ? "mage" : "evoker", at, 0);
        b.persona().ifPresent(p -> {
            p.grimoire().addArcana(50);
            // Totem da Imortalidade: o golemante desperta o golem de pedra (pedido do dono para a batalha).
            if (golemancer) {
                int took = home.stockpile().add(Key.of("minecraft", "totem_of_undying"), 1);
                // E uma bola de fogo simples para depois do golem (pedido do dono).
                p.grimoire().learn("irons_spellbooks:firebolt");
                dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: encenação: {} com {} totem no estoque de {}", p.name(), took, home.name());
            }
            if (!golemancer) p.grimoire().learn("aethergolems:zoltraak");
        });
        b.equipNow();
        return b;
    }

    /** Blocos postos pela encenação (o {@link #clear} tira). */
    private static final List<net.minecraft.core.BlockPos> placed = new ArrayList<>();

    /**
     * Morro pequeno de grama: topo de 3x13 a 2 blocos de altura, com um degrau de 1 bloco em volta (dá para subir
     * e descer andando). {@code dir} é o lado do exército (-1 oeste, +1 leste).
     */
    static void hill(ServerLevel level, double cx, double cz, int dir) {
        int x0 = (int) Math.floor(cx), z0 = (int) Math.floor(cz);
        int y = (int) ground(level, cx, cz).y;
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -8; dz <= 8; dz++) {
                boolean top = Math.abs(dx) <= 1 && Math.abs(dz) <= 6;
                boolean step = Math.abs(dx) <= 2 && Math.abs(dz) <= 7;
                int h = top ? 2 : step ? 1 : 0;
                for (int k = 0; k < h; k++) {
                    var pos = new net.minecraft.core.BlockPos(x0 + dx, y + k, z0 + dz);
                    if (!level.getBlockState(pos).isAir()) continue;
                    level.setBlockAndUpdate(pos, k == h - 1 ? net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState()
                            : net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
                    placed.add(pos);
                }
            }
    }

    private static List<CivilianBody> holdA = List.of(), holdB = List.of();
    private static long startAt = -1;

    /**
     * Antes de começar: todos parados no lugar, virados para o inimigo, por {@code ticks}. Depois a batalha começa
     * (ver {@link #tick}). Assim ninguém sai correndo enquanto o outro lado ainda está aparecendo.
     */
    static void hold(ServerLevel level, List<CivilianBody> a, List<CivilianBody> b, int ticks) {
        holdA = a;
        holdB = b;
        startAt = level.getGameTime() + ticks;
        for (var side : List.of(a, b)) {
            float yaw = side == a ? -90f : 90f; // oeste olha para o leste (+X), leste para o oeste
            for (CivilianBody c : side) {
                c.setNoAi(true);
                c.setYRot(yaw);
                c.setYHeadRot(yaw);
                c.setYBodyRot(yaw);
            }
        }
    }

    /** A cada tick do mundo: chegou a hora, a batalha começa. */
    public static void tick(ServerLevel level) {
        if (startAt < 0 || level.getGameTime() < startAt) return;
        startAt = -1;
        for (CivilianBody c : holdA) c.setNoAi(false);
        for (CivilianBody c : holdB) c.setNoAi(false);
        engageAll(holdA, holdB);
        holdA = holdB = List.of();
    }

    static void engageAll(List<CivilianBody> a, List<CivilianBody> b) {
        for (CivilianBody x : a) b.stream().min(java.util.Comparator.comparingDouble(x::distanceToSqr)).ifPresent(x::engage);
        for (CivilianBody x : b) a.stream().min(java.util.Comparator.comparingDouble(x::distanceToSqr)).ifPresent(x::engage);
    }

    /** Há encenação em curso (para o registro mostrar cada magia lançada). */
    public static boolean active() {
        return !people.isEmpty();
    }

    /**
     * Arsenal (pedido do dono: conferir "todas as armas do Simply Swords e todas as magias do Iron's"): 6 Villagers de
     * uma capital e 6 Pillagers de uma cidade, cada um com a arma que a patente e a vila dão (com o Simply Swords, as
     * dele; as únicas vão para a elite), e 2 magos de cada lado que sabem todas as magias que fazem sentido para NPC.
     * As duas vilas recebem bibliotecas "no papel" (prontas, sem prédio) para o teto de magia não barrar as raras.
     * Encontro a 28 blocos; o registro mostra a arma de cada um e cada magia lançada.
     */
    public static List<Side> arsenal(ServerLevel level, Vec3 center) {
        sweep(level, center);
        lastCenter = center;
        lastLevel = level;
        long now = level.getGameTime();
        war(GUILD, LEGION, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Capital da Encenação", SettlementTier.CAPITAL);
        Settlement p = camp(level, LEGION, center.add(40, 0, 0), "Cidade da Encenação", SettlementTier.TOWN);
        libraries(v, 4);
        libraries(p, 4);
        List<CivilianBody> vs = new ArrayList<>(), ps = new ArrayList<>();
        String[] vjobs = {"champion", "guard", "guard", "guard", "guard", "guard"};
        int[] vet = {20, 14, 10, 6, 3, 0};
        for (int i = 0; i < 6; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), vjobs[i], ground(level, center.x - 14 - (i / 3) * 2, center.z + (i % 3 - 1) * 2.5), vet[i], i == 0 ? null : false));
        for (int i = 0; i < 6; i++)
            ps.add(fighter(level, p, Key.lwe("illager"), "soldier", ground(level, center.x + 14 + (i / 3) * 2, center.z + (i % 3 - 1) * 2.5), vet[i], false));
        for (int i = 0; i < 2; i++) {
            vs.add(scholar(level, v, true, ground(level, center.x - 22, center.z + (i == 0 ? -6 : 6))));
            ps.add(scholar(level, p, false, ground(level, center.x + 22, center.z + (i == 0 ? -6 : 6))));
        }
        for (CivilianBody c : vs) order(c, dev.aetherfall.lwe.sim.combat.Posture.MEET);
        for (CivilianBody c : ps) order(c, dev.aetherfall.lwe.sim.combat.Posture.MEET);
        for (CivilianBody c : vs) logArms(c);
        for (CivilianBody c : ps) logArms(c);
        hold(level, vs, ps, 60);
        return List.of(new Side(v, vs), new Side(p, ps));
    }

    /** Bibliotecas prontas "no papel" (sem prédio no mundo): só para o teto de magia da encenação. */
    static void libraries(Settlement s, int n) {
        var plan = sim().blueprints().plans().stream()
                .filter(pl -> pl.def().function() == dev.aetherfall.lwe.sim.build.BuildingFunction.LIBRARY).findFirst().orElse(null);
        if (plan == null) {
            dev.aetherfall.lwe.LivingWorld.LOG.warn("Living World: encenação: nenhuma planta de biblioteca; magias raras ficam travadas");
            return;
        }
        int x = (int) s.center().x(), y = (int) s.center().y(), z = (int) s.center().z();
        for (int i = 0; i < n; i++)
            s.buildings().add(new dev.aetherfall.lwe.sim.build.Building(UUID.randomUUID(), plan.id(), x + i * 20, y, z, 0, 4, 4, 1, 1,
                    Map.of(), Map.of(), dev.aetherfall.lwe.sim.build.Building.Stage.DONE, 0, 1, ""));
    }

    /** Mago que sabe todas as magias que fazem sentido para NPC (Arquimago). */
    static CivilianBody scholar(ServerLevel level, Settlement home, boolean villager, Vec3 at) {
        CivilianBody b = fighter(level, home, Key.lwe(villager ? "villager" : "illager"), villager ? "mage" : "evoker", at, 0);
        b.persona().ifPresent(p -> {
            p.grimoire().addArcana(250);
            int n = 0;
            for (var spell : sim().magic().catalog())
                if (dev.aetherfall.lwe.sim.combat.SpellUse.of(spell.id()).kind() != dev.aetherfall.lwe.sim.combat.SpellUse.Kind.NEVER
                        && p.grimoire().learn(spell.id())) n++;
            dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: encenação: {} sabe {} magias ({} lança agora)", p.name(), n,
                    sim().magic().usable(p).size());
        });
        b.equipNow();
        return b;
    }

    static void logArms(CivilianBody c) {
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: encenação: {} com {} / {}", c.getName().getString(),
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(c.getMainHandItem().getItem()),
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(c.getOffhandItem().getItem()));
    }

    /** Postura mandada na encenação, pela pessoa (o corpo pode ser trocado; a ordem fica). */
    private static final Map<java.util.UUID, dev.aetherfall.lwe.sim.combat.Posture> ORDERS = new HashMap<>();

    public static void order(CivilianBody c, dev.aetherfall.lwe.sim.combat.Posture posture) {
        c.combat.postureOrder = posture;
        c.persona().ifPresent(p -> ORDERS.put(p.id(), posture));
    }

    /** A postura mandada para este lutador, se houver. */
    @org.jetbrains.annotations.Nullable
    public static dev.aetherfall.lwe.sim.combat.Posture orderOf(CivilianBody c) {
        if (c.combat.postureOrder != null) return c.combat.postureOrder;
        return ORDERS.isEmpty() ? null : c.persona().map(p -> ORDERS.get(p.id())).orElse(null);
    }

    /** Apaga tudo o que foi encenado e devolve a diplomacia. */
    public static int clear(long now) {
        lastChampion.clear();
        for (java.util.UUID id : sieged) dev.aetherfall.lwe.combat.site.DefenseSites.unregister(id);
        sieged.clear();
        int n = people.size();
        for (Persona p : people) {
            bodies().unpin(p.id());
            bodies().body(p.id()).ifPresent(net.minecraft.world.entity.Entity::discard);
            if (p.alive()) sim().killPersona(p, now);
            sim().personas().remove(p.id());
        }
        people.clear();
        ORDERS.clear();
        named = 0;
        startAt = -1;
        holdA = holdB = List.of();
        LweServer.get().map(l -> l.server().overworld()).ifPresent(level -> {
            for (var pos : placed) level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        });
        placed.clear();
        if (lastLevel != null && lastCenter != null) sweep(lastLevel, lastCenter);
        for (Settlement s : camps) sim().abandonSettlement(s);
        camps.clear();
        // Sobras de uma encenação de antes de o servidor reiniciar (a lista acima some ao reiniciar; o save não).
        for (Settlement s : List.copyOf(sim().communities().settlements())) {
            if (!s.name().endsWith("da Encenação")) continue;
            for (java.util.UUID id : List.copyOf(s.residents())) {
                sim().personas().get(id).ifPresent(p -> {
                    bodies().unpin(id);
                    bodies().body(id).ifPresent(b -> ((net.minecraft.world.entity.Entity) b).discard());
                    if (p.alive()) sim().killPersona(p, now);
                    sim().personas().remove(id);
                });
                n++;
            }
            sim().abandonSettlement(s);
        }
        for (var e : saved.entrySet()) {
            Key[] pair = savedPairs.get(e.getKey());
            sim().diplomacy().set(pair[0], pair[1], e.getValue().status(), e.getValue().score(), now);
        }
        saved.clear();
        savedPairs.clear();
        return n;
    }
}
