/*
 * For programs that draw on the screen of this computer. Compile with: tcc -o hello hello.c
 *
 *	#include <minestone.h>
 *	int main(void) {
 *		struct event e;
 *		if (!screen_open()) return 1;
 *		fill(0, 0, screen_w, screen_h, GREEN);
 *		text(20, 20, WHITE, CLEAR, "Hello! Press a key.");
 *		show();
 *		while (e.type = 0, !next_event(&e) || e.type != KEY) nap(50);
 *		screen_close();
 *		return 0;
 *	}
 *
 * The graphics card draws on a hidden page. show() puts that page on the screen.
 */
#ifndef MINESTONE_H
#define MINESTONE_H

/* ---- The parts of the C library that this system has, without its header files ---- */
typedef unsigned long size_t;
typedef long ssize_t;
typedef struct file FILE;
#define NULL ((void *)0)
extern FILE *const stdin, *const stdout, *const stderr;
int printf(const char *, ...), fprintf(FILE *, const char *, ...), sprintf(char *, const char *, ...), snprintf(char *, size_t, const char *, ...), sscanf(const char *, const char *, ...);
int puts(const char *), fputs(const char *, FILE *), fputc(int, FILE *), fgetc(FILE *), fflush(FILE *), fclose(FILE *), pclose(FILE *), rename(const char *, const char *), remove(const char *);
char *fgets(char *, int, FILE *);
FILE *fopen(const char *, const char *), *popen(const char *, const char *);
size_t fread(void *, size_t, size_t, FILE *), fwrite(const void *, size_t, size_t, FILE *);
void *malloc(size_t), *calloc(size_t, size_t), *realloc(void *, size_t), free(void *), exit(int), qsort(void *, size_t, size_t, int (*)(const void *, const void *));
int atoi(const char *), abs(int), rand(void), system(const char *);
void srand(unsigned);
char *getenv(const char *);
int setenv(const char *, const char *, int);
void *memcpy(void *, const void *, size_t), *memmove(void *, const void *, size_t), *memset(void *, int, size_t);
size_t strlen(const char *);
int strcmp(const char *, const char *), strncmp(const char *, const char *, size_t), strcasecmp(const char *, const char *), memcmp(const void *, const void *, size_t);
char *strcpy(char *, const char *), *strcat(char *, const char *), *strchr(const char *, int), *strrchr(const char *, int), *strstr(const char *, const char *), *strdup(const char *);
double sin(double), cos(double), tan(double), sqrt(double), atan2(double, double), floor(double);
int open(const char *, int, ...), close(int), chdir(const char *), unlink(const char *), rmdir(const char *), access(const char *, int), usleep(unsigned), ioctl(int, int, ...), dup2(int, int), fcntl(int, int, ...);
int getpid(void), mkdir(const char *, unsigned), fork(void), execlp(const char *, const char *, ...), kill(int, int), waitpid(int, int *, int), forkpty(int *, char *, const void *, const void *);
void _exit(int);
ssize_t read(int, void *, size_t), write(int, const void *, size_t), pread(int, void *, size_t, long);
char *getcwd(char *, size_t);
void (*signal(int, void (*)(int)))(int);
#define O_RDONLY 0
#define O_WRONLY 1
#define O_NONBLOCK 04000
#define F_SETFL 4
struct winsize { unsigned short rows, cols, w, h; };
#define TIOCSWINSZ 0x5414
struct tm { int tm_sec, tm_min, tm_hour, tm_mday, tm_mon, tm_year, tm_wday, tm_yday, tm_isdst; long tm_gmtoff; const char *tm_zone; };
long time(long *);
struct tm *localtime(const long *);
struct timespec { long tv_sec, tv_nsec; };
int clock_gettime(int, struct timespec *);
struct dirent { unsigned long d_ino; long d_off; unsigned short d_reclen; unsigned char d_type; char d_name[256]; };
void *opendir(const char *);
struct dirent *readdir(void *);
int closedir(void *);
struct stat { unsigned long st_dev, st_ino; unsigned st_mode, st_nlink, st_uid, st_gid; unsigned long st_rdev, pad1; long st_size; int st_blksize, pad2; long st_blocks; struct timespec st_atim, st_mtim, st_ctim; unsigned pad3[2]; };
int stat(const char *, struct stat *);
#define S_ISDIR(mode) (((mode) & 0170000) == 0040000)

/* ---- Colors. 16 to 231 are a cube: 16 + 36 * red + 6 * green + blue, each 0 to 5. 232 to 255 are grays. ---- */
enum { BLACK, WHITE, GRAY, SHADE, DARK, GREEN, LEAF, NAVY, BLUE, RED, ORANGE, YELLOW, PURPLE, BROWN, CYAN, PAPER, CLEAR = 255 };
#define RGB(r, g, b) (16 + 36 * (r) + 6 * (g) + (b))

static int screen_w, screen_h, screen_colors;
static int screen_3d; /* 0: solid shapes become slow drawings of lines, 1: faces have colors, 2: faces have pictures too */
static int draw_fd = -1, event_fd = -1, draw_n;
static unsigned char draw_buf[8192];

static void send_drawing(void) {
	int at = 0;
	while (at < draw_n) {
		int n = write(draw_fd, draw_buf + at, draw_n - at);
		if (n <= 0) break;
		at += n;
	}
	draw_n = 0;
}
static void put(int byte) { if (draw_n == sizeof draw_buf) send_drawing(); draw_buf[draw_n++] = byte; }
static void put2(int n) { put(n); put(n >> 8); }
static void put_bytes(const void *bytes, int n) { const unsigned char *b = bytes; while (n-- > 0) put(*b++); }

/* Starts drawing. Returns 0 when this computer has no graphics card. */
static int screen_open(void) {
	FILE *f = fopen("/mnt/atrf/gpu/info", "r");
	char line[64] = "";
	if (f) { fgets(line, sizeof line, f); fclose(f); }
	sscanf(line, "%d %d %d %d", &screen_w, &screen_h, &screen_colors, &screen_3d);
	if (!screen_w) return 0;
	if (getenv("IN_WINDOW")) { /* The desktop steps aside until this program ends. */
		int i;
		f = fopen("/tmp/screen-taken", "w");
		if (f) { fprintf(f, "%d\n", getpid()); fclose(f); }
		for (i = 0; i < 100 && access("/tmp/screen-free", 0); i++) usleep(30000);
	}
	draw_fd = open("/mnt/atrf/gpu/draw", O_WRONLY);
	event_fd = open("/mnt/atrf/gpu/events", O_RDONLY);
	if (draw_fd < 0 || event_fd < 0) return 0;
	put('G');
	send_drawing();
	return 1;
}
static void screen_close(void) { put('X'); send_drawing(); close(draw_fd); close(event_fd); }
static void show(void) { put('V'); send_drawing(); }
static void fill(int x, int y, int w, int h, int color) { if (w <= 0 || h <= 0) return; put('F'); put(color); put2(x); put2(y); put2(w); put2(h); }
static void clip(int x, int y, int w, int h) { put('S'); put2(x); put2(y); put2(w); put2(h); }
static void line(int x, int y, int to_x, int to_y, int color) { put('L'); put(color); put2(x); put2(y); put2(to_x); put2(to_y); }
/* Letters are 8 dots wide and 16 high. Paper CLEAR leaves what is behind them. */
static void text_n(int x, int y, int ink, int paper, const char *s, int n) { if (n <= 0) return; put('T'); put(ink); put(paper); put2(x); put2(y); put2(n); put_bytes(s, n); }
static void text(int x, int y, int ink, int paper, const char *s) { text_n(x, y, ink, paper, s, strlen(s)); }
static void copy(int x, int y, int w, int h, int to_x, int to_y) { put('C'); put2(x); put2(y); put2(w); put2(h); put2(to_x); put2(to_y); }
/* Stores a small picture under a number from 0 to 255. One byte per dot, CLEAR is see-through. */
static void make_sprite(int id, int w, int h, const void *dots) { put('D'); put(id); put(w); put(h); put_bytes(dots, w * h); }
static void sprite(int id, int x, int y, int size) { put('B'); put(id); put(size); put2(x); put2(y); }

/* ---- Solid shapes ----
 * A shape has points, and faces with four corners. Going around the corners of a face from the front, they turn to the left.
 * Send a shape once with make_shape, then draw it as often as you like. x goes right, y goes up and z goes away from you.
 * Call new_depth() at the start of every picture. The picture of a face is the number of a sprite, or CLEAR for only a color.
 */
struct point { short x, y, z; };
struct face { unsigned short corner[4]; unsigned char color, picture; };
struct place { float m[12]; };
struct eye { float x, y, z, turn, tilt, lens; }; /* turn and tilt are angles, 6.283 is all the way around. lens is about screen_w / 2 to screen_w */
static struct { struct point *p; struct face *f; int n, m; } shape_copy[256]; /* only for cards without 3D */

static void new_depth(void) { put('Z'); }
static void make_shape(int id, const struct point *p, int n, const struct face *f, int m) {
	put('M'); put(id); put2(n); put2(m); put_bytes(p, n * sizeof *p); put_bytes(f, m * sizeof *f);
	if (screen_3d) return;
	free(shape_copy[id].p); free(shape_copy[id].f);
	shape_copy[id].p = malloc(n * sizeof *p + 1); shape_copy[id].f = malloc(m * sizeof *f + 1);
	memcpy(shape_copy[id].p, p, n * sizeof *p); memcpy(shape_copy[id].f, f, m * sizeof *f);
	shape_copy[id].n = n; shape_copy[id].m = m;
}
/* Where a shape at x y z, turned by an angle, is for this eye */
static void look(struct place *to, const struct eye *e, float x, float y, float z, float turn) {
	float s = sin(e->turn), c = cos(e->turn), ts = sin(e->tilt), tc = cos(e->tilt), os = sin(turn), oc = cos(turn), rows[2][3], *m = to->m;
	int i;
	x -= e->x; y -= e->y; z -= e->z;
	/* across and ahead, before the tilt */
	rows[0][0] = c * oc + s * os; rows[0][1] = 0; rows[0][2] = c * os - s * oc;
	rows[1][0] = s * oc - c * os; rows[1][1] = 0; rows[1][2] = s * os + c * oc;
	for (i = 0; i < 3; i++) {
		float up = i == 1;
		m[i] = rows[0][i]; m[4 + i] = up * tc - rows[1][i] * ts; m[8 + i] = rows[1][i] * tc + up * ts;
	}
	m[3] = c * x - s * z;
	m[7] = y * tc - (s * x + c * z) * ts;
	m[11] = (s * x + c * z) * tc + y * ts;
}
static void draw_lines(int id, const float *m, float lens) {
	int i, k, n = shape_copy[id].n, *at = malloc(n * 3 * sizeof *at + 1);
	for (i = 0; i < n; i++) {
		struct point *p = shape_copy[id].p + i;
		float z = m[8] * p->x + m[9] * p->y + m[10] * p->z + m[11];
		if (z < 8) { at[i * 3 + 2] = 0; continue; }
		at[i * 3] = screen_w / 2 + (m[0] * p->x + m[1] * p->y + m[2] * p->z + m[3]) * lens / z;
		at[i * 3 + 1] = screen_h / 2 - (m[4] * p->x + m[5] * p->y + m[6] * p->z + m[7]) * lens / z;
		at[i * 3 + 2] = abs(at[i * 3]) < 4000 && abs(at[i * 3 + 1]) < 4000;
	}
	for (i = 0; i < shape_copy[id].m; i++) {
		struct face *f = shape_copy[id].f + i;
		int *a = at + f->corner[0] * 3, *b = at + f->corner[1] * 3, *c = at + f->corner[2] * 3, *d = at + f->corner[3] * 3;
		if (!a[2] || !b[2] || !c[2] || !d[2]) continue;
		if ((c[0] - a[0]) * (d[1] - b[1]) - (c[1] - a[1]) * (d[0] - b[0]) >= 0) continue; /* looks away */
		if (a[0] < 0 && c[0] < 0 || a[1] < 0 && c[1] < 0 || a[0] >= screen_w && c[0] >= screen_w || a[1] >= screen_h && c[1] >= screen_h) continue;
		for (k = 0; k < 4; k++) { int *p = at + f->corner[k] * 3, *q = at + f->corner[(k + 1) & 3] * 3; line(p[0], p[1], q[0], q[1], f->color); }
	}
	free(at);
}
/* light says where the light shines to, in the directions of the shape. */
static void draw_shape(int id, const struct place *at, const struct eye *e, float light_x, float light_y, float light_z) {
	float rest[4];
	if (!screen_3d) { draw_lines(id, at->m, e->lens); return; }
	rest[0] = e->lens; rest[1] = -light_x; rest[2] = -light_y; rest[3] = -light_z;
	put('O'); put(id); put_bytes(at->m, sizeof at->m); put_bytes(rest, sizeof rest);
}

/* ---- Sound ----
 * Eight voices, 0 to 7. A wave is square, pulse, triangle, saw, bell, bass or noise. Key 60 is the middle C of a piano,
 * and 12 more is an octave higher. Without a sound card nothing happens.
 */
static int sound_file = -2;
static void sound(const char *line) {
	if (sound_file == -2) sound_file = open("/mnt/atrf/sound/play", 1);
	if (sound_file >= 0) write(sound_file, line, strlen(line));
}
static void wave(int voice, const char *name) { char s[40]; snprintf(s, sizeof s, "wave %d %s\n", voice, name); sound(s); }
static void note(int voice, int key, int loud) { char s[40]; sprintf(s, "note %d %d %d\n", voice, key, loud); sound(s); }
static void note_off(int voice) { char s[20]; sprintf(s, "off %d\n", voice); sound(s); }

/* ---- Mouse and keyboard ---- */
enum { KEY = 1, MOUSE };
/* Keys that aren't letters start with the byte 27, as in a terminal: up is "\033[A". */
struct event { int type, x, y, buttons, wheel, n; char keys[256]; };
static unsigned char event_buf[4096];
static int event_n, event_at;

/* Takes the next event. Returns 0 when nothing happened. */
static int next_event(struct event *e) {
	unsigned char *b;
	if (event_at >= event_n) {
		event_at = 0;
		event_n = pread(event_fd, event_buf, sizeof event_buf, 0);
		if (event_n <= 0) { event_n = 0; return 0; }
	}
	b = event_buf + event_at;
	if (b[0] == 'M' && event_at + 7 <= event_n) {
		e->type = MOUSE; e->x = b[1] | b[2] << 8; e->y = b[3] | b[4] << 8; e->buttons = b[5]; e->wheel = (signed char)b[6];
		event_at += 7;
		return 1;
	}
	if (b[0] == 'K' && event_at + 2 + b[1] <= event_n) {
		e->type = KEY; e->n = b[1]; memcpy(e->keys, b + 2, e->n); e->keys[e->n] = 0;
		event_at += 2 + e->n;
		return 1;
	}
	event_at = event_n;
	return 0;
}
static void nap(int milliseconds) { usleep(milliseconds * 1000); }
static long now(void) { struct timespec t; clock_gettime(1, &t); return t.tv_sec * 1000 + t.tv_nsec / 1000000; }

#endif
