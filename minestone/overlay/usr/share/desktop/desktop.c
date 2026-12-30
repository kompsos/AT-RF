/* The desktop of Microbloc Minestone: windows, a bar at the bottom, and six programs. */
#include <minestone.h>

#define TITLE 20
#define BAR 26
#define MAX_WINDOWS 12
#define ROW 16

struct window {
	int used, x, y, w, h, icon, dirty;
	char title[80];
	void *data;
	void (*draw)(struct window *);
	void (*key)(struct window *, const char *, int);
	void (*mouse)(struct window *, int x, int y, int down, int twice); /* down: 1 press, 0 hold, -1 let go */
	void (*wheel)(struct window *, int by);
	void (*tick)(struct window *);
	int (*close)(struct window *); /* 0 keeps it open */
};
static struct window *order[MAX_WINDOWS]; /* The last one is on top. */
static int count, redraw = 1, running = 1, menu_open, has_mouse, backdrop = GREEN;
static char message[200];
static void (*message_yes)(void *);
static void *message_data;

/* ------------------------------------------------------------------ icons */

/* One letter per color: k black, w white, g gray, s shade, d dark, G green, L leaf, n navy, b blue, r red, o orange, y yellow, p purple, B brown, c cyan, P paper */
static const char *LETTERS = "kwgsdGLnbroypBcP";
enum { I_FOLDER, I_TEXT, I_PROGRAM, I_TERMINAL, I_SETTINGS, I_DRIVER, I_LOGO, I_CAVES, I_NETWORK, I_RADIO, I_TV, ICONS };
static const char *ART[ICONS][16] = {
	{"................", "................", ".oooooo.........", "oyyyyyyo........", "oyyyyyyyooooooo.", "oyyyyyyyyyyyyyyo", "oooooooooooooooo", "oyyyyyyyyyyyyyyo", "oyyyyyyyyyyyyyyo", "oyyyyyyyyyyyyyyo", "oyyyyyyyyyyyyyyo", "oyyyyyyyyyyyyyyo", "oyyyyyyyyyyyyyyo", "oooooooooooooooo", "................", "................"},
	{"..ssssssssss....", "..sPPPPPPPsPs...", "..sPPPPPPPsPPs..", "..sPbbbbPPssss..", "..sPPPPPPPPPPs..", "..sPssssssssPs..", "..sPPPPPPPPPPs..", "..sPsssssssPPs..", "..sPPPPPPPPPPs..", "..sPssssssssPs..", "..sPPPPPPPPPPs..", "..sPssssssPPPs..", "..sPPPPPPPPPPs..", "..sPPPPPPPPPPs..", "..ssssssssssss..", "................"},
	{"................", ".dddddddddddddd.", ".dnnnnnnnnnnrnd.", ".dddddddddddddd.", ".dPPPPPPPPPPPPd.", ".dPPPPLLPPPPPPd.", ".dPPPLGGLPPPPPd.", ".dPPLGGGGLPPPPd.", ".dPPPLGGGGLPPPd.", ".dPPPPLGGLPPPPd.", ".dPPPPPLLPPPPPd.", ".dPPPPPPPPPPPPd.", ".dPPPPPPPPPPPPd.", ".dddddddddddddd.", "................", "................"},
	{"................", "ssssssssssssssss", "sggggggggggggggs", "sgkkkkkkkkkkkkgs", "sgkLkkkkkkkkkkgs", "sgkkLkkkkkkkkkgs", "sgkkkLkkkkkkkkgs", "sgkkLkkkkkkkkkgs", "sgkLkkLLLkkkkkgs", "sgkkkkkkkkkkkkgs", "sgkkkkkkkkkkkkgs", "sggggggggggggggs", "sssssssssssssLss", "....ssssssss....", "...ssssssssss...", "................"},
	{"................", ".....bbb........", "....b...bb......", "...b....bb......", "...bb..bbb......", "...bbbbbbbb.....", "....bbbbbbbb....", ".....bbb.bbbb...", "..........bbbb..", "..rr.......bbbb.", ".rrrr.......bbb.", ".rrrrr.......b..", "..rrrooo........", "...rrooooo......", ".......oooo.....", "................"},
	{"................", "......yyyy......", ".....yyyyyy.....", "....yywwyyyy....", "....yywyyyyy....", "....yyyyyyyy....", ".....yyyyyy.....", "......yyyy......", "......ssss......", "......ssss......", ".......ss.......", ".......kk.......", "...kkkkkk.......", "...k............", ".rrrrr..........", ".rrrrr.........."},
	{"................", "..LLLLLLLLLLLL..", ".LGLGGLLGLGGLGL.", ".LLGLLGLLGLLLGL.", ".BLBBLBBLBBLBBB.", ".BBBBBBBBBBBBBB.", ".BoBBBBBBBoBBBB.", ".BBBBoBBBBBBBBB.", ".BBBBBBBBBBBoBB.", ".BBoBBBBoBBBBBB.", ".BBBBBBBBBBBBBB.", ".BBBBBoBBBBBBoB.", ".BoBBBBBBBoBBBB.", "..BBBBBBBBBBBB..", "................", "................"},
	{".......LL.......", ".....LLLLLL.....", "...LLLLLLLLLL...", ".LLLLLLLLLLLLLL.", ".GGLLLLLLLLLLss.", ".BBGGLLLLLLssgg.", ".BBBBGGLLssgggg.", ".BBBBBBssgggggg.", ".BBoBBBssggggsg.", ".BBBBBBssgggggg.", ".BBBBoBssgsgggg.", ".BoBBBBssgggggg.", "...BBBBssgggg...", ".....BBssgg.....", ".......s........", "................"},
	{"................", ".dddddd.........", ".dbbbbd.........", ".dbwbbd.........", ".dbbbbd.........", ".dddddd.........", "..gggg..........", "...yy...........", "...yyyyyyyyy....", "...........y....", ".........dddddd.", ".........dbbbbd.", ".........dbwbbd.", ".........dbbbbd.", ".........dddddd.", "..........gggg.."},
	{"................", "...y.........y..", "..y...y...y...y.", ".y...y..s..y...y", ".y..y..srs..y..y", ".y...y..s..y...y", "..y...y.s.y...y.", "...y....s....y..", "........s.......", ".......sss......", ".......s.s......", "......s...s.....", "......sssss.....", ".....s.....s....", ".....s.....s....", "................"},
	{"................", "....s......s....", ".....s....s.....", "......s..s......", ".......ss.......", ".dddddddddddddd.", ".dnnnnnnnnnndrd.", ".dnnyyynnnnnddd.", ".dnnyyynnnnndsd.", ".dnnnnnnnLnndsd.", ".dnnnnnnLLLndsd.", ".dLLLLLLLLLLdsd.", ".dLLLLLLLLLLddd.", ".dddddddddddddd.", "..dd........dd..", "................"}
};

static void load_icons(void) {
	unsigned char dots[256];
	int i, k;
	for (i = 0; i < ICONS; i++) {
		for (k = 0; k < 256; k++) {
			char c = ART[i][k / 16][k % 16], *at = c == '.' ? 0 : strchr(LETTERS, c);
			dots[k] = at ? at - LETTERS : CLEAR;
		}
		make_sprite(i, 16, 16, dots);
	}
}

/* ------------------------------------------------------------------ small things to draw with */

static void frame(int x, int y, int w, int h, int light, int dark) {
	fill(x, y, w, 1, light); fill(x, y, 1, h, light);
	fill(x, y + h - 1, w, 1, dark); fill(x + w - 1, y, 1, h, dark);
}
static void button(int x, int y, int w, const char *label, int down) {
	int h = 22;
	fill(x, y, w, h, GRAY);
	frame(x, y, w, h, down ? DARK : WHITE, down ? WHITE : DARK);
	text(x + (w - (int)strlen(label) * 8) / 2 + down, y + 3 + down, BLACK, CLEAR, label);
}
static void text_max(int x, int y, int ink, int paper, const char *s, int max) {
	int n = strlen(s);
	text_n(x, y, ink, paper, s, n > max ? max : n);
}
static void scrollbar(int x, int y, int h, int first, int shown, int all) {
	int size, at;
	fill(x, y, 12, h, SHADE);
	if (all < 1) all = 1;
	size = shown >= all ? h : h * shown / all;
	if (size < 12) size = 12;
	at = shown >= all ? 0 : (h - size) * first / (all - shown);
	fill(x, y + at, 12, size, GRAY);
	frame(x, y + at, 12, size, WHITE, DARK);
}
static int inside(int x, int y, int bx, int by, int bw, int bh) { return x >= bx && x < bx + bw && y >= by && y < by + bh; }

/* The room inside a window */
#define LEFT(w) ((w)->x + 3)
#define TOP(w) ((w)->y + TITLE + 3)
#define WIDE(w) ((w)->w - 6)
#define HIGH(w) ((w)->h - TITLE - 6)

static struct window *open_window(const char *title, int icon, int w, int h, int data) {
	struct window *n;
	static int step;
	if (count == MAX_WINDOWS) return 0;
	n = calloc(1, sizeof *n);
	n->used = 1; n->icon = icon;
	if (w > screen_w - 8) w = screen_w - 8;
	if (h > screen_h - BAR - 8) h = screen_h - BAR - 8;
	n->w = w; n->h = h;
	n->x = 60 + step * 26; n->y = 14 + step * 24; step = (step + 1) % 5;
	if (n->x + w > screen_w) n->x = (screen_w - w) / 2;
	if (n->y + h > screen_h - BAR) n->y = (screen_h - BAR - h) / 2;
	snprintf(n->title, sizeof n->title, "%s", title);
	n->data = calloc(1, data);
	order[count++] = n;
	redraw = 1;
	return n;
}
static void close_window(struct window *w) {
	int i;
	if (w->close && !w->close(w)) return;
	for (i = 0; order[i] != w; i++);
	for (; i < count - 1; i++) order[i] = order[i + 1];
	count--;
	free(w->data); free(w);
	redraw = 1;
}
static void raise_window(struct window *w) {
	int i;
	for (i = 0; order[i] != w; i++);
	for (; i < count - 1; i++) order[i] = order[i + 1];
	order[count - 1] = w;
	redraw = 1;
}
static void tell(const char *s) { snprintf(message, sizeof message, "%s", s); message_yes = 0; redraw = 1; }
static void ask(const char *s, void (*yes)(void *), void *data) { tell(s); message_yes = yes; message_data = data; }

/* Runs a command and shows what it says. Returns 1 when it went well. */
static int run_quiet(const char *command) {
	char line[200] = "", more[200];
	FILE *f;
	snprintf(more, sizeof more, "%s 2>&1", command);
	f = popen(more, "r");
	if (!f) return 0;
	while (fgets(more, sizeof more, f)) if (!line[0]) strcpy(line, more);
	if (pclose(f) == 0) return 1;
	line[strlen(line) ? strlen(line) - 1 : 0] = 0;
	tell(line[0] ? line : "That did not work.");
	return 0;
}
static void read_line(const char *path, char *to, int size) {
	FILE *f = fopen(path, "r");
	to[0] = 0;
	if (!f) return;
	if (!fgets(to, size, f)) to[0] = 0;
	fclose(f);
	if (*to && to[strlen(to) - 1] == '\n') to[strlen(to) - 1] = 0;
}

static struct window *open_files(const char *path);
static struct window *open_editor(const char *path);
static struct window *open_terminal(const char *command);
static struct window *open_settings(void);
static struct window *open_drivers(void);
static struct window *open_network(void);

/* ------------------------------------------------------------------ terminal */

#define TCOLS 76
#define TROWS 24
struct terminal {
	int fd, pid, cx, cy, sx, sy, top, bottom, attr, hidden, wrap, app;
	int state, args[8], argn, ask, uni, left;
	unsigned short ch[TROWS][TCOLS];
	unsigned char at[TROWS][TCOLS]; /* paper * 16 + ink */
	unsigned touched; /* rows that changed since they were drawn */
};
static const unsigned char ANSI[16] = {BLACK, RED, LEAF, ORANGE, BLUE, PURPLE, CYAN, GRAY, SHADE, RED, LEAF, YELLOW, BLUE, PURPLE, CYAN, WHITE};

static void term_blank(struct terminal *t, int y, int x, int to) {
	for (; x < to; x++) { t->ch[y][x] = ' '; t->at[y][x] = t->attr & 0xF0 | 7; }
	t->touched |= 1u << y;
}
static void term_scroll(struct terminal *t, int from, int n) {
	int y;
	if (n > 0) {
		if (n > t->bottom - from + 1) n = t->bottom - from + 1;
		for (y = from; y <= t->bottom - n; y++) { memcpy(t->ch[y], t->ch[y + n], sizeof t->ch[y]); memcpy(t->at[y], t->at[y + n], TCOLS); }
		for (y = t->bottom - n + 1; y <= t->bottom; y++) term_blank(t, y, 0, TCOLS);
	} else {
		n = -n;
		if (n > t->bottom - from + 1) n = t->bottom - from + 1;
		for (y = t->bottom; y >= from + n; y--) { memcpy(t->ch[y], t->ch[y - n], sizeof t->ch[y]); memcpy(t->at[y], t->at[y - n], TCOLS); }
		for (y = from; y < from + n; y++) term_blank(t, y, 0, TCOLS);
	}
	for (y = from; y <= t->bottom; y++) t->touched |= 1u << y;
}
static void term_down(struct terminal *t) { if (t->cy == t->bottom) term_scroll(t, t->top, 1); else if (t->cy < TROWS - 1) t->cy++; }
static void term_letter(struct terminal *t, int c) {
	if (t->wrap) { t->cx = 0; term_down(t); t->wrap = 0; }
	t->ch[t->cy][t->cx] = c; t->at[t->cy][t->cx] = t->attr;
	t->touched |= 1u << t->cy;
	if (t->cx == TCOLS - 1) t->wrap = 1; else t->cx++;
}
static void term_colors(struct terminal *t) {
	int i;
	static int bold, swap;
	for (i = 0; i <= t->argn; i++) {
		int p = t->args[i], ink = t->attr & 7, paper = t->attr >> 4;
		if (p == 0) { ink = 7; paper = bold = swap = 0; }
		else if (p == 1) bold = 8;
		else if (p == 22) bold = 0;
		else if (p == 7 && !swap || p == 27 && swap) { int k = ink; ink = paper & 7; paper = k; swap = p == 7; }
		else if (p >= 30 && p < 38) ink = p - 30;
		else if (p == 39) ink = 7;
		else if (p >= 40 && p < 48) paper = p - 40;
		else if (p == 49) paper = 0;
		else if (p >= 90 && p < 98) { ink = p - 90; bold = 8; }
		t->attr = paper << 4 | ink | bold;
	}
}
static void term_code(struct terminal *t, int c) {
	int n = t->args[0] ? t->args[0] : 1, m = t->args[1] ? t->args[1] : 1, y;
	char reply[24];
	if (t->ask) {
		if (c == 'h' || c == 'l') for (y = 0; y <= t->argn; y++) { if (t->args[y] == 25) t->hidden = c == 'l'; if (t->args[y] == 1) t->app = c == 'h'; }
		return;
	}
	t->wrap = 0;
	switch (c) {
	case 'A': t->cy = t->cy - n < 0 ? 0 : t->cy - n; break;
	case 'B': t->cy = t->cy + n >= TROWS ? TROWS - 1 : t->cy + n; break;
	case 'C': t->cx = t->cx + n >= TCOLS ? TCOLS - 1 : t->cx + n; break;
	case 'D': t->cx = t->cx - n < 0 ? 0 : t->cx - n; break;
	case 'G': t->cx = n > TCOLS ? TCOLS - 1 : n - 1; break;
	case 'd': t->cy = n > TROWS ? TROWS - 1 : n - 1; break;
	case 'H': case 'f': t->cy = n > TROWS ? TROWS - 1 : n - 1; t->cx = m > TCOLS ? TCOLS - 1 : m - 1; break;
	case 'J':
		if (t->args[0] == 0) { term_blank(t, t->cy, t->cx, TCOLS); for (y = t->cy + 1; y < TROWS; y++) term_blank(t, y, 0, TCOLS); }
		else if (t->args[0] == 1) { for (y = 0; y < t->cy; y++) term_blank(t, y, 0, TCOLS); term_blank(t, t->cy, 0, t->cx + 1); }
		else for (y = 0; y < TROWS; y++) term_blank(t, y, 0, TCOLS);
		break;
	case 'K': term_blank(t, t->cy, t->args[0] ? 0 : t->cx, t->args[0] == 1 ? t->cx + 1 : TCOLS); break;
	case 'L': if (t->cy >= t->top && t->cy <= t->bottom) term_scroll(t, t->cy, -n); break;
	case 'M': if (t->cy >= t->top && t->cy <= t->bottom) term_scroll(t, t->cy, n); break;
	case 'S': term_scroll(t, t->top, n); break;
	case 'T': term_scroll(t, t->top, -n); break;
	case 'P': case '@':
		if (n > TCOLS - t->cx) n = TCOLS - t->cx;
		if (c == 'P') {
			memmove(&t->ch[t->cy][t->cx], &t->ch[t->cy][t->cx + n], (TCOLS - t->cx - n) * 2);
			memmove(&t->at[t->cy][t->cx], &t->at[t->cy][t->cx + n], TCOLS - t->cx - n);
			term_blank(t, t->cy, TCOLS - n, TCOLS);
		} else {
			memmove(&t->ch[t->cy][t->cx + n], &t->ch[t->cy][t->cx], (TCOLS - t->cx - n) * 2);
			memmove(&t->at[t->cy][t->cx + n], &t->at[t->cy][t->cx], TCOLS - t->cx - n);
			term_blank(t, t->cy, t->cx, t->cx + n);
		}
		break;
	case 'X': term_blank(t, t->cy, t->cx, t->cx + n > TCOLS ? TCOLS : t->cx + n); break;
	case 'm': term_colors(t); break;
	case 'r':
		t->top = n - 1; t->bottom = t->args[1] ? t->args[1] - 1 : TROWS - 1;
		if (t->bottom >= TROWS || t->bottom <= t->top) { t->top = 0; t->bottom = TROWS - 1; }
		t->cx = t->cy = 0;
		break;
	case 's': t->sx = t->cx; t->sy = t->cy; break;
	case 'u': t->cx = t->sx; t->cy = t->sy; break;
	case 'n': if (t->args[0] == 6) write(t->fd, reply, sprintf(reply, "\033[%d;%dR", t->cy + 1, t->cx + 1)); break;
	}
}
static void term_byte(struct terminal *t, int b) {
	switch (t->state) {
	case 1: /* after ESC */
		t->state = 0;
		if (b == '[') { t->state = 2; memset(t->args, 0, sizeof t->args); t->argn = t->ask = 0; }
		else if (b == '(' || b == ')') t->state = 3;
		else if (b == ']') t->state = 4;
		else if (b == '7') { t->sx = t->cx; t->sy = t->cy; }
		else if (b == '8') { t->cx = t->sx; t->cy = t->sy; }
		else if (b == 'M') { if (t->cy == t->top) term_scroll(t, t->top, -1); else if (t->cy) t->cy--; }
		else if (b == 'D') term_down(t);
		return;
	case 2:
		if (b >= '0' && b <= '9') { if (t->args[t->argn] < 1000) t->args[t->argn] = t->args[t->argn] * 10 + b - '0'; }
		else if (b == ';') { if (t->argn < 7) t->argn++; }
		else if (b == '?') t->ask = 1;
		else if (b >= '@') { t->state = 0; term_code(t, b); }
		return;
	case 3: t->state = 0; return;
	case 4: if (b == 7 || b == 27) t->state = b == 27 ? 3 : 0; return;
	}
	if (t->left && (b & 0xC0) == 0x80) { t->uni = t->uni << 6 | b & 63; if (!--t->left) term_letter(t, t->uni); return; }
	t->left = 0;
	switch (b) {
	case 27: t->state = 1; return;
	case '\r': t->cx = t->wrap = 0; return;
	case '\n': case 11: case 12: t->wrap = 0; term_down(t); return;
	case 8: t->wrap = 0; if (t->cx) t->cx--; return;
	case 9: t->cx = (t->cx | 7) + 1; if (t->cx >= TCOLS) t->cx = TCOLS - 1; return;
	}
	if (b < 32) return;
	if (b < 128) term_letter(t, b);
	else if (b >= 0xF0) { t->left = 3; t->uni = b & 7; }
	else if (b >= 0xE0) { t->left = 2; t->uni = b & 15; }
	else if (b >= 0xC0) { t->left = 1; t->uni = b & 31; }
}
static void term_draw_row(struct window *w, int y) {
	struct terminal *t = w->data;
	char out[TCOLS * 3];
	int x = 0;
	while (x < TCOLS) {
		int from = x, at = t->at[y][x], n = 0;
		for (; x < TCOLS && t->at[y][x] == at; x++) {
			int c = t->ch[y][x];
			if (c < 128) out[n++] = c;
			else if (c < 0x800) { out[n++] = 0xC0 | c >> 6; out[n++] = 0x80 | c & 63; }
			else { out[n++] = 0xE0 | c >> 12; out[n++] = 0x80 | c >> 6 & 63; out[n++] = 0x80 | c & 63; }
		}
		text_n(LEFT(w) + 2 + from * 8, TOP(w) + 2 + y * 16, ANSI[at & 15], ANSI[at >> 4], out, n);
	}
	if (!t->hidden && t->cy == y) fill(LEFT(w) + 2 + t->cx * 8, TOP(w) + 2 + y * 16 + 13, 8, 2, LEAF);
}
static void term_draw(struct window *w) {
	struct terminal *t = w->data;
	int y;
	fill(LEFT(w), TOP(w), WIDE(w), HIGH(w), BLACK);
	for (y = 0; y < TROWS; y++) term_draw_row(w, y);
	t->touched = 0;
}
static void term_tick(struct window *w) {
	struct terminal *t = w->data;
	unsigned char b[2048];
	int i, n, round, old = t->cy, was = t->cx;
	for (round = 0; round < 4; round++) {
		n = read(t->fd, b, sizeof b);
		if (n <= 0) break;
		for (i = 0; i < n; i++) term_byte(t, b[i]);
	}
	if (!round && waitpid(t->pid, 0, 1) == t->pid) { t->pid = 0; close_window(w); return; }
	if (t->cy != old || t->cx != was) t->touched |= 1u << old | 1u << t->cy;
	if (!t->touched) return;
	if (order[count - 1] != w || menu_open || message[0] || !access("/tmp/screen-free", 0)) { redraw = 1; return; }
	for (i = 0; i < TROWS; i++) if (t->touched >> i & 1) term_draw_row(w, i);
	t->touched = 0;
	w->dirty = 1;
}
static void term_key(struct window *w, const char *k, int n) {
	struct terminal *t = w->data;
	if (t->app && n == 3 && k[0] == 27 && k[1] == '[' && k[2] >= 'A' && k[2] <= 'D') { char a[3] = {27, 'O', k[2]}; write(t->fd, a, 3); }
	else write(t->fd, k, n);
}
static int term_close(struct window *w) {
	struct terminal *t = w->data;
	close(t->fd);
	if (t->pid) { kill(t->pid, 1); waitpid(t->pid, 0, 1); }
	return 1;
}
static struct window *open_terminal(const char *command) {
	struct window *w = open_window("Terminal", I_TERMINAL, TCOLS * 8 + 10, TROWS * 16 + TITLE + 10, sizeof(struct terminal));
	struct winsize size = {TROWS, TCOLS, 0, 0};
	struct terminal *t;
	int y;
	if (!w) return 0;
	t = w->data;
	t->bottom = TROWS - 1; t->attr = 7;
	for (y = 0; y < TROWS; y++) term_blank(t, y, 0, TCOLS);
	t->pid = forkpty(&t->fd, 0, 0, &size);
	if (!t->pid) {
		close(draw_fd); close(event_fd);
		setenv("TERM", "linux", 1);
		setenv("IN_WINDOW", "1", 1);
		if (command) execlp("sh", "sh", "-c", command, NULL);
		execlp("sh", "sh", "-l", NULL);
		_exit(1);
	}
	fcntl(t->fd, F_SETFL, O_NONBLOCK);
	w->draw = term_draw; w->key = term_key; w->tick = term_tick; w->close = term_close;
	return w;
}

/* ------------------------------------------------------------------ files */

#define MAX_FILES 400
#define FTOP 50
struct files {
	char path[300], (*names)[64];
	long sizes[MAX_FILES];
	unsigned char dirs[MAX_FILES];
	int n, first, chosen, typing; /* typing: 1 new folder, 2 new file, 3 new name */
	char typed[60];
};
static int by_name(const void *a, const void *b) { return strcasecmp(a, b); }
static void files_load(struct window *w) {
	struct files *f = w->data;
	void *d = opendir(f->path[0] ? f->path : "/");
	struct dirent *e;
	struct stat s;
	char full[600];
	int i;
	f->n = 0; f->first = 0; f->chosen = -1; f->typing = 0;
	if (d) {
		while (f->n < MAX_FILES && (e = readdir(d))) {
			if (e->d_name[0] == '.' || strlen(e->d_name) > 60) continue;
			snprintf(full, sizeof full, "%s/%s", f->path, e->d_name);
			/* Folders come first. The letter in front does the sorting. */
			f->names[f->n][0] = e->d_type == 4 || e->d_type == 10 && !stat(full, &s) && S_ISDIR(s.st_mode) ? '1' : '2';
			strcpy(f->names[f->n++] + 1, e->d_name);
		}
		closedir(d);
	}
	qsort(f->names, f->n, 64, by_name);
	for (i = 0; i < f->n; i++) {
		f->dirs[i] = f->names[i][0] == '1';
		snprintf(full, sizeof full, "%s/%s", f->path, f->names[i] + 1);
		f->sizes[i] = f->dirs[i] || stat(full, &s) ? 0 : s.st_size;
	}
	snprintf(w->title, sizeof w->title, "Files  %s", f->path[0] ? f->path : "/");
	redraw = 1;
}
static int files_rows(struct window *w) { return (HIGH(w) - FTOP - 20) / 18; }
static const char *FILE_BUTTONS[] = {"Up", "Home", "New folder", "New file", "Rename", "Delete", "Drives"};
static const int FILE_X[] = {4, 40, 92, 188, 268, 332, 396, 460};
static void files_draw(struct window *w) {
	struct files *f = w->data;
	int x = LEFT(w), y = TOP(w), i, rows = files_rows(w);
	char size[32];
	fill(x, y, WIDE(w), HIGH(w), GRAY);
	for (i = 0; i < 7; i++) button(x + FILE_X[i], y + 4, FILE_X[i + 1] - FILE_X[i] - 4, FILE_BUTTONS[i], 0);
	fill(x + 4, y + 30, WIDE(w) - 8, HIGH(w) - 52, PAPER);
	frame(x + 4, y + 30, WIDE(w) - 8, HIGH(w) - 52, DARK, WHITE);
	if (f->typing) {
		static const char *what[] = {"", "Name of the new folder: ", "Name of the new file: ", "New name: "};
		text(x + 10, y + 34, BLACK, CLEAR, what[f->typing]);
		text(x + 10 + strlen(what[f->typing]) * 8, y + 34, NAVY, CLEAR, f->typed);
		fill(x + 10 + (strlen(what[f->typing]) + strlen(f->typed)) * 8, y + 47, 8, 2, NAVY);
	} else {
		text(x + 30, y + 34, SHADE, CLEAR, "Name");
		text(x + WIDE(w) - 100, y + 34, SHADE, CLEAR, "Size");
	}
	for (i = 0; i < rows && f->first + i < f->n; i++) {
		int k = f->first + i, on = k == f->chosen, ly = y + FTOP + i * 18;
		if (on) fill(x + 6, ly, WIDE(w) - 26, 18, NAVY);
		sprite(f->dirs[k] ? I_FOLDER : I_TEXT, x + 10, ly + 1, 1);
		text_max(x + 30, ly + 1, on ? WHITE : BLACK, CLEAR, f->names[k] + 1, (WIDE(w) - 140) / 8);
		if (!f->dirs[k]) {
			if (f->sizes[k] < 10240) sprintf(size, "%ld", f->sizes[k]); else sprintf(size, "%ld KB", f->sizes[k] / 1024);
			text(x + WIDE(w) - 100, ly + 1, on ? WHITE : BLACK, CLEAR, size);
		}
	}
	scrollbar(x + WIDE(w) - 18, y + FTOP - 18, HIGH(w) - 56, f->first, rows, f->n);
	sprintf(size, f->n == 1 ? "1 item" : "%d items", f->n);
	text(x + 6, y + HIGH(w) - 18, BLACK, CLEAR, size);
}
static void files_up(struct window *w) {
	struct files *f = w->data;
	char *slash = strrchr(f->path, '/');
	if (slash) *slash = 0;
	files_load(w);
}
static int is_text(const char *path) {
	unsigned char b[256];
	int fd = open(path, O_RDONLY), n, i;
	if (fd < 0) return 0;
	n = read(fd, b, sizeof b);
	close(fd);
	for (i = 0; i < n; i++) if (b[i] < 9) return 0;
	return 1;
}
/* Puts a name in quotes for the shell, whatever is in it. */
static void quoted(char *to, const char *name) {
	*to++ = '\'';
	for (; *name; name++) if (*name == '\'') { strcpy(to, "'\\''"); to += 4; } else *to++ = *name;
	*to++ = '\''; *to = 0;
}
/* Starts the program for a picture, a sound or a zip. Returns 0 for any other file. */
static int opens_with(const char *full) {
	static const char *KINDS[][2] = {{".png", "view"}, {".jpg", "view"}, {".jpeg", "view"}, {".gif", "view"}, {".bmp", "view"}, {".ppm", "view"}, {".pgm", "view"},
		{".wav", "play"}, {".mp3", "open"}, {".ogg", "open"}, {".flac", "open"}, {".song", "play"}, {".zip", "unzip list"}, {".tar", "tar -tvf"}};
	char name[1700], command[1800];
	int i, n = strlen(full), k;
	for (i = 0; i < sizeof KINDS / sizeof *KINDS; i++) {
		k = strlen(KINDS[i][0]);
		if (n <= k || strcasecmp(full + n - k, KINDS[i][0])) continue;
		quoted(name, full);
		snprintf(command, sizeof command, i < 7 ? "/usr/bin/%s %s || sleep 4" : i < 9 ? "echo 'Playing. Ctrl+C stops.'; %s %s || sleep 4" : "%s %s | less", KINDS[i][1], name);
		open_terminal(command);
		return 1;
	}
	return 0;
}
static void files_enter(struct window *w) {
	struct files *f = w->data;
	char full[400];
	if (f->chosen < 0) return;
	snprintf(full, sizeof full, "%s/%s", f->path, f->names[f->chosen] + 1);
	if (f->dirs[f->chosen]) { strcpy(f->path, full); files_load(w); }
	else if (opens_with(full)) ;
	else if (is_text(full)) open_editor(full);
	else if (!access(full, 1)) open_terminal(full);
	else tell("There is no program here that opens this file.");
}
static void files_delete(void *data) {
	struct window *w = data;
	struct files *f = w->data;
	char full[400];
	snprintf(full, sizeof full, "%s/%s", f->path, f->names[f->chosen] + 1);
	if (f->dirs[f->chosen] ? rmdir(full) : unlink(full)) tell(f->dirs[f->chosen] ? "Only an empty folder can be deleted here." : "This file can't be deleted.");
	files_load(w);
}
static void files_mouse(struct window *w, int x, int y, int down, int twice) {
	struct files *f = w->data;
	int i, rows = files_rows(w);
	char what[120];
	if (x >= WIDE(w) - 20 && y > 30 && down >= 0) { /* scroll bar */
		int all = f->n - rows;
		if (all > 0) { f->first = (y - FTOP) * all / (HIGH(w) - 80); if (f->first < 0) f->first = 0; if (f->first > all) f->first = all; redraw = 1; }
		return;
	}
	if (down != 1) return;
	if (y >= 4 && y < 26) {
		for (i = 0; i < 7; i++) if (x >= FILE_X[i] && x < FILE_X[i + 1] - 4) break;
		f->typing = 0; redraw = 1;
		if (i == 0) files_up(w);
		if (i == 1) { strcpy(f->path, "/root"); files_load(w); }
		if (i == 6) { strcpy(f->path, "/drives"); files_load(w); }
		if (i == 2 || i == 3) { f->typing = i - 1; f->typed[0] = 0; }
		if (i > 3 && i < 6 && f->chosen < 0) { tell("Click a file first."); return; }
		if (i == 4) { f->typing = 3; strcpy(f->typed, f->names[f->chosen] + 1); }
		if (i == 5) { snprintf(what, sizeof what, "Delete %s?", f->names[f->chosen] + 1); ask(what, files_delete, w); }
		return;
	}
	i = f->first + (y - FTOP) / 18;
	if (y < FTOP || i >= f->n || (y - FTOP) / 18 >= rows) i = -1;
	f->typing = 0;
	if (twice && i >= 0 && i == f->chosen) files_enter(w); else f->chosen = i;
	redraw = 1;
}
static void files_wheel(struct window *w, int by) {
	struct files *f = w->data;
	int max = f->n - files_rows(w);
	f->first -= by * 3;
	if (f->first > max) f->first = max;
	if (f->first < 0) f->first = 0;
	redraw = 1;
}
static void files_key(struct window *w, const char *k, int n) {
	struct files *f = w->data;
	int rows = files_rows(w), size = strlen(f->typed);
	char full[400], to[400];
	redraw = 1;
	if (f->typing) {
		if (k[0] == 127) { if (size) f->typed[size - 1] = 0; }
		else if (k[0] == '\r' && size) {
			int bad;
			snprintf(to, sizeof to, "%s/%s", f->path, f->typed);
			if (strchr(f->typed, '/')) { tell("A name can't have a / in it."); return; }
			if (!access(to, 0)) { tell("That name is already used."); return; }
			if (f->typing == 1) bad = mkdir(to, 0755);
			else if (f->typing == 2) { FILE *new = fopen(to, "w"); bad = !new; if (new) fclose(new); }
			else { snprintf(full, sizeof full, "%s/%s", f->path, f->names[f->chosen] + 1); bad = rename(full, to); }
			if (bad) tell("That did not work here.");
			files_load(w);
		} else if (k[0] == 27) { if (n == 1) f->typing = 0; }
		else if (k[0] >= ' ' && size + n < 59) memcpy(f->typed + size, k, n + 1);
		return;
	}
	if (k[0] == '\r') files_enter(w);
	else if (k[0] == 127) files_up(w);
	else if (n == 3 && k[0] == 27) {
		if (k[2] == 'A' && f->chosen > 0) f->chosen--;
		if (k[2] == 'B' && f->chosen < f->n - 1) f->chosen++;
		if (f->chosen >= 0 && f->chosen < f->first) f->first = f->chosen;
		if (f->chosen >= f->first + rows) f->first = f->chosen - rows + 1;
	}
}
static int files_close(struct window *w) { free(((struct files *)w->data)->names); return 1; }
static struct window *open_files(const char *path) {
	struct window *w = open_window("Files", I_FOLDER, 472, 330, sizeof(struct files));
	struct files *f;
	if (!w) return 0;
	f = w->data;
	f->names = malloc(MAX_FILES * 64);
	strcpy(f->path, path);
	w->draw = files_draw; w->mouse = files_mouse; w->key = files_key; w->wheel = files_wheel; w->close = files_close;
	files_load(w);
	return w;
}

/* ------------------------------------------------------------------ editor */

struct editor {
	char path[300], *t; /* the text, in one piece */
	int n, room, at, top, left, changed, sure;
};
static int line_start(struct editor *e, int at) { while (at > 0 && e->t[at - 1] != '\n') at--; return at; }
static int line_end(struct editor *e, int at) { while (at < e->n && e->t[at] != '\n') at++; return at; }
static int edit_rows(struct window *w) { return (HIGH(w) - 34) / 16; }
static int edit_cols(struct window *w) { return (WIDE(w) - 24) / 8; }
static void edit_title(struct window *w) {
	struct editor *e = w->data;
	char *name = strrchr(e->path, '/');
	snprintf(w->title, sizeof w->title, "%s%s", name ? name + 1 : e->path, e->changed ? " *" : "");
}
static void edit_draw(struct window *w) {
	struct editor *e = w->data;
	int x = LEFT(w), y = TOP(w), i, at = 0, cols = edit_cols(w), rows = edit_rows(w), lines = 0, k;
	char out[256];
	fill(x, y, WIDE(w), HIGH(w), GRAY);
	button(x + 4, y + 3, 56, "Save", 0); button(x + 64, y + 3, 56, "Print", 0);
	text_max(x + 130, y + 6, SHADE, CLEAR, e->path, cols - 17);
	fill(x + 2, y + 28, WIDE(w) - 4, HIGH(w) - 30, PAPER);
	frame(x + 2, y + 28, WIDE(w) - 4, HIGH(w) - 30, DARK, WHITE);
	for (i = 0; i < e->n; i++) if (e->t[i] == '\n') lines++;
	for (i = 0; i < e->top && at < e->n; i++) at = line_end(e, at) + 1;
	for (i = 0; i < rows && at <= e->n; i++) {
		int end = line_end(e, at), n = 0, col = 0, cursor = -1;
		for (k = at; k <= end; k++) {
			if (k == e->at) cursor = col;
			if (k == end) break;
			if (e->t[k] == '\t') { do { if (col >= e->left && n < cols) out[n++] = ' '; col++; } while (col % 4); }
			else { if (col >= e->left && n < cols) out[n++] = (unsigned char)e->t[k] < 32 ? '?' : e->t[k]; col++; }
		}
		text_n(x + 6, y + 31 + i * 16, BLACK, CLEAR, out, n);
		if (cursor >= e->left && cursor - e->left <= cols) fill(x + 5 + (cursor - e->left) * 8, y + 31 + i * 16, 2, 16, RED);
		at = end + 1;
	}
	scrollbar(x + WIDE(w) - 16, y + 29, HIGH(w) - 32, e->top, rows, lines + 1);
}
static void edit_follow(struct window *w) { /* Keeps the cursor in sight. */
	struct editor *e = w->data;
	int row = 0, col = 0, i;
	for (i = 0; i < e->at; i++) {
		if (e->t[i] == '\n') { row++; col = 0; }
		else if (e->t[i] == '\t') col = (col / 4 + 1) * 4;
		else col++;
	}
	if (row < e->top) e->top = row;
	if (row >= e->top + edit_rows(w)) e->top = row - edit_rows(w) + 1;
	if (col < e->left) e->left = col > 8 ? col - 8 : 0;
	if (col >= e->left + edit_cols(w)) e->left = col - edit_cols(w) + 8;
	redraw = 1;
}
static void edit_save(struct window *w) {
	struct editor *e = w->data;
	FILE *f = fopen(e->path, "w");
	if (!f) { tell("This file can't be saved here."); return; }
	if ((int)fwrite(e->t, 1, e->n, f) != e->n) tell("The disk is full.");
	else e->changed = 0;
	fclose(f);
	edit_title(w);
	redraw = 1;
}
static void edit_print(struct editor *e) { /* What is in the window, also when it isn't saved */
	char line[80] = "";
	FILE *f = popen("print - > /tmp/printed 2>&1", "w");
	if (!f) return;
	fwrite(e->t, 1, e->n, f);
	pclose(f);
	f = fopen("/tmp/printed", "r");
	if (!f) return;
	if (!fgets(line, sizeof line, f)) line[0] = 0;
	fclose(f);
	if (strchr(line, '\n')) *strchr(line, '\n') = 0;
	tell(line);
}
static void edit_insert(struct editor *e, const char *k, int n) {
	if (e->n + n + 1 > e->room) { e->room = (e->n + n) * 2 + 256; e->t = realloc(e->t, e->room); }
	memmove(e->t + e->at + n, e->t + e->at, e->n - e->at);
	memcpy(e->t + e->at, k, n);
	e->n += n; e->at += n; e->changed = 1;
}
static void edit_remove(struct editor *e, int at) {
	if (at < 0 || at >= e->n) return;
	memmove(e->t + at, e->t + at + 1, e->n - at - 1);
	e->n--; e->at = at; e->changed = 1;
}
static void edit_vertical(struct editor *e, int by) {
	int start = line_start(e, e->at), col = e->at - start, end;
	for (; by < 0 && start > 0; by++) start = line_start(e, start - 1);
	for (; by > 0 && line_end(e, start) < e->n; by--) start = line_end(e, start) + 1;
	end = line_end(e, start);
	e->at = start + col > end ? end : start + col;
}
static void edit_key(struct window *w, const char *k, int n) {
	struct editor *e = w->data;
	int i;
	e->sure = 0;
	if (k[0] == 27 && n > 1) {
		switch (k[2]) {
		case 'A': edit_vertical(e, -1); break;
		case 'B': edit_vertical(e, 1); break;
		case 'C': if (e->at < e->n) e->at++; break;
		case 'D': if (e->at) e->at--; break;
		case '1': if (n == 4) e->at = line_start(e, e->at); break;
		case '4': e->at = line_end(e, e->at); break;
		case '3': edit_remove(e, e->at); break;
		case '5': edit_vertical(e, -edit_rows(w)); break;
		case '6': edit_vertical(e, edit_rows(w)); break;
		}
	} else if (k[0] == 19) { edit_save(w); return; }
	else if (k[0] == 127) edit_remove(e, e->at - 1);
	else for (i = 0; i < n; i++) {
		char c = k[i] == '\r' ? '\n' : k[i];
		if (c == '\n' || c == '\t' || (unsigned char)c >= ' ') edit_insert(e, &c, 1);
	}
	edit_title(w);
	edit_follow(w);
}
static void edit_mouse(struct window *w, int x, int y, int down, int twice) {
	struct editor *e = w->data;
	int row, col = 0, at = 0, want;
	if (down == 1 && inside(x, y, 4, 3, 56, 22)) { edit_save(w); return; }
	if (down == 1 && inside(x, y, 64, 3, 56, 22)) { edit_print(e); return; }
	if (down < 0 || y < 31) return;
	if (x >= WIDE(w) - 18) {
		int lines = 1, i;
		for (i = 0; i < e->n; i++) lines += e->t[i] == '\n';
		if (lines > edit_rows(w)) e->top = (y - 31) * (lines - edit_rows(w)) / (HIGH(w) - 40);
		if (e->top > lines - 1) e->top = lines - 1;
		redraw = 1;
		return;
	}
	if (down != 1) return;
	want = (x - 2) / 8 + e->left;
	for (row = e->top + (y - 31) / 16; row > 0 && at < e->n; row--) { at = line_end(e, at); if (at < e->n) at++; }
	while (at < e->n && e->t[at] != '\n' && col < want) { col = e->t[at] == '\t' ? (col / 4 + 1) * 4 : col + 1; at++; }
	e->at = at;
	redraw = 1;
}
static void edit_wheel(struct window *w, int by) {
	struct editor *e = w->data;
	int lines = 0, i;
	for (i = 0; i < e->n; i++) lines += e->t[i] == '\n';
	e->top -= by * 3;
	if (e->top > lines) e->top = lines;
	if (e->top < 0) e->top = 0;
	redraw = 1;
}
static void edit_drop(void *w) { ((struct editor *)((struct window *)w)->data)->sure = 1; close_window(w); }
static int edit_close(struct window *w) {
	struct editor *e = w->data;
	if (e->changed && !e->sure) { ask("Close without saving?", edit_drop, w); return 0; }
	free(e->t);
	return 1;
}
static struct window *open_editor(const char *path) {
	struct window *w = open_window("Editor", I_TEXT, 500, 360, sizeof(struct editor));
	struct editor *e;
	struct stat s;
	int fd, n;
	if (!w) return 0;
	e = w->data;
	strcpy(e->path, path);
	if (stat(path, &s)) s.st_size = 0;
	if (s.st_size > 200000) { s.st_size = 0; strcpy(e->path, "/root/too-big"); tell("This file is too big for the editor."); }
	e->room = s.st_size + 256;
	e->t = malloc(e->room);
	fd = open(path, O_RDONLY);
	if (fd >= 0) { while (e->n < s.st_size && (n = read(fd, e->t + e->n, s.st_size - e->n)) > 0) e->n += n; close(fd); }
	w->draw = edit_draw; w->key = edit_key; w->mouse = edit_mouse; w->wheel = edit_wheel; w->close = edit_close;
	edit_title(w);
	return w;
}

/* ------------------------------------------------------------------ settings */

struct settings { char name[24], type[16], start[16], parts[14][90]; int n; };
static const unsigned char BACKDROPS[] = {GREEN, NAVY, BLUE, PURPLE, BROWN, DARK};
static void set_load(struct settings *s) {
	FILE *f;
	read_line("/etc/hostname", s->name, sizeof s->name);
	read_line("/etc/minestone-type", s->type, sizeof s->type);
	read_line("/etc/minestone-start", s->start, sizeof s->start);
	s->n = 0;
	f = popen("hardware", "r");
	while (f && s->n < 14 && fgets(s->parts[s->n], 90, f)) { s->parts[s->n][strlen(s->parts[s->n]) - 1] = 0; s->n++; }
	if (f) pclose(f);
}
static void set_draw(struct window *w) {
	struct settings *s = w->data;
	int x = LEFT(w), y = TOP(w), i;
	fill(x, y, WIDE(w), HIGH(w), GRAY);
	text(x + 10, y + 10, BLACK, CLEAR, "Name");
	fill(x + 90, y + 7, 190, 22, PAPER); frame(x + 90, y + 7, 190, 22, DARK, WHITE);
	text(x + 96, y + 10, BLACK, CLEAR, s->name);
	fill(x + 96 + strlen(s->name) * 8, y + 23, 8, 2, RED);
	button(x + 290, y + 7, 70, "Change", 0);
	text(x + 10, y + 40, BLACK, CLEAR, "Type");
	text(x + 96, y + 40, BLACK, CLEAR, s->type);
	text(x + 10, y + 66, BLACK, CLEAR, "Starts to");
	button(x + 90, y + 63, 80, "Desktop", !!strcmp(s->start, "text"));
	button(x + 176, y + 63, 80, "Text", !!!strcmp(s->start, "text"));
	text(x + 10, y + 96, BLACK, CLEAR, "Color");
	for (i = 0; i < 6; i++) { fill(x + 90 + i * 30, y + 93, 24, 20, BACKDROPS[i]); frame(x + 90 + i * 30, y + 93, 24, 20, backdrop == BACKDROPS[i] ? WHITE : DARK, backdrop == BACKDROPS[i] ? WHITE : DARK); }
	fill(x + 6, y + 122, WIDE(w) - 12, HIGH(w) - 128, PAPER); frame(x + 6, y + 122, WIDE(w) - 12, HIGH(w) - 128, DARK, WHITE);
	for (i = 0; i < s->n && 126 + i * 16 < HIGH(w) - 20; i++) text_max(x + 12, y + 126 + i * 16, BLACK, CLEAR, s->parts[i], (WIDE(w) - 20) / 8);
}
static void save_backdrop(void) { FILE *f = fopen("/etc/desktop-color", "w"); if (f) { fprintf(f, "%d\n", backdrop); fclose(f); } }
static void set_name(struct window *w) {
	struct settings *s = w->data;
	char command[80];
	int i;
	for (i = 0; s->name[i]; i++) if (!(s->name[i] >= 'a' && s->name[i] <= 'z' || s->name[i] >= '0' && s->name[i] <= '9' || s->name[i] == '-')) { tell("Use small letters, numbers and -."); return; }
	sprintf(command, "system name '%s'", s->name);
	if (run_quiet(command)) tell("The name is changed.");
	set_load(s);
}
static void set_mouse(struct window *w, int x, int y, int down, int twice) {
	struct settings *s = w->data;
	int i;
	if (down != 1) return;
	redraw = 1;
	if (inside(x, y, 290, 7, 70, 22)) set_name(w);
	else if (inside(x, y, 90, 63, 166, 22)) { run_quiet(x < 173 ? "system start desktop" : "system start text"); set_load(s); }
	else if (y >= 93 && y < 113) for (i = 0; i < 6; i++) if (inside(x, y, 90 + i * 30, 93, 24, 20)) { backdrop = BACKDROPS[i]; save_backdrop(); }
}
static void set_key(struct window *w, const char *k, int n) {
	struct settings *s = w->data;
	int size = strlen(s->name);
	if (k[0] == 127) { if (size) s->name[size - 1] = 0; }
	else if (k[0] == '\r') set_name(w);
	else if (k[0] > ' ' && k[0] < 127 && n == 1 && size < 20) { s->name[size] = k[0]; s->name[size + 1] = 0; }
	redraw = 1;
}
static struct window *open_settings(void) {
	struct window *w = open_window("Settings", I_SETTINGS, 440, 380, sizeof(struct settings));
	if (!w) return 0;
	set_load(w->data);
	w->draw = set_draw; w->mouse = set_mouse; w->key = set_key;
	return w;
}

/* ------------------------------------------------------------------ drivers */

#define DRIVERS 30
#define DRV_COLUMN ((WIDE(w) - 12) / 3) /* Three beside each other */
struct drivers {
	int ports, n, chosen;                       /* chosen: a port */
	char device[4][12], driver[4][24], command[4][24], kind[4], signal[4][8];
	char names[DRIVERS][24], what[DRIVERS][32];
	long next;
};
static void drv_words(const char *path, char *kind, char *what) {
	FILE *f = fopen(path, "r");
	char line[120];
	while (f && fgets(line, sizeof line, f)) {
		if (!strncmp(line, "kind=", 5)) *kind = line[5];
		if (what && !strncmp(line, "name=\"", 6)) { snprintf(what, 32, "%s", line + 6); if (strchr(what, '"')) *strchr(what, '"') = 0; }
	}
	if (f) fclose(f);
}
static int drv_ports(struct drivers *d) { /* Returns 1 when something is different. */
	char path[80], line[80], old[sizeof d->device + sizeof d->driver + sizeof d->command + sizeof d->signal];
	int i, changed;
	memcpy(old, d->device, sizeof d->device); memcpy(old + sizeof d->device, d->signal, sizeof d->signal);
	memcpy(old + sizeof d->device + sizeof d->signal, d->command, sizeof d->command);
	d->ports = 0;
	for (i = 0; i < 4; i++) {
		sprintf(path, "/ports/com%d/device", i + 1);
		read_line(path, line, sizeof line);
		if (!line[0]) break;
		d->ports++;
		memset(d->device[i], 0, 12); memset(d->signal[i], 0, 8); memset(d->command[i], 0, 24);
		strcpy(d->device[i], !strcmp(line, "empty") ? "" : "yes");
		sprintf(path, "/etc/drivers/attached/com%d", i + 1);
		read_line(path, line, sizeof line);
		d->driver[i][0] = 0;
		sscanf(line, "%23s %23s", d->driver[i], d->command[i]);
		d->kind[i] = 0;
		if (d->driver[i][0]) { sprintf(path, "/etc/drivers/%s", d->driver[i]); drv_words(path, &d->kind[i], 0); }
		sprintf(path, "/ports/com%d/%s", i + 1, d->kind[i] == 'o' ? "out" : "in");
		read_line(path, line, sizeof line);
		snprintf(d->signal[i], 8, "%s", line);
	}
	changed = memcmp(old, d->device, sizeof d->device) || memcmp(old + sizeof d->device, d->signal, sizeof d->signal)
		|| memcmp(old + sizeof d->device + sizeof d->signal, d->command, sizeof d->command);
	return changed;
}
static void drv_draw(struct window *w) {
	struct drivers *d = w->data;
	int x = LEFT(w), y = TOP(w), i;
	char line[100];
	fill(x, y, WIDE(w), HIGH(w), GRAY);
	for (i = 0; i < d->ports; i++) {
		int on = i == d->chosen, py = y + 6 + i * 30, ink = on ? WHITE : BLACK;
		fill(x + 6, py, WIDE(w) - 12, 26, on ? NAVY : PAPER); frame(x + 6, py, WIDE(w) - 12, 26, DARK, WHITE);
		sprintf(line, "com%d  %s", i + 1, !d->device[i][0] ? "nothing plugged in" : !d->driver[i][0] ? "no driver" : "");
		text(x + 12, py + 5, ink, CLEAR, line);
		if (!d->driver[i][0]) continue;
		if (d->device[i][0]) text(x + 60, py + 5, ink, CLEAR, d->command[i]);
		else text(x + 220, py + 5, ink, CLEAR, d->command[i]);
		if (d->kind[i] == 'o') { button(x + WIDE(w) - 150, py + 2, 40, "On", 0); button(x + WIDE(w) - 106, py + 2, 40, "Off", 0); }
		if (d->kind[i] == 'p') button(x + WIDE(w) - 150, py + 2, 84, "Once", 0);
		sprintf(line, "%2s", d->signal[i]);
		text(x + WIDE(w) - 56, py + 5, ink, CLEAR, line);
		fill(x + WIDE(w) - 32, py + 6, 16, 14, atoi(d->signal[i]) ? RED : DARK);
	}
	y += 14 + d->ports * 30;
	sprintf(line, d->n ? "Use com%d for:" : "There are no drivers on this disk.", d->chosen + 1);
	text(x + 8, y, BLACK, CLEAR, line);
	for (i = 0; i < d->n; i++) {
		int bx = x + 6 + i % 3 * DRV_COLUMN, by = y + 20 + i / 3 * 26;
		button(bx, by, DRV_COLUMN - 4, d->what[i], 0);
	}
	button(x + 6, y + 24 + (d->n + 2) / 3 * 26, DRV_COLUMN + 16, "Take the driver off", 0);
}
static void drv_mouse(struct window *w, int x, int y, int down, int twice) {
	struct drivers *d = w->data;
	int i, port = (y - 6) / 30;
	char command[120], path[80];
	FILE *f;
	if (down != 1 || y < 6) return;
	redraw = 1;
	if (port < d->ports) {
		d->chosen = port;
		if (d->kind[port] == 'o' && x >= WIDE(w) - 150 && x < WIDE(w) - 66) {
			sprintf(path, "/ports/com%d/out", port + 1);
			f = fopen(path, "w");
			if (f) { fputs(x < WIDE(w) - 108 ? "15" : "0", f); fclose(f); }
			drv_ports(d);
		}
		if (d->kind[port] == 'p' && x >= WIDE(w) - 150 && x < WIDE(w) - 66) { snprintf(command, sizeof command, "%s &", d->command[port]); run_quiet(command); }
		return;
	}
	y -= 34 + d->ports * 30;
	if (y < 0 || x < 6) return;
	i = y / 26 * 3 + ((x - 6) / DRV_COLUMN > 2 ? 2 : (x - 6) / DRV_COLUMN);
	if (i < d->n) {
		sprintf(command, "driver install %s && driver attach %s com%d", d->names[i], d->names[i], d->chosen + 1);
		run_quiet(command);
	} else if (y >= (d->n + 2) / 3 * 26 && x < DRV_COLUMN + 22) { sprintf(command, "driver detach com%d", d->chosen + 1); run_quiet(command); }
	drv_ports(d);
}
static void drv_tick(struct window *w) {
	struct drivers *d = w->data;
	if (now() < d->next) return;
	d->next = now() + 400;
	if (drv_ports(d)) redraw = 1;
}
static struct window *open_drivers(void) {
	struct window *w = open_window("Drivers", I_DRIVER, 480, 430, sizeof(struct drivers));
	struct drivers *d;
	struct dirent *e;
	char path[300], kind;
	void *dir;
	if (!w) return 0;
	d = w->data;
	dir = opendir("/usr/share/drivers");
	while (dir && (e = readdir(dir)) && d->n < DRIVERS) if (e->d_name[0] != '.' && strlen(e->d_name) < 24) strcpy(d->names[d->n++], e->d_name);
	if (dir) closedir(dir);
	qsort(d->names, d->n, 24, by_name);
	for (kind = 0; kind < d->n; kind++) { char k; sprintf(path, "/usr/share/drivers/%s", d->names[(int)kind]); drv_words(path, &k, d->what[(int)kind]); }
	drv_ports(d);
	w->draw = drv_draw; w->mouse = drv_mouse; w->tick = drv_tick;
	return w;
}

/* ------------------------------------------------------------------ network */

#define HOSTS 14
#define SHARED 200
#define NET_LEFT 150
#define NET_TOP 48
struct network {
	int hosts, chosen, n, first, file, sharing, mail;
	char host[HOSTS][24], address[HOSTS][20], here[90];
	char names[SHARED][60], said[90];
	long next;
};
static int net_rows(struct window *w) { return (HIGH(w) - NET_TOP - 34) / 18; }
static void net_hosts(struct window *w) {
	struct network *d = w->data;
	char mine[24], number[24], line[120], cable[24], old[HOSTS][24], chosen[24] = "";
	FILE *f;
	int sharing = !system("pidof inetd > /dev/null"), mail = !access("/tmp/new-mail", 0);
	if (d->chosen >= 0) strcpy(chosen, d->host[d->chosen]);
	memcpy(old, d->host, sizeof old);
	memset(d->host, 0, sizeof old);
	read_line("/mnt/atrf/net/address", mine, sizeof mine);
	read_line("/mnt/atrf/modem/address", number, sizeof number);
	read_line("/mnt/atrf/net/cable", cable, sizeof cable);
	d->hosts = 0; d->chosen = -1;
	f = fopen("/mnt/atrf/net/hosts", "r");
	while (f && d->hosts < HOSTS && fgets(line, sizeof line, f)) {
		if (sscanf(line, "%19s %23s", d->address[d->hosts], d->host[d->hosts]) != 2) continue;
		if (!strcmp(d->address[d->hosts], mine) || !strcmp(d->address[d->hosts], number) || !strcmp(d->host[d->hosts], "localhost")) { d->host[d->hosts][0] = 0; continue; }
		if (!strcmp(d->host[d->hosts], chosen)) d->chosen = d->hosts;
		d->hosts++;
	}
	if (f) fclose(f);
	if (!mine[0] && !number[0]) strcpy(line, "This computer has no network card and no modem.");
	else if (mine[0]) snprintf(line, 90, "This computer: %s, cable %s", mine, cable);
	else snprintf(line, 90, "This computer: %s on the phone", number);
	if (chosen[0] && d->chosen < 0) { d->n = 0; d->said[0] = 0; }
	if (strcmp(line, d->here) || memcmp(old, d->host, sizeof old) || sharing != d->sharing || mail != d->mail) redraw = 1;
	strcpy(d->here, line); d->sharing = sharing; d->mail = mail;
}
static void net_ask(struct window *w) { /* Asks the chosen computer what it shares. */
	struct network *d = w->data;
	char line[200];
	FILE *f;
	d->n = d->first = 0; d->file = -1; d->said[0] = 0;
	if (d->chosen < 0) return;
	snprintf(line, sizeof line, "files %s 2>&1", d->host[d->chosen]);
	f = popen(line, "r");
	while (f && fgets(line, sizeof line, f)) {
		line[strcspn(line, "\n")] = 0;
		if (!strncmp(line, "files: ", 7)) snprintf(d->said, sizeof d->said, "It shares nothing.");
		else if (d->n < SHARED && strlen(line) > 10 && strlen(line) < 68) strcpy(d->names[d->n++], line + 10);
	}
	if (f) pclose(f);
	if (!d->n && !d->said[0]) strcpy(d->said, "Its folder is empty.");
	redraw = 1;
}
static void net_draw(struct window *w) {
	struct network *d = w->data;
	int x = LEFT(w), y = TOP(w), i, rows = net_rows(w), right = x + NET_LEFT + 10, wide = WIDE(w) - NET_LEFT - 16, by = y + HIGH(w) - 27;
	fill(x, y, WIDE(w), HIGH(w), GRAY);
	text_max(x + 8, y + 5, BLACK, CLEAR, d->here, (WIDE(w) - 16) / 8);
	text(x + 8, y + 27, BLACK, CLEAR, "Computers");
	text(right, y + 27, BLACK, CLEAR, d->chosen < 0 ? "Click a computer" : "Shared files");
	fill(x + 6, y + NET_TOP - 2, NET_LEFT - 4, rows * 18 + 4, PAPER); frame(x + 6, y + NET_TOP - 2, NET_LEFT - 4, rows * 18 + 4, DARK, WHITE);
	fill(right, y + NET_TOP - 2, wide, rows * 18 + 4, PAPER); frame(right, y + NET_TOP - 2, wide, rows * 18 + 4, DARK, WHITE);
	if (!d->hosts) text(x + 12, y + NET_TOP + 1, SHADE, CLEAR, "nobody else");
	for (i = 0; i < d->hosts && i < rows; i++) {
		if (i == d->chosen) fill(x + 8, y + NET_TOP + i * 18, NET_LEFT - 8, 18, NAVY);
		text_max(x + 12, y + NET_TOP + 1 + i * 18, i == d->chosen ? WHITE : BLACK, CLEAR, d->host[i], (NET_LEFT - 12) / 8);
	}
	if (d->said[0]) text_max(right + 6, y + NET_TOP + 1, SHADE, CLEAR, d->said, (wide - 12) / 8);
	for (i = 0; i < rows && i + d->first < d->n; i++) {
		int at = i + d->first;
		if (at == d->file) fill(right + 2, y + NET_TOP + i * 18, wide - 16, 18, NAVY);
		text_max(right + 6, y + NET_TOP + 1 + i * 18, at == d->file ? WHITE : BLACK, CLEAR, d->names[at], (wide - 24) / 8);
	}
	scrollbar(right + wide - 13, y + NET_TOP - 1, rows * 18 + 2, d->first, rows, d->n);
	button(x + 6, by, 116, d->sharing ? "Stop sharing" : "Share here", 0);
	button(x + 126, by, 84, d->mail ? "New mail" : "Mail", 0);
	button(x + WIDE(w) - 206, by, 96, "Send a file", 0);
	button(x + WIDE(w) - 106, by, 100, "Copy here", 0);
}
static void net_get(struct window *w) {
	struct network *d = w->data;
	char command[260], *name;
	int i;
	if (d->file < 0) { tell("Click a shared file first."); return; }
	name = strrchr(d->names[d->file], '/'); name = name ? name + 1 : d->names[d->file];
	if (strchr(d->names[d->file], '\'')) { tell("That name does not work."); return; }
	snprintf(command, sizeof command, "files %s get '%s' '/root/%s'", d->host[d->chosen], d->names[d->file], name);
	if (!run_quiet(command)) return;
	snprintf(command, sizeof command, "%s is in your folder now.", name);
	for (i = 0; i < count; i++) if (order[i]->draw == files_draw) files_load(order[i]);
	tell(command);
}
static void net_put(struct window *w) { /* Sends what is chosen in the files window that was used last. */
	struct network *d = w->data;
	struct files *f = 0;
	char command[500];
	int i;
	if (d->chosen < 0) { tell("Click a computer first."); return; }
	for (i = 0; i < count; i++) if (order[i]->draw == files_draw) f = order[i]->data;
	if (!f || f->chosen < 0 || f->dirs[f->chosen] || strchr(f->names[f->chosen], '\'')) { tell("Choose the file in a Files window first."); return; }
	snprintf(command, sizeof command, "files %s put '%s/%s'", d->host[d->chosen], f->path, f->names[f->chosen]);
	if (!run_quiet(command)) return;
	net_ask(w);
	snprintf(command, sizeof command, "%s is on %s now.", f->names[f->chosen], d->host[d->chosen]);
	tell(command);
}
static void net_mouse(struct window *w, int x, int y, int down, int twice) {
	struct network *d = w->data;
	int row = (y - NET_TOP) / 18;
	if (down != 1) return;
	redraw = 1;
	if (y >= HIGH(w) - 27) {
		if (x < 122) { run_quiet(d->sharing ? "files share off" : "files share"); d->next = 0; }
		else if (x < 210) { unlink("/tmp/new-mail"); d->next = 0; open_terminal("clear; mail; echo; echo 'mail to NAME writes a letter.'; exec sh -l"); }
		else if (x >= WIDE(w) - 106) net_get(w);
		else if (x >= WIDE(w) - 206) net_put(w);
		return;
	}
	if (y < NET_TOP || row >= net_rows(w)) return;
	if (x < NET_LEFT) { if (row < d->hosts) { d->chosen = row; net_ask(w); } return; }
	if (row + d->first < d->n) { d->file = row + d->first; if (twice) net_get(w); }
}
static void net_wheel(struct window *w, int by) {
	struct network *d = w->data;
	int most = d->n - net_rows(w);
	d->first -= by * 3;
	if (d->first > most) d->first = most;
	if (d->first < 0) d->first = 0;
	redraw = 1;
}
static void net_tick(struct window *w) {
	struct network *d = w->data;
	if (now() < d->next) return;
	d->next = now() + 2000;
	net_hosts(w);
}
static struct window *open_network(void) {
	struct window *w = open_window("Network", I_NETWORK, 460, 330, sizeof(struct network));
	struct network *d;
	if (!w) return 0;
	d = w->data;
	d->chosen = d->file = -1;
	net_hosts(w);
	d->next = now() + 2000;
	w->draw = net_draw; w->mouse = net_mouse; w->wheel = net_wheel; w->tick = net_tick;
	return w;
}

/* ------------------------------------------------------------------ the desktop itself */

struct item { const char *name; int icon; };
static const struct item ITEMS[] = {{"Files", I_FOLDER}, {"Editor", I_TEXT}, {"Terminal", I_TERMINAL}, {"Drivers", I_DRIVER}, {"Settings", I_SETTINGS}, {"Caves", I_CAVES}, {"Network", I_NETWORK}, {"Radio", I_RADIO}, {"Television", I_TV}};
#define ITEM_COUNT 9
static const char *MENU[] = {"Files", "Editor", "Terminal", "Drivers", "Settings", "Caves", "Network", "Radio", "Television", "", "Command line", "Restart", "Switch off"};
#define MENU_FIXED 13
/* What is on the disc in the drive and what was installed, on top of the menu. Each line of the files is a name, a bar and a command. */
#define MOST_MORE 8
static char more_name[MOST_MORE][17], more_run[MOST_MORE][80];
static int more;
static void more_from(const char *name) {
	char line[120], *bar;
	FILE *f = fopen(name, "r");
	if (!f) return;
	while (more < MOST_MORE && fgets(line, sizeof line, f)) {
		line[strcspn(line, "\n")] = 0;
		if (!(bar = strchr(line, '|'))) continue;
		*bar = 0;
		snprintf(more_name[more], sizeof more_name[0], "%s", line);
		snprintf(more_run[more++], sizeof more_run[0], "%s", bar + 1);
	}
	fclose(f);
}
static void look_for_more(void) {
	char name[320];
	struct dirent *e;
	void *d;
	more = 0;
	more_from("/mnt/atrf/drives/cd/disc.menu");
	more_from("/mnt/atrf/programs/.menu");
	if (!(d = opendir("/usr/share/menu"))) return;
	while ((e = readdir(d))) if (e->d_name[0] != '.') { snprintf(name, sizeof name, "/usr/share/menu/%s", e->d_name); more_from(name); }
	closedir(d);
}
#define MENU_COUNT (MENU_FIXED + more)
#define MENU_W 164
#define MENU_H (MENU_COUNT * 20 + 6)

/* Icons go down, and on in a second column when the screen is not high enough. */
#define PER_COLUMN ((screen_h - BAR - 4) / 64)
#define ITEM_X(i) ((i) / PER_COLUMN * 80)
#define ITEM_Y(i) ((i) % PER_COLUMN * 64)

static void start_item(int i) {
	char path[40];
	int n = 1;
	switch (i) {
	case 0: open_files("/root"); break;
	case 1:
		strcpy(path, "/root/note.txt");
		while (!access(path, 0)) sprintf(path, "/root/note%d.txt", ++n);
		open_editor(path);
		break;
	case 2: open_terminal(0); break;
	case 3: open_drivers(); break;
	case 4: open_settings(); break;
	case 5: open_terminal("/usr/bin/caves"); break;
	case 6: open_network(); break;
	case 7: open_terminal("/usr/bin/radio screen || sleep 4"); break;
	case 8: open_terminal("/usr/bin/tv screen || sleep 4"); break;
	case 10: running = 0; break;
	case 11: system("reboot"); tell("The computer restarts now."); break;
	case 12: system("poweroff"); tell("The computer switches off now."); break;
	}
}
static void clock_text(char *to) {
	long t = time(0);
	struct tm *m = localtime(&t);
	sprintf(to, "%02d:%02d", m->tm_hour, m->tm_min);
}

/* What the battery is doing, such as "Toshibamboo PA24, 80 %, charging". Empty without one. */
static char battery[80];
static int percent, charging;
#define BATTERY_W (battery[0] ? 66 : 0)
static void battery_look(void) {
	static long next;
	char line[80], *at;
	if (now() < next) return;
	next = now() + 2000;
	read_line("/mnt/atrf/hardware/battery", line, sizeof line);
	if (!strcmp(line, "none") || !strchr(line, '%')) line[0] = 0;
	if (!strcmp(line, battery)) return;
	strcpy(battery, line);
	redraw = 1;
	if (!line[0]) return;
	at = strchr(line, '%') - 1;
	while (at > line && at[-1] >= '0' && at[-1] <= '9') at--;
	percent = atoi(at);
	charging = !!strstr(line, "charging");
}
static void battery_draw(int by) {
	int x = screen_w - 54 - BATTERY_W, n;
	char t[16];
	if (!battery[0]) return;
	n = (percent * 14 + 99) / 100;
	frame(x, by + 3, 64, 20, DARK, WHITE);
	fill(x + 5, by + 8, 18, 10, BLACK); fill(x + 23, by + 11, 2, 4, BLACK); fill(x + 6, by + 9, 16, 8, PAPER);
	fill(x + 7, by + 10, n, 6, charging ? ORANGE : percent <= 10 ? RED : GREEN);
	if (charging) { line(x + 15, by + 8, x + 12, by + 13, BLACK); line(x + 12, by + 13, x + 16, by + 13, BLACK); line(x + 16, by + 13, x + 13, by + 18, BLACK); }
	sprintf(t, "%d%%", percent);
	text(x + 61 - strlen(t) * 8, by + 5, BLACK, CLEAR, t);
}
static void draw_window(struct window *w, int top) {
	int color = top ? NAVY : SHADE;
	fill(w->x, w->y, w->w, w->h, GRAY);
	frame(w->x, w->y, w->w, w->h, WHITE, BLACK);
	fill(w->x + 2, w->y + 2, w->w - 4, TITLE - 1, color);
	sprite(w->icon, w->x + 4, w->y + 3, 1);
	text_max(w->x + 24, w->y + 3, WHITE, CLEAR, w->title, (w->w - 56) / 8);
	fill(w->x + w->w - 20, w->y + 4, 16, 15, GRAY); frame(w->x + w->w - 20, w->y + 4, 16, 15, WHITE, DARK);
	line(w->x + w->w - 16, w->y + 8, w->x + w->w - 9, w->y + 15, BLACK); line(w->x + w->w - 9, w->y + 8, w->x + w->w - 16, w->y + 15, BLACK);
	clip(w->x + 2, w->y + TITLE + 2, w->w - 4, w->h - TITLE - 4);
	w->draw(w);
	clip(0, 0, screen_w, screen_h);
}
static int bar_width(void) { int n = count ? (screen_w - 170 - BATTERY_W) / count : 0; return n > 130 ? 130 : n; }
static void draw_all(void) {
	int i, by = screen_h - BAR, w = bar_width();
	char t[16];
	fill(0, 0, screen_w, by, backdrop);
	for (i = 0; i < ITEM_COUNT; i++) {
		int n = strlen(ITEMS[i].name) * 8;
		sprite(ITEMS[i].icon, ITEM_X(i) + 24, 14 + ITEM_Y(i), 2);
		text(ITEM_X(i) + 40 - n / 2, 48 + ITEM_Y(i), WHITE, CLEAR, ITEMS[i].name);
	}
	for (i = 0; i < count; i++) draw_window(order[i], i == count - 1);
	fill(0, by, screen_w, BAR, GRAY); fill(0, by, screen_w, 1, WHITE);
	button(2, by + 2, 104, "", menu_open);
	sprite(I_LOGO, 8, by + 5, 1); text(28, by + 5, BLACK, CLEAR, "Minestone");
	for (i = 0; i < count; i++) {
		button(110 + i * w, by + 2, w - 2, "", i == count - 1);
		sprite(order[i]->icon, 114 + i * w, by + 5, 1);
		text_max(133 + i * w, by + 5, BLACK, CLEAR, order[i]->title, (w - 28) / 8);
	}
	battery_draw(by);
	frame(screen_w - 54, by + 3, 52, 20, DARK, WHITE);
	clock_text(t);
	text(screen_w - 48, by + 5, BLACK, CLEAR, t);
	if (menu_open) {
		int y = by - MENU_H;
		fill(2, y, MENU_W, MENU_H, GRAY); frame(2, y, MENU_W, MENU_H, WHITE, BLACK);
		for (i = 0; i < more; i++) text(30, y + 5 + i * 20, NAVY, CLEAR, more_name[i]);
		y += more * 20;
		for (i = 0; i < MENU_FIXED; i++) {
			if (!MENU[i][0]) { fill(6, y + 12 + i * 20, MENU_W - 8, 1, DARK); continue; }
			if (i < ITEM_COUNT) sprite(ITEMS[i].icon, 8, y + 5 + i * 20, 1);
			text(30, y + 5 + i * 20, BLACK, CLEAR, MENU[i]);
		}
	}
	if (message[0]) {
		int n = strlen(message) * 8 + 32, x, y;
		if (n < 220) n = 220;
		if (n > screen_w - 8) n = screen_w - 8;
		x = (screen_w - n) / 2; y = (screen_h - 80) / 2;
		fill(x, y, n, 80, GRAY); frame(x, y, n, 80, WHITE, BLACK);
		text_max(x + 16, y + 14, BLACK, CLEAR, message, (n - 32) / 8);
		if (message_yes) { button(x + n / 2 - 86, y + 46, 80, "Yes", 0); button(x + n / 2 + 6, y + 46, 80, "No", 0); }
		else button(x + n / 2 - 40, y + 46, 80, "OK", 0);
	}
	redraw = 0;
}

static struct window *grabbed;
static int grab_x, grab_y, dragging, old_buttons;
static void answer(int yes) {
	void (*then)(void *) = message_yes;
	message[0] = 0; message_yes = 0; redraw = 1;
	if (yes && then) then(message_data);
}
static void press(int x, int y) {
	static long last;
	static int last_x, last_y;
	int twice = now() - last < 500 && abs(x - last_x) < 6 && abs(y - last_y) < 6, i, by = screen_h - BAR, w = bar_width();
	last = twice ? 0 : now(); last_x = x; last_y = y;
	if (message[0]) {
		int n = screen_w / 2, my = (screen_h - 80) / 2 + 46;
		if (message_yes) { if (inside(x, y, n - 86, my, 80, 22)) answer(1); else if (inside(x, y, n + 6, my, 80, 22)) answer(0); }
		else if (inside(x, y, n - 40, my, 80, 22)) answer(0);
		return;
	}
	if (menu_open) {
		menu_open = 0; redraw = 1;
		if (inside(x, y, 2, by - MENU_H, MENU_W, MENU_H)) { i = (y - by + MENU_H - 3) / 20; if (i < more) open_terminal(more_run[i]); else start_item(i - more); return; }
		if (y >= by && x < 106) return;
	}
	if (y >= by) {
		if (x < 106) { look_for_more(); menu_open = 1; redraw = 1; }
		else if (battery[0] && x >= screen_w - 54 - BATTERY_W && x < screen_w - 56) tell(battery);
		else if (w && x >= 110 && (x - 110) / w < count) raise_window(order[(x - 110) / w]);
		return;
	}
	for (i = count - 1; i >= 0; i--) {
		struct window *at = order[i];
		if (!inside(x, y, at->x, at->y, at->w, at->h)) continue;
		if (i != count - 1) raise_window(at);
		if (inside(x, y, at->x + at->w - 20, at->y + 4, 16, 15)) { close_window(at); return; }
		grabbed = at; grab_x = x - at->x; grab_y = y - at->y; dragging = y < at->y + TITLE;
		if (!dragging && at->mouse) at->mouse(at, x - LEFT(at), y - TOP(at), 1, twice);
		return;
	}
	for (i = 0; i < ITEM_COUNT; i++) if (twice && inside(x, y, ITEM_X(i) + 4, 10 + ITEM_Y(i), 72, 58)) start_item(i);
}
static void on_mouse(struct event *e) {
	int i, down = e->buttons & 1, was = old_buttons & 1;
	old_buttons = e->buttons;
	if (down && !was) press(e->x, e->y);
	else if (grabbed) {
		for (i = 0; i < count && order[i] != grabbed; i++);
		if (i == count) grabbed = 0;
		else if (dragging) {
			int x = e->x - grab_x, y = e->y - grab_y;
			if (y < 0) y = 0;
			if (y > screen_h - BAR - TITLE) y = screen_h - BAR - TITLE;
			if (x != grabbed->x || y != grabbed->y) { grabbed->x = x; grabbed->y = y; redraw = 1; }
		} else if (grabbed->mouse) grabbed->mouse(grabbed, e->x - LEFT(grabbed), e->y - TOP(grabbed), down ? 0 : -1, 0);
		if (!down) grabbed = 0;
	}
	if (e->wheel && !message[0]) for (i = count - 1; i >= 0; i--) if (inside(e->x, e->y, order[i]->x, order[i]->y, order[i]->w, order[i]->h)) { if (order[i]->wheel) order[i]->wheel(order[i], e->wheel); break; }
}
static void on_key(const char *k, int n) {
	if (!strcmp(k, "\033[21~")) { running = 0; return; } /* F10 */
	if (message[0]) { if (k[0] == '\r' || k[0] == 'y') answer(1); else if (k[0] == 'n' || k[0] == 27) answer(0); return; }
	if (k[0] == 24 && count) { close_window(order[count - 1]); return; } /* Ctrl X */
	if (count && order[count - 1]->key) order[count - 1]->key(order[count - 1], k, n);
}

/* A program that draws on the whole screen, started from a window. Waits until it ends. */
static void step_aside(void) {
	char line[20];
	int pid, i;
	read_line("/tmp/screen-taken", line, sizeof line);
	pid = atoi(line);
	if (!pid) return;
	fclose(fopen("/tmp/screen-free", "w"));
	while (!kill(pid, 0)) {
		for (i = count - 1; i >= 0; i--) if (i < count && order[i]->tick == term_tick) term_tick(order[i]);
		nap(100);
	}
	unlink("/tmp/screen-taken"); unlink("/tmp/screen-free");
	put('G');
	load_icons();
	old_buttons = 0; grabbed = 0; redraw = 1;
}

int main(int argc, char **argv) {
	struct event e;
	char line[80], shown[16] = "", t[16];
	int i, idle = 0;
	if (!screen_open()) { puts("desktop: this computer has no graphics card"); return 1; }
	signal(13, (void (*)(int))1);
	chdir("/root");
	read_line("/mnt/atrf/hardware/mouse", line, sizeof line);
	has_mouse = strcmp(line, "none");
	read_line("/etc/desktop-color", line, sizeof line);
	if (line[0]) backdrop = atoi(line);
	unlink("/tmp/screen-taken"); unlink("/tmp/screen-free");
	load_icons();
	if (!has_mouse) { open_terminal(0); tell("No mouse is plugged in. F10 goes back to the command line."); }
	while (running) {
		int did = 0, more = 0;
		while (did < 40 && next_event(&e)) { did++; if (e.type == MOUSE) on_mouse(&e); else on_key(e.keys, e.n); }
		for (i = count - 1; i >= 0; i--) if (i < count && order[i]->tick) order[i]->tick(order[i]);
		battery_look();
		clock_text(t);
		if (strcmp(t, shown)) { strcpy(shown, t); redraw = 1; }
		if (!access("/tmp/screen-taken", 0)) step_aside();
		if (redraw) { draw_all(); more = 1; }
		for (i = 0; i < count; i++) if (order[i]->dirty) { order[i]->dirty = 0; more = 1; }
		if (more) show();
		idle = did || more ? 0 : idle + 1;
		nap(idle > 40 ? 60 : 25);
	}
	while (count) { struct window *w = order[count - 1]; if (w->close == edit_close) ((struct editor *)w->data)->sure = 1; close_window(w); }
	screen_close();
	return 0;
}
