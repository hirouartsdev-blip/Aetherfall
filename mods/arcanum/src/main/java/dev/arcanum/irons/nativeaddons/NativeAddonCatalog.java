package dev.arcanum.irons.nativeaddons;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Only controls proven to reach an installed native server effect belong here. */
public final class NativeAddonCatalog {
    public record Control(String key, String label, String help, String unit,
                          double min, double max, double step, double defaultValue) {}

    private static final Map<String, List<Control>> CONTROLS = Map.ofEntries(
            Map.entry("ironsable:maelstrom", List.of(
                    new Control("pull_range", "Alcance da atração", "Multiplica a distância do cone que alcança criaturas e estruturas; 1× mantém o alcance nativo do nível.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("entity_pull", "Atração de criaturas", "Multiplica o impulso que puxa criaturas; preserva a redução de força pela distância.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("ship_pull", "Atração de estruturas", "Multiplica o impulso aplicado às estruturas, mantendo a compensação nativa de massa.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("ironsable:tempests_grasp", List.of(
                    new Control("grab_range", "Alcance da captura", "Multiplica a distância para mirar uma criatura ou estrutura durante a canalização.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("pull_strength", "Força de atração", "Multiplica a atração da presa e das criaturas próximas; a compensação de massa continua nativa.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("ironsable:downburst", List.of(
                    new Control("target_range", "Alcance para posicionar", "Multiplica a distância até o centro escolhido para a coluna de impacto.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("field_radius", "Raio da coluna", "Multiplica o raio horizontal que seleciona as estruturas atingidas e desenha a marcação.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("column_height", "Altura da coluna", "Multiplica a altura vertical usada para alcançar estruturas dentro da coluna.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("slam_strength", "Força do impacto", "Multiplica o impulso para baixo nas estruturas selecionadas; a massa é calculada pelo addon.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("ironsable:gyroscopic_spin", List.of(
                    new Control("target_range", "Alcance da estrutura", "Multiplica a distância máxima de mira durante a canalização do giro.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("spin_acceleration", "Aceleração do giro", "Multiplica o torque que acelera o giro, preservando a direção da mira e a inércia nativa.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("max_spin_speed", "Velocidade máxima de giro", "Multiplica o limite de voltas por segundo que o addon permite à estrutura.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("ironsable:stasis_lock", List.of(
                    new Control("target_range", "Alcance da estrutura", "Multiplica a distância de mira da estrutura que será imobilizada.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("linear_drag", "Freio do movimento", "Multiplica a fração da velocidade linear removida a cada pulso. Em 2× remove 100%, sem inverter o movimento.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("angular_drag", "Freio do giro", "Multiplica a fração da velocidade angular removida a cada pulso; 1× mantém o freio original.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("ironsable:kinetic_barrier", List.of(
                    new Control("field_radius", "Raio mínimo da barreira", "Amplia o raio mínimo do campo. A barreira sempre mantém o tamanho necessário para envolver a estrutura.", "× do original", 1.0, 2.0, 0.1, 1.0),
                    new Control("repulsion_strength", "Força de repulsão", "Multiplica o impulso que afasta outras estruturas, mantendo a compensação nativa de massa.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("ironsable:elastic_tether", List.of(
                    new Control("target_range", "Alcance dos pontos", "Multiplica a distância para selecionar cada ponto do vínculo entre estruturas ou terreno.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("bond_duration", "Duração do vínculo", "Multiplica os 8 segundos do vínculo concluído. A duração é gravada no vínculo ao conectar o segundo ponto.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("ironsable:puppet_chains", List.of(
                    new Control("hold_duration", "Duração máxima da captura", "Multiplica o limite de captura do nível. A duração é fixada quando a corrente nasce e a canalização acompanha esse limite.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("wind_spellbooks:wind_jump", List.of(
                    new Control("jump_strength", "Força do salto", "Multiplica o impulso de lançamento, incluindo a componente vertical. Não altera o tempo de queda lenta.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("slow_fall_duration", "Duração da queda lenta", "Multiplica a duração do efeito de queda lenta aplicado no lançamento; 1× mantém 100 ticks por nível.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("wind_spellbooks:tornado", List.of(
                    new Control("tornado_radius", "Raio do tornado", "Multiplica o raio nativo de atração do tornado. Mantém a física e a aparência já usadas pelo addon.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("tornado_damage", "Dano do tornado", "Multiplica o dano nativo de cada acerto do tornado; não altera a frequência dos acertos.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("tornado_duration", "Duração do tornado", "Multiplica o tempo de existência do tornado nativo, fixado no lançamento.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("wind_spellbooks:iron_slash", List.of(
                    new Control("dash_distance", "Distância da investida", "Multiplica a distância de mira usada pela investida e pelo corte. A verificação nativa de obstáculos continua ativa.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("damage", "Dano do corte", "Multiplica o dano enviado à entidade do corte, incluindo as condições elementais do addon.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("wind_spellbooks:aeropic", List.of(
                    new Control("damage", "Dano da acrobacia", "Multiplica o dano que a acrobacia grava no efeito nativo; o addon arredonda esse dano para inteiro.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("dash_strength", "Força da investida", "Multiplica o impulso direcional da acrobacia. Mantém o pequeno impulso vertical nativo e a mistura com o movimento atual.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("wind_spellbooks:almighty_push", List.of(
                    new Control("field_radius", "Raio do campo", "Multiplica o raio do campo que afasta criaturas próximas.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("push_strength", "Força do empurrão", "Multiplica a força de empurrão guardada no campo; a física do addon continua a aplicar o impulso.", "× do original", 0.5, 2.0, 0.1, 1.0),
                    new Control("field_duration", "Duração do campo", "Multiplica o tempo de existência do campo, fixado ao conjurar.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("wind_spellbooks:wind_blade", List.of(
                    new Control("damage", "Dano da lâmina", "Multiplica o dano gravado no projétil da lâmina de vento.", "× do original", 0.5, 2.0, 0.1, 1.0))),
            Map.entry("wind_spellbooks:tailwind", List.of(
                    new Control("effect_duration", "Duração do efeito", "Multiplica a duração do efeito nativo de vento de cauda; mantém os bônus correspondentes ao nível original.", "× do original", 0.5, 2.0, 0.1, 1.0))));

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("ironsable:maelstrom", "Maelstrom"),
            Map.entry("ironsable:tempests_grasp", "Garra da Tempestade"),
            Map.entry("ironsable:downburst", "Rajada Descendente"),
            Map.entry("ironsable:gyroscopic_spin", "Giro Giroscópico"),
            Map.entry("ironsable:stasis_lock", "Trava de Estase"),
            Map.entry("ironsable:kinetic_barrier", "Barreira Cinética"),
            Map.entry("ironsable:elastic_tether", "Vínculo Elástico"),
            Map.entry("ironsable:puppet_chains", "Correntes de Marionete"),
            Map.entry("wind_spellbooks:wind_jump", "Salto do Vento"),
            Map.entry("wind_spellbooks:tornado", "Tornado"),
            Map.entry("wind_spellbooks:iron_slash", "Corte de Ferro"),
            Map.entry("wind_spellbooks:aeropic", "Aeropic"),
            Map.entry("wind_spellbooks:almighty_push", "Empurrão Todo Poderoso"),
            Map.entry("wind_spellbooks:wind_blade", "Lâmina do Vento"),
            Map.entry("wind_spellbooks:tailwind", "Vento de Cauda"));

    private NativeAddonCatalog() {}

    public static List<Control> controls(String spellId) {
        return CONTROLS.getOrDefault(spellId, List.of());
    }

    public static Set<String> spellIds() { return CONTROLS.keySet(); }

    public static String name(String spellId) { return NAMES.getOrDefault(spellId, spellId); }
}
