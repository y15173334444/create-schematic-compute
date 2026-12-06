package io.github.y15173334444.create_schematic_compute.client.editor;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.Platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * GZ-5 的绑定层契约测试：不打开窗口、不注入手势，只验证「JNA 能加载 libobjc、选择器能注册、
 * NSWindow.sendEvent: 的 Method/IMP 能解析并包装成 Function」——这是 macOS 捏合通道里唯一
 * 无法靠纯函数测试覆盖的一段。非 macOS 环境整体跳过；CI 的 macos-latest job 会真正执行。
 *
 * The GZ-5 binding contract: no window, no injected gesture — it only proves that JNA loads
 * libobjc, selectors register, and NSWindow.sendEvent:'s Method/IMP resolve and wrap into a
 * Function. That is the one piece of the macOS pinch channel pure-function tests cannot
 * cover. Skipped off macOS; the CI macos-latest job runs it for real.
 */
class MacGesturePlumbingTest {

    @Test
    @DisplayName("macOS ObjC/JNA 契约：libobjc、选择器、sendEvent: 的 IMP 可解析并包装 / macOS ObjC/JNA contract: libobjc, selectors, and sendEvent:'s IMP resolve and wrap")
    void objcRuntimeContract() {
        Assumptions.assumeTrue(Platform.get() == Platform.MACOSX, "仅 macOS 运行 / macOS only");

        NativeLibrary objc = NativeLibrary.getInstance("objc");
        Function msgSend = objc.getFunction("objc_msgSend");
        Function getClass = objc.getFunction("objc_getClass");
        Function selRegister = objc.getFunction("sel_registerName");
        Function getMethod = objc.getFunction("class_getInstanceMethod");
        Function getImpl = objc.getFunction("method_getImplementation");
        assertNotNull(msgSend);
        assertNotNull(getClass);
        assertNotNull(selRegister);
        assertNotNull(getMethod);
        assertNotNull(getImpl);

        // 选择器注册不依赖 AppKit 加载——这些名字必须全部可解析。
        // Selector registration does not need AppKit loaded — every name must resolve.
        for (String name : new String[]{"sendEvent:", "type", "magnification", "momentumPhase", "window", "className", "UTF8String"}) {
            Pointer selector = selRegister.invokePointer(new Object[]{cstr(name)});
            assertNotNull(selector, name);
            assertNotEquals(0L, Pointer.nativeValue(selector), name);
        }

        // AppKit 按框架路径显式加载（headless 进程里 objc_getClass 不会替你加载框架）。
        // AppKit is loaded explicitly by framework path (objc_getClass does not load it in a
        // headless process).
        NativeLibrary.getInstance("/System/Library/Frameworks/AppKit.framework/AppKit");
        Pointer nsWindow = getClass.invokePointer(new Object[]{cstr("NSWindow")});
        Assumptions.assumeTrue(nsWindow != null && Pointer.nativeValue(nsWindow) != 0,
            "NSWindow 不可用（无窗口服务的 runner）/ NSWindow unavailable in this runner");

        Pointer sendEvent = selRegister.invokePointer(new Object[]{cstr("sendEvent:")});
        Pointer method = getMethod.invokePointer(new Object[]{nsWindow, sendEvent});
        assertNotNull(method);
        assertNotEquals(0L, Pointer.nativeValue(method), "-[NSWindow sendEvent:] 必须存在");

        Pointer imp = getImpl.invokePointer(new Object[]{method});
        assertNotNull(imp);
        assertNotEquals(0L, Pointer.nativeValue(imp), "-[NSWindow sendEvent:] 必须带实现");
        assertNotNull(Function.getFunction(imp), "原 IMP 必须能包装成可调用 Function");

        // 一次真实 objc_msgSend：把 NSEvent 的类名取回来，验证参数/返回签名约定。
        // One real objc_msgSend: read NSEvent's class name back to validate the calling shape.
        Pointer nsEvent = getClass.invokePointer(new Object[]{cstr("NSEvent")});
        Assumptions.assumeTrue(nsEvent != null && Pointer.nativeValue(nsEvent) != 0,
            "NSEvent 不可用（AppKit 未注册）/ NSEvent unavailable (AppKit not registered)");
        Pointer classNameSelector = selRegister.invokePointer(new Object[]{cstr("className")});
        Pointer className = msgSend.invokePointer(new Object[]{nsEvent, classNameSelector});
        assertNotNull(className);
        Pointer utf8Selector = selRegister.invokePointer(new Object[]{cstr("UTF8String")});
        Pointer utf8 = msgSend.invokePointer(new Object[]{className, utf8Selector});
        assertNotNull(utf8);
        assertEquals("NSEvent", utf8.getString(0));
    }

    /** NUL 结尾的 UTF-8 缓冲 / NUL-terminated UTF-8 buffer. */
    private static Memory cstr(String value) {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Memory mem = new Memory(bytes.length + 1L);
        mem.write(0, bytes, 0, bytes.length);
        mem.setByte(bytes.length, (byte) 0);
        return mem;
    }
}
