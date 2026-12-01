package io.github.gemmaaddon.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.objectweb.asm.Opcodes.*;

public final class SlotFormatTransformer implements IClassTransformer {
    private static final String GEMMA = "darktire/gemma/";
    private static final String CONFIG = GEMMA + "gui/screens/config/";
    private static final String STYLE = GEMMA + "addons/capability/";
    private static final String VIEW = "L" + GEMMA + "api/storage/StorageView;";
    private static final String DOCUMENT = "L" + GEMMA + "data/SparseDocument;";
    private static final String VALUES = "L" + GEMMA + "config/ConfigValues;";
    private static final String OPTION = "L" + GEMMA + "config/ConfigOption;";
    private static final String RESOLVED = "L" + STYLE + "ResolvedSlotStyle;";
    private static final String BINDINGS = "io/github/gemmaaddon/SlotFormats";
    private static final String SCREEN = "io/github/gemmaaddon/SlotFormatScreen";

    @Override public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || transformedName == null || !transformedName.startsWith("darktire.gemma.")) return bytes;
        String target = transformedName.replace('.', '/');
        if (!target.equals(STYLE + "StorageSlotStyles") && !target.equals(STYLE + "ResolvedSlotStyle")
                && !target.equals(CONFIG + "ConfigNavigation") && !target.equals(CONFIG + "ConfigOptions")
                && !target.equals(CONFIG + "ConfigScreen")) return bytes;
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        for (MethodNode method : node.methods) {
            if (!patch(target, method)) continue;
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            return writer.toByteArray();
        }
        LogManager.getLogger("GemmaAddon").warn("Unsupported Gemma slot format method in {}", transformedName);
        return bytes;
    }

    private static boolean patch(String target, MethodNode m) {
        if (target.equals(STYLE + "StorageSlotStyles") && m.name.equals("resolve") && m.desc.equals("(" + VIEW
                + "L" + STYLE + "StorageSlotRegistry;" + VALUES + "L" + GEMMA + "overlay/theme/HudTheme;)" + RESOLVED)) {
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (insn.getOpcode() != ASTORE || ((VarInsnNode)insn).var != 4) continue;
                InsnList code = new InsnList();
                load(code, 0, 2, 4);
                code.add(invoke(BINDINGS, "apply", "(" + VIEW + VALUES + DOCUMENT + ")" + DOCUMENT));
                code.add(new VarInsnNode(ASTORE, 4));
                m.instructions.insert(insn, code);
                return true;
            }
        } else if (target.equals(STYLE + "ResolvedSlotStyle") && m.name.equals("text") && m.desc.equals("(" + VIEW + "Z)Ljava/lang/String;")) {
            boolean patched = false;
            for (AbstractInsnNode insn : m.instructions.toArray()) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode)insn;
                if (!call.owner.equals(GEMMA + "api/storage/StorageView") || !call.name.equals("getText")
                        || !call.desc.equals("()Ljava/lang/String;")) continue;
                m.instructions.insertBefore(insn, new VarInsnNode(ALOAD, 0));
                m.instructions.set(insn, invoke(BINDINGS, "explicitText", "(" + VIEW + RESOLVED + ")Ljava/lang/String;"));
                patched = true;
            }
            return patched;
        } else if (target.equals(CONFIG + "ConfigNavigation") && m.name.equals("<init>")
                && m.desc.equals("(Ljava/util/List;Ljava/util/List;Ljava/lang/String;)V")) {
            InsnList code = new InsnList();
            load(code, 1);
            code.add(invoke(BINDINGS, "navigationOptions", "(Ljava/util/List;)Ljava/util/List;"));
            code.add(new VarInsnNode(ASTORE, 1));
            m.instructions.insert(code);
            return true;
        } else if (target.equals(CONFIG + "ConfigOptions") && m.name.equals("value")
                && m.desc.equals("(" + OPTION + VALUES + ")Ljava/lang/String;")) {
            InsnList code = new InsnList();
            load(code, 0);
            code.add(invoke(BINDINGS, "isEditor", "(" + OPTION + ")Z"));
            LabelNode regular = new LabelNode();
            code.add(new JumpInsnNode(IFEQ, regular));
            code.add(invoke(SCREEN, "buttonLabel", "()Ljava/lang/String;"));
            code.add(new InsnNode(ARETURN));
            code.add(regular);
            code.add(new FrameNode(F_SAME, 0, null, 0, null));
            m.instructions.insert(code);
            return true;
        } else if (target.equals(CONFIG + "ConfigScreen") && m.name.equals("editList") && m.desc.equals("(" + OPTION + ")V")) {
            InsnList code = new InsnList();
            load(code, 0, 1);
            code.add(invoke(SCREEN, "open", "(Lnet/minecraft/client/gui/GuiScreen;" + OPTION + ")Z"));
            LabelNode regular = new LabelNode();
            code.add(new JumpInsnNode(IFEQ, regular));
            code.add(new InsnNode(RETURN));
            code.add(regular);
            code.add(new FrameNode(F_SAME, 0, null, 0, null));
            m.instructions.insert(code);
            return true;
        }
        return false;
    }

    private static void load(InsnList code, int... indices) {
        for (int index : indices) code.add(new VarInsnNode(ALOAD, index));
    }

    private static MethodInsnNode invoke(String owner, String method, String descriptor) {
        return new MethodInsnNode(INVOKESTATIC, owner, method, descriptor, false);
    }
}
