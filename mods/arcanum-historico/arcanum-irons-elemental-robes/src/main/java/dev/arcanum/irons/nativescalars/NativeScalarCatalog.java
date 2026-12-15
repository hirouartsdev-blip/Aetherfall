package dev.arcanum.irons.nativescalars;

import java.util.*;

/** Only actual verified server controls; native defaults remain 1×. */
public final class NativeScalarCatalog {
    public record Control(String key, String label, String help, double min, double max, double step, double defaultValue, String unit, String nativeUnit, double costExponent) {}
    private static final Map<String, List<Control>> CONTROLS = create();
    private static Map<String, List<Control>> create() {
        var result = new LinkedHashMap<String, List<Control>>();
        result.put("irons_spellbooks:abyssal_shroud", List.of(
                new Control("effect_duration", "Duração do manto", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:acid_orb", List.of(
                new Control("effect_radius", "Raio do ácido", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("effect_duration", "Duração da fragilidade", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("effect_intensity", "Intensidade da fragilidade", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0)));
        result.put("irons_spellbooks:acupuncture", List.of(
                new Control("needle_count", "Quantidade de agulhas", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "agulhas", 1.0),
                new Control("damage", "Dano de cada agulha", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:angel_wing", List.of(
                new Control("flight_duration", "Duração do voo", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:arcane_shackle", List.of(
                new Control("chain_health", "Resistência da corrente", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0),
                new Control("chain_duration", "Duração da prisão", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("leash_radius", "Distância permitida ao preso", "Multiplica a distância máxima em blocos que o alvo acorrentado pode percorrer em torno da âncora.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:arrow_volley", List.of(
                new Control("row_count", "Quantidade de fileiras", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "fileiras", 1.0),
                new Control("damage", "Dano de cada flecha", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("arrows_per_row", "Flechas por fileira", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "flechas", 1.0)));
        result.put("irons_spellbooks:ascension", List.of(
                new Control("damage", "Dano da ascensão", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:ball_lightning", List.of(
                new Control("damage", "Dano da esfera", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:black_hole", List.of(
                new Control("field_radius", "Raio do buraco negro", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("damage", "Dano do buraco negro", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:blaze_storm", List.of(
                new Control("damage", "Dano de cada projétil", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:blessing_of_life", List.of(
                new Control("healing", "Cura concedida", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0),
                new Control("target_range", "Alcance do alvo", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:blight", List.of(
                new Control("effect_duration", "Duração da praga", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("effect_intensity", "Intensidade da praga", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0)));
        result.put("irons_spellbooks:blizzard", List.of(
                new Control("field_radius", "Raio da nevasca", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("field_duration", "Duração da nevasca", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:blood_needles", List.of(
                new Control("needle_count", "Quantidade de agulhas", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "agulhas", 1.0),
                new Control("damage", "Dano de cada agulha", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:blood_slash", List.of(
                new Control("damage", "Dano do corte", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de dano", 1.0)));
        result.put("irons_spellbooks:blood_step", List.of(
                new Control("teleport_distance", "Distância do teletransporte", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:burning_dash", List.of(
                new Control("damage", "Dano da investida", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:chain_creeper", List.of(
                new Control("head_count", "Quantidade de cabeças", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "cabeças", 1.0),
                new Control("damage", "Dano de cada cabeça", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:chain_lightning", List.of(
                new Control("damage", "Dano de cada raio", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("connection_count", "Máximo de alvos conectados", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "conexões", 1.0),
                new Control("connection_range", "Distância para ligar o próximo alvo", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:charge", List.of(
                new Control("effect_duration", "Duração da carga", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:cleanse", List.of(
                new Control("cleanse_radius", "Raio da purificação", "Multiplica a metade da largura, da altura e da profundidade do volume real de purificação em blocos.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0)));
        result.put("irons_spellbooks:cloud_of_regeneration", List.of(
                new Control("healing", "Cura por pulso", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0)));
        result.put("irons_spellbooks:cone_of_cold", List.of(
                new Control("damage", "Dano do cone de frio", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:counterspell", List.of(
                new Control("target_range", "Alcance da anulação", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:devour", List.of(
                new Control("damage", "Dano da mordida", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("health_bonus", "Bônus de vida ao abater", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:divine_smite", List.of(
                new Control("damage", "Dano do golpe", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:dragon_breath", List.of(
                new Control("damage", "Dano do sopro", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:earthquake", List.of(
                new Control("effect_radius", "Raio do terremoto", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("damage", "Dano do terremoto", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("slowness_intensity", "Intensidade da lentidão", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0)));
        result.put("irons_spellbooks:echoing_strikes", List.of(
                new Control("echo_count", "Quantidade de golpes extras", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "golpes", 1.0),
                new Control("effect_duration", "Duração dos ecos", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:eldritch_blast", List.of(
                new Control("beam_range", "Alcance do raio", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("damage", "Dano do raio", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("cast_count", "Quantidade de disparos", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "disparos", 1.0)));
        result.put("irons_spellbooks:electrocute", List.of(
                new Control("damage", "Dano da eletricidade", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:evasion", List.of(
                new Control("effect_duration", "Duração da evasão", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:fang_strike", List.of(
                new Control("fang_count", "Quantidade de presas", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "presas", 1.0),
                new Control("damage", "Dano das presas", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:fang_swirl", List.of(
                new Control("placement_range", "Alcance para posicionar", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("field_radius", "Raio do redemoinho", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("field_duration", "Duração do redemoinho", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("damage", "Dano das presas", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:fang_ward", List.of(
                new Control("ring_count", "Quantidade de anéis", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "anéis", 1.0),
                new Control("damage", "Dano das presas", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:fire_arrow", List.of(
                new Control("damage", "Dano da flecha", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("explosion_radius", "Raio da explosão", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0)));
        result.put("irons_spellbooks:fire_breath", List.of(
                new Control("damage", "Dano do sopro", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:firebolt", List.of(
                new Control("damage", "Dano da seta", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:firecracker", List.of(
                new Control("travel_range", "Alcance do estalinho", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("damage", "Dano do estalinho", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:firefly_swarm", List.of(
                new Control("damage", "Dano do enxame", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:flaming_barrage", List.of(
                new Control("cast_count", "Quantidade de disparos", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "disparos", 1.0),
                new Control("damage", "Dano de cada projétil", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:flaming_strike", List.of(
                new Control("damage", "Dano do golpe", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:fortify", List.of(
                new Control("effect_duration", "Duração da fortificação", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:frost_step", List.of(
                new Control("teleport_distance", "Distância do passo", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("damage", "Dano na chegada", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:frostbite", List.of(
                new Control("effect_duration", "Duração dos golpes gelados", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:frostwave", List.of(
                new Control("effect_radius", "Raio da onda de gelo", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("effect_duration", "Duração do resfriamento", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:gluttony", List.of(
                new Control("effect_duration", "Duração da gula", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:gravity_fissure", List.of(
                new Control("field_radius", "Raio da fissura", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("field_duration", "Duração da fissura", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:greater_heal", List.of(
                new Control("healing", "Fração de cura total", "Multiplica a cura calculada a partir da vida máxima; 1× mantém a cura total nativa.", 0.5, 1.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0)));
        result.put("irons_spellbooks:guiding_bolt", List.of(
                new Control("damage", "Dano da seta", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:gust", List.of(
                new Control("travel_range", "Alcance da rajada", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("push_strength", "Força de empurrão", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "intensidade", 1.0)));
        result.put("irons_spellbooks:haste", List.of(
                new Control("effect_duration", "Duração da pressa", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("effect_intensity", "Intensidade da pressa", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0)));
        result.put("irons_spellbooks:heal", List.of(
                new Control("healing", "Cura pessoal", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0)));
        result.put("irons_spellbooks:healing_circle", List.of(
                new Control("healing", "Cura por pulso", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0),
                new Control("healing_radius", "Raio do círculo", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("field_duration", "Duração do círculo", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:heartstop", List.of(
                new Control("effect_duration", "Duração da parada cardíaca", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:heat_surge", List.of(
                new Control("effect_radius", "Raio da onda de calor", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("effect_duration", "Duração da fragilidade", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("effect_intensity", "Intensidade da fragilidade", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0)));
        result.put("irons_spellbooks:ice_block", List.of(
                new Control("damage", "Dano do bloco", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:ice_spikes", List.of(
                new Control("spike_count", "Quantidade de espinhos", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "espinhos", 1.0),
                new Control("damage", "Dano do espinho final", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:ice_tomb", List.of(
                new Control("tomb_duration", "Duração da tumba", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("healing", "Vida recuperada na tumba", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0)));
        result.put("irons_spellbooks:icicle", List.of(
                new Control("damage", "Dano da estalactite", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:invisibility", List.of(
                new Control("effect_duration", "Duração da invisibilidade", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:lightning_bolt", List.of(
                new Control("damage", "Dano do relâmpago", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de dano", 1.0)));
        result.put("irons_spellbooks:lightning_lance", List.of(
                new Control("damage", "Dano da lança", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de dano", 1.0)));
        result.put("irons_spellbooks:lob_creeper", List.of(
                new Control("damage", "Dano da explosão", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:magic_arrow", List.of(
                new Control("damage", "Dano da flecha", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de dano", 1.0)));
        result.put("irons_spellbooks:magic_missile", List.of(
                new Control("damage", "Dano do míssil", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:magma_bomb", List.of(
                new Control("damage", "Dano do impacto", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("field_radius", "Raio da área de magma", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("field_damage", "Dano da área de magma", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:oakskin", List.of(
                new Control("effect_intensity", "Resistência da casca", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0),
                new Control("effect_duration", "Duração da casca", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:planar_sight", List.of(
                new Control("effect_duration", "Duração da visão planar", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:pocket_dimension", List.of(
                new Control("cast_time", "Tempo de conjuração", "Multiplica o tempo de conjuração nativo; valores menores conjuram mais rápido.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", -1.0),
                new Control("cooldown", "Recarga", "Multiplica o intervalo nativo antes de poder usar esta magia novamente.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", -1.0)));
        result.put("irons_spellbooks:poison_arrow", List.of(
                new Control("arrow_damage", "Dano do impacto da flecha", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("poison_damage", "Dano da área venenosa", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:poison_breath", List.of(
                new Control("damage", "Dano do sopro", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:poison_splash", List.of(
                new Control("damage", "Dano do salpico", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("poison_duration", "Duração do veneno", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:raise_dead", List.of(
                new Control("summon_count", "Quantidade de mortos-vivos", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "criaturas", 1.0)));
        result.put("irons_spellbooks:raise_hell", List.of(
                new Control("pillar_count", "Quantidade de conjurações", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "conjurações", 1.0),
                new Control("pillar_radius", "Raio do pilar", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("damage", "Dano do pilar", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:ray_of_frost", List.of(
                new Control("beam_range", "Alcance do raio", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("damage", "Dano do raio", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("freeze_duration", "Tempo de congelamento aplicado", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:ray_of_siphoning", List.of(
                new Control("beam_range", "Alcance do raio", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("pulse_damage", "Dano de cada pulso", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:recall", List.of(
                new Control("cast_time", "Tempo de conjuração", "Multiplica o tempo de conjuração nativo; valores menores conjuram mais rápido.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", -1.0),
                new Control("cooldown", "Recarga", "Multiplica o intervalo nativo antes de poder usar esta magia novamente.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", -1.0)));
        result.put("irons_spellbooks:root", List.of(
                new Control("root_duration", "Duração das raízes", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("root_health", "Resistência das raízes", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0)));
        result.put("irons_spellbooks:sacrifice", List.of(
                new Control("damage", "Dano do sacrifício", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("explosion_radius", "Raio do sacrifício", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0)));
        result.put("irons_spellbooks:scapegoat", List.of(
                new Control("placement_range", "Alcance para posicionar o bode", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("summon_health", "Vida do bode", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:scorch", List.of(
                new Control("damage", "Dano do impacto", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("field_radius", "Raio da área incendiada", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0)));
        result.put("irons_spellbooks:sculk_tentacles", List.of(
                new Control("damage", "Dano dos tentáculos", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("ring_count", "Quantidade de anéis", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "anéis", 1.0)));
        result.put("irons_spellbooks:shadow_slash", List.of(
                new Control("damage", "Dano do corte sombrio", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:shield", List.of(
                new Control("shield_health", "Resistência do escudo", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de vida", 1.0)));
        result.put("irons_spellbooks:shockwave", List.of(
                new Control("effect_radius", "Raio da onda de choque", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("damage", "Dano da onda de choque", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:slow", List.of(
                new Control("effect_duration", "Duração da lentidão", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("effect_intensity", "Intensidade da lentidão", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0)));
        result.put("irons_spellbooks:snowball", List.of(
                new Control("effect_radius", "Raio do resfriamento", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0),
                new Control("effect_duration", "Duração do resfriamento", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:sonic_boom", List.of(
                new Control("beam_range", "Alcance da onda sônica", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("damage", "Dano da onda sônica", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:spectral_hammer", List.of(
                new Control("mining_depth", "Profundidade da escavação", "Multiplica a profundidade real da escavação, arredondada para blocos inteiros.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("mining_radius", "Raio da escavação", "Multiplica a extensão lateral real da escavação, arredondada para blocos inteiros.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0)));
        result.put("irons_spellbooks:spider_aspect", List.of(
                new Control("effect_duration", "Duração do aspecto", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75)));
        result.put("irons_spellbooks:starfall", List.of(
                new Control("damage", "Dano de cada estrela", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("target_radius", "Raio da área marcada", "Multiplica o raio real da área em blocos; a área cresce com o quadrado do raio.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 2.0)));
        result.put("irons_spellbooks:stomp", List.of(
                new Control("travel_range", "Alcance do tremor", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5),
                new Control("damage", "Dano do tremor", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:summon_ender_chest", List.of(
                new Control("cast_time", "Tempo de conjuração", "Multiplica o tempo de conjuração nativo; valores menores conjuram mais rápido.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", -1.0),
                new Control("cooldown", "Recarga", "Multiplica o intervalo nativo antes de poder usar esta magia novamente.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", -1.0)));
        result.put("irons_spellbooks:summon_horse", List.of(
                new Control("horse_power", "Atributos do cavalo", "Multiplica em conjunto a velocidade, a força do salto e a vida do cavalo, conforme o cálculo nativo.", 0.5, 1.5, 0.1, 1.0, "multiplier", "velocidade, salto e vida", 1.0)));
        result.put("irons_spellbooks:summon_polar_bear", List.of(
                new Control("summon_health", "Vida do urso", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("summon_damage", "Dano do urso", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:summon_swords", List.of(
                new Control("health_bonus", "Bônus de vida das espadas", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0),
                new Control("damage_bonus", "Bônus de dano das espadas", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:summon_vex", List.of(
                new Control("summon_count", "Quantidade de Vex", "Multiplica a quantidade nativa, arredondada para um inteiro; mantém pelo menos uma unidade.", 0.5, 1.5, 0.1, 1.0, "multiplier", "criaturas", 1.0)));
        result.put("irons_spellbooks:sunbeam", List.of(
                new Control("damage", "Dano do raio solar", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:telekinesis", List.of(
                new Control("grab_range", "Alcance para agarrar", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:teleport", List.of(
                new Control("teleport_distance", "Distância do teletransporte", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:throw", List.of(
                new Control("damage", "Dano do item arremessado", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:thunderstorm", List.of(
                new Control("effect_duration", "Duração da tempestade", "Multiplica a duração real gravada no efeito. 1× mantém os ticks originais.", 0.5, 2.0, 0.1, 1.0, "multiplier", "ticks", 0.75),
                new Control("effect_intensity", "Força da tempestade", "Multiplica o nível efetivo do efeito (amplificador nativo + 1), arredondado para um nível inteiro.", 0.5, 1.5, 0.1, 1.0, "multiplier", "nível do efeito", 1.0)));
        result.put("irons_spellbooks:touch_dig", List.of(
                new Control("mining_range", "Alcance de escavação", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:volt_strike", List.of(
                new Control("damage", "Dano da investida voltaica", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:wall_of_fire", List.of(
                new Control("wall_length", "Comprimento da muralha", "Multiplica o comprimento real da parede de fogo em blocos, incluindo seus segmentos de dano.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 1.0),
                new Control("damage", "Dano da muralha", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:wisp", List.of(
                new Control("damage", "Dano do espírito", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos de dano", 1.0),
                new Control("target_range", "Alcance do alvo", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        result.put("irons_spellbooks:wither_skull", List.of(
                new Control("damage", "Dano do crânio", "Multiplica o valor real da magia, preservando nível, atributos e cálculo nativo.", 0.5, 2.0, 0.1, 1.0, "multiplier", "pontos", 1.0)));
        result.put("irons_spellbooks:wololo", List.of(
                new Control("target_range", "Alcance do alvo", "Multiplica a distância real usada para procurar o alvo ou executar o deslocamento.", 0.5, 1.5, 0.1, 1.0, "multiplier", "blocos", 0.5)));
        return Collections.unmodifiableMap(result);
    }
    public static Set<String> ids() { return CONTROLS.keySet(); }
    public static List<Control> controls(String id) { return CONTROLS.getOrDefault(id, List.of()); }
    public static Map<String, Double> defaults(String id) {
        var result = new LinkedHashMap<String, Double>();
        controls(id).forEach(c -> result.put(c.key(), c.defaultValue()));
        return Collections.unmodifiableMap(result);
    }
    public static Map<String, Double> validate(String id, Map<String, Double> values) {
        var controls = controls(id);
        if (controls.isEmpty() || values == null || !values.keySet().equals(defaults(id).keySet())) throw new IllegalArgumentException("Invalid scalar keys: " + id);
        for (var c : controls) {
            Double v = values.get(c.key());
            if (v == null || !Double.isFinite(v) || v < c.min() - 1e-8 || v > c.max() + 1e-8 || Math.abs((v - c.min()) / c.step() - Math.rint((v - c.min()) / c.step())) > 1e-6) throw new IllegalArgumentException("Invalid scalar value: " + c.key());
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }
    public static int quote(String id, int nativeBase, Map<String, Double> values) {
        var validated = validate(id, values);
        double factor = 1;
        for (var c : controls(id)) factor *= Math.pow(validated.get(c.key()), c.costExponent());
        if (nativeBase <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(1, Math.ceil(nativeBase * factor)));
    }
    private NativeScalarCatalog() {}
}
