package dev.wrench.donghiveclaim;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Memuat dan memvalidasi semua kelas/field/metode airdrop yang dipin. Gagal sedikit saja -> exception -> fitur airdrop mati (giveaway tidak terpengaruh). */
final class AirdropResolved {
    final Class<?> embedCls, stateCls, resultCls, clickCls, errorCls;
    final Method composable, click, clock;
    final Field embedId, embedOpensAt, embedClosesAt;
    final Field stateStatus, stateEligible, stateClaimedByMe, stateMyExp;
    /** Penjaga layar "Terlalu Banyak Permintaan" (opsional): null bila pin vv4.b/mx tidak cocok; airdrop tetap jalan tanpa penjaga. */
    final Method dialogBus;
    final Class<?> dialogCls;
    final String guardError;

    private AirdropResolved(Class<?> embedCls, Class<?> stateCls, Class<?> resultCls, Class<?> clickCls, Class<?> errorCls,
                            Method composable, Method click, Method clock,
                            Field embedId, Field embedOpensAt, Field embedClosesAt,
                            Field stateStatus, Field stateEligible, Field stateClaimedByMe, Field stateMyExp,
                            Method dialogBus, Class<?> dialogCls, String guardError) {
        this.embedCls = embedCls; this.stateCls = stateCls; this.resultCls = resultCls; this.clickCls = clickCls; this.errorCls = errorCls;
        this.composable = composable; this.click = click; this.clock = clock;
        this.embedId = embedId; this.embedOpensAt = embedOpensAt; this.embedClosesAt = embedClosesAt;
        this.stateStatus = stateStatus; this.stateEligible = stateEligible;
        this.stateClaimedByMe = stateClaimedByMe; this.stateMyExp = stateMyExp;
        this.dialogBus = dialogBus; this.dialogCls = dialogCls; this.guardError = guardError;
    }

    private static Field typed(Class<?> c, String name, Class<?> type) throws Exception {
        Field f = c.getDeclaredField(name);
        if (f.getType() != type) {
            throw new IllegalStateException(c.getName() + "." + name + " bertipe " + f.getType().getName() + ", diharapkan " + type.getName());
        }
        f.setAccessible(true);
        return f;
    }

    static AirdropResolved resolve(ClassLoader cl) throws Exception {
        Class<?> embed = cl.loadClass(Pins.AIRDROP_EMBED);
        Class<?> state = cl.loadClass(Pins.AIRDROP_STATE);
        Class<?> result = cl.loadClass(Pins.AIRDROP_RESULT);
        Class<?> clickCls = cl.loadClass(Pins.AIRDROP_CLICK);
        Class<?> composer = cl.loadClass(Pins.AIRDROP_COMPOSER);
        if (!clickCls.isInterface()) throw new IllegalStateException(Pins.AIRDROP_CLICK + " bukan interface");

        Method composable = cl.loadClass(Pins.AIRDROP_COMPOSABLE).getDeclaredMethod(Pins.AIRDROP_COMPOSABLE_METHOD,
                embed, state, result, String.class, boolean.class, clickCls, composer, int.class);
        if (!Modifier.isStatic(composable.getModifiers()) || composable.getReturnType() != void.class) {
            throw new IllegalStateException("composable " + Pins.AIRDROP_COMPOSABLE + "." + Pins.AIRDROP_COMPOSABLE_METHOD + " bukan static void");
        }
        composable.setAccessible(true);

        Method click = clickCls.getMethod(Pins.AIRDROP_CLICK_METHOD);
        if (click.getReturnType() != Object.class) {
            throw new IllegalStateException(Pins.AIRDROP_CLICK + "." + Pins.AIRDROP_CLICK_METHOD + " tidak mengembalikan Object");
        }
        click.setAccessible(true);

        Method clock = cl.loadClass(Pins.CLOCK).getDeclaredMethod(Pins.CLOCK_METHOD);
        if (clock.getReturnType() != long.class || !Modifier.isStatic(clock.getModifiers())) {
            throw new IllegalStateException("jam aplikasi " + Pins.CLOCK + "." + Pins.CLOCK_METHOD + " bukan static long");
        }
        clock.setAccessible(true);

        Class<?> err = cl.loadClass(Pins.SERVER_ERROR);
        boolean hasCtor = false;
        for (java.lang.reflect.Constructor<?> c : err.getDeclaredConstructors()) {
            Class<?>[] ps = c.getParameterTypes();
            if (ps.length == 5 && ps[0] == Integer.class && ps[1] == Integer.class
                    && ps[2] == String.class && ps[3] == String.class && ps[4] == String.class) hasCtor = true;
        }
        if (!hasCtor) throw new IllegalStateException(Pins.SERVER_ERROR + "(Integer, Integer, String, String, String) tidak ditemukan");

        // Penjaga layar penolakan laju: opsional. Gagal -> dicatat, airdrop tetap jalan (hanya tanpa penekan layar).
        Method dialogBus = null;
        Class<?> dialogCls = null;
        String guardError = null;
        try {
            Class<?> base = cl.loadClass(Pins.DIALOG_BASE);
            Class<?> dialog = cl.loadClass(Pins.RATE_LIMIT_DIALOG);
            if (!base.isAssignableFrom(dialog)) throw new IllegalStateException(Pins.RATE_LIMIT_DIALOG + " bukan turunan " + Pins.DIALOG_BASE);
            Method bus = cl.loadClass(Pins.DIALOG_BUS).getDeclaredMethod(Pins.DIALOG_BUS_METHOD, base);
            if (Modifier.isStatic(bus.getModifiers()) || bus.getReturnType() != void.class) {
                throw new IllegalStateException(Pins.DIALOG_BUS + "." + Pins.DIALOG_BUS_METHOD + " bukan metode instance void");
            }
            bus.setAccessible(true);
            dialogBus = bus;
            dialogCls = dialog;
        } catch (Throwable t) {
            guardError = String.valueOf(t);
        }

        return new AirdropResolved(embed, state, result, clickCls, err, composable, click, clock,
                typed(embed, Pins.AIRDROP_EMBED_ID, String.class),
                typed(embed, Pins.AIRDROP_EMBED_OPENS_AT, String.class),
                typed(embed, Pins.AIRDROP_EMBED_CLOSES_AT, String.class),
                typed(state, Pins.AIRDROP_STATE_STATUS, String.class),
                typed(state, Pins.AIRDROP_STATE_ELIGIBLE, boolean.class),
                typed(state, Pins.AIRDROP_STATE_CLAIMED_BY_ME, boolean.class),
                typed(state, Pins.AIRDROP_STATE_MY_EXP, int.class),
                dialogBus, dialogCls, guardError);
    }
}
