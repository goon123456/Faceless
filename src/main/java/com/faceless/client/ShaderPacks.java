package com.faceless.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import javax.annotation.Nullable;

/** Is a shader pack drawing the world (Iris, or Oculus: the same door)? Asked through Iris's own public way in; neither is needed. */
final class ShaderPacks {
    private ShaderPacks() {}

    private static boolean looked;
    /** Iris (or Oculus) is installed but can't be asked: then it's taken that a pack may be on, and nothing of ours that a pack would hide is drawn. */
    private static boolean deaf;
    @Nullable private static MethodHandle instance, inUse;

    static boolean inUse() {
        if (!looked) {
            looked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                instance = lookup.findStatic(api, "getInstance", MethodType.methodType(api));
                inUse = lookup.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class));
            } catch (ReflectiveOperationException | LinkageError e) {
                instance = inUse = null;
                net.neoforged.fml.ModList mods = net.neoforged.fml.ModList.get();
                deaf = mods.isLoaded("iris") || mods.isLoaded("oculus");
            }
        }
        if (inUse == null || instance == null) return deaf;
        try {
            return (boolean) inUse.invoke(instance.invoke());
        } catch (Throwable e) {
            inUse = null;
            deaf = true;
            return true;
        }
    }
}
