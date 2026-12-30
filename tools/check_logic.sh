#!/usr/bin/env sh
# Menjalankan pemeriksaan logika murni airdrop di JVM biasa (tanpa Android/Xposed). Butuh JDK 17+.
set -e
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
javac -d "$out" app/src/main/java/dev/wrench/donghiveclaim/AirdropLogic.java app/src/test/java/dev/wrench/donghiveclaim/AirdropLogicCheck.java
java -cp "$out" dev.wrench.donghiveclaim.AirdropLogicCheck
