#!/usr/bin/env sh
# Menjalankan pemeriksaan logika murni (airdrop dan scroll) di JVM biasa (tanpa Android/Xposed). Butuh JDK 17+.
set -e
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
src=app/src/main/java/dev/wrench/donghiveclaim
tst=app/src/test/java/dev/wrench/donghiveclaim
if command -v javac >/dev/null 2>&1; then JAVAC=javac; else JAVAC="java -m jdk.compiler/com.sun.tools.javac.Main"; fi
$JAVAC -d "$out" $src/AirdropLogic.java $tst/AirdropLogicCheck.java $src/ScrollLogic.java $tst/ScrollLogicCheck.java $src/ServerCooldown.java $tst/ServerCooldownCheck.java
java -cp "$out" dev.wrench.donghiveclaim.AirdropLogicCheck
java -cp "$out" dev.wrench.donghiveclaim.ScrollLogicCheck
java -cp "$out" dev.wrench.donghiveclaim.ServerCooldownCheck
