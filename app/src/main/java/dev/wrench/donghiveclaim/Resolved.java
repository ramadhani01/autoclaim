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
        volatile long vmSince;
        Screen(String label, Class<?> vmCls, Constructor<?> claimCtor, Field flow, Field states, Field claiming) {
            this.label = label; this.vmCls = vmCls; this.claimCtor = claimCtor;
            this.stateFlowField = flow; this.statesField = states; this.claimingField = claiming;
        }
    }

    final Class<?> viewModel, giveawayState, itemCls, composableCls;
    final Method scopeOf, launch, flowGetValue, clock;
    final Field itemId, itemClaimOpensAt;
    final Field gsId, gsOpen, gsSlots, gsClaimedByMe, gsIsMine;
    final Screen[] screens;
    Class<?> serverError;                // hb7; diisi resolve()
    /** Pemindai daftar pesan untuk giveaway (opsional): null bila pin tidak cocok; giveaway tetap jalan lewat kartu yang dirender. */
    Scan scan;
    String scanError;

    static final class Scan {
        final Screen screen;
        final Field messages;
        final Method extract;
        Scan(Screen screen, Field messages, Method extract) { this.screen = screen; this.messages = messages; this.extract = extract; }
    }

    private Resolved(Class<?> viewModel, Class<?> gs, Method scopeOf, Method launch, Method getValue,
                     Field id, Field open, Field slots, Field byMe, Field mine, Screen[] screens,
                     Class<?> itemCls, Field itemId, Field itemOpens, Class<?> composableCls, Method clock) {
        this.viewModel = viewModel; this.giveawayState = gs; this.scopeOf = scopeOf; this.launch = launch;
        this.flowGetValue = getValue; this.gsId = id; this.gsOpen = open; this.gsSlots = slots;
        this.gsClaimedByMe = byMe; this.gsIsMine = mine; this.screens = screens;
        this.itemCls = itemCls; this.itemId = itemId; this.itemClaimOpensAt = itemOpens;
        this.composableCls = composableCls; this.clock = clock;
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
        Class<?> item = cl.loadClass(Pins.ITEM);
        Class<?> composable = cl.loadClass(Pins.COMPOSABLE);
        boolean hasComposable = false;
        for (Method m : composable.getDeclaredMethods()) {
            Class<?>[] ps = m.getParameterTypes();
            if (m.getName().equals(Pins.COMPOSABLE_METHOD) && ps.length > 1 && ps[0] == item && ps[1] == gr4
                    && java.lang.reflect.Modifier.isStatic(m.getModifiers())) hasComposable = true;
        }
        if (!hasComposable) throw new IllegalStateException("composable " + Pins.COMPOSABLE + "." + Pins.COMPOSABLE_METHOD + "(uo4, gr4, ...) tidak ditemukan");
        Method clock = cl.loadClass(Pins.CLOCK).getDeclaredMethod(Pins.CLOCK_METHOD);
        if (clock.getReturnType() != long.class || !java.lang.reflect.Modifier.isStatic(clock.getModifiers()))
            throw new IllegalStateException("jam aplikasi " + Pins.CLOCK + "." + Pins.CLOCK_METHOD + " bukan static long");
        clock.setAccessible(true);
        Class<?> err = cl.loadClass(Pins.SERVER_ERROR);
        boolean hasCtor = false;
        for (Constructor<?> c : err.getDeclaredConstructors()) {
            Class<?>[] ps = c.getParameterTypes();
            if (ps.length == 5 && ps[0] == Integer.class && ps[1] == Integer.class
                    && ps[2] == String.class && ps[3] == String.class && ps[4] == String.class) hasCtor = true;
        }
        if (!hasCtor) throw new IllegalStateException(Pins.SERVER_ERROR + "(Integer, Integer, String, String, String) tidak ditemukan");
        Resolved res = new Resolved(g3c, gr4, scopeOf, launch, getValue,
                typed(gr4, Pins.GS_ID, long.class), typed(gr4, Pins.GS_OPEN, boolean.class),
                typed(gr4, Pins.GS_SLOTS_LEFT, int.class), typed(gr4, Pins.GS_CLAIMED_BY_ME, boolean.class),
                typed(gr4, Pins.GS_IS_MINE, boolean.class), screens,
                item, typed(item, Pins.ITEM_ID, long.class), typed(item, Pins.ITEM_CLAIM_OPENS_AT, String.class),
                composable, clock);
        res.serverError = err;
        try {
            Screen target = null;
            for (Screen sc : screens) if (Pins.GIVEAWAY_SCAN_SCREEN.equals(sc.label)) target = sc;
            if (target == null) throw new IllegalStateException("layar " + Pins.GIVEAWAY_SCAN_SCREEN + " tidak ada");
            Class<?> stateCls = cl.loadClass(Pins.SCREENS[java.util.Arrays.asList(screens).indexOf(target)].state);
            Field messages = stateCls.getDeclaredField(Pins.GS_MESSAGES);
            if (!java.util.List.class.isAssignableFrom(messages.getType())) throw new IllegalStateException(stateCls.getName() + "." + Pins.GS_MESSAGES + " bukan List");
            messages.setAccessible(true);
            Class<?> message = cl.loadClass(Pins.MESSAGE);
            Method extract = cl.loadClass(Pins.GIVEAWAY_EXTRACTOR).getDeclaredMethod(Pins.GIVEAWAY_EXTRACTOR_METHOD, message);
            if (!java.lang.reflect.Modifier.isStatic(extract.getModifiers()) || extract.getReturnType() != item)
                throw new IllegalStateException(Pins.GIVEAWAY_EXTRACTOR + "." + Pins.GIVEAWAY_EXTRACTOR_METHOD + " bukan static " + Pins.ITEM);
            extract.setAccessible(true);
            res.scan = new Scan(target, messages, extract);
        } catch (Throwable t) {
            res.scanError = String.valueOf(t);
        }
        return res;
    }
}
