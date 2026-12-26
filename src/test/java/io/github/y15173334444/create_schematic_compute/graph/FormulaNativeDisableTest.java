package io.github.y15173334444.create_schematic_compute.graph;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.parallel.Isolated;

import java.net.URL;
import java.net.URLClassLoader;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
@EnabledOnOs(value = {OS.WINDOWS, OS.LINUX, OS.MAC}, architectures = {"amd64", "x86_64", "aarch64", "arm64"})
class FormulaNativeDisableTest {

    @Test
    void disableFlagSkipsNativeLookupBeforeExtraction() throws Exception {
        String key = "csc.disableFormulaNative";
        String previous = System.clearProperty(key);
        try {
            assertTrue(attemptedLookup(), "default probes for the native library");
            for (String flag : new String[]{"", "true", "1"}) {
                System.setProperty(key, flag);
                assertFalse(attemptedLookup(), "disabled with " + flag);
            }
            for (String flag : new String[]{" false ", "FALSE", "0"}) {
                System.setProperty(key, flag);
                assertTrue(attemptedLookup(), "probe restored with " + flag);
            }
        } finally {
            if (previous == null) System.clearProperty(key);
            else System.setProperty(key, previous);
        }
    }

    // 独立初始化一次，截获资源查找。即使没有原生库也能区分禁用与加载失败。
    // Reinitialize in isolation and intercept lookup to distinguish disabled from missing natives.
    private static boolean attemptedLookup() throws Exception {
        URL classes = FormulaNative.class.getProtectionDomain().getCodeSource().getLocation();
        try (var loader = new URLClassLoader(new URL[]{classes}, null) {
            boolean attempted;

            @Override
            public URL getResource(String name) {
                if (!name.startsWith("natives/")) return super.getResource(name);
                attempted = true;
                return null;
            }
        }) {
            Class<?> facade = Class.forName(FormulaNative.class.getName(), true, loader);
            assertFalse(facade.getField("AVAILABLE").getBoolean(null));
            return loader.attempted;
        }
    }
}
