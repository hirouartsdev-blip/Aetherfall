import java.nio.file.*;
import java.util.jar.*;
import java.util.Properties;
import org.objectweb.asm.*;

/** Keeps content code intact; redirects only competing Overworld region registration. */
public class FusionTransform {
    public static void main(String[] args) throws Exception {
        int edits = 0;
        try (var input = new JarFile(args[0]); var out = new JarOutputStream(Files.newOutputStream(Path.of(args[1])))) {
            var owners = new Properties();
            owners.load(input.getInputStream(input.getJarEntry("aetherfall-class-owners.properties")));
            var entries = input.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                byte[] bytes = input.getInputStream(entry).readAllBytes();
                if (entry.getName().endsWith(".class") && owners.containsKey(entry.getName())) {
                    String component = owners.getProperty(entry.getName());
                    var writer = new ClassWriter(0);
                    int[] changed = {0};
                    new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9, writer) {
                        @Override public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                            var original = super.visitAnnotation(descriptor, visible);
                            if (!descriptor.equals("Lnet/neoforged/fml/common/EventBusSubscriber;")) return original;
                            return new AnnotationVisitor(Opcodes.ASM9, original) {
                                boolean hasOwner;
                                @Override public void visit(String name, Object value) {
                                    if (name.equals("modid")) {
                                        hasOwner = true;
                                        if (value.equals("")) { value = component; changed[0]++; }
                                    }
                                    super.visit(name, value);
                                }
                                @Override public void visitEnd() {
                                    if (!hasOwner) { super.visit("modid", component); changed[0]++; }
                                    super.visitEnd();
                                }
                            };
                        }
                        @Override public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                            return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                                @Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
                                    if ((component.equals("biomesoplenty") || component.equals("natures_spirit")) && opcode == Opcodes.INVOKESTATIC && owner.equals("terrablender/api/Regions") && name.equals("register") && descriptor.equals("(Lterrablender/api/Region;)V")) {
                                        super.visitMethodInsn(opcode, "dev/aetherfall/world/RegionGate", name, descriptor, false);
                                        changed[0]++;
                                    } else super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                                }
                            };
                        }
                    }, 0);
                    if (changed[0] > 0) { bytes = writer.toByteArray(); edits += changed[0]; }
                }
                out.putNextEntry(new JarEntry(entry.getName()));
                out.write(bytes);
                out.closeEntry();
            }
        }
        if (edits == 0) throw new IllegalStateException("No source region calls redirected");
        System.out.println("Region call sites / explicit subscriber owners adapted: " + edits);
    }
}
