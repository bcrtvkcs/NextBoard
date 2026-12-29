# NextBoard in Gboard's menu, beside the dots, and from there the calculator. Then the Edit page: to the start, delete forward, all of it copied. Good in try.log: "text [√9+2=5]" and "text [9+2=5] 5-5"
field --ei type 1 --es text ""; shown || field --ei type 1 --es text ""; shown || exit 4
tap 62 1366 "the menu" 1.2; shot; press NextBoard 0.8; shot; press Calculator 0.6
for k in √ 9 "[+]" 2; do press "$k" 0.2; done; shot; press "√9[+]2=5" 0.6; press ABC 0.6; shot; shown || exit 4
tap 62 1366 "the menu" 1.2; press NextBoard 0.8; press Edit 0.6; press "Text start" 0.4; press Del 0.4; press "Text end" 0.4; press ABC 0.6; shown || exit 4
