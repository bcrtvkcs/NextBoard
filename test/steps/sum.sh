# The calculator: 1+8 on the page with the numbers. In the toolbar its result, the sum with it, and still our own button; a tap writes one of them. In a password field nothing. Needs an English layout. Good in try.log: "ours: " with a place, "text [1+8=9]", "text [9]", then "text [1+8]" and "in a password: none"
sum() { tap 85 1920 "?123" 0.6; tap 54 $1 1 0.3; tap 702 1665 + 0.3; tap 810 $1 8 0.6; }
field --ei type 1 --es text ""; shown || field --ei type 1 --es text ""; shown || exit 4
sum 1540; shot; log -t nbfield "ours: $(where "Computer keys")"; press "1[+]8=9" 0.8; shot
field --ei type 1 --es text ""; shown || exit 4
sum 1540; press "= 9" 0.8; shown || exit 4
field --ei type 129 --es text ""; shown || exit 4
sum 1440; log -t nbfield "in a password: $(w=$(where "= [0-9]+"); echo ${w:-none})"
