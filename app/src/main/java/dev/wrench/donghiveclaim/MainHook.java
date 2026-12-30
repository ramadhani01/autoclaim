package dev.wrench.donghiveclaim;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class MainHook implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Pins.PACKAGE.equals(lpparam.packageName)) return;
        // Tiga fitur dipasang terpisah: kalau salah satu menolak (pin tidak cocok), yang lain tetap jalan.
        Claimer giveaway = null;
        AirdropClaimer airdrop = null;
        try {
            Resolved resolved = Resolved.resolve(lpparam.classLoader);
            giveaway = new Claimer(resolved);
            giveaway.install();
        } catch (Throwable t) {
            giveaway = null;
            XposedBridge.log("[DonghiveClaim] MENOLAK giveaway (build tidak cocok dengan pin): " + t);
        }
        try {
            AirdropResolved resolved = AirdropResolved.resolve(lpparam.classLoader);
            airdrop = new AirdropClaimer(resolved);
            airdrop.install();
        } catch (Throwable t) {
            airdrop = null;
            XposedBridge.log("[DonghiveClaim] MENOLAK airdrop (build tidak cocok dengan pin): " + t);
        }
        try {
            ChatDriverResolved resolved = ChatDriverResolved.resolve(lpparam.classLoader);
            new ChatDriver(resolved, giveaway, airdrop).install();
        } catch (Throwable t) {
            XposedBridge.log("[DonghiveClaim] MENOLAK auto scroll (build tidak cocok dengan pin): " + t);
        }
    }
}
