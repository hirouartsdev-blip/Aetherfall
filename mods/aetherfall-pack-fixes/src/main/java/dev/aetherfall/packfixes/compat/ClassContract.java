package dev.aetherfall.packfixes.compat;

import java.security.MessageDigest;
import java.util.HexFormat;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;

/** Class structure and code, excluding debug tables and stack-map representation. */
public final class ClassContract {
    private ClassContract() {}

    public static String fingerprint(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return fingerprint(node);
    }

    public static String fingerprint(ClassNode node) {
        try {
            ClassWriter intermediate = new ClassWriter(0);
            node.accept(intermediate);
            ClassNode normalized = new ClassNode();
            new ClassReader(intermediate.toByteArray()).accept(normalized, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            ClassWriter canonical = new ClassWriter(0);
            normalized.accept(canonical);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray()));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
