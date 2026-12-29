# Ctrl from our page with Gboard's own letter, then the page in landscape. Good: a line "text [one two/three four] 0-18" in try.log
field --ei type 1; shown || field --ei type 1
home 0.6; press Keys 0.6; press Ctrl 0.4; press ABC 0.8; shot; tap 108 1640 "the letter a" 0.6; shot
wm size 2000x1080 -d $D; sleep 1.5; input -d $D tap 900 250; sleep 1; home 0.8; press Keys 0.6; shot; shown || exit 4
