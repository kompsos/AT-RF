/*
 * Caves: a small world of blocks. Made to show what a graphics card can do.
 * W A S D walk, space jumps, the arrow keys look around, and so does moving the mouse to an edge.
 * Left button digs, right button builds, 1 to 7 choose a block, Esc saves and stops.
 */
#include <minestone.h>

#define SIZE 48
#define TALL 24
#define CHUNK 8
#define SIDE (SIZE / CHUNK)
#define UNIT 64 /* how many steps of a shape make one block */

enum { AIR, GRASS, DIRT, STONE, SAND, WOOD, LEAVES, PLANKS, WATER, KINDS };
static unsigned char world[SIZE][SIZE][TALL]; /* x z y */
static const char *NAMES[] = {"", "Grass", "Dirt", "Stone", "Sand", "Wood", "Leaves", "Planks", "Water"};
/* color of the top, the sides and the bottom */
static const unsigned char TOPS[] = {0, RGB(1, 3, 1), RGB(3, 2, 1), RGB(3, 3, 3), RGB(5, 4, 3), RGB(4, 3, 2), RGB(0, 2, 0), RGB(4, 3, 1), RGB(1, 2, 5)};
static const unsigned char SIDES[] = {0, RGB(3, 2, 1), RGB(3, 2, 1), RGB(3, 3, 3), RGB(5, 4, 3), RGB(2, 1, 0), RGB(0, 2, 0), RGB(4, 3, 1), RGB(1, 2, 5)};
/* Pictures: 100 + kind for the top, 120 + kind for the sides */

static int at(int x, int y, int z) { return x < 0 || z < 0 || x >= SIZE || z >= SIZE || y < 0 ? STONE : y >= TALL ? AIR : world[x][z][y]; }
static int solid(int x, int y, int z) { int b = at(x, y, z); return b != AIR && b != WATER; }

static unsigned mix(int x, int y, int z) { unsigned h = x * 374761393u + y * 668265263u + z * 2147483647u; h = (h ^ h >> 13) * 1274126177u; return h ^ h >> 16; }
static float smooth(float x, float z, int seed) {
	int ix = (int)floor(x), iz = (int)floor(z);
	float fx = x - ix, fz = z - iz, a, b;
	fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz);
	a = (mix(ix, seed, iz) & 255) * (1 - fx) + (mix(ix + 1, seed, iz) & 255) * fx;
	b = (mix(ix, seed, iz + 1) & 255) * (1 - fx) + (mix(ix + 1, seed, iz + 1) & 255) * fx;
	return (a * (1 - fz) + b * fz) / 255;
}
static void grow(int seed) {
	int x, y, z, i, k;
	for (x = 0; x < SIZE; x++) for (z = 0; z < SIZE; z++) {
		int h = 4 + smooth(x / 14.0, z / 14.0, seed) * 9 + smooth(x / 5.0, z / 5.0, seed + 1) * 3;
		for (y = 0; y <= h; y++) world[x][z][y] = y == h ? h < 8 ? SAND : GRASS : y > h - 3 ? DIRT : STONE;
		for (; y < 8; y++) world[x][z][y] = WATER;
	}
	for (i = 0; i < 26; i++) {
		int h = 0;
		x = 3 + mix(i, seed, 7) % (SIZE - 6); z = 3 + mix(i, seed, 9) % (SIZE - 6);
		for (y = TALL - 1; y > 0 && !world[x][z][y]; y--);
		if (world[x][z][y] != GRASS || y > TALL - 7) continue;
		h = y + 3 + mix(i, seed, 3) % 2;
		for (k = 0; k < 75; k++) {
			int dx = k % 5 - 2, dz = k / 5 % 5 - 2, dy = k / 25 - 1;
			if (abs(dx) + abs(dz) + (dy > 0) * 2 < 4 && !world[x + dx][z + dz][h + dy]) world[x + dx][z + dz][h + dy] = LEAVES;
		}
		for (k = y + 1; k < h; k++) world[x][z][k] = WOOD;
	}
}

static void pictures(void) {
	unsigned char top[256], side[256];
	int kind, i;
	for (kind = 1; kind < KINDS; kind++) {
		int t = TOPS[kind] - 16, s = SIDES[kind] - 16, r, g, b;
		for (i = 0; i < 256; i++) {
			int x = i % 16, y = i / 16, dark = mix(x, kind, y) % 5 == 0, c = t, d = s;
			if (kind == STONE) dark = mix(x / 3, kind, y / 2) % 4 == 0;
			if (kind == PLANKS) dark = y % 4 == 3 || x == (y / 4 % 2 ? 4 : 11);
			if (kind == WOOD) dark = mix(x, 1, y / 6) % 3 == 0;
			if (kind == WATER) dark = mix(x / 4, 2, y / 2) % 4 == 0;
			r = c / 36; g = c / 6 % 6; b = c % 6;
			if (kind == WOOD) dark = (abs(x * 2 - 15) > abs(y * 2 - 15) ? abs(x * 2 - 15) : abs(y * 2 - 15)) / 2 % 3 == 0;
			top[i] = dark ? RGB(r ? r - 1 : 0, g ? g - 1 : 0, b ? b - 1 : 0) : 16 + c;
			if (kind == WOOD) dark = mix(x, 1, y / 6) % 3 == 0;
			if (kind == GRASS && y < 3 + (int)(mix(x, 5, 5) % 3)) { d = TOPS[GRASS] - 16; dark = 0; }
			r = d / 36; g = d / 6 % 6; b = d % 6;
			side[i] = dark ? RGB(r ? r - 1 : 0, g ? g - 1 : 0, b ? b - 1 : 0) : 16 + d;
			if (kind == LEAVES && mix(x, 8, y) % 6 == 0) top[i] = side[i] = RGB(1, 3, 1);
		}
		make_sprite(100 + kind, 16, 16, top); make_sprite(120 + kind, 16, 16, side);
	}
}

/* The four corners of the faces: right, left, up, down, away, near. They go around to the left, seen from outside. */
static const signed char CORNERS[6][4][3] = {
	{{1, 0, 0}, {1, 0, 1}, {1, 1, 1}, {1, 1, 0}}, {{0, 0, 1}, {0, 0, 0}, {0, 1, 0}, {0, 1, 1}},
	{{0, 1, 0}, {1, 1, 0}, {1, 1, 1}, {0, 1, 1}}, {{0, 0, 1}, {1, 0, 1}, {1, 0, 0}, {0, 0, 0}},
	{{1, 0, 1}, {0, 0, 1}, {0, 1, 1}, {1, 1, 1}}, {{0, 0, 0}, {1, 0, 0}, {1, 1, 0}, {0, 1, 0}}};
static const signed char WAYS[6][3] = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
#define MOST 6000
static struct point points[MOST * 4];
static struct face faces[MOST];

static void build(int cx, int cz) {
	int x, y, z, k, i, n = 0;
	for (x = cx * CHUNK; x < (cx + 1) * CHUNK; x++) for (z = cz * CHUNK; z < (cz + 1) * CHUNK; z++) for (y = 0; y < TALL; y++) {
		int b = world[x][z][y];
		if (!b) continue;
		for (k = 0; k < 6 && n < MOST; k++) {
			int next = at(x + WAYS[k][0], y + WAYS[k][1], z + WAYS[k][2]);
			if (next != AIR && (next != WATER || b == WATER)) continue;
			for (i = 0; i < 4; i++) {
				points[n * 4 + i].x = (x - cx * CHUNK + CORNERS[k][i][0]) * UNIT;
				points[n * 4 + i].y = (y + CORNERS[k][i][1]) * UNIT - (b == WATER && CORNERS[k][i][1]) * 8;
				points[n * 4 + i].z = (z - cz * CHUNK + CORNERS[k][i][2]) * UNIT;
				faces[n].corner[i] = n * 4 + i;
			}
			faces[n].color = k == 2 ? TOPS[b] : SIDES[b];
			faces[n].picture = b == GRASS ? k == 2 ? 100 + GRASS : k == 3 ? 100 + DIRT : 120 + GRASS : (k == 2 || k == 3 ? 100 : 120) + b;
			n++;
		}
	}
	make_shape(cx + cz * SIDE, points, n * 4, faces, n);
}
static void changed(int x, int z) {
	int cx = x / CHUNK, cz = z / CHUNK;
	build(cx, cz);
	if (x % CHUNK == 0 && cx) build(cx - 1, cz);
	if (x % CHUNK == CHUNK - 1 && cx < SIDE - 1) build(cx + 1, cz);
	if (z % CHUNK == 0 && cz) build(cx, cz - 1);
	if (z % CHUNK == CHUNK - 1 && cz < SIDE - 1) build(cx, cz + 1);
}

static float px = SIZE / 2 + 0.5, py = TALL, pz = SIZE / 2 + 0.5, fall; /* the feet */
static int fits(float x, float y, float z) {
	int i;
	for (i = 0; i < 12; i++) if (solid((int)floor(x + (i & 1 ? 0.3 : -0.3)), (int)floor(y + (i >> 2) * 0.85), (int)floor(z + (i & 2 ? 0.3 : -0.3)))) return 0;
	return 1;
}

/* Follows a line from the eye until it hits a block. */
static int aim(struct eye *e, int mx, int my, int *hit, int *before) {
	float dx = (mx - screen_w / 2) / e->lens, dy = (screen_h / 2 - my) / e->lens, s = sin(e->turn), c = cos(e->turn), ts = sin(e->tilt), tc = cos(e->tilt);
	float y = dy * tc + ts, ahead = tc - dy * ts, x = dx * c + ahead * s, z = ahead * c - dx * s, t;
	for (t = 0; t < 6; t += 0.05) {
		int b[3];
		b[0] = (int)floor(e->x / UNIT + x * t); b[1] = (int)floor(e->y / UNIT + y * t); b[2] = (int)floor(e->z / UNIT + z * t);
		if (b[0] < 0 || b[2] < 0 || b[0] >= SIZE || b[2] >= SIZE || b[1] < 0) return 0;
		if (solid(b[0], b[1], b[2])) { memcpy(hit, b, sizeof b); return 1; }
		memcpy(before, b, sizeof b);
	}
	return 0;
}

int main(void) {
	struct eye eye = {0};
	struct event e;
	struct place where;
	FILE *f;
	int x, z, chosen = PLANKS, mx, my, buttons = 0, frames = 0, rate = 0, hit[3], before[3], reach;
	long quiet_at = 0, last, second, until[256] = {0};
	char line_[60];

	if (!screen_open()) { puts("caves: this computer has no graphics card"); return 1; }
	eye.lens = screen_w * 0.6; eye.tilt = -0.15;
	mx = screen_w / 2; my = screen_h / 2;
	fill(0, 0, screen_w, screen_h, BLACK);
	text(screen_w / 2 - 80, screen_h / 2 - 8, WHITE, CLEAR, "Making the world ...");
	show();
	f = fopen("/root/caves.map", "r");
	if (!f || fread(world, 1, sizeof world, f) != sizeof world) grow(time(0));
	if (f) fclose(f);
	pictures();
	for (x = 0; x < SIDE; x++) for (z = 0; z < SIDE; z++) build(x, z);
	for (py = TALL; py > 1 && fits(px, py - 1, pz); py--);
	reach = screen_3d == 2 ? 4 : screen_3d ? 3 : 1;
	last = second = now();
	for (;;) {
		long t = now();
		float step = (t - last) / 1000.0, ahead, side, nx, nz;
		if (step > 0.2) step = 0.2;
		if (quiet_at && t > quiet_at) { note_off(0); quiet_at = 0; }
		last = t;
		while (next_event(&e)) {
			if (e.type == KEY) {
				if (e.keys[0] == 27 && e.n == 1) goto end;
				if (e.keys[0] == 27) until[(int)e.keys[2]] = t + 150;
				else if (e.keys[0] >= '1' && e.keys[0] <= '7') chosen = e.keys[0] - '0';
				else if (e.keys[0] > 0) until[e.keys[0] | 32] = t + 150;
			} else {
				int press = e.buttons & ~buttons;
				mx = e.x; my = e.y; buttons = e.buttons;
				if (press && aim(&eye, mx, my, hit, before)) {
					if (press & 1) { if (hit[1]) { world[hit[0]][hit[2]][hit[1]] = AIR; changed(hit[0], hit[2]); wave(0, "noise"); note(0, 52, 60); quiet_at = t + 80; } }
					else if (before[1] < TALL) {
						world[before[0]][before[2]][before[1]] = chosen;
						if (fits(px, py, pz)) { changed(before[0], before[2]); wave(0, "noise"); note(0, 64, 60); quiet_at = t + 50; } else world[before[0]][before[2]][before[1]] = AIR;
					}
				}
			}
		}
		if (until['D'] > t || mx < 16) eye.turn -= 2 * step;
		if (until['C'] > t || mx > screen_w - 17) eye.turn += 2 * step;
		if ((until['A'] > t || my < 12) && eye.tilt < 1.4) eye.tilt += 1.5 * step;
		if ((until['B'] > t || my > screen_h - 13) && eye.tilt > -1.4) eye.tilt -= 1.5 * step;
		ahead = ((until['w'] > t) - (until['s'] > t)) * 4 * step; side = ((until['d'] > t) - (until['a'] > t)) * 4 * step;
		nx = px + ahead * sin(eye.turn) + side * cos(eye.turn); nz = pz + ahead * cos(eye.turn) - side * sin(eye.turn);
		if (fits(nx, py, pz)) px = nx;
		if (fits(px, py, nz)) pz = nz;
		if (until[' '] > t && !fits(px, py - 0.05, pz)) fall = 7.5;
		fall -= 20 * step;
		if (fall < -12) fall = -12;
		if (fits(px, py + fall * step, pz)) py += fall * step; else fall = 0;

		eye.x = px * UNIT; eye.y = (py + 1.6) * UNIT; eye.z = pz * UNIT;
		if (screen_3d) fill(0, 0, screen_w, screen_h, RGB(3, 4, 5)); else fill(0, 0, screen_w, screen_h, BLACK);
		new_depth();
		for (x = 0; x < SIDE; x++) for (z = 0; z < SIDE; z++) {
			float dx = (x + 0.5) * CHUNK - px, dz = (z + 0.5) * CHUNK - pz, front = dx * sin(eye.turn) + dz * cos(eye.turn);
			if (dx * dx + dz * dz > (reach + 0.7) * (reach + 0.7) * CHUNK * CHUNK || front < -CHUNK) continue;
			look(&where, &eye, x * CHUNK * UNIT, 0, z * CHUNK * UNIT, 0);
			draw_shape(x + z * SIDE, &where, &eye, 0.5, -1, 0.3);
		}
		sprintf(line_, " %d %s   %d pictures a second   Esc saves and stops ", chosen, NAMES[chosen], rate);
		text(4, 4, WHITE, BLACK, line_);
		show();
		frames++;
		if (t - second >= 1000) { rate = frames * 1000 / (t - second); frames = 0; second = t; }
		nap(15);
	}
end:
	f = fopen("/root/caves.map", "w");
	if (f) { fwrite(world, 1, sizeof world, f); fclose(f); }
	note_off(0);
	screen_close();
	return 0;
}
