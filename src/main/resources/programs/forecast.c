/* A rough forecast. It finds out how the rain on the radar moves by comparing two pictures, then lets the rain move on in
 * several slightly different ways. What most of them agree on is likely. Beyond the radar it only knows how much rain there
 * usually is. The temperature follows the time of day.
 */
#include <minestone.h>

#define CELLS 96
#define N (CELLS * CELLS)
#define HEADER 48
#define SIZE (HEADER + N * 2)
#define W "/mnt/atrf/weather/"
#define TILES 6
#define REACH 7   /* cells that rain can have moved between the pictures */
#define WAYS 8    /* different futures */
#define MAPS 10   /* minutes */
#define STEPS 3   /* in a minute */
static unsigned char raw[SIZE + 1], old[N], new[N], map[MAPS][N];
static float move_x[TILES][TILES], move_z[TILES][TILES], a[N], b[N];
static int sure[TILES][TILES];
static int rainy[MAPS + 1];

static int slurp(const char *name, void *to, int most) {
	int fd = open(name, O_RDONLY), n, all = 0;
	if (fd < 0) return 0;
	while (all < most && (n = read(fd, (char *)to + all, most - all)) > 0) all += n;
	close(fd);
	return all;
}
static float luck(void) { return ((rand() & 1023) + (rand() & 1023) + (rand() & 1023) + (rand() & 1023)) / 1023.f - 2; } /* mostly -1 to 1 */

/* How badly the new picture fits the old one when it moved by x and z. Counts a part of the picture. */
static float misfit(int x0, int z0, int x1, int z1, int x, int z, int step) {
	int i, k, n = 0;
	long sum = 0;
	for (k = z0; k < z1; k += step) for (i = x0; i < x1; i += step) {
		int p = i - x, q = k - z, d;
		if (p < 0 || q < 0 || p >= CELLS || q >= CELLS) continue;
		d = new[k * CELLS + i] - old[q * CELLS + p];
		sum += d * d; n++;
	}
	return n < 12 ? 1e9f : (float)sum / n;
}
static void find_motion(void) {
	int x, z, i, k, all_x = 0, all_z = 0;
	float best = 1e9f;
	for (z = -REACH; z <= REACH; z++) for (x = -REACH; x <= REACH; x++) {
		float m = misfit(0, 0, CELLS, CELLS, x, z, 3) + (x * x + z * z) * .02f;
		if (m < best) { best = m; all_x = x; all_z = z; }
	}
	for (k = 0; k < TILES; k++) for (i = 0; i < TILES; i++) {
		int t = CELLS / TILES, x0 = i * t - 6, z0 = k * t - 6, x1 = x0 + t + 12, z1 = z0 + t + 12, wet = 0, p, q, bx = all_x, bz = all_z;
		if (x0 < 0) x0 = 0;
		if (z0 < 0) z0 = 0;
		if (x1 > CELLS) x1 = CELLS;
		if (z1 > CELLS) z1 = CELLS;
		for (q = z0; q < z1; q += 2) for (p = x0; p < x1; p += 2) wet += new[q * CELLS + p] > 15;
		best = 1e9f;
		if (wet > 12) for (z = all_z - 3; z <= all_z + 3; z++) for (x = all_x - 3; x <= all_x + 3; x++) {
			float m = misfit(x0, z0, x1, z1, x, z, 2) + ((x - all_x) * (x - all_x) + (z - all_z) * (z - all_z)) * .6f;
			if (m < best) { best = m; bx = x; bz = z; }
		}
		move_x[k][i] = bx; move_z[k][i] = bz; sure[k][i] = wet > 12;
	}
	/* Neighbors move alike. */
	for (z = 0; z < 2; z++) for (k = 0; k < TILES; k++) for (i = 0; i < TILES; i++) {
		float sx = 0, sz = 0, n = 0;
		int p, q;
		for (q = k - 1; q <= k + 1; q++) for (p = i - 1; p <= i + 1; p++) if (p >= 0 && q >= 0 && p < TILES && q < TILES) {
			float w = sure[q][p] ? 1.f : .3f; /* The compiler gets a sum of whole and broken numbers wrong here. */
			if (p == i && q == k) w *= 3.f;
			sx += move_x[q][p] * w; sz += move_z[q][p] * w; n += w;
		}
		move_x[k][i] = sx / n; move_z[k][i] = sz / n;
	}
}
/* How warm it gets over a day, from -1 to 1. It is warmest two hours after noon. */
static double warmth(int time) { return cos((time % 24000 - 8000) * 6.28319 / 24000); }

/* Lets the rain move for a third of a minute. */
static void step(float scale, float fast, float turn, float grow) {
	int i, k;
	for (k = 0; k < CELLS; k++) {
		float fz = k * (float)TILES / CELLS - .5f, gz;
		int tz = fz < 0 ? 0 : fz >= TILES - 1 ? TILES - 2 : (int)fz;
		gz = fz - tz;
		if (gz < 0) gz = 0;
		if (gz > 1) gz = 1;
		for (i = 0; i < CELLS; i++) {
			float fx = i * (float)TILES / CELLS - .5f, gx, u, v, x, z, r, *c, hx, hz;
			int tx = fx < 0 ? 0 : fx >= TILES - 1 ? TILES - 2 : (int)fx, x0, z0;
			gx = fx - tx;
			if (gx < 0) gx = 0;
			if (gx > 1) gx = 1;
			u = (move_x[tz][tx] * (1 - gx) + move_x[tz][tx + 1] * gx) * (1 - gz) + (move_x[tz + 1][tx] * (1 - gx) + move_x[tz + 1][tx + 1] * gx) * gz;
			v = (move_z[tz][tx] * (1 - gx) + move_z[tz][tx + 1] * gx) * (1 - gz) + (move_z[tz + 1][tx] * (1 - gx) + move_z[tz + 1][tx + 1] * gx) * gz;
			x = i - (u * fast - v * turn) * scale; z = k - (v * fast + u * turn) * scale;
			b[k * CELLS + i] = -1; /* It comes from outside of the picture: nobody knows. */
			if (x < 0 || z < 0 || x >= CELLS - 1 || z >= CELLS - 1) continue;
			x0 = x; z0 = z; hx = x - x0; hz = z - z0;
			c = a + z0 * CELLS + x0;
			if (c[0] < 0 || c[1] < 0 || c[CELLS] < 0 || c[CELLS + 1] < 0) continue;
			r = ((c[0] * (1 - hx) + c[1] * hx) * (1 - hz) + (c[CELLS] * (1 - hx) + c[CELLS + 1] * hx) * hz) * grow;
			b[k * CELLS + i] = r > 75 ? 75 : r;
		}
	}
	memcpy(a, b, sizeof a);
}
static void forecast(void) {
	static char text[900], history[6000], now_[600];
	int cells, between = 0, angle, i, k, m, s, w, wet = 0, fd, first = -1, soon = 0, later = 0, dry = -1, storm = 0, time = 0, temperature = 60, seen = 0;
	float blocks, scale, usual, change, low = 1e9f, high = -1e9f, x = 0, z = 0;
	char *p;
	long start = now(), said = 0;
	while (slurp(W "before", raw, SIZE) != SIZE || sscanf((char *)raw, "WX %d %f %d %d", &cells, &blocks, &between, &angle) != 4 || cells != CELLS || between < 480) {
		if (now() - start > 90000) { puts("forecast: the radar sends nothing"); exit(1); }
		if (!said) puts("Waiting for half a minute of radar.");
		said = 1;
		usleep(1000000);
	}
	start = now();
	printf("Two radar pictures, %d seconds apart. Looking how the rain moves.\n", between / 20);
	memcpy(old, raw + HEADER, N); memcpy(new, raw + HEADER + N, N);
	find_motion();
	scale = 1200.f / STEPS / between; /* from cells between the pictures to cells in a step */
	for (k = 0; k < TILES; k++) for (i = 0; i < TILES; i++) { x += move_x[k][i]; z += move_z[k][i]; }
	printf("It moves %d blocks east and %d south in a minute.\n", (int)(x / 36 * blocks * 1200 / between), (int)(z / 36 * blocks * 1200 / between));
	for (i = 0; i < N; i++) wet += new[i] >= 20;
	usual = (float)wet / N;
	memset(rainy, 0, sizeof rainy); memset(map, 0, sizeof map);
	for (w = 0; w < WAYS; w++) {
		/* Each future is a bit faster or slower, turned, and gets a bit more or less rain. */
		float fast = 1 + luck() * .15f, turn = luck() * .15f, grow = 1 + luck() * .012f;
		printf("Future %d of %d\n", w + 1, WAYS);
		for (i = 0; i < N; i++) a[i] = new[i];
		for (m = 0; m < MAPS; m++) {
			float r = -1;
			for (s = 0; s < STEPS; s++) step(scale, fast, turn, grow);
			for (i = 0; i < N; i++) if (a[i] > 0) map[m][i] += (int)a[i] / WAYS;
			/* What comes over the station */
			for (k = CELLS / 2 - 1; k <= CELLS / 2; k++) for (i = CELLS / 2 - 1; i <= CELLS / 2; i++) if (a[k * CELLS + i] > r) r = a[k * CELLS + i];
			rainy[m] += r < 0 ? (int)(usual * 100) : r >= 20 ? 100 : r > 14 ? 40 : 0;
			if (r >= 48) storm++;
		}
	}
	for (m = 0; m < MAPS; m++) {
		rainy[m] /= WAYS;
		if (first < 0 && rainy[m] >= 50) first = m + 1;
		if (first >= 0 && dry < 0 && m + 1 > first && rainy[m] < 40) dry = m + 1;
		if (m < 5) { if (rainy[m] > soon) soon = rainy[m]; } else if (rainy[m] > later) later = rainy[m];
	}
	k = slurp(W "now", now_, sizeof now_ - 1); now_[k] = 0;
	if ((p = strstr(now_, "temperature "))) temperature = atoi(p + 12);
	if ((p = strstr(now_, "time "))) time = atoi(p + 5);
	k = slurp(W "history", history, sizeof history - 1); history[k] = 0;
	for (p = history; p && *p; ) {
		int t; float f;
		if (sscanf(p, "%d %f", &t, &f) == 2) { if (f < low) low = f; if (f > high) high = f; seen++; }
		p = strchr(p, '\n'); if (p) p++;
	}
	change = seen > 38 && high - low < 40 ? (high - low) / 2 : 5; /* from a whole day, or a guess */
	change *= warmth(time + 12000) - warmth(time);

	p = text;
	p += sprintf(p, "Forecast. ");
	if (soon < 25 && later < 25) p += sprintf(p, "The next 10 minutes will be dry. ");
	else if (first == 1 && new[CELLS / 2 * CELLS + CELLS / 2] >= 20) {
		if (dry > 0) p += sprintf(p, "The rain will be over in %d minutes. ", dry);
		else p += sprintf(p, "It will rain for the next 10 minutes. ");
	} else if (first > 0) p += sprintf(p, "%s in %d minute%s. ", storm > WAYS / 2 ? "Heavy rain and strong wind" : "Rain", first, first > 1 ? "s" : "");
	else p += sprintf(p, "Some rain is possible. ");
	p += sprintf(p, "The chance of rain is %d percent in the next 5 minutes, and %d percent after that. ", soon / 10 * 10, later / 10 * 10);
	if (storm > WAYS / 2) p += sprintf(p, "A severe storm is possible. ");
	if (change > 1 || change < -1) p += sprintf(p, "It will be %s, %d degrees in 10 minutes.", change > 0 ? "warmer" : "colder", temperature + (int)(change + (change > 0 ? .5f : -.5f)));
	else p += sprintf(p, "The temperature will stay near %d degrees.", temperature);

	fd = open("/tmp/forecast.new", O_WRONLY | 0100 | 01000, 0644);
	if (fd >= 0) {
		char head[HEADER + 1];
		memset(head, ' ', HEADER); k = sprintf(head, "FX %d 1.0", MAPS); head[k] = ' '; head[HEADER - 1] = '\n';
		write(fd, head, HEADER);
		for (m = 0; m < MAPS; m++) for (k = 0; k < N; ) { int n = write(fd, map[m] + k, N - k); if (n <= 0) break; k += n; }
		close(fd);
		rename("/tmp/forecast.new", "/tmp/forecast.map");
	}
	fd = open(W "forecast", O_WRONLY);
	if (fd >= 0) { write(fd, text, strlen(text)); close(fd); }
	printf("\n%s\n\nMinute  Chance of rain\n", text);
	for (m = 0; m < MAPS; m++) printf("%4d    %3d%%\n", m + 1, rainy[m]);
	printf("Worked for %d seconds.\n", (int)((now() - start) / 1000));
	fflush(stdout);
}
int main(int n, char **arg) {
	int again = n > 1 && !strcmp(arg[1], "auto"), i;
	srand(getpid());
	do {
		forecast();
		for (i = 0; again && i < 120; i++) usleep(1000000);
	} while (again);
	return 0;
}
