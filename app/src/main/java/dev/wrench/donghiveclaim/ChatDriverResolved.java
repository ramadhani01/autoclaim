package dev.wrench.donghiveclaim;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Memuat dan memvalidasi pin auto scroll. Gagal sedikit saja -> exception -> fitur scroll mati (giveaway/airdrop tidak terpengaruh). */
final class ChatDriverResolved {
    final Class<?> clickCls;
    final Method pill, click;

    private ChatDriverResolved(Class<?> clickCls, Method pill, Method click) {
        this.clickCls = clickCls; this.pill = pill; this.click = click;
    }

    static ChatDriverResolved resolve(ClassLoader cl) throws Exception {
        Class<?> screen = cl.loadClass(Pins.SCROLL_SCREEN);
        Class<?> vm = cl.loadClass(Pins.SCROLL_SCREEN_VM);
        Class<?> clickCls = cl.loadClass(Pins.AIRDROP_CLICK);
        Class<?> modifier = cl.loadClass(Pins.MODIFIER);
        Class<?> composer = cl.loadClass(Pins.AIRDROP_COMPOSER);
        if (!clickCls.isInterface()) throw new IllegalStateException(Pins.AIRDROP_CLICK + " bukan interface");

        Method pill = screen.getDeclaredMethod(Pins.PILL_COMPOSABLE_METHOD,
                boolean.class, int.class, long.class, clickCls, modifier, composer, int.class);
        if (!Modifier.isStatic(pill.getModifiers()) || pill.getReturnType() != void.class) {
            throw new IllegalStateException("pil " + Pins.SCROLL_SCREEN + "." + Pins.PILL_COMPOSABLE_METHOD + " bukan static void");
        }
        pill.setAccessible(true);

        // Ikat d91 ke layar chat global: ada metode q dengan parameter pertama = view model chat global.
        boolean tiedToChat = false;
        for (Method m : screen.getDeclaredMethods()) {
            Class<?>[] ps = m.getParameterTypes();
            if (m.getName().equals(Pins.SCROLL_SCREEN_METHOD) && Modifier.isStatic(m.getModifiers()) && ps.length > 0 && ps[0] == vm) tiedToChat = true;
        }
        if (!tiedToChat) throw new IllegalStateException(Pins.SCROLL_SCREEN + "." + Pins.SCROLL_SCREEN_METHOD + "(" + Pins.SCROLL_SCREEN_VM + ", ...) tidak ditemukan");

        Method click = clickCls.getMethod(Pins.AIRDROP_CLICK_METHOD);
        if (click.getReturnType() != Object.class) throw new IllegalStateException(Pins.AIRDROP_CLICK + "." + Pins.AIRDROP_CLICK_METHOD + " tidak mengembalikan Object");
        click.setAccessible(true);
        return new ChatDriverResolved(clickCls, pill, click);
    }
}
