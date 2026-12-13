package com.thenathe.litelights.mixin.farterrainsodium;

import com.thenathe.litelights.render.feature.farterrain.land.SodiumHeightHook;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/**
 * Lets the three height mixins into Sodium only when Sodium is installed and what they change is
 * as they were written for (Sodium 0.9.4): a static test of three floats on the culler, a test of
 * four floats on the draw list's tree, both answering true or false, and the section visitor's
 * constructor (viewport, distance, frustum flag) setting an int floor. After applying, it checks
 * each really calls the mixin's code before the lift may be used (SodiumHeightHook). Anything else keeps the mixins out or unused, the game plays on and far
 * land fills what Sodium leaves out, as in 1.3.5 before this.
 *
 * <p>For QA, {@code -Dlitelights.qa.sodiumHeightGone=true} renames both distance tests just before the
 * mixins apply, as a later Sodium might, so the path where they find nothing can be seen in a game.
 */
public final class SodiumHeightMixinPlugin implements IMixinConfigPlugin {
    static final String SEARCH_CLASS = "net.caffeinemc.mods.sodium.client.render.chunk.occlusion.OcclusionCuller";
    static final String SEARCH_METHOD = "isWithinCylinderDistance";
    static final String SEARCH_DESCRIPTOR = "(FFF)Z";
    static final String LIST_CLASS = "net.caffeinemc.mods.sodium.client.render.chunk.tree.TraversableTree";
    static final String LIST_METHOD = "isWithinDistance";
    static final String LIST_DESCRIPTOR = "(FFFF)Z";
    static final String TREE_CLASS = "net.caffeinemc.mods.sodium.client.render.chunk.lists.AbstractSectionVisitor";
    static final String TREE_DESCRIPTOR = "(Lnet/caffeinemc/mods/sodium/client/render/viewport/Viewport;FZ)V";
    static final String TREE_FIELD = "baseOffsetY";
    static final String SEARCH_HANDLER = "litelights$noSearchHeight";
    static final String LIST_HANDLER = "litelights$noListHeight";
    static final String TREE_HANDLER = "litelights$lowerTreeFloor";
    private static final String GONE_PROPERTY = "litelights.qa.sodiumHeightGone";

    private boolean apply;

    @Override
    public void onLoad(String mixinPackage) {
        if (!FabricLoader.getInstance().isModLoaded("sodium")) {
            SodiumHeightHook.checked("Sodium isn't installed");
            return;
        }
        String whyNot;
        try {
            // Read without loading or transforming: these classes must not load before mixins apply.
            whyNot = check(name -> MixinService.getService().getBytecodeProvider().getClassNode(name, false));
        } catch (Exception | LinkageError failure) {
            whyNot = "Sodium's culling classes couldn't be read (" + failure.getClass().getSimpleName() + ")";
        }
        apply = whyNot == null;
        SodiumHeightHook.checked(whyNot);
    }

    /** Reads a class's bytes into a tree, by dotted name. */
    @FunctionalInterface
    interface ClassReader {
        ClassNode read(String name) throws Exception;
    }

    /** Null when both of Sodium's tests are the methods the mixins were written for, otherwise what isn't. */
    static String check(ClassReader classes) throws Exception {
        if (!hasMethod(classes.read(SEARCH_CLASS), SEARCH_METHOD, SEARCH_DESCRIPTOR, true)) {
            return "this Sodium version has no " + SEARCH_METHOD + SEARCH_DESCRIPTOR + " in its culler";
        }
        if (!hasMethod(classes.read(LIST_CLASS), LIST_METHOD, LIST_DESCRIPTOR, false)) {
            return "this Sodium version has no " + LIST_METHOD + LIST_DESCRIPTOR + " in its draw list";
        }
        ClassNode tree = classes.read(TREE_CLASS);
        boolean hasFloor = tree.fields.stream().anyMatch(field -> field.name.equals(TREE_FIELD) && field.desc.equals("I")
            && (field.access & Opcodes.ACC_STATIC) == 0);
        if (!hasFloor || !hasMethod(tree, "<init>", TREE_DESCRIPTOR, false)) {
            return "this Sodium version's section tree isn't laid out as expected";
        }
        return null;
    }

    private static boolean hasMethod(ClassNode node, String name, String descriptor, boolean isStatic) {
        return node.methods.stream().anyMatch(method -> method.name.equals(name) && method.desc.equals(descriptor)
            && ((method.access & Opcodes.ACC_STATIC) != 0) == isStatic);
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return apply;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (Boolean.getBoolean(GONE_PROPERTY) && !targetClassName.equals(TREE_CLASS)) {
            renameForQa(targetClass, targetClassName.equals(SEARCH_CLASS) ? SEARCH_METHOD : LIST_METHOD);
        }
    }

    /** A later Sodium as QA pictures it: the test renamed, its callers with it, so the class still works. */
    static void renameForQa(ClassNode targetClass, String method) {
        String renamed = method + "$litelightsQaGone";
        String owner = targetClass.name;
        for (MethodNode node : targetClass.methods) {
            if (node.name.equals(method)) {
                node.name = renamed;
            }
            for (AbstractInsnNode instruction : node.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(method)) {
                    call.name = renamed;
                }
            }
        }
    }

    /** The injections are optional, so confirm each test really calls its handler before the lift may be used. */
    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (targetClassName.equals(SEARCH_CLASS) && callsHandler(targetClass, SEARCH_METHOD, SEARCH_DESCRIPTOR, SEARCH_HANDLER)) {
            SodiumHeightHook.searchHooked();
        } else if (targetClassName.equals(LIST_CLASS) && callsHandler(targetClass, LIST_METHOD, LIST_DESCRIPTOR, LIST_HANDLER)) {
            SodiumHeightHook.listHooked();
        } else if (targetClassName.equals(TREE_CLASS) && callsHandler(targetClass, "<init>", TREE_DESCRIPTOR, TREE_HANDLER)) {
            SodiumHeightHook.treeHooked();
        }
    }

    static boolean callsHandler(ClassNode targetClass, String method, String descriptor, String handler) {
        for (MethodNode node : targetClass.methods) {
            if (!node.name.equals(method) || !node.desc.equals(descriptor)) {
                continue;
            }
            for (AbstractInsnNode instruction : node.instructions) {
                if (instruction instanceof MethodInsnNode call && call.name.contains(handler)) {
                    return true;
                }
            }
        }
        return false;
    }
}
