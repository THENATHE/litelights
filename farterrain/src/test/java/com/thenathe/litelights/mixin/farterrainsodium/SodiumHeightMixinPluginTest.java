package com.thenathe.litelights.mixin.farterrainsodium;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Which Sodium the height mixins go into, and how the plugin confirms they took. */
class SodiumHeightMixinPluginTest {
    @Test
    void goesInWhereBothTestsAreAsIn094() throws Exception {
        Map<String, ClassNode> classes = Map.of(
            SodiumHeightMixinPlugin.SEARCH_CLASS, culler(SodiumHeightMixinPlugin.SEARCH_METHOD, true),
            SodiumHeightMixinPlugin.LIST_CLASS, tree(SodiumHeightMixinPlugin.LIST_METHOD, "(FFFF)Z"),
            SodiumHeightMixinPlugin.TREE_CLASS, visitor(true));
        assertNull(SodiumHeightMixinPlugin.check(classes::get));
    }

    @Test
    void staysOutOfASodiumWithATestRenamedOrChanged() throws Exception {
        Map<String, ClassNode> renamed = Map.of(
            SodiumHeightMixinPlugin.SEARCH_CLASS, culler("isWithinDistance", true),
            SodiumHeightMixinPlugin.LIST_CLASS, tree(SodiumHeightMixinPlugin.LIST_METHOD, "(FFFF)Z"),
            SodiumHeightMixinPlugin.TREE_CLASS, visitor(true));
        assertNotNull(SodiumHeightMixinPlugin.check(renamed::get));
        Map<String, ClassNode> noLongerStatic = Map.of(
            SodiumHeightMixinPlugin.SEARCH_CLASS, culler(SodiumHeightMixinPlugin.SEARCH_METHOD, false),
            SodiumHeightMixinPlugin.LIST_CLASS, tree(SodiumHeightMixinPlugin.LIST_METHOD, "(FFFF)Z"),
            SodiumHeightMixinPlugin.TREE_CLASS, visitor(true));
        assertNotNull(SodiumHeightMixinPlugin.check(noLongerStatic::get));
        Map<String, ClassNode> newArguments = Map.of(
            SodiumHeightMixinPlugin.SEARCH_CLASS, culler(SodiumHeightMixinPlugin.SEARCH_METHOD, true),
            SodiumHeightMixinPlugin.LIST_CLASS, tree(SodiumHeightMixinPlugin.LIST_METHOD, "(DDDD)Z"),
            SodiumHeightMixinPlugin.TREE_CLASS, visitor(true));
        assertNotNull(SodiumHeightMixinPlugin.check(newArguments::get));
        Map<String, ClassNode> noFloor = Map.of(
            SodiumHeightMixinPlugin.SEARCH_CLASS, culler(SodiumHeightMixinPlugin.SEARCH_METHOD, true),
            SodiumHeightMixinPlugin.LIST_CLASS, tree(SodiumHeightMixinPlugin.LIST_METHOD, "(FFFF)Z"),
            SodiumHeightMixinPlugin.TREE_CLASS, visitor(false));
        assertNotNull(SodiumHeightMixinPlugin.check(noFloor::get));
    }

    @Test
    void theQaRenameLeavesNothingForTheMixinsToFind() throws Exception {
        ClassNode culler = culler(SodiumHeightMixinPlugin.SEARCH_METHOD, true);
        SodiumHeightMixinPlugin.renameForQa(culler, SodiumHeightMixinPlugin.SEARCH_METHOD);
        Map<String, ClassNode> classes = Map.of(
            SodiumHeightMixinPlugin.SEARCH_CLASS, culler,
            SodiumHeightMixinPlugin.LIST_CLASS, tree(SodiumHeightMixinPlugin.LIST_METHOD, "(FFFF)Z"),
            SodiumHeightMixinPlugin.TREE_CLASS, visitor(true));
        assertNotNull(SodiumHeightMixinPlugin.check(classes::get));
        MethodNode caller = culler.methods.stream().filter(method -> method.name.equals("visitNode")).findFirst().orElseThrow();
        MethodInsnNode call = (MethodInsnNode) caller.instructions.getFirst();
        assertTrue(call.name.endsWith("$litelightsQaGone"), "its caller follows, so the class still works");
    }

    @Test
    void reportsATestHookedOnlyWhenItCallsTheHandler() {
        ClassNode culler = culler(SodiumHeightMixinPlugin.SEARCH_METHOD, true);
        assertFalse(SodiumHeightMixinPlugin.callsHandler(culler, SodiumHeightMixinPlugin.SEARCH_METHOD,
            SodiumHeightMixinPlugin.SEARCH_DESCRIPTOR, SodiumHeightMixinPlugin.SEARCH_HANDLER));
        MethodNode test = culler.methods.stream()
            .filter(method -> method.name.equals(SodiumHeightMixinPlugin.SEARCH_METHOD)).findFirst().orElseThrow();
        test.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC, culler.name,
            "localvar$zza000$" + SodiumHeightMixinPlugin.SEARCH_HANDLER, "(F)F"));
        assertTrue(SodiumHeightMixinPlugin.callsHandler(culler, SodiumHeightMixinPlugin.SEARCH_METHOD,
            SodiumHeightMixinPlugin.SEARCH_DESCRIPTOR, SodiumHeightMixinPlugin.SEARCH_HANDLER));
    }

    /** The real jar, where the QA dependencies are fetched (qa/fetch_deps.py); skipped otherwise. */
    @Test
    void matchesTheSodiumRelease() throws Exception {
        Path release = onlyJar(Path.of("..", "qa", "deps", "sodium-release"));
        assumeTrue(release != null, "Sodium jar not fetched");
        try (ZipFile jar = new ZipFile(release.toFile())) {
            assertNull(SodiumHeightMixinPlugin.check(name -> read(jar, name)), release.getFileName().toString());
        }
    }

    private static ClassNode culler(String testName, boolean isStatic) {
        ClassNode node = new ClassNode();
        node.name = SodiumHeightMixinPlugin.SEARCH_CLASS.replace('.', '/');
        MethodNode test = new MethodNode(Opcodes.ACC_PRIVATE | (isStatic ? Opcodes.ACC_STATIC : 0), testName,
            SodiumHeightMixinPlugin.SEARCH_DESCRIPTOR, null, null);
        test.instructions.add(new InsnNode(Opcodes.ICONST_1));
        test.instructions.add(new InsnNode(Opcodes.IRETURN));
        node.methods.add(test);
        MethodNode caller = new MethodNode(Opcodes.ACC_PRIVATE, "visitNode", "()V", null, null);
        caller.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, testName, SodiumHeightMixinPlugin.SEARCH_DESCRIPTOR));
        caller.instructions.add(new InsnNode(Opcodes.RETURN));
        node.methods.add(caller);
        return node;
    }

    private static ClassNode tree(String testName, String descriptor) {
        ClassNode node = new ClassNode();
        node.name = SodiumHeightMixinPlugin.LIST_CLASS.replace('.', '/');
        node.methods.add(new MethodNode(0, testName, descriptor, null, null));
        return node;
    }

    private static ClassNode visitor(boolean floorField) {
        ClassNode node = new ClassNode();
        node.name = SodiumHeightMixinPlugin.TREE_CLASS.replace('.', '/');
        if (floorField) {
            node.fields.add(new FieldNode(Opcodes.ACC_PROTECTED | Opcodes.ACC_FINAL, SodiumHeightMixinPlugin.TREE_FIELD, "I", null, null));
        }
        node.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "<init>", SodiumHeightMixinPlugin.TREE_DESCRIPTOR, null, null));
        return node;
    }

    private static Path onlyJar(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return null;
        }
        try (Stream<Path> files = Files.list(folder)) {
            List<Path> jars = files.filter(path -> path.toString().endsWith(".jar")).toList();
            return jars.size() == 1 ? jars.getFirst() : null;
        }
    }

    private static ClassNode read(ZipFile jar, String name) throws IOException {
        try (InputStream stream = jar.getInputStream(jar.getEntry(name.replace('.', '/') + ".class"))) {
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_CODE);
            return node;
        }
    }
}
