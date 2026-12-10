#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
javac --release 11 -encoding UTF-8 -d "$work" app/src/main/java/com/euy/wifi/core/*.java tests/CoreTest.java tests/ScanSummaryTest.java tests/StationInputTest.java tests/Mt7601Test.java tests/ProbeEvidenceTest.java tests/ScanCatalogTest.java tests/ReconnectPolicyTest.java tests/SessionBudgetTest.java tests/Mt7601WireTest.java tests/Mt7601McuTest.java tests/Mt7601CommandTest.java tests/AdapterRegistryTest.java tests/Rtl8188WireTest.java tests/Mt7601EfuseTest.java tests/Mt7601BringupTest.java tests/Mt7601PostBootTest.java tests/Mt7601RfPlanTest.java
java -cp "$work" CoreTest

java -cp "$work" ScanSummaryTest

java -cp "$work" StationInputTest

java -cp "$work" Mt7601Test

java -cp "$work" ProbeEvidenceTest

java -cp "$work" ScanCatalogTest

java -cp "$work" ReconnectPolicyTest

java -cp "$work" SessionBudgetTest

java -cp "$work" Mt7601WireTest

java -cp "$work" Mt7601McuTest

java -cp "$work" Mt7601CommandTest

java -cp "$work" AdapterRegistryTest

java -cp "$work" Rtl8188WireTest

java -cp "$work" Mt7601EfuseTest

java -cp "$work" Mt7601BringupTest

java -cp "$work" Mt7601PostBootTest

java -cp "$work" Mt7601RfPlanTest
