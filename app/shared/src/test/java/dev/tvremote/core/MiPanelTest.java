package dev.tvremote.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class MiPanelTest {
    public interface VendorRoot {
        android.os.IBinder getAccessoryService(String name);
        class Stub {
            static VendorRoot impl;
            public static VendorRoot asInterface(android.os.IBinder b) { return impl; }
        }
    }
    public interface VendorPanel {
        int getBacklightStatus();
        void setBacklightValue(int by);
        class Stub {
            static VendorPanel impl;
            public static VendorPanel asInterface(android.os.IBinder b) {return impl;}
        }
    }
    private android.os.IBinder binder(String descriptor) {
        return (android.os.IBinder)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{android.os.IBinder.class}, (obj,method,args)->{
                if ("getInterfaceDescriptor".equals(method.getName())) return descriptor;
                throw new AssertionError("no raw binder calls: " + method.getName());
            });
    }
    @Test public void namedFirmwareMethodsAndBothDescriptorsAreRequired() throws Exception {
        int[] level={73}, writes={0}, access={0};
        VendorPanel.Stub.impl=new VendorPanel() {
            public int getBacklightStatus(){return level[0];}
            public void setBacklightValue(int delta){writes[0]++; level[0]+=delta;}
        };
        VendorRoot.Stub.impl=name->{assertEquals("TvSettingService",name);access[0]++;return binder("mitv.impl.tv.ITvSettingManager");};
        assertThrows(IllegalStateException.class,()->MiPanel.panel(binder("other"),VendorRoot.class,VendorPanel.class));
        assertEquals(0,access[0]);
        MiPanel.Control c=MiPanel.panel(binder("mitv.internal.ITvService"),VendorRoot.class,VendorPanel.class);
        assertEquals(73,MiPanel.run(c,"read",-1,()->{}));assertEquals(0,writes[0]);
        assertEquals(45,MiPanel.run(c,"set",45,()->{}));assertEquals(1,writes[0]);
        VendorRoot.Stub.impl=name->binder("random.service");
        assertThrows(IllegalStateException.class,()->MiPanel.panel(binder("mitv.internal.ITvService"),VendorRoot.class,VendorPanel.class));
        assertEquals(1,writes[0]);
    }
    static class Fake implements MiPanel.Control {
        int level = 70, lastDelta, writes, reads; boolean silent;
        public int read() { reads++; return level; }
        public void move(int d) { writes++; lastDelta = d; if (!silent) level += d; }
    }
    @Test public void readOnlyUntilExplicitCommitAndRelativeBothWays() throws Exception {
        Fake f = new Fake();
        assertEquals(70, MiPanel.run(f,"read",-1,()->{})); assertEquals(0,f.writes);
        assertEquals(45,MiPanel.run(f,"set",45,()->{})); assertEquals(-25,f.lastDelta);
        assertEquals(80,MiPanel.run(f,"set",80,()->{})); assertEquals(35,f.lastDelta);
        assertEquals(80,MiPanel.run(f,"set",80,()->{})); assertEquals(2,f.writes);
    }
    @Test public void outOfRangeOrUnstableInitialReadMakesNoWrite() {
        Fake f = new Fake();
        for (int d : new int[]{0,101}) assertThrows(IllegalArgumentException.class,()->MiPanel.run(f,"set",d,()->{}));
        assertThrows(IllegalStateException.class,()->MiPanel.run(f,"set",60,()->f.level++));
        f.level=150; assertThrows(IllegalStateException.class,()->MiPanel.run(f,"set",60,()->{}));
        assertEquals(0,f.writes);
    }
    @Test public void silentOrDelayedFirmwareIsNotRetried() throws Exception {
        Fake f = new Fake(); f.silent=true;
        assertThrows(IllegalStateException.class,()->MiPanel.run(f,"set",20,()->{})); assertEquals(1,f.writes);
        assertEquals(30, MiPanel.run(f,"set",30,()->{if(f.writes == 2) f.level=30;}));
        assertEquals(2,f.writes);
    }
}
