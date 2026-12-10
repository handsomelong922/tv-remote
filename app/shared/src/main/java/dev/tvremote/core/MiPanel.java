package dev.tvremote.core;

import android.os.Build;
import android.os.IBinder;
import android.os.IInterface;
import java.lang.reflect.Method;

/**
 * Optional Xiaomi A55 (ASTP0/mulan) backlight. Use the AIDL proxy supplied by this exact TV
 * firmware, not copied transaction numbers. Refuse if an interface, getter or setter is absent.
 * No permissions changed. No write to probe the hardware. Source of device-specific semantics:
 * https://github.com/pengchujin/aerial-tv/issues/1707
 */
public final class MiPanel {
    private static final String TV = "mitv.internal.ITvService", PANEL = "mitv.impl.tv.ITvSettingManager";
    private static boolean auditedBuild() {
        return Build.VERSION.SDK_INT == 28 && "MiTV-ASTP0".equalsIgnoreCase(Build.MODEL.replace('_','-'))
            && "mulan".equalsIgnoreCase(Build.DEVICE) && (hasBuild(Build.DISPLAY) || hasBuild(Build.VERSION.INCREMENTAL));
    }
    private static boolean hasBuild(String s) {
        return s != null && java.util.regex.Pattern.compile("(?<![0-9.])24\\.7\\.4\\.3982(?![0-9.])").matcher(s).find();
    }
    private static Object proxy(String descriptor, Class<?> type, IBinder binder) throws Exception {
        if (binder == null || !descriptor.equals(binder.getInterfaceDescriptor())) throw new IllegalStateException();
        return Class.forName(type.getName() + "$Stub", true, type.getClassLoader()).getMethod("asInterface", IBinder.class).invoke(null, binder);
    }
    interface Control { int read() throws Exception; void move(int delta) throws Exception; }
    private static Control panel() throws Exception {
        IBinder root = (IBinder) Class.forName("android.os.ServiceManager").getMethod("checkService", String.class).invoke(null,"TvService");
        return panel(root, Class.forName(TV), Class.forName(PANEL));
    }
    static Control panel(IBinder root, Class<?> tvInterface, Class<?> iface) throws Exception {
        Object service = proxy(TV, tvInterface, root);
        Object raw = tvInterface.getMethod("getAccessoryService",String.class).invoke(service,"TvSettingService");
        IBinder child = raw instanceof IInterface ? ((IInterface)raw).asBinder() : (IBinder)raw;
        final Object impl = proxy(PANEL, iface, child);
        final Method read = iface.getMethod("getBacklightStatus");
        final Method move = iface.getMethod("setBacklightValue",int.class);
        if (read.getReturnType() != int.class) throw new IllegalStateException();
        return new Control() {
            public int read() throws Exception { return ((Number)read.invoke(impl)).intValue(); }
            public void move(int delta) throws Exception { move.invoke(impl,delta); }
        };
    }
    interface Pause { void tick() throws Exception; }
    static int run(Control c, String action, int requested, Pause pause) throws Exception {
        int actual = c.read();
        if (actual < 1 || actual > 100) throw new IllegalStateException();
        if ("read".equals(action)) return actual;
        if (!"set".equals(action) || requested < 1 || requested > 100) throw new IllegalArgumentException();
        if (actual == requested) return actual;
        // The firmware setter is relative. Do not add a second step when the reply or the
        // animation is late. If the starting value is already moving, do not write at all.
        pause.tick();
        if (actual != c.read()) throw new IllegalStateException();
        c.move(requested - actual);
        int matches = 0;
        for (int i=0; i < 10; i++) {
            pause.tick();
            matches = c.read() == requested ? matches + 1 : 0;
            if (matches == 2) return requested;
        }
        throw new IllegalStateException();
    }
    public static void main(String[] args) {
        try {
            if (!auditedBuild() || !((args.length == 1 && "read".equals(args[0])) ||
                (args.length == 2 && "set".equals(args[0])))) throw new IllegalStateException();
            int level = run(panel(), args[0], args.length == 2 ? Integer.parseInt(args[1]) : -1,
                new Pause() { public void tick() throws InterruptedException { Thread.sleep(120); } });
            System.out.println("TVR_PANEL=" + level);
        } catch (Exception | LinkageError ignored) {
            System.out.println("TVR_PANEL_UNAVAILABLE");
        }
    }
}
