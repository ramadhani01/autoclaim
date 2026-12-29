package dev.wrench.donghiveclaim;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;

/** Memuat dan memvalidasi semua kelas/field/metode yang dipin. Gagal sedikit saja -> exception -> modul tidak aktif. */
final class Resolved {
    static final class Screen {
        final String label;
        final Class<?> vmCls;
        final Constructor<?> claimCtor;
        final Field stateFlowField, statesField, claimingField;
        volatile Object vm;
        Screen(String label, Class<?> vmCls, Constructor<?> claimCtor, Field flow, Field states, Field claiming) {
            this.label = label; this.vmCls = vmCls; this.claimCtor = claimCtor;
            this.stateFlowField = flow; this.statesField = states; this.claimingField = claiming;
        }
    }

    final Class<?> viewModel, giveawayState;
    final Method scopeOf, launch, flowGetValue;
    final Field gsId, gsOpen, gsSlots, gsClaimedByMe, gsIsMine;
    final Screen[] screens;

    private Resolved(Class<?> viewModel, Class<?> gs, Method scopeOf, Method launch, Method getValue,
                     Field id, Field open, Field slots, Field byMe, Field mine, Screen[] screens) {
        this.viewModel = viewModel; this.giveawayState = gs; this.scopeOf = scopeOf; this.launch = launch;
        this.flowGetValue = getValue; this.gsId = id; this.gsOpen = open; this.gsSlots = slots;
        this.gsClaimedByMe = byMe; this.gsIsMine = mine; this.screens = screens;
    }

    private static Field typed(Class<?> c, String name, Class<?> type) throws Exception {
        Field f = c.getDeclaredField(name);
        if (f.getType() != type) {
            throw new IllegalStateException(c.getName() + "." + name + " bertipe " + f.getType().getName() + ", diharapkan " + type.getName());
        }
        f.setAccessible(true);
        return f;
    }

    static Resolved resolve(ClassLoader cl) throws Exception {
        Class<?> g3c = cl.loadClass(Pins.VIEW_MODEL);
        Class<?> pqa = cl.loadClass(Pins.STATE_FLOW);
        Class<?> gr4 = cl.loadClass(Pins.GIVEAWAY_STATE);
        Class<?> n32 = cl.loadClass(Pins.CONTINUATION);

        Method scopeOf = cl.loadClass(Pins.SCOPE_OF).getDeclaredMethod("a", g3c);
        scopeOf.setAccessible(true);

        Class<?>[] lp = new Class<?>[Pins.LAUNCH_PARAMS.length + 1];
        for (int i = 0; i < Pins.LAUNCH_PARAMS.length; i++) lp[i] = cl.loadClass(Pins.LAUNCH_PARAMS[i]);
        lp[lp.length - 1] = int.class;
        Method launch = cl.loadClass(Pins.LAUNCH).getDeclaredMethod(Pins.LAUNCH_METHOD, lp);
        launch.setAccessible(true);

        Method getValue = pqa.getMethod("getValue");

        Resolved.Screen[] screens = new Resolved.Screen[Pins.SCREENS.length];
        for (int i = 0; i < screens.length; i++) {
            Pins.Screen s = Pins.SCREENS[i];
            Class<?> vmCls = cl.loadClass(s.vm);
            Class<?> stateCls = cl.loadClass(s.state);
            Constructor<?> ctor = cl.loadClass(s.claim).getDeclaredConstructor(vmCls, long.class, n32, int.class);
            ctor.setAccessible(true);
            screens[i] = new Screen(s.label, vmCls, ctor,
                    typed(vmCls, s.stateFlowField, pqa),
                    typed(stateCls, s.statesField, Map.class),
                    typed(stateCls, s.claimingField, Set.class));
        }
        return new Resolved(g3c, gr4, scopeOf, launch, getValue,
                typed(gr4, Pins.GS_ID, long.class), typed(gr4, Pins.GS_OPEN, boolean.class),
                typed(gr4, Pins.GS_SLOTS_LEFT, int.class), typed(gr4, Pins.GS_CLAIMED_BY_ME, boolean.class),
                typed(gr4, Pins.GS_IS_MINE, boolean.class), screens);
    }
}
