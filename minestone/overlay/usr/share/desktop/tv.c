/* Television on the screen, from a TV card or a USB receiver. Escape leaves. */
#include <minestone.h>

#define BAR 30
static int channel, strength, pictures, shown = -1, big, size, left, top, typed;
static long typed_at;
static char source[12], antenna[8], video[8];
static unsigned char dots[160 * 120];

static int slurp(const char *name, void *to, int most) {
	int fd = open(name, O_RDONLY), n, all = 0;
	if (fd < 0) return 0;
	while (all < most && (n = read(fd, (char *)to + all, most - all)) > 0) all += n;
	close(fd);
	return all;
}
static void command(const char *what) {
	int fd = open("/mnt/atrf/tv/control", O_WRONLY);
	if (fd < 0) return;
	write(fd, what, strlen(what));
	close(fd);
}
static void tune(int to) {
	char s[30];
	if (to > 69) to = 2;
	if (to < 2) to = 69;
	sprintf(s, "channel %d\n", to);
	command(s);
	channel = to;
	shown = -1;
}
static int state(void) {
	char s[120];
	int n = slurp("/mnt/atrf/tv/state", s, sizeof s - 1);
	s[n > 0 ? n : 0] = 0;
	return sscanf(s, "%d %d %11s %7s %7s %d", &channel, &strength, source, antenna, video, &pictures) == 6;
}
static void button(int x, int w, const char *label) {
	fill(x, 5, w, 20, GRAY); fill(x, 5, w, 1, WHITE); fill(x, 24, w, 1, BLACK);
	text(x + (w - (int)strlen(label) * 8) / 2, 7, BLACK, CLEAR, label);
}
static void bar(void) {
	char s[80];
	if (big) return;
	fill(0, 0, screen_w, BAR, NAVY);
	if (!strcmp(source, "video")) strcpy(s, strcmp(video, "yes") ? "Video, nothing is plugged in" : "Video");
	else if (strcmp(antenna, "yes") && strength <= 0) sprintf(s, "Channel %d, no antenna", channel);
	else sprintf(s, "Channel %d  %d dB", channel, strength);
	text(8, 7, WHITE, CLEAR, s);
	button(screen_w - 306, 40, "-"); button(screen_w - 262, 40, "+");
	button(screen_w - 218, 60, "Video"); button(screen_w - 154, 50, "Full"); button(screen_w - 100, 92, "Leave");
}
static void layout(void) {
	int room = big ? screen_h : screen_h - BAR;
	size = screen_w / 160 < room / 120 ? screen_w / 160 : room / 120;
	if (size < 1) size = 1;
	left = (screen_w - 160 * size) / 2;
	top = screen_h - room + (room - 120 * size) / 2;
	fill(0, 0, screen_w, screen_h, BLACK);
	bar();
}
static void picture(void) {
	if (slurp("/mnt/atrf/tv/frame", dots, sizeof dots) != sizeof dots) return;
	make_sprite(200, 160, 120, dots);
	sprite(200, left, top, size);
}
int main(void) {
	struct event e;
	long next = 0, slow = 0;
	int n, buttons = 0;
	if (!state()) { puts("tv: there is no TV card and no USB receiver"); return 1; }
	if (!screen_open()) { puts("tv: this computer has no graphics card"); return 1; }
	layout();
	for (;;) {
		while (next_event(&e)) {
			if (e.type == KEY) {
				if (e.keys[0] == 27) {
					if (e.n == 1) goto end;
					if (e.keys[2] == 'A' || e.keys[2] == 'C') tune(channel + 1);
					if (e.keys[2] == 'B' || e.keys[2] == 'D') tune(channel - 1);
				} else for (n = 0; n < e.n; n++) {
					char c = e.keys[n];
					if (c == 'f') { big = !big; layout(); }
					if (c == 'v') command("video\n");
					if (c >= '0' && c <= '9') {
						typed = now() - typed_at < 1500 ? typed * 10 + c - '0' : c - '0';
						typed_at = now();
						if (typed >= 2 && typed <= 69) tune(typed);
					}
				}
			} else {
				int press = e.buttons & ~buttons & 1, x = e.x - screen_w;
				buttons = e.buttons;
				if (e.wheel) tune(channel + (e.wheel > 0 ? 1 : -1));
				if (!press) continue;
				if (big || e.y >= BAR) { big = !big; layout(); }
				else if (x >= -100) goto end;
				else if (x >= -154) { big = 1; layout(); }
				else if (x >= -218) command("video\n");
				else if (x >= -262) tune(channel + 1);
				else if (x >= -306) tune(channel - 1);
			}
		}
		if (now() >= next) {
			next = now() + 100;
			if (!state()) break;
			/* A clean picture that didn't change needs no work. Snow moves all the time. */
			if (pictures != shown || strength < 42) { shown = pictures; picture(); }
			if (now() > slow) { slow = now() + 500; bar(); }
			show();
		}
		nap(20);
	}
end:
	screen_close();
	return 0;
}
