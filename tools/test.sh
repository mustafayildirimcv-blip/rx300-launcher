#!/bin/bash
# Android gerektirmeyen bütün testler. Veri dosyaları: RX_DATA (varsayılan ~/rx-data): roads.bin, adres_oberbayern_v2.bin
cd "$(dirname "$0")/.."
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
O=$(mktemp -d)
S=${SRC:-src}/tr/rx300/launcher
javac -encoding UTF-8 -nowarn -d "$O" $S/VoiceCmd.java $S/CanDecoder.java $S/AddressIndex.java $S/RoadIndex.java $S/RxLog.java $S/ParkData.java $S/MapData.java $S/Dims.java $S/Sun.java $S/RouteGraph.java $S/RoutePlan.java $S/NavSession.java $S/FuelData.java $S/TunnelMode.java $S/AudioTour.java $S/HorizonBend.java $S/Lang.java $S/UfukLabels.java test/tr/rx300/launcher/*.java 2>&1 | grep -v -E "^Note|Picked"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$O" tr.rx300.launcher.AllTests
r=$?
rm -rf "$O"
exit $r
