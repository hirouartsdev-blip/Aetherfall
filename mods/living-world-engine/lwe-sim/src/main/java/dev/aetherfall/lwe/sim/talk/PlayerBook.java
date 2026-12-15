package dev.aetherfall.lwe.sim.talk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O que o mundo sabe de cada jogador fora da memória dos NPCs: como ele quer ser tratado ("senhor",
 * "senhora" ou só o nome) e como é a casa dele (descrita quando ele está perto dela). Vai para o save.
 */
public final class PlayerBook {
    public enum Address {
        SENHOR, SENHORA, NOME;

        public static final Codec<Address> CODEC = Codecs.enumCodec(Address.class);
    }

    public record Profile(Address address, String house, long houseSeen) {
        static final Codec<Profile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Address.CODEC.optionalFieldOf("address", Address.SENHOR).forGetter(Profile::address),
                Codec.STRING.optionalFieldOf("house", "").forGetter(Profile::house),
                Codec.LONG.optionalFieldOf("house_seen", 0L).forGetter(Profile::houseSeen)
        ).apply(i, Profile::new));

        public static final Profile DEFAULT = new Profile(Address.SENHOR, "", 0);
    }

    public static final Codec<PlayerBook> CODEC = Codec.unboundedMap(Codecs.UUID_CODEC, Profile.CODEC)
            .xmap(m -> {
                PlayerBook b = new PlayerBook();
                b.profiles.putAll(m);
                return b;
            }, b -> Map.copyOf(b.profiles));

    private final Map<UUID, Profile> profiles = new LinkedHashMap<>();

    public Profile get(UUID player) {
        return profiles.getOrDefault(player, Profile.DEFAULT);
    }

    public void setAddress(UUID player, Address a) {
        Profile p = get(player);
        profiles.put(player, new Profile(a, p.house(), p.houseSeen()));
    }

    public void setHouse(UUID player, String description, long now) {
        Profile p = get(player);
        profiles.put(player, new Profile(p.address(), description, now));
    }

    public Optional<String> house(UUID player) {
        String h = get(player).house();
        return h.isEmpty() ? Optional.empty() : Optional.of(h);
    }
}
