/* The weather on the screen: now, radar, storms, forecast and radio. Escape leaves. */
#include <minestone.h>

#define CELLS 96
#define HEADER 48
#define SIZE (HEADER + CELLS * CELLS * 2)
#define W "/mnt/atrf/weather/"
#define MAP "/tmp/forecast.map"
#define HIGH 28 /* of the bar at the top */
enum { NOW, RADAR, STORMS, FORECAST, RADIO, TABS };
static const char *TAB[] = {"Weather", "Radar", "Storms", "Forecast", "Radio"};
static int tab, velocity, future, futures, cell, left, colors, sweep, radar_ok, type_n, storm_n, asked;
static float blocks = 42.7f, minutes = 1;
static unsigned char raw[SIZE + 1], shown[CELLS * CELLS], *map;
static char info[400], now_[600], storms[3000], alerts[4000], said[2000], heard[6000], typed[200];
static struct storm { char kind[12]; int x, z, vx, vz, stage, wind, width; } storm[24];

static int slurp(const char *name, void *to, int most) {
	int fd = open(name, O_RDONLY), n, all = 0;
	if (fd < 0) return 0;
	while (all < most && (n = read(fd, (char *)to + all, most - all)) > 0) all += n;
	close(fd);
	return all;
}
static void words(const char *name, char *to, int most) { int n = slurp(name, to, most - 1); to[n] = 0; }
static void command(const char *what, const char *more) {
	char s[260];
	int fd = open(W "control", O_WRONLY);
	if (fd < 0) return;
	snprintf(s, sizeof s, "%s %s\n", what, more);
	write(fd, s, strlen(s));
	close(fd);
}
/* The rest of the line that starts with a word */
static char *value(const char *in, const char *word) {
	static char out[4][60];
	static int turn;
	char *to = out[turn = (turn + 1) & 3];
	int n = strlen(word), i;
	const char *p = in;
	*to = 0;
	while (p && *p) {
		if (!strncmp(p, word, n) && p[n] == ' ') {
			for (p += n + 1, i = 0; i < 59 && *p && *p != '\n'; i++) to[i] = *p++;
			to[i] = 0;
			return to;
		}
		p = strchr(p, '\n');
		if (p) p++;
	}
	return to;
}
static int number(const char *in, const char *word) { return atoi(value(in, word)); }
static int either(int many, int few) { return colors ? many : few; }

/* What the radar sees, from drizzle to hail */
static int echo(int dbz) {
	static unsigned char ramp[16];
	if (!ramp[15]) {
		static const unsigned char MANY[] = {0, 0, 238, 23, 29, 34, 40, 46, 226, 220, 208, 196, 160, 201, 129, 231};
		int i;
		for (i = 0; i < 16; i++) ramp[i] = colors ? MANY[i] : i < 3 ? BLACK : i < 6 ? DARK : i < 9 ? GREEN : i < 11 ? YELLOW : i < 13 ? RED : PURPLE;
		if (screen_colors < 16) for (i = 0; i < 16; i++) ramp[i] = i < 3 ? BLACK : i < 7 ? DARK : i < 10 ? GRAY : WHITE;
		ramp[0] = ramp[1] = BLACK;
	}
	return ramp[dbz >= 75 ? 15 : dbz / 5];
}
/* Green comes nearer, red goes away */
static int way(int v) {
	int speed = abs(v - 128), step = speed < 5 ? 0 : speed < 15 ? 1 : speed < 30 ? 2 : speed < 50 ? 3 : speed < 80 ? 4 : 5;
	if (!v) return BLACK;
	if (!colors) return !step ? DARK : v < 128 ? GREEN : RED;
	return !step ? 240 : v < 128 ? RGB(step == 5 ? 3 : 0, step, step == 5 ? 5 : 0) : RGB(step, step == 5 ? 4 : 0, step == 5 ? 1 : 0);
}
static void take(void) {
	char *p;
	words(W "info", info, sizeof info);
	words(W "now", now_, sizeof now_);
	words(W "storms", storms, sizeof storms);
	words(W "alerts", alerts, sizeof alerts);
	if (tab == FORECAST || !said[0]) words(W "forecast", said, sizeof said);
	if (tab == RADIO) words(W "heard", heard, sizeof heard);
	for (storm_n = 0, p = storms; storm_n < 24 && p && *p; storm_n++) {
		struct storm *s = storm + storm_n;
		if (sscanf(p, "%11s %d %d %d %d %d %d %d", s->kind, &s->x, &s->z, &s->vx, &s->vz, &s->stage, &s->wind, &s->width) != 8) break;
		p = strchr(p, '\n');
		if (p) p++;
	}
	if (tab == RADAR) {
		int cells, between;
		if (slurp(W "radar", raw, SIZE) == SIZE && sscanf((char *)raw, "WX %d %f %d %d", &cells, &blocks, &between, &sweep) == 4 && cells == CELLS) radar_ok = 1;
		else radar_ok = 0;
	}
}
static void load_map(void) {
	static unsigned char head[HEADER + 1];
	int fd = open(MAP, O_RDONLY), n = 0;
	futures = 0;
	if (fd < 0) return;
	if (read(fd, head, HEADER) == HEADER && sscanf((char *)head, "FX %d %f", &n, &minutes) == 2 && n > 0 && n <= 12) {
		int all = 0, m;
		if (!map) map = malloc(12 * CELLS * CELLS);
		while (all < n * CELLS * CELLS && (m = read(fd, map + all, n * CELLS * CELLS - all)) > 0) all += m;
		if (all == n * CELLS * CELLS) futures = n;
	}
	close(fd);
	if (future > futures) future = futures;
}
static void button(int x, int y, int w, const char *label, int on) {
	fill(x, y, w, 20, on ? PAPER : GRAY); fill(x, y, w, 1, WHITE); fill(x, y + 19, w, 1, BLACK);
	text(x + (w - (int)strlen(label) * 8) / 2, y + 2, BLACK, CLEAR, label);
}
static void top(void) {
	int i;
	fill(0, 0, screen_w, HIGH, NAVY);
	for (i = 0; i < TABS; i++) button(4 + i * 84, 4, 80, TAB[i], i == tab);
	button(screen_w - 60, 4, 56, "Leave", 0);
}
static void bottom(const char *s) { fill(0, screen_h - 18, screen_w, 18, NAVY); text(8, screen_h - 17, WHITE, CLEAR, s); }
/* Text that goes on in the next line. Returns where the next one starts. */
static int block(int x, int y, int wide, int most, int ink, const char *s) {
	int cols = wide / 8;
	while (*s && y + 16 <= most) {
		int n = 0, cut = 0;
		while (s[n] && s[n] != '\n' && n < cols) { if (s[n] == ' ') cut = n; n++; }
		if (s[n] && s[n] != '\n' && s[n] != ' ' && cut) n = cut;
		text_n(x, y, ink, CLEAR, s, n);
		s += n;
		while (*s == ' ') s++;
		if (*s == '\n') s++;
		y += 16;
	}
	return y;
}
static const char *trouble(const char *state, const char *none) {
	if (!strcmp(state, "none")) return none;
	if (!strcmp(state, "off")) return "The radar is switched off.";
	if (!strcmp(state, "no-dish")) return "The radar needs a finished WSR-88D dish within 64 blocks.";
	if (!strcmp(state, "no-weather")) return "There is no weather in this world.";
	if (!strcmp(state, "away")) return "The instrument is too far away to answer.";
	return "The radar starts. A turn takes six seconds.";
}
static int warnings(int x, int y, int wide, int most) {
	char *p = alerts;
	while (*p && y + 40 < most) {
		char *title = strchr(p, '|'), *more = title ? strchr(title + 1, '|') : NULL, *end = more ? strchr(more, '\n') : NULL;
		char s[500];
		int n;
		if (!end) break;
		fill(x, y, wide, 20, p[2] == 'A' ? ORANGE : RED);
		text_n(x + 8, y + 2, WHITE, CLEAR, title + 1, more - title - 1);
		n = end - more - 1; if (n > 499) n = 499;
		memcpy(s, more + 1, n); s[n] = 0;
		y = block(x + 8, y + 24, wide - 16, most, WHITE, s) + 8;
		p = end + 1;
	}
	return y;
}
static void row(int y, const char *name, const char *what) { text(24, y, either(250, GRAY), CLEAR, name); text(150, y, WHITE, CLEAR, what); }
static void weather(void) {
	static const char *WINDS[] = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
	char s[90];
	const char *state = value(info, "station");
	int x = screen_w - 110, y = HIGH + 90, wind = number(now_, "wind"), from = number(now_, "from"), r = 62;
	fill(0, HIGH, screen_w, screen_h - HIGH, BLACK);
	bottom("1 to 5 or a click: other pages. Esc leaves");
	if (strcmp(state, "on")) {
		block(24, HIGH + 30, screen_w - 48, screen_h - 20, WHITE, trouble(state, "No weather instrument. Put a serial port on a radar, a weather station or a weather transmitter, and connect it to a com port."));
		return;
	}
	sprintf(s, "%d F", number(now_, "temperature")); row(HIGH + 20, "Temperature", s);
	sprintf(s, "%d F", number(now_, "dewpoint")); row(HIGH + 40, "Dew point", s);
	sprintf(s, "%d%%", number(now_, "humidity")); row(HIGH + 60, "Humidity", s);
	sprintf(s, "%s hPa", value(now_, "pressure")); row(HIGH + 80, "Pressure", s);
	sprintf(s, "%d mph from the %s", wind, WINDS[(from + 22) / 45 & 7]); row(HIGH + 100, "Wind", s);
	{ const char *falls = value(now_, "falling"); row(HIGH + 120, "Falling", !strcmp(falls, "none") ? "nothing" : falls); }
	{ int i; double a = from * 3.14159 / 180;
		for (i = 0; i < 48; i++) line(x + r * sin(i * .1309), y - r * cos(i * .1309), x + r * sin((i + 1) * .1309), y - r * cos((i + 1) * .1309), GRAY);
		text(x - 4, y - r - 17, GRAY, CLEAR, "N"); text(x - 4, y + r + 2, GRAY, CLEAR, "S"); text(x + r + 5, y - 8, GRAY, CLEAR, "E"); text(x - r - 13, y - 8, GRAY, CLEAR, "W");
		if (wind > 1) { /* The arrow points where the wind goes. */
			int hx = x - 48 * sin(a), hy = y + 48 * cos(a);
			for (i = -1; i < 2; i++) line(x + 48 * sin(a) + i, y - 48 * cos(a), hx + i, hy, CYAN);
			line(hx, hy, hx + 16 * sin(a + .5), hy - 16 * cos(a + .5), CYAN); line(hx, hy, hx + 16 * sin(a - .5), hy - 16 * cos(a - .5), CYAN);
		}
	}
	y = HIGH + 180;
	if (!alerts[0]) text(24, y, either(46, GREEN), CLEAR, "No warnings for this area.");
	else warnings(16, y, screen_w - 32, screen_h - 20);
}
/* A place on the radar picture. Blocks go to the east and to the south. */
static int px(float x) { return left + (x / blocks + CELLS / 2) * cell; }
static int py(float z) { return HIGH + 4 + (z / blocks + CELLS / 2) * cell; }
static void inside(int x, int y, int to_x, int to_y, int color) {
	int wide = CELLS * cell;
	if (x < left || to_x < left || y < HIGH + 4 || to_y < HIGH + 4 || x >= left + wide || to_x >= left + wide || y >= HIGH + 4 + wide || to_y >= HIGH + 4 + wide) return;
	line(x, y, to_x, to_y, color);
}
static void radar(int all) {
	int x, z, i, k, side = left + CELLS * cell + 12, ring;
	unsigned char *p = future ? map + (future - 1) * CELLS * CELLS : raw + HEADER + (velocity ? CELLS * CELLS : 0);
	char s[60];
	if (!radar_ok && !future) {
		fill(0, HIGH, screen_w, screen_h - HIGH, BLACK);
		block(24, HIGH + 30, screen_w - 48, screen_h - 20, WHITE, trouble(value(info, "radar"), "No radar. Put a serial port on a radar and connect it to a com port."));
		bottom("Esc leaves");
		memset(shown, 254, sizeof shown);
		return;
	}
	if (all) { fill(0, HIGH, screen_w, screen_h - HIGH, BLACK); memset(shown, BLACK, sizeof shown); }
	for (z = 0; z < CELLS; z++) for (x = 0; x < CELLS; x = k) {
		int c = velocity && !future ? way(p[z * CELLS + x]) : echo(p[z * CELLS + x]), change = 0;
		for (k = x; k < CELLS && (velocity && !future ? way(p[z * CELLS + k]) : echo(p[z * CELLS + k])) == c; k++) if (shown[z * CELLS + k] != c) { change = 1; shown[z * CELLS + k] = c; }
		if (change) fill(left + x * cell, HIGH + 4 + z * cell, (k - x) * cell, cell, c);
	}
	ring = blocks * CELLS / 6;
	for (i = 1; i <= 3; i++) for (k = 0; k < 60; k++) if (k & 1) {
		float a = k * .10472f, b = a + .10472f;
		inside(px(i * ring * .99f * sin(a)), py(i * ring * .99f * cos(a)), px(i * ring * .99f * sin(b)), py(i * ring * .99f * cos(b)), either(242, DARK));
	}
	fill(px(0) - 2, py(0) - 2, 5, 5, WHITE);
	if (!future) for (i = 0; i < storm_n; i++) {
		int sx = px(storm[i].x), sy = py(storm[i].z), c = !strcmp(storm[i].kind, "tornado") ? WHITE : CYAN;
		inside(sx - 5, sy, sx + 5, sy, c); inside(sx, sy - 5, sx, sy + 5, c);
		inside(sx, sy, px(storm[i].x + storm[i].vx * 2.f), py(storm[i].z + storm[i].vz * 2.f), c);
		if (!strcmp(storm[i].kind, "tornado")) { inside(sx - 6, sy - 6, sx + 6, sy - 6, RED); inside(sx - 6, sy - 6, sx, sy + 7, RED); inside(sx + 6, sy - 6, sx, sy + 7, RED); }
	}
	for (i = 0; i < storm_n; i++) { /* Lines go over cells, so these are drawn again next time. */
		int cx = storm[i].x / blocks + CELLS / 2, cz = storm[i].z / blocks + CELLS / 2, r = 3 + (abs(storm[i].vx) > abs(storm[i].vz) ? abs(storm[i].vx) : abs(storm[i].vz)) * 2 / blocks;
		for (z = cz - r; z <= cz + r; z++) for (x = cx - r; x <= cx + r; x++) if (x >= 0 && z >= 0 && x < CELLS && z < CELLS) shown[z * CELLS + x] = 254;
	}
	fill(side, HIGH, screen_w - side, screen_h - HIGH - 18, BLACK);
	button(side, HIGH + 6, 104, future ? "Expected" : velocity ? "Velocity" : "Rain", 0);
	if (future) sprintf(s, "in %d min", (int)(future * minutes + .5f)); else sprintf(s, "now, %d deg", sweep);
	text(side, HIGH + 32, WHITE, CLEAR, s);
	sprintf(s, "ring %d", ring); text(side, HIGH + 50, GRAY, CLEAR, s); text(side, HIGH + 66, GRAY, CLEAR, "blocks");
	for (i = 0; i < 13; i++) {
		int v = future || !velocity ? 72 - i * 5 : 0, y = HIGH + 92 + i * 14, f = 90 - i * 15;
		fill(side, y, 20, 14, future || !velocity ? echo(v) : way(128 + f));
		if (!(i & 1)) { sprintf(s, "%d", future || !velocity ? v - 2 : f); text(side + 26, y, WHITE, CLEAR, s); }
	}
	text(side, HIGH + 280, GRAY, CLEAR, future || !velocity ? "dBZ" : "mph away");
	if (alerts[0]) text(side, HIGH + 304, RED, CLEAR, "WARNING");
	bottom(futures ? "V: rain or velocity. Left, right: the forecast. 1 to 5: other pages. Esc" : "V: rain or velocity. 1 to 5: other pages. Esc leaves");
}
static void storm_page(void) {
	static const char *WINDS[] = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
	char s[100];
	int i, y = HIGH + 12;
	fill(0, HIGH, screen_w, screen_h - HIGH, BLACK);
	bottom("Storms that the radar sees, the nearest first. Esc leaves");
	if (strcmp(value(info, "radar"), "on")) { block(24, HIGH + 30, screen_w - 48, screen_h - 20, WHITE, trouble(value(info, "radar"), "No radar. Put a serial port on a radar and connect it to a com port.")); return; }
	text(16, y, GRAY, CLEAR, "Storm       Where          Moves           Wind   Here in"); y += 22;
	if (!storm_n) text(16, y, WHITE, CLEAR, "None in range.");
	for (i = 0; i < storm_n && y < screen_h - 40; i++, y += 18) {
		struct storm *t = storm + i;
		double far = sqrt((double)t->x * t->x + (double)t->z * t->z), speed = sqrt((double)t->vx * t->vx + (double)t->vz * t->vz), when = speed < 20 ? -1 : -((double)t->x * t->vx + (double)t->z * t->vz) / speed / speed, miss = 0;
		char at[20], go[20], in[20];
		if (when > 0) { double a = t->x + t->vx * when, b = t->z + t->vz * when; miss = sqrt(a * a + b * b); }
		sprintf(at, "%d %s", (int)far, WINDS[(int)(atan2(t->x, -t->z) * 4 / 3.14159 + 8.5) & 7]);
		if (speed < 10) strcpy(go, "stays"); else sprintf(go, "%d/min %s", (int)speed, WINDS[(int)(atan2(t->vx, -t->vz) * 4 / 3.14159 + 8.5) & 7]);
		if (when > 0 && miss < 800) sprintf(in, "%d:%02d", (int)when, (int)(when * 60) % 60); else strcpy(in, far < 800 ? "here" : "misses");
		snprintf(s, sizeof s, "%-11s %-14s %-15s %3d    %s", t->kind, at, go, t->wind, in);
		text(16, y, !strcmp(t->kind, "tornado") ? RED : WHITE, CLEAR, s);
	}
}
static int job;
/* Whether a part of the suite is installed */
static int has(const char *part) {
	static char list[100];
	char *p;
	if (!list[0]) words("/usr/lib/atrf-weather/installed", list, sizeof list);
	p = strstr(list, part);
	return p && (p == list || p[-1] == '\n');
}
static int lacks(const char *part, const char *name) {
	char s[200];
	if (has(part)) return 0;
	fill(0, HIGH, screen_w, screen_h - HIGH, BLACK);
	bottom("Esc leaves");
	snprintf(s, sizeof s, "%s is not installed on this computer. Put the Weather Suite disc in the drive and pick Install Weather in the start menu.", name);
	block(24, HIGH + 16, screen_w - 48, screen_h - 20, WHITE, s);
	return 1;
}
static void forecast_page(void) {
	int y = HIGH + 16, heavy = number(info, "heavy");
	if (lacks("forecast", "The forecast model")) return;
	fill(0, HIGH, screen_w, screen_h - HIGH, BLACK);
	bottom(heavy ? "F: work out a new forecast. The radar page shows it with left and right" : "Esc leaves");
	if (!heavy) { block(24, y, screen_w - 48, screen_h - 20, WHITE, "The forecast model needs a server: a computer with a server processor and at least 64 MB of memory. It also needs a radar."); return; }
	button(24, y, 130, asked ? "Working" : "New forecast", asked); y += 34;
	block(24, y, screen_w - 48, screen_h - 20, WHITE, said[0] ? said : "There is no forecast yet. It needs half a minute of radar first.");
}
static void radio_page(void) {
	char s[120], state[8] = "", call[8] = "";
	const char *t = value(info, "transmitter"), *r = value(info, "receiver");
	int khz = 0, y = HIGH + 12;
	if (lacks("radio", "The radio part")) return;
	fill(0, HIGH, screen_w, screen_h - HIGH, BLACK);
	bottom("Type a message and press Enter. An empty one takes it away. Esc leaves");
	if (sscanf(t, "%7s %d %7s", state, &khz, call) == 3) {
		sprintf(s, "Station %s on %d.%03d MHz is %s", call, khz / 1000, khz % 1000, state); text(16, y + 2, WHITE, CLEAR, s);
		button(screen_w - 210, y, 90, strcmp(state, "on") ? "Switch on" : "Switch off", 0); button(screen_w - 112, y, 90, "Channel", 0);
		y += 30;
		text(16, y, GRAY, CLEAR, "Message that is read in every round:"); y += 20;
		fill(16, y, screen_w - 32, 20, PAPER); text(20, y + 2, BLACK, CLEAR, typed + (type_n > screen_w / 8 - 8 ? type_n - screen_w / 8 + 8 : 0));
		y += 32;
	} else { text(16, y, GRAY, CLEAR, "No weather transmitter on a serial port."); y += 24; }
	if (sscanf(r, "%d", &khz) == 1) {
		char *p = heard;
		int room = (screen_h - 24 - y - 20) / 16, n = 0;
		sprintf(s, "Receiver on %d.%03d MHz", khz / 1000, khz % 1000); text(16, y, GRAY, CLEAR, s); y += 20;
		for (; *p; p++) if (*p == '\n') n++;
		for (p = heard; n > room / 2 && *p; p++) if (*p == '\n') n--;
		block(16, y, screen_w - 32, screen_h - 20, WHITE, p);
	} else text(16, y, GRAY, CLEAR, "No weather receiver on a serial port.");
}
static void draw(int all) {
	if (all) top();
	switch (tab) {
	case NOW: weather(); break;
	case RADAR: radar(all); break;
	case STORMS: storm_page(); break;
	case FORECAST: forecast_page(); break;
	case RADIO: radio_page(); break;
	}
	show();
}
static void work(void) {
	if (asked || !has("forecast") || !number(info, "heavy")) return;
	job = fork();
	if (!job) { close(1); close(2); execlp("/usr/bin/weather", "weather", "forecast", (char *)NULL); _exit(1); }
	asked = 1;
}
static void switch_channel(void) {
	char on[8], s[20];
	int khz = 0;
	if (sscanf(value(info, "transmitter"), "%7s %d", on, &khz) != 2) return;
	sprintf(s, "%d", khz >= 162550 ? 162400 : khz + 25);
	command("tune", s);
}
int main(int n, char **arg) {
	struct event e;
	long next = 0;
	int buttons = 0, i, dirty = 1;
	if (n > 1) for (i = 0; i < TABS; i++) if (!strcasecmp(arg[1], TAB[i])) tab = i;
	if (!screen_open()) { puts("weather: this computer has no graphics card. Try: weather now, weather storms, weather alerts"); return 1; }
	colors = screen_colors >= 200;
	cell = (screen_h - HIGH - 28) / CELLS;
	if ((screen_w - 130) / CELLS < cell) cell = (screen_w - 130) / CELLS;
	if (cell < 1) cell = 1;
	left = 6;
	load_map();
	for (;;) {
		while (next_event(&e)) {
			if (e.type == KEY) {
				if (e.keys[0] == 27) {
					if (e.n == 1) goto end;
					if (tab == RADAR && e.keys[2] == 'C' && future < futures) { future++; dirty = 1; }
					if (tab == RADAR && e.keys[2] == 'D' && future > 0) { future--; dirty = 1; }
				} else for (i = 0; i < e.n; i++) {
					int k = e.keys[i];
					if (tab == RADIO && has("radio") && (k < '1' || k > '5' || type_n)) {
						if (k == '\r' || k == '\n') { command("say", typed); type_n = 0; typed[0] = 0; }
						else if ((k == 8 || k == 127) && type_n) typed[--type_n] = 0;
						else if (k >= ' ' && k < 127 && type_n < 198) { typed[type_n++] = k; typed[type_n] = 0; }
						dirty = 1;
					} else if (k >= '1' && k <= '5') { tab = k - '1'; dirty = 2; }
					else if (k == 'v' || k == 'V') { velocity = !velocity; future = 0; dirty = 1; }
					else if ((k == 'f' || k == 'F') && tab == FORECAST) { work(); dirty = 1; }
				}
			} else {
				int press = e.buttons & ~buttons & 1;
				buttons = e.buttons;
				if (!press) continue;
				if (e.y < HIGH) {
					if (e.x >= screen_w - 60) goto end;
					if (e.x >= 4 && (e.x - 4) / 84 < TABS) { tab = (e.x - 4) / 84; dirty = 2; }
				} else if (tab == RADAR && e.x > left + CELLS * cell && e.y < HIGH + 30) { velocity = !velocity; future = 0; dirty = 1; }
				else if (tab == FORECAST && e.x < 160 && e.y < HIGH + 40) { work(); dirty = 1; }
				else if (tab == RADIO && has("radio") && e.y < HIGH + 36 && e.x >= screen_w - 112) switch_channel();
				else if (tab == RADIO && has("radio") && e.y < HIGH + 36 && e.x >= screen_w - 210) command(!strncmp(value(info, "transmitter"), "on", 2) ? "off" : "on", "");
			}
		}
		if (dirty == 2) next = 0;
		if (now() >= next) {
			take();
			if (asked) { int status; if (waitpid(job, &status, 1) == job) { asked = 0; load_map(); words(W "forecast", said, sizeof said); } }
			next = now() + 1000;
			draw(dirty);
			dirty = 0;
		} else if (dirty) { draw(1); dirty = 0; }
		nap(40);
	}
end:
	screen_close();
	return 0;
}
