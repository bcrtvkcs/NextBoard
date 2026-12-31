# A date and a time typed in English, offered in Persian: needs both layouts in Gboard, the English one on. The first button is tapped. Good in try.log: "date: " and "time: " with places, "text [on ۹ دی ۱۴۰۵]" and "text [at ۵:۳۰ عصر]"
start() { field --ei type 1 --es text "$1"; shown || field --ei type 1 --es text "$1"; shown || exit 4; }
start "on 30 Dec 202"; tap 85 1920 "?123" 0.6; tap 594 1508 6 1; shot; log -t nbfield "date: $(where "۹ دی ۱۴۰۵") and $(where "۱۴۰۵/۱۰/۹")"; press "۹ دی ۱۴۰۵" 0.8; shot
start "at 5:30 p"; tap 848 1785 m 1; shot; log -t nbfield "time: $(where "۵:۳۰ عصر") and $(where "۱۷:۳۰")"; press "۵:۳۰ عصر" 0.8
