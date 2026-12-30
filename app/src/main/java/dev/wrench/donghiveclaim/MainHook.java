package dev.wrench.donghiveclaim;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class MainHook implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!Pins.PACKAGE.equals(lpparam.packageName)) return;
        // Dua fitur dipasang terpisah: kalau salah satu menolak (pin tidak cocok), yang lain tetap jalan.
        try {
            Resolved resolved = Resolved.resolve(lpparam.classLoader);
            new Claimer(resolved).install();
        } catch (Throwable t) {
            XposedBridge.log("[DonghiveClaim] MENOLAK giveaway (build tidak cocok dengan pin): " + t);
        }
        try {
            AirdropResolved airdrop = AirdropResolved.resolve(lpparam.classLoader);
            new AirdropClaimer(airdrop).install();
        } catch (Throwable t) {
            XposedBridge.log("[DonghiveClaim] MENOLAK airdrop (build tidak cocok dengan pin): " + t);
        }
    }
}
