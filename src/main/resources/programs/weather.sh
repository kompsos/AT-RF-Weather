#!/bin/sh
# Weather from the instruments at the serial ports of this computer. Installed from the AT/RF Weather Suite disc.
[ -d /mnt/atrf/weather ] || { echo "weather: this computer has no AT/RF Weather. The game needs that mod" >&2; exit 1; }
W=/mnt/atrf/weather
B=/usr/lib/atrf-weather
say() { echo "weather: $1" >&2; exit 1; }
of() { sed -n "s/^$1 //p" $W/info; }
part() { grep -qx $1 $B/installed || say "the $1 part is not installed. It is on the Weather Suite disc: sh /drives/cd/install"; }
problem() {
	case "$1" in
	none) say "$2" ;;
	off) say "the radar is switched off" ;;
	no-dish) say "the radar needs a finished WSR-88D dish within 64 blocks" ;;
	no-weather) say "there is no weather in this world" ;;
	away) say "the instrument is too far away to answer" ;;
	esac
}
needs_station() { problem "$(of station)" "no weather instrument. Put a serial port on a radar, a weather station or a weather transmitter and connect it to a com port"; }
needs_radar() { problem "$(of radar)" "no radar. Put a serial port on a radar and connect it to a com port"; }
needs_transmitter() { [ "$(of transmitter)" != none ] || say "no weather transmitter on a serial port"; }
what=$1
[ $# = 0 ] || shift
case "$what" in
""|screen) part screen
	exec $B/weather "$@" ;;
speed) part screen; exec $B/weather speed ;;
now) part reports; needs_station
	awk '$1 == "temperature" { print "temperature  " $2 " F" } $1 == "dewpoint" { print "dew point    " $2 " F" } $1 == "humidity" { print "humidity     " $2 "%" }
		$1 == "pressure" { print "pressure     " $2 " hPa" } $1 == "wind" { w = $2 } $1 == "from" { print "wind         " w " mph from " $2 " degrees" } $1 == "falling" { print "falling      " $2 }' $W/now ;;
storms) part reports; needs_radar
	grep -q . $W/storms || { echo "No storms in range."; exit 0; }
	awk 'BEGIN { print "kind         east   south   moves east  south/min   stage   wind" } NF > 6 { printf "%-10s %6d  %6d       %6d     %6d       %d   %4d\n", $1, $2, $3, $4, $5, $6, $7 }' $W/storms ;;
alerts) part reports; needs_station
	grep -q . $W/alerts || { echo "No warnings."; exit 0; }
	awk -F"|" 'NF > 2 { print toupper($2) "\n" $3 "\n" }' $W/alerts ;;
heard) part radio
	[ "$(of receiver)" != none ] || say "no weather receiver on a serial port"
	cat $W/heard ;;
forecast) part forecast
	[ "$(of heavy)" = 1 ] || say "the forecast model needs a server with a server processor and at least 64 MB of memory"
	needs_radar
	exec $B/forecast "$@" ;;
say) part radio; needs_transmitter
	echo "say $*" > $W/control
	[ $# = 0 ] && echo "The message is gone." || echo "It is read in every round." ;;
on|off) part radio; needs_transmitter; echo $what > $W/control; echo "The transmitter is $what." ;;
tune) part radio; needs_transmitter
	case "$1" in 162[45][0257][05]) echo "tune $1" > $W/control; echo "$1 kHz" ;; *) say "use weather tune 162400, up to 162550 in steps of 25" ;; esac ;;
*) cat <<'T'
weather                  the screen: weather, radar, storms, forecast, radio
weather now              the weather at the instrument
weather storms           storms that the radar sees
weather alerts           warnings for this area
weather forecast         works out a forecast, on a server
weather forecast auto &  does it again every two minutes
weather say Hello        a message that the transmitter reads. Nothing after say takes it away
weather on, weather off  the transmitter
weather tune 162400      its channel
weather speed            how fast this computer draws each page
weather heard            what a connected weather receiver heard
T
	;;
esac
