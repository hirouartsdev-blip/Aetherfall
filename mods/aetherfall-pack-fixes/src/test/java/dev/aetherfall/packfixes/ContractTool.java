package dev.aetherfall.packfixes;

import com.google.gson.GsonBuilder;
import dev.aetherfall.packfixes.compat.ClassContract;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.zip.ZipFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;

public final class ContractTool {
    public static void main(String[] args) throws Exception {
        if (args[0].equals("mutate")) { mutate(args[1], args[2]); return; }
        var result = new LinkedHashMap<String, List<String>>();
        add(result, args[0], "createstructuresarise.config.DynamicRandomSpreadStructurePlacement");
        add(result, args[0], "createstructuresarise.config.CreateStructuresAriseServerConfig");
        for (int i = 1; i <= 2; i++) {
            add(result, args[i], "net.neoforged.neoforge.common.ModConfigSpec$ConfigValue");
            add(result, args[i], "net.neoforged.neoforge.common.ModConfigSpec");
        }
        Files.writeString(Path.of(args[3]), new GsonBuilder().setPrettyPrinting().create().toJson(result) + "\n");
        System.out.println("Generated four atomic CSA compatibility contracts: " + result);
    }

    private static void mutate(String input, String output) throws Exception {
        String target = "createstructuresarise/config/DynamicRandomSpreadStructurePlacement.class";
        try (var z = new ZipFile(input); var out = new ZipOutputStream(Files.newOutputStream(Path.of(output)))) {
            for (var entry : z.stream().toList()) {
                byte[] data = z.getInputStream(entry).readAllBytes();
                if (entry.getName().equals(target)) {
                    ClassNode node = new ClassNode();
                    new ClassReader(data).accept(node, 0);
                    var method = node.methods.stream().filter(m -> m.name.equals("spacing") && m.desc.equals("()I")).findFirst().orElseThrow();
                    method.instructions.insert(new InsnNode(Opcodes.NOP));
                    ClassWriter writer = new ClassWriter(0);
                    node.accept(writer);
                    data = writer.toByteArray();
                }
                out.putNextEntry(new ZipEntry(entry.getName()));
                out.write(data);
                out.closeEntry();
            }
        }
        System.out.println("Created isolated no-op-mutated CSA target to test native fallback on unknown bytecode.");
    }

    private static void add(LinkedHashMap<String, List<String>> result, String jar, String name) throws Exception {
        try (var z = new ZipFile(jar)) {
            var entry = z.getEntry(name.replace('.', '/') + ".class");
            if (entry == null) throw new IllegalStateException(name + " absent from " + jar);
            String hash = ClassContract.fingerprint(z.getInputStream(entry).readAllBytes());
            var values = result.computeIfAbsent(name, ignored -> new ArrayList<>());
            if (!values.contains(hash)) values.add(hash);
        }
    }
}
