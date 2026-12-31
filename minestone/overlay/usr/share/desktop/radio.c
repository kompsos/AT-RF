/* The radio on the screen: the signals around the frequency, the text and the photos that come in. Escape leaves. */
#include <minestone.h>

#define BINS 128
#define LINES 60
#define WIDE 78
static int span = 128, khz, hz, strength, percent, photos, step, left, bottom, rows, shown_photos = -1, shown_line = -1, taken;
static char mode[8], doing[16], net[8], can[12], lines[LINES][WIDE + 1];
static int at_line, column, dirty = 1;
static unsigned char bins[BINS], photo[60000];

static int slurp(const char *name, void *to, int most) {
	int fd = open(name, O_RDONLY), n, all = 0;
	if (fd < 0) return 0;
	while (all < most && (n = read(fd, (char *)to + all, most - all)) > 0) all += n;
	close(fd);
	return all;
}
static void tell(const char *name, const char *what, int n) {
	int fd = open(name, O_WRONLY);
	if (fd < 0) return;
	while (n > 0) { int m = write(fd, what, n); if (m <= 0) break; what += m; n -= m; }
	close(fd);
}
static void command(const char *what) { tell("/mnt/atrf/radio/control", what, strlen(what)); }
static void tune(int to) { char s[30]; sprintf(s, "tune %d\n", to); command(s); khz = to; hz = 0; }
/* Sideband and Morse need 10 Hz. */
static int fine(void) { return !strcmp(mode, "usb") || !strcmp(mode, "lsb") || !strcmp(mode, "cw"); }
static void turn(int by) {
	char s[30];
	int all = khz * 1000 + hz + by;
	sprintf(s, "tune %d.%03d\n", all / 1000, all % 1000); command(s); khz = all / 1000; hz = all % 1000;
}

static int state(void) {
	char s[120];
	int n = slurp("/mnt/atrf/radio/state", s, sizeof s - 1), got;
	s[n > 0 ? n : 0] = 0;
	got = sscanf(s, "%d %7s %d %15s %d %d %7s %11s %d %d", &khz, mode, &strength, doing, &percent, &photos, net, can, &span, &hz);
	if (span < BINS) span = BINS;
	return got >= 8;
}
static void type(const char *s, int n) {
	for (; n > 0; n--, s++) {
		if (*s == '\r') continue;
		if (*s == '\n' || column == WIDE) { at_line = (at_line + 1) % LINES; column = 0; memset(lines[at_line], 0, WIDE + 1); }
		if (*s >= ' ') lines[at_line][column++] = *s;
		dirty = 1;
	}
}
/* Dark blue over green and yellow to white */
static int heat(int level) {
	static const unsigned char RAMP[] = {17, 18, 19, 20, 26, 32, 38, 37, 36, 35, 40, 76, 112, 148, 184, 220, 214, 208, 202, 209, 216, 223, 230, 231};
	int i = level * 24 / 60;
	if (screen_colors < 200) return level > 24 ? WHITE : level > 10 ? DARK : BLACK;
	return RAMP[i > 23 ? 23 : i];
}
static void signals(void) {
	int i, k, y = 34, fall = 34 + 74;
	fill(left, y, BINS * step, 70, BLACK);
	fill(left + BINS / 2 * step, y, 1, 70, RED);
	for (i = 0; i < BINS; i++) { int h = 1 + bins[i] * 68 / 90; fill(left + i * step, y + 70 - h, step, h, CYAN); }
	copy(left, fall, BINS * step, 78, left, fall + 2);
	for (i = 0; i < BINS; i = k) {
		for (k = i + 1; k < BINS && heat(bins[k]) == heat(bins[i]); k++);
		fill(left + i * step, fall, (k - i) * step, 2, heat(bins[i]));
	}
}
static void draw_photo(void) {
	static const unsigned char GRID[4][4] = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};
	unsigned char dots[160 * 120];
	int n = slurp("/mnt/atrf/radio/photo", photo, sizeof photo), x, y;
	if (n != 57615) return;
	for (y = 0; y < 120; y++) for (x = 0; x < 160; x++) {
		unsigned char *p = photo + 15 + (y * 160 + x) * 3;
		int d = GRID[y & 3][x & 3] * 3 + 1;
		dots[y * 160 + x] = screen_colors < 200 ? (p[0] * 3 + p[1] * 6 + p[2] > 80 + d * 48 ? WHITE : BLACK) : RGB((p[0] + d) / 51, (p[1] + d) / 51, (p[2] + d) / 51);
	}
	make_sprite(200, 160, 120, dots);
	taken = 1;
}
static void button(int x, int w, const char *label) {
	fill(x, 6, w, 20, GRAY); fill(x, 6, w, 1, WHITE); fill(x, 25, w, 1, BLACK);
	text(x + (w - (int)strlen(label) * 8) / 2, 8, BLACK, CLEAR, label);
}
static void top(void) {
	char s[80];
	int i;
	fill(0, 0, screen_w, 32, NAVY);
	if (!strcmp(doing, "unplugged")) strcpy(s, "No radio is plugged in");
	else if (!strcmp(mode, "none")) strcpy(s, "The radio is off");
	else if (fine()) sprintf(s, "%d.%02d %s %d dB", khz, hz / 10, mode, strength);
	else sprintf(s, "%d kHz  %s  %d dB", khz, mode, strength);
	text(8, 8, WHITE, CLEAR, s);
	if (strcmp(doing, "idle") && strcmp(doing, "unplugged")) { sprintf(s, "%s %d%%", doing, percent); text(190, 8, YELLOW, CLEAR, strcmp(doing, "text") && strcmp(doing, "data") ? s : doing); }
	if (!strcmp(can, "receives")) { sprintf(s, "%d kHz", span); button(screen_w - 354, 80, s); }
	button(screen_w - 270, 40, "-"); button(screen_w - 226, 40, "+");
	button(screen_w - 182, 48, !strcmp(mode, "usb") ? "USB" : !strcmp(mode, "lsb") ? "LSB" : !strcmp(mode, "cw") ? "CW" : !strcmp(mode, "wfm") ? "WFM" : mode[0] == 'f' ? "FM" : "AM");
	button(screen_w - 130, 60, "Save"); button(screen_w - 66, 58, "Leave");
}
static void paper(void) {
	int i, y0 = 194;
	fill(0, y0, screen_w, screen_h - y0, PAPER);
	for (i = 0; i < rows; i++) {
		char *s = lines[(at_line - rows + 1 + i + LINES * 2) % LINES];
		text(8, y0 + 4 + i * 16, BLACK, CLEAR, s);
	}
	fill(8 + column * 8, y0 + 4 + rows * 16 - 3, 8, 2, RED);
	fill(0, screen_h - 18, screen_w, 18, NAVY);
	text(8, screen_h - 17, WHITE, CLEAR, fine() ? "Up and down tune by 1 kHz, left and right by 10 Hz. Click a signal. Esc leaves" : strcmp(can, "receives") ? "Type to send. Arrows tune, page up and down by 10. Click a signal. Esc leaves" : "Arrows tune, page up and down by 10. Click a signal to hear it. Esc leaves");
	if (taken) { fill(screen_w - 172, y0 + 4, 164, 124, BLACK); sprite(200, screen_w - 170, y0 + 6, 1); }
}
static void save(void) {
	char name[60], s[90];
	int i, fd;
	if (!taken) { type("\n[no photo yet]\n", 16); return; }
	mkdir("/root/photos", 0755);
	for (i = 1; sprintf(name, "/root/photos/photo%d.ppm", i), !access(name, 0); i++);
	fd = open(name, O_WRONLY | 0100, 0644);
	if (fd >= 0) { write(fd, photo, 57615); close(fd); }
	sprintf(s, "\n[%s %s]\n", fd < 0 ? "could not save" : "saved", name);
	type(s, strlen(s));
}
int main(void) {
	struct event e;
	char in[2000], before[8];
	long next = 0, slow = 0;
	int n, buttons = 0;
	if (!state()) { puts("radio: there is no radio card, and no adapter on a serial port"); return 1; }
	if (!screen_open()) { puts("radio: this computer has no graphics card"); return 1; }
	step = screen_w / BINS; left = (screen_w - BINS * step) / 2;
	rows = (screen_h - 194 - 26) / 16;
	fill(0, 0, screen_w, screen_h, BLACK);
	for (;;) {
		while (next_event(&e)) {
			if (e.type == KEY) {
				if (e.keys[0] == 27) {
					if (e.n == 1) goto end;
					if (fine() && e.keys[2] == 'C') turn(10);
					else if (fine() && e.keys[2] == 'D') turn(-10);
					else if (e.keys[2] == 'A' || e.keys[2] == 'C') tune(khz + 1);
					else if (e.keys[2] == 'B' || e.keys[2] == 'D') tune(khz - 1);
					if (e.keys[2] == '5') tune(khz + 10);
					if (e.keys[2] == '6') tune(khz - 10);
				} else {
					for (n = 0; n < e.n; n++) if (e.keys[n] == '\r') e.keys[n] = '\n';
					if (!strcmp(can, "sends")) { tell("/mnt/atrf/radio/text", e.keys, e.n); type(e.keys, e.n); }
				}
			} else {
				int press = e.buttons & ~buttons & 1, x = e.x - screen_w;
				buttons = e.buttons;
				if (e.wheel) tune(khz + e.wheel);
				if (!press) continue;
				if (e.y < 32) {
					if (x >= -66) goto end;
					if (x >= -130) save();
					else if (x >= -182) command("mode next\n");
					else if (x >= -226) tune(khz + 1);
					else if (x >= -270) tune(khz - 1);
					else if (x >= -354) { char s[30]; sprintf(s, "span %d\n", span >= 8192 ? BINS : span * 4 > 8192 ? 8192 : span * 4); command(s); }
				} else if (e.y < 190) { char s[30]; sprintf(s, "pick %d\n", khz + ((e.x - left) / step - BINS / 2) * (span / BINS)); command(s); }
			}
		}
		if (now() >= next) {
			next = now() + 250;
			strcpy(before, mode);
			if (!state()) break;
			if (strcmp(before, mode)) dirty = 1;
			if (slurp("/mnt/atrf/radio/scope", bins, BINS) == BINS) signals();
			if ((n = slurp("/mnt/atrf/radio/text", in, sizeof in)) > 0) type(in, n);
			if ((!strcmp(doing, "photo-in") && percent != shown_line && now() > slow) || photos != shown_photos) {
				shown_line = percent; shown_photos = photos; slow = now() + 2000;
				draw_photo(); dirty = 1;
			}
			top();
			if (dirty) paper();
			dirty = 0;
			show();
		}
		nap(40);
	}
end:
	screen_close();
	return 0;
}
