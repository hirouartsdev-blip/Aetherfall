package dev.aetherfall.lwe.sim.id;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

/**
 * Identificador "namespace:caminho", equivalente puro (sem Minecraft) ao ResourceLocation.
 * Usado para espécies, facções, civilizações, profissões e dimensões.
 */
public record Key(String namespace, String path) implements Comparable<Key> {
    public static final String DEFAULT_NAMESPACE = "livingworld";
    public static final Codec<Key> CODEC = Codec.STRING.comapFlatMap(Key::read, Key::toString);

    public Key {
        if (!validNamespace(namespace)) throw new IllegalArgumentException("Namespace inválido: " + namespace);
        if (!validPath(path)) throw new IllegalArgumentException("Caminho inválido: " + path);
    }

    public static Key of(String namespace, String path) {
        return new Key(namespace, path);
    }

    public static Key lwe(String path) {
        return new Key(DEFAULT_NAMESPACE, path);
    }

    /** Lê "ns:caminho"; sem ':' assume o namespace "minecraft", como o jogo faz. */
    public static DataResult<Key> read(String text) {
        int i = text.indexOf(':');
        String ns = i < 0 ? "minecraft" : text.substring(0, i);
        String path = i < 0 ? text : text.substring(i + 1);
        if (!validNamespace(ns) || !validPath(path)) {
            return DataResult.error(() -> "Identificador inválido: " + text);
        }
        return DataResult.success(new Key(ns, path));
    }

    public static Key parse(String text) {
        return read(text).getOrThrow(IllegalArgumentException::new);
    }

    private static boolean validNamespace(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '-' || c == '.')) return false;
        }
        return true;
    }

    private static boolean validPath(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '-' || c == '.' || c == '/')) return false;
        }
        return true;
    }

    @Override
    public int compareTo(Key o) {
        int c = namespace.compareTo(o.namespace);
        return c != 0 ? c : path.compareTo(o.path);
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }
}
