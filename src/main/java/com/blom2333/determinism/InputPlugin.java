package com.blom2333.determinism;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * One version-pinned pass for the many identical JDK calls, including anonymous
 * particle factories. No global JDK patching. Keep the original stack result types.
 */
public final class InputPlugin implements IMixinConfigPlugin, Opcodes {
    private static final String INPUTS = "com/blom2333/determinism/DeterministicSources";
    private final Properties names = new Properties();

    @Override
    public void onLoad(String pkg) {
        try (InputStream in = getClass().getResourceAsStream("/tbc-inputs.properties")) {
            names.load(in);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        return Boolean.parseBoolean(System.getProperty("tbc.deterministic", "true"));
    }

    @Override
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {
        if (!mixin.endsWith(".InputTargets")) return;
        target = target.replace('/', '.');
        String name = names.getProperty(target, target);
        String site = name.substring(name.lastIndexOf('.') + 1);
        if (site.startsWith("class_")) throw new IllegalStateException("Unknown input site " + target);
        for (MethodNode method : node.methods) {
            InsnList code = method.instructions;
            for (AbstractInsnNode insn : code.toArray()) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                String signature = call.owner + "." + call.name + call.desc;
                switch (signature) {
                    case "java/util/Random.<init>()V":
                        if (site.equals("ChunkRandom")) {
                            // This is super(), not a NEW instruction.
                            InsnList bind = new InsnList();
                            bind.add(new VarInsnNode(ALOAD, 0));
                            bind.add(hook("initializeChunk", "(Ljava/util/Random;)V"));
                            code.insert(call, bind);
                        } else {
                            replaceConstruction(code, call, constructorKey(site, method));
                        }
                        break;
                    case "java/lang/Math.random()D":
                        code.set(call, hook("random", "()D"));
                        break;
                    case "java/util/Collections.shuffle(Ljava/util/List;)V":
                        code.insertBefore(call, new LdcInsnNode(site));
                        code.set(call, new MethodInsnNode(INVOKESTATIC, "com/blom2333/determinism/GameShuffle",
                                "shuffle", "(Ljava/util/List;Ljava/lang/String;)V", false));
                        break;
                    case "java/util/UUID.randomUUID()Ljava/util/UUID;":
                        if (site.equals("SetAttributesLootFunction")) code.set(call, hook("attributeUuid", call.desc));
                        break;
                    case "io/netty/util/internal/ThreadLocalRandom.current()Lio/netty/util/internal/ThreadLocalRandom;":
                        // The attribute constructor passes this directly to MathHelper.randomUuid(Random).
                        code.set(call, hook("attributeRandom", "()Ljava/util/Random;"));
                        break;
                    case "java/time/LocalDate.now()Ljava/time/LocalDate;":
                        code.set(call, hook("date", call.desc));
                        break;
                    case "java/util/Calendar.getInstance()Ljava/util/Calendar;":
                        code.set(call, hook("calendar", call.desc));
                        break;
                    case "java/util/Date.<init>()V":
                        code.insertBefore(call, hook("epoch", "()J"));
                        call.desc = "(J)V";
                        break;
                    case "net/minecraft/util/Util.getMeasuringTimeMs()J":
                    case "net/minecraft/class_156.method_658()J":
                        if (site.equals("StructurePlacementData") || site.equals("StructureBlockBlockEntity")) {
                            // Only replace new Random(clock()); retain new Random(explicitSeed).
                            AbstractInsnNode init = call.getNext();
                            if (!(init instanceof MethodInsnNode) || !"java/util/Random".equals(((MethodInsnNode) init).owner)
                                    || !"<init>".equals(((MethodInsnNode) init).name) || !"(J)V".equals(((MethodInsnNode) init).desc)) {
                                throw new IllegalStateException("Unexpected time seed at " + site);
                            }
                            code.remove(call);
                            replaceConstruction(code, (MethodInsnNode) init, site);
                        } else if (site.equals("ServerPlayNetworkHandler")) code.set(call, hook("serverMillis", "()J"));
                        else if (usesClock(site)) code.set(call, hook("millis", "()J"));
                        break;
                    default:
                        break;
                }
            }
            method.maxStack += 2;
        }
    }

    // The three GeneratorOptions methods have distinct descriptors even after remapping.
    private static String constructorKey(String site, MethodNode method) {
        if (site.equals("GeneratorOptions")) {
            if (method.desc.startsWith("(Ljava/util/Properties;")) return site + ".fromProperties";
            return site + ((method.access & ACC_STATIC) != 0 ? ".getDefaultOptions" : ".getChunkGenerator");
        }
        if (site.equals("MinecraftServer") && !method.name.equals("<init>")) return site + ".createWorlds";
        return site;
    }

    // Keep the actual Random object in the original field/local. No rewriting GETSTATIC reads.
    private static void replaceConstruction(InsnList code, MethodInsnNode init, String key) {
        AbstractInsnNode dup = init.getPrevious();
        AbstractInsnNode allocation = dup.getPrevious();
        if (dup.getOpcode() != DUP || allocation.getOpcode() != NEW
                || !"java/util/Random".equals(((TypeInsnNode) allocation).desc)) {
            throw new IllegalStateException("Unexpected Random construction at " + key);
        }
        code.set(allocation, new LdcInsnNode(key));
        code.remove(dup);
        code.set(init, hook("createRandom", "(Ljava/lang/String;)Ljava/util/Random;"));
    }

    private static boolean usesClock(String site) {
        switch (site) {
            case "WorldBorder$MovingArea":
            case "EntityNavigation":
            case "SwimNavigation":
            case "ServerPlayerEntity":
            case "BackgroundRenderer":
            case "RenderPhase":
            case "WorldRenderer":
            case "TitleScreen":
            case "InGameHud":
                return true;
            default:
                return false;
        }
    }

    private static MethodInsnNode hook(String name, String desc) {
        return new MethodInsnNode(INVOKESTATIC, INPUTS, name, desc, false);
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}

    @Override
    public List<String> getMixins() {
        if (FabricLoader.getInstance().isModLoaded("sodium")) {
            return java.util.Collections.singletonList("MixinSodiumTerrainBuilder");
        }
        return null;
    }

    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
