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
/* What is new since the last picture. Only that is drawn again, which is most of the speed. */
enum { ALL = 1, STATE = 2, AIR = 4, STORM = 8, ALERT = 16, SAID = 32, HEARD = 64, SKY = 128, TYPED = 256, VIEW = 512 };
static int tab, velocity, future, futures, cell, left, colors, sweep, radar_ok, type_n, storm_n, asked;
static float blocks = 42.7f, minutes = 1;
static long raw_[SIZE / 8 + 1], seen_[CELLS * CELLS / 8]; /* long, to compare eight cells at once */
static unsigned char *raw = (unsigned char *)raw_, *seen = (unsigned char *)seen_, shown[CELLS * CELLS], stale[CELLS], paint[2][256], *map;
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
static int echo_of(int dbz) {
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
static int way_of(int v) {
	int speed = abs(v - 128), step = speed < 5 ? 0 : speed < 15 ? 1 : speed < 30 ? 2 : speed < 50 ? 3 : speed < 80 ? 4 : 5;
	if (!v) return BLACK;
	if (!colors) return !step ? DARK : v < 128 ? GREEN : RED;
	return !step ? 240 : v < 128 ? RGB(step == 5 ? 3 : 0, step, step == 5 ? 5 : 0) : RGB(step, step == 5 ? 4 : 0, step == 5 ? 1 : 0);
}
static int echo(int dbz) { return paint[0][dbz & 255]; }
static int way(int v) { return paint[1][v & 255]; }
/* A file that stays open. Reading it from the start again gives what is new. */
static int again(int *fd, const char *name, void *to, int most) {
	int n, all = 0;
	if (!*fd) *fd = open(name, O_RDONLY);
	if (*fd < 0) return 0;
	while (all < most && (n = pread(*fd, (char *)to + all, most - all, all)) > 0) { all += n; if (most < SIZE - HEADER && n < most) break; }
	return all;
}
static int differs(char *old, const char *now, int most, int flag) {
	if (!strcmp(old, now)) return 0;
	snprintf(old, most, "%s", now);
	return flag;
}
static int take_page(void) {
	static int said_file, heard_file, radar_file;
	static char text[6000];
	int news = 0;
	if (tab == FORECAST) { text[again(&said_file, W "forecast", text, sizeof said - 1)] = 0; news |= differs(said, text, sizeof said, SAID); }
	if (tab == RADIO) { text[again(&heard_file, W "heard", text, sizeof heard - 1)] = 0; news |= differs(heard, text, sizeof heard, HEARD); }
	if (tab == RADAR) {
		/* The rain comes first. Its half of the file is enough when nobody looks at the velocity. */
		int cells, between, was = radar_ok, need = velocity ? SIZE : HEADER + CELLS * CELLS;
		radar_ok = again(&radar_file, W "radar", raw, need) == need && sscanf((char *)raw, "WX %d %f %d %d", &cells, &blocks, &between, &sweep) == 4 && cells == CELLS;
		news |= was != radar_ok ? ALL : SKY;
	}
	return news;
}
/* Reads what is new. Says what that is. */
static int take(void) {
	static int file;
	static char text[8000];
	char *part[4], *p;
	int i, news = 0;
	text[again(&file, W "all", text, sizeof text - 1)] = 0;
	for (p = text, i = 0; i < 4; i++) {
		part[i] = p ? p : "";
		if (p && (p = strchr(p, '\f'))) *p++ = 0;
	}
	news = differs(info, part[0], sizeof info, STATE) | differs(now_, part[1], sizeof now_, AIR) | differs(storms, part[2], sizeof storms, STORM) | differs(alerts, part[3], sizeof alerts, ALERT);
	if (news & STORM) for (storm_n = 0, p = storms; storm_n < 24 && p && *p; storm_n++) {
		struct storm *s = storm + storm_n;
		if (sscanf(p, "%11s %d %d %d %d %d %d %d", s->kind, &s->x, &s->z, &s->vx, &s->vz, &s->stage, &s->wind, &s->width) != 8) break;
		p = strchr(p, '\n');
		if (p) p++;
	}
	return news | take_page();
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
static void top(int all) {
	static int last;
	int i;
	if (all) fill(0, 0, screen_w, HIGH, NAVY);
	for (i = 0; i < TABS; i++) if (all || i == tab || i == last) button(4 + i * 84, 4, 80, TAB[i], i == tab);
	if (all) button(screen_w - 60, 4, 56, "Leave", 0);
	last = tab;
}
static void blank(void) { fill(0, HIGH, screen_w, screen_h - HIGH - 18, BLACK); }
/* Drawing that is the same every time is made once and kept as it goes to the graphics card. */
struct kept { int n; unsigned char bytes[2400]; };
static void keep(struct kept *k) { k->n = draw_n > (int)sizeof k->bytes ? 0 : draw_n; memcpy(k->bytes, draw_buf, k->n); }
static void play(struct kept *k) {
	if (draw_n + k->n > (int)sizeof draw_buf) send_drawing();
	memcpy(draw_buf + draw_n, k->bytes, k->n);
	draw_n += k->n;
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
/* A line of text in a place of its own, drawn only when it says something else. */
struct field { char s[100]; int ink; };
static void put_field(struct field *f, int all, int x, int y, int ink, int wide, const char *s) {
	char full[100];
	if (!all && ink == f->ink && !strcmp(f->s, s)) return;
	snprintf(f->s, sizeof f->s, "%s", s); f->ink = ink;
	if (all) text(x, y, ink, CLEAR, s);
	else { snprintf(full, sizeof full, "%-*s", wide, s); text_n(x, y, ink, BLACK, full, wide); }
}
static void row(int i, int all, const char *name, const char *what) {
	static struct field f[6];
	if (all) text(24, HIGH + 20 + i * 20, either(250, GRAY), CLEAR, name);
	put_field(f + i, all, 150, HIGH + 20 + i * 20, WHITE, 26, what);
}
static void arrow(int x, int y, int from, int color) { /* It points where the wind goes. */
	double a = from * 3.14159 / 180;
	int i, hx = x - 48 * sin(a), hy = y + 48 * cos(a), tx = x + 48 * sin(a), ty = y - 48 * cos(a);
	for (i = -1; i < 2; i++) line(tx + i, ty, hx + i, hy, color);
	line(hx, hy, hx + 16 * sin(a + .5), hy - 16 * cos(a + .5), color); line(hx, hy, hx + 16 * sin(a - .5), hy - 16 * cos(a - .5), color);
}
static void weather(int news) {
	static const char *WINDS[] = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
	static struct kept ring;
	static char was[60];
	static int pointed = -1;
	char s[90];
	const char *state = value(info, "station"), *falls;
	int x = screen_w - 110, y = HIGH + 90, wind = number(now_, "wind"), from = number(now_, "from"), r = 62, i, all = news & ALL || strcmp(was, state);
	if (!all && !(news & (AIR | ALERT))) return;
	strcpy(was, state);
	if (all) { blank(); bottom("1 to 5 or a click: other pages. Esc leaves"); }
	if (strcmp(state, "on")) {
		if (all) block(24, HIGH + 30, screen_w - 48, screen_h - 20, WHITE, trouble(state, "No weather instrument. Put a serial port on a radar, a weather station or a weather transmitter, and connect it to a com port."));
		return;
	}
	if (all || news & AIR) {
		sprintf(s, "%d F", number(now_, "temperature")); row(0, all, "Temperature", s);
		sprintf(s, "%d F", number(now_, "dewpoint")); row(1, all, "Dew point", s);
		sprintf(s, "%d%%", number(now_, "humidity")); row(2, all, "Humidity", s);
		sprintf(s, "%s hPa", value(now_, "pressure")); row(3, all, "Pressure", s);
		sprintf(s, "%d mph from the %s", wind, WINDS[(from + 22) / 45 & 7]); row(4, all, "Wind", s);
		falls = value(now_, "falling"); row(5, all, "Falling", !strcmp(falls, "none") ? "nothing" : falls);
		if (all) {
			if (!ring.n) {
				send_drawing();
				for (i = 0; i < 48; i++) line(x + r * sin(i * .1309), y - r * cos(i * .1309), x + r * sin((i + 1) * .1309), y - r * cos((i + 1) * .1309), GRAY);
				keep(&ring);
			} else play(&ring);
			text(x - 4, y - r - 17, GRAY, CLEAR, "N"); text(x - 4, y + r + 2, GRAY, CLEAR, "S"); text(x + r + 5, y - 8, GRAY, CLEAR, "E"); text(x - r - 13, y - 8, GRAY, CLEAR, "W");
			pointed = -1;
		}
		if (wind < 2) from = -1;
		if (from != pointed) {
			if (pointed >= 0) arrow(x, y, pointed, BLACK);
			if (from >= 0) arrow(x, y, from, CYAN);
			pointed = from;
		}
	}
	if (all || news & ALERT) {
		y = HIGH + 180;
		if (!all) fill(16, y, screen_w - 32, screen_h - 18 - y, BLACK);
		if (!alerts[0]) text(24, y, either(46, GREEN), CLEAR, "No warnings for this area.");
		else warnings(16, y, screen_w - 32, screen_h - 20);
	}
}
/* A place on the radar picture. Blocks go to the east and to the south. */
static int px(float x) { return left + (x / blocks + CELLS / 2) * cell; }
static int py(float z) { return HIGH + 4 + (z / blocks + CELLS / 2) * cell; }
static void inside(int x, int y, int to_x, int to_y, int color) {
	int wide = CELLS * cell;
	if (x < left || to_x < left || y < HIGH + 4 || to_y < HIGH + 4 || x >= left + wide || to_x >= left + wide || y >= HIGH + 4 + wide || to_y >= HIGH + 4 + wide) return;
	line(x, y, to_x, to_y, color);
}
/* Cells under the lines of a storm are drawn again when the storm moves on. */
static void lift(void) {
	static int box[24][4], n;
	int i, x, z;
	for (i = 0; i < n; i++) for (z = box[i][1]; z <= box[i][3]; z++) for (stale[z] = 1, x = box[i][0]; x <= box[i][2]; x++) shown[z * CELLS + x] = 254;
	for (n = i = 0; i < storm_n; i++) {
		int cx = storm[i].x / blocks + CELLS / 2, cz = storm[i].z / blocks + CELLS / 2, ex = storm[i].vx * 2 / blocks, ez = storm[i].vz * 2 / blocks;
		int *b = box[n], r = 10 / cell + 2;
		b[0] = cx + (ex < 0 ? ex : 0) - r; b[1] = cz + (ez < 0 ? ez : 0) - r; b[2] = cx + (ex > 0 ? ex : 0) + r; b[3] = cz + (ez > 0 ? ez : 0) + r;
		if (b[0] < 0) b[0] = 0;
		if (b[1] < 0) b[1] = 0;
		if (b[2] >= CELLS) b[2] = CELLS - 1;
		if (b[3] >= CELLS) b[3] = CELLS - 1;
		if (b[0] <= b[2] && b[1] <= b[3]) n++;
	}
}
/* Draws the cells that have another color now. Returns whether there were any. */
static int cells(const unsigned char *p, const unsigned char *look) {
	int z, i, k, any = 0;
	for (z = 0; z < CELLS; z++) {
		const long *a = (const long *)(p + z * CELLS), *b = seen_ + z * (CELLS / 8);
		unsigned char *was = shown + z * CELLS;
		const unsigned char *q = p + z * CELLS;
		int y = HIGH + 4 + z * cell, from = -1, color = 0;
		for (i = 0; i < CELLS / 8; i++) {
			if (a[i] == b[i] && !stale[z]) {
				if (from >= 0) { fill(left + from * cell, y, (i * 8 - from) * cell, cell, color); from = -1; }
				continue;
			}
			for (k = i * 8; k < i * 8 + 8; k++) {
				int c = look[q[k]];
				if (c == was[k]) {
					if (from >= 0) { fill(left + from * cell, y, (k - from) * cell, cell, color); from = -1; }
					continue;
				}
				was[k] = c; any = 1;
				if (from >= 0 && c != color) { fill(left + from * cell, y, (k - from) * cell, cell, color); from = -1; }
				if (from < 0) { from = k; color = c; }
			}
		}
		if (from >= 0) fill(left + from * cell, y, (CELLS - from) * cell, cell, color);
		stale[z] = 0;
	}
	memcpy(seen, p, CELLS * CELLS);
	return any;
}
static void radar(int news) {
	static struct kept rings;
	static float ringed;
	static struct field degrees;
	int i, k, side = left + CELLS * cell + 12, ring, all = news & ALL, speed = velocity && !future;
	unsigned char *p = future ? map + (future - 1) * CELLS * CELLS : raw + HEADER + (velocity ? CELLS * CELLS : 0);
	char s[60];
	if (!radar_ok && !future) {
		static char was[60];
		if (!all && !strcmp(was, value(info, "radar"))) return;
		strcpy(was, value(info, "radar"));
		blank();
		block(24, HIGH + 30, screen_w - 48, screen_h - 20, WHITE, trouble(value(info, "radar"), "No radar. Put a serial port on a radar and connect it to a com port."));
		bottom("Esc leaves");
		return;
	}
	if (all) { blank(); memset(shown, BLACK, sizeof shown); memset(seen, 0, CELLS * CELLS); } /* A cell without anything is black already. */
	else if (news & VIEW) memset(stale, 1, sizeof stale);
	if (all || news & (STORM | VIEW)) lift();
	ring = blocks * CELLS / 6;
	if (cells(p, paint[speed]) || news & (ALL | STORM | VIEW)) { /* The lines lie on top. */
		if (ringed != blocks) {
			send_drawing();
			for (i = 1; i <= 3; i++) for (k = 1; k < 60; k += 2) {
				float a = k * .10472f, b = a + .10472f;
				inside(px(i * ring * .99f * sin(a)), py(i * ring * .99f * cos(a)), px(i * ring * .99f * sin(b)), py(i * ring * .99f * cos(b)), either(242, DARK));
			}
			keep(&rings);
			ringed = blocks;
		} else play(&rings);
		fill(px(0) - 2, py(0) - 2, 5, 5, WHITE);
		if (!future) for (i = 0; i < storm_n; i++) {
			int sx = px(storm[i].x), sy = py(storm[i].z), c = !strcmp(storm[i].kind, "tornado") ? WHITE : CYAN;
			inside(sx - 5, sy, sx + 5, sy, c); inside(sx, sy - 5, sx, sy + 5, c);
			inside(sx, sy, px(storm[i].x + storm[i].vx * 2.f), py(storm[i].z + storm[i].vz * 2.f), c);
			if (!strcmp(storm[i].kind, "tornado")) { inside(sx - 6, sy - 6, sx + 6, sy - 6, RED); inside(sx - 6, sy - 6, sx, sy + 7, RED); inside(sx + 6, sy - 6, sx, sy + 7, RED); }
		}
	}
	if (future) sprintf(s, "in %d min", (int)(future * minutes + .5f)); else sprintf(s, "now, %d deg", sweep);
	put_field(&degrees, all, side, HIGH + 32, WHITE, 13, s);
	if (all || news & ALERT) text(side, HIGH + 304, alerts[0] ? RED : BLACK, BLACK, "WARNING");
	if (!all && !(news & VIEW)) return;
	button(side, HIGH + 6, 104, future ? "Expected" : velocity ? "Velocity" : "Rain", 0);
	if (all) { sprintf(s, "ring %d", ring); text(side, HIGH + 50, GRAY, CLEAR, s); text(side, HIGH + 66, GRAY, CLEAR, "blocks"); }
	for (i = 0; i < 13; i++) {
		int v = speed ? 0 : 72 - i * 5, y = HIGH + 92 + i * 14, f = 90 - i * 15;
		fill(side, y, 20, 14, speed ? way(128 + f) : echo(v));
		if (!(i & 1)) { sprintf(s, "%-4d", speed ? f : v - 2); text(side + 26, y, WHITE, BLACK, s); }
	}
	text(side, HIGH + 280, GRAY, BLACK, speed ? "mph away" : "dBZ     ");
	bottom(futures ? "V: rain or velocity. Left, right: the forecast. 1 to 5: other pages. Esc" : "V: rain or velocity. 1 to 5: other pages. Esc leaves");
}
static void storm_page(int news) {
	static struct field rows[25];
	static char was[60];
	static int last;
	static const char *WINDS[] = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
	char s[100];
	int i, y = HIGH + 12, all = news & ALL || strcmp(was, value(info, "radar"));
	if (!all && !(news & STORM)) return;
	strcpy(was, value(info, "radar"));
	if (all) { blank(); bottom("Storms that the radar sees, the nearest first. Esc leaves"); last = 0; }
	if (strcmp(value(info, "radar"), "on")) { block(24, HIGH + 30, screen_w - 48, screen_h - 20, WHITE, trouble(value(info, "radar"), "No radar. Put a serial port on a radar and connect it to a com port.")); return; }
	if (all) text(16, y, GRAY, CLEAR, "Storm       Where          Moves           Wind   Here in");
	y += 22;
	if (!storm_n) { put_field(rows, all, 16, y, WHITE, 62, "None in range."); i = 1; y += 18; } else i = 0;
	{ int k; for (k = storm_n ? storm_n : 1; k < last; k++) put_field(rows + k, 0, 16, HIGH + 34 + k * 18, WHITE, 62, ""); }
	last = storm_n ? storm_n : 1;
	if (!storm_n) return;
	for (; i < storm_n && y < screen_h - 40; i++, y += 18) {
		struct storm *t = storm + i;
		double far = sqrt((double)t->x * t->x + (double)t->z * t->z), speed = sqrt((double)t->vx * t->vx + (double)t->vz * t->vz), when = speed < 20 ? -1 : -((double)t->x * t->vx + (double)t->z * t->vz) / speed / speed, miss = 0;
		char at[20], go[20], in[20];
		if (when > 0) { double a = t->x + t->vx * when, b = t->z + t->vz * when; miss = sqrt(a * a + b * b); }
		sprintf(at, "%d %s", (int)far, WINDS[(int)(atan2(t->x, -t->z) * 4 / 3.14159 + 8.5) & 7]);
		if (speed < 10) strcpy(go, "stays"); else sprintf(go, "%d/min %s", (int)speed, WINDS[(int)(atan2(t->vx, -t->vz) * 4 / 3.14159 + 8.5) & 7]);
		if (when > 0 && miss < 800) sprintf(in, "%d:%02d", (int)when, (int)(when * 60) % 60); else strcpy(in, far < 800 ? "here" : "misses");
		snprintf(s, sizeof s, "%-11s %-14s %-15s %3d    %s", t->kind, at, go, t->wind, in);
		put_field(rows + i, all, 16, y, !strcmp(t->kind, "tornado") ? RED : WHITE, 62, s);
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
static int lacks(int all, const char *part, const char *name) {
	char s[200];
	if (has(part)) return 0;
	if (!all) return 1;
	blank();
	bottom("Esc leaves");
	snprintf(s, sizeof s, "%s is not installed on this computer. Put the Weather Suite disc in the drive and pick Install Weather in the start menu.", name);
	block(24, HIGH + 16, screen_w - 48, screen_h - 20, WHITE, s);
	return 1;
}
static void forecast_page(int news) {
	static int was;
	int y = HIGH + 16, heavy = number(info, "heavy");
	if (lacks(news & ALL, "forecast", "The forecast model")) return;
	if (!(news & (ALL | SAID | VIEW)) && was == heavy) return;
	was = heavy;
	blank();
	bottom(heavy ? "F: work out a new forecast. The radar page shows it with left and right" : "Esc leaves");
	if (!heavy) { block(24, y, screen_w - 48, screen_h - 20, WHITE, "The forecast model needs a server: a computer with a server processor and at least 64 MB of memory. It also needs a radar."); return; }
	button(24, y, 130, asked ? "Working" : "New forecast", asked); y += 34;
	block(24, y, screen_w - 48, screen_h - 20, WHITE, said[0] ? said : "There is no forecast yet. It needs half a minute of radar first.");
}
static void message(int y) { fill(16, y, screen_w - 32, 20, PAPER); text(20, y + 2, BLACK, CLEAR, typed + (type_n > screen_w / 8 - 8 ? type_n - screen_w / 8 + 8 : 0)); }
static void radio_page(int news) {
	static char was[60];
	char s[120], state[8] = "", call[8] = "";
	const char *t = value(info, "transmitter"), *r = value(info, "receiver");
	int khz = 0, y = HIGH + 12;
	if (lacks(news & ALL, "radio", "The radio part")) return;
	sscanf(r, "%d", &khz);
	snprintf(s, sizeof s, "%s %d", t, khz); khz = 0; /* How strong the receiver hears changes all the time, and isn't shown. */
	if (strcmp(was, s)) { snprintf(was, sizeof was, "%s", s); news |= ALL; }
	if (news & TYPED && !(news & (ALL | HEARD))) {
		if (sscanf(t, "%7s", state) == 1 && strcmp(state, "none")) message(y + 50);
		return;
	}
	if (!(news & (ALL | HEARD))) return;
	blank();
	if (sscanf(t, "%7s %d %7s", state, &khz, call) == 3) {
		bottom("Type a message and press Enter. An empty one takes it away. Esc leaves");
		sprintf(s, "Station %s on %d.%03d MHz is %s", call, khz / 1000, khz % 1000, state); text(16, y + 2, WHITE, CLEAR, s);
		button(screen_w - 210, y, 90, strcmp(state, "on") ? "Switch on" : "Switch off", 0); button(screen_w - 112, y, 90, "Channel", 0);
		y += 30;
		text(16, y, GRAY, CLEAR, "Message that is read in every round:"); y += 20;
		message(y);
		y += 32;
	} else { bottom("1 to 5 or a click: other pages. Esc leaves"); text(16, y, GRAY, CLEAR, "No weather transmitter on a serial port."); y += 24; }
	if (sscanf(r, "%d", &khz) == 1) {
		char *p = heard;
		int room = (screen_h - 24 - y - 20) / 16, n = 0;
		sprintf(s, "Receiver on %d.%03d MHz", khz / 1000, khz % 1000); text(16, y, GRAY, CLEAR, s); y += 20;
		for (; *p; p++) if (*p == '\n') n++;
		for (p = heard; n > room / 2 && *p; p++) if (*p == '\n') n--;
		block(16, y, screen_w - 32, screen_h - 20, WHITE, p);
	} else text(16, y, GRAY, CLEAR, "No weather receiver on a serial port.");
}
static void draw(int news) {
	static int page = -1;
	if (page != tab) { top(page < 0); page = tab; news |= ALL; }
	switch (tab) {
	case NOW: weather(news); break;
	case RADAR: radar(news); break;
	case STORMS: storm_page(news); break;
	case FORECAST: forecast_page(news); break;
	case RADIO: radio_page(news); break;
	}
	if (draw_n) show();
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
/* Milliseconds from one picture to the next. A fast processor makes more of them: 4 per second at 25 MHz, up to 20. */
#define SLOW 2700 /* microseconds that measure() needs at 25 MHz */
static int pace;
static void measure(void) {
	struct timespec a, b;
	volatile int sum = 0;
	int i, best = 1 << 30, k;
	for (k = 0; k < 3; k++) {
		clock_gettime(1, &a);
		for (i = 0; i < 4000; i++) sum += i ^ sum;
		clock_gettime(1, &b);
		i = (b.tv_sec - a.tv_sec) * 1000000 + (b.tv_nsec - a.tv_nsec) / 1000;
		if (i < best) best = i;
	}
	pace = best * 250L / SLOW;
	if (pace < 50) pace = 50;
	if (pace > 250) pace = 250;
}
/* weather speed: how long this computer needs for each page, all of it and then only what is new */
static void speed(void) {
	long all[TABS], more[TABS];
	int i, k;
	for (tab = 0; tab < TABS; tab++) {
		long t = now();
		for (k = 0; k < 8; k++) { take_page(); draw(ALL); }
		all[tab] = (now() - t) * 125; t = now();
		for (k = 0; k < 8; k++) draw(take());
		more[tab] = (now() - t) * 125;
	}
	screen_close();
	printf("%d pictures per second\n", 1000 / pace);
	for (i = 0; i < TABS; i++) printf("%-9s %ld.%ld ms, again %ld.%ld ms\n", TAB[i], all[i] / 1000, all[i] / 100 % 10, more[i] / 1000, more[i] / 100 % 10);
}
int main(int n, char **arg) {
	struct event e;
	long next = 0, start;
	int page = -1, buttons = 0, i, dirty = ALL, news;
	if (n > 1) for (i = 0; i < TABS; i++) if (!strcasecmp(arg[1], TAB[i])) tab = i;
	if (!screen_open()) { puts("weather: this computer has no graphics card. Try: weather now, weather storms, weather alerts"); return 1; }
	colors = screen_colors >= 200;
	cell = (screen_h - HIGH - 28) / CELLS;
	if ((screen_w - 130) / CELLS < cell) cell = (screen_w - 130) / CELLS;
	if (cell < 1) cell = 1;
	left = 6;
	for (i = 0; i < 256; i++) { paint[0][i] = echo_of(i); paint[1][i] = way_of(i); }
	measure();
	load_map();
	if (n > 1 && !strcmp(arg[1], "speed")) { speed(); return 0; }
	for (;;) {
		while (next_event(&e)) {
			if (e.type == KEY) {
				if (e.keys[0] == 27) {
					if (e.n == 1) goto end;
					if (tab == RADAR && e.keys[2] == 'C' && future < futures) { future++; dirty |= VIEW; }
					if (tab == RADAR && e.keys[2] == 'D' && future > 0) { future--; dirty |= VIEW; }
				} else for (i = 0; i < e.n; i++) {
					int k = e.keys[i];
					if (tab == RADIO && has("radio") && (k < '1' || k > '5' || type_n)) {
						if (k == '\r' || k == '\n') { command("say", typed); type_n = 0; typed[0] = 0; }
						else if ((k == 8 || k == 127) && type_n) typed[--type_n] = 0;
						else if (k >= ' ' && k < 127 && type_n < 198) { typed[type_n++] = k; typed[type_n] = 0; }
						dirty |= TYPED;
					} else if (k >= '1' && k <= '5') { tab = k - '1'; }
					else if (k == 'v' || k == 'V') { velocity = !velocity; future = 0; dirty |= VIEW; }
					else if ((k == 'f' || k == 'F') && tab == FORECAST) { work(); dirty |= VIEW; }
				}
			} else {
				int press = e.buttons & ~buttons & 1;
				buttons = e.buttons;
				if (!press) continue;
				if (e.y < HIGH) {
					if (e.x >= screen_w - 60) goto end;
					if (e.x >= 4 && (e.x - 4) / 84 < TABS) { tab = (e.x - 4) / 84; }
				} else if (tab == RADAR && e.x > left + CELLS * cell && e.y < HIGH + 30) { velocity = !velocity; future = 0; dirty |= VIEW; }
				else if (tab == FORECAST && e.x < 160 && e.y < HIGH + 40) { work(); dirty |= VIEW; }
				else if (tab == RADIO && has("radio") && e.y < HIGH + 36 && e.x >= screen_w - 112) switch_channel();
				else if (tab == RADIO && has("radio") && e.y < HIGH + 36 && e.x >= screen_w - 210) command(!strncmp(value(info, "transmitter"), "on", 2) ? "off" : "on", "");
			}
		}
		if (page != tab || dirty) { /* At once, with what is known already. */
			if (page != tab || dirty & VIEW) dirty |= take_page();
			page = tab;
			draw(dirty);
			dirty = 0;
		}
		if ((start = now()) >= next) {
			news = take();
			if (asked) { int status; if (waitpid(job, &status, 1) == job) { asked = 0; load_map(); news |= VIEW; } }
			draw(news);
			next = now();
			next = start + pace > next + (next - start) ? start + pace : next + (next - start); /* Half of the time is for others. */
		}
		nap(pace < 80 ? 10 : 20);
	}
end:
	screen_close();
	return 0;
}
