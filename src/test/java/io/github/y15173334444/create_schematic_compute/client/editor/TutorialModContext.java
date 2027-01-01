package io.github.y15173334444.create_schematic_compute.client.editor;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.neoforgespi.language.IModInfo;

import java.lang.reflect.Proxy;

/** 在 JUnit 中模拟 FML 分发事件时的模组上下文。 / Emulate FML event ownership in JUnit. */
final class TutorialModContext {
    private TutorialModContext() {}

    static void activate(String modId) {
        var info = (IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(), new Class<?>[]{IModInfo.class},
            (proxy, method, args) -> {
                if (method.getName().equals("getModId")) return modId;
                throw new UnsupportedOperationException(method.getName());
            });
        ModLoadingContext.get().setActiveContainer(new ModContainer(info) {
            @Override public IEventBus getEventBus() { return null; }
        });
    }

    static void clear() {
        ModLoadingContext.get().setActiveContainer(null);
    }
}
