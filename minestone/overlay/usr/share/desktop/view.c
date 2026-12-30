/*
 * view: shows a picture. It reads .png, .jpg, .gif (the first picture), .bmp and .ppm files.
 * The kind of a file is told from its first bytes and not from its name.
 */
#include <minestone.h>
#include <unpack.h>

#define MOST_DOTS 16000000
static unsigned char *file, *dots; /* dots: red, green and blue for each */
static long size;
static int w, h;
static const char *wrong = "it is damaged";

static int big2(long at) { return at + 2 <= size ? file[at] << 8 | file[at + 1] : 0; }
static long big4(long at) { return (long)big2(at) << 16 | big2(at + 2); }
static int small2(long at) { return at + 2 <= size ? file[at] | file[at + 1] << 8 : 0; }
static int small4(long at) { return small2(at) | small2(at + 2) << 16; }

static int room_for(long width, long height) {
	if (width < 1 || height < 1) return 0;
	wrong = "it is too large for the memory of this computer";
	if (width > 20000 || height > 20000 || width * height > MOST_DOTS) return 0;
	w = width; h = height;
	dots = grab((long)w * h * 3);
	if (!dots) return 0;
	wrong = "it is damaged";
	return 1;
}
static void dot(int x, int y, int r, int g, int b) {
	unsigned char *p = dots + ((long)y * w + x) * 3;
	p[0] = r; p[1] = g; p[2] = b;
}

/* ---- PNG ---- */
static int png(void) {
	static const unsigned char X0[] = {0,4,0,2,0,1,0}, Y0[] = {0,0,4,0,2,0,1}, DX[] = {8,8,4,4,2,2,1}, DY[] = {8,8,8,4,4,2,2};
	static unsigned char colors[256][4];
	unsigned char *packed, *raw, *p;
	long at = 8, n = 0, total = 0, got;
	int depth, kind, lace, parts, step, pass, i;
	if (big4(12) != 0x49484452 || size < 33) return 0;
	depth = file[24]; kind = file[25]; lace = file[28];
	parts = kind == 2 ? 3 : kind == 4 ? 2 : kind == 6 ? 4 : 1;
	if (kind > 6 || kind == 1 || kind == 5 || depth != 1 && depth != 2 && depth != 4 && depth != 8 && depth != 16 || depth < 8 && parts > 1 || kind == 3 && depth > 8 || lace > 1) return 0;
	if (!room_for(big4(16), big4(20))) return 0;
	for (i = 0; i < 256; i++) colors[i][3] = 255;
	packed = file; /* The pieces are pushed together where they are. */
	while (at + 12 <= size) {
		long length = big4(at), type = big4(at + 4);
		if (length > size - at - 12) break;
		if (type == 0x504c5445) for (i = 0; i < 256 && i * 3 + 3 <= length; i++) memcpy(colors[i], file + at + 8 + i * 3, 3);
		if (type == 0x74524e53 && kind == 3) for (i = 0; i < 256 && i < length; i++) colors[i][3] = file[at + 8 + i];
		if (type == 0x49454e44) break;
		at += 12 + length;
		if (type == 0x49444154) { memmove(packed + n, file + at - 4 - length, length); n += length; }
	}
	step = parts * depth;
	for (pass = lace ? 0 : 6; pass < 7; pass++) {
		long pw = lace ? (w - X0[pass] + DX[pass] - 1) / DX[pass] : w, ph = lace ? (h - Y0[pass] + DY[pass] - 1) / DY[pass] : h;
		if (pw > 0 && ph > 0) total += ((pw * step + 7) / 8 + 1) * ph;
	}
	raw = grab(total);
	if (!raw) { wrong = "it is too large for the memory of this computer"; return 0; }
	got = n > 2 ? unpack(packed + 2, n - 2, raw, total) : -1;
	if (got < 0) return 0;
	p = raw; step = (step + 7) / 8;
	for (pass = lace ? 0 : 6; pass < 7; pass++) {
		int x0 = lace ? X0[pass] : 0, y0 = lace ? Y0[pass] : 0, dx = lace ? DX[pass] : 1, dy = lace ? DY[pass] : 1, y;
		long pw = (w - x0 + dx - 1) / dx, ph = (h - y0 + dy - 1) / dy, row = (pw * parts * depth + 7) / 8, x;
		unsigned char *above = 0;
		if (pw <= 0 || ph <= 0) continue;
		for (y = 0; y < ph; y++) {
			int how = *p++;
			for (x = 0; x < row; x++) {
				int a = x >= step ? p[x - step] : 0, b = above ? above[x] : 0, c = above && x >= step ? above[x - step] : 0;
				if (how == 1) p[x] += a;
				else if (how == 2) p[x] += b;
				else if (how == 3) p[x] += (a + b) / 2;
				else if (how == 4) { int pa = abs(b - c), pb = abs(a - c), pc = abs(a + b - 2 * c); p[x] += pa <= pb && pa <= pc ? a : pb <= pc ? b : c; }
			}
			for (x = 0; x < pw; x++) {
				int v[4], k, alpha = 255;
				for (k = 0; k < parts; k++) {
					if (depth == 16) v[k] = p[(x * parts + k) * 2];
					else if (depth == 8) v[k] = p[x * parts + k];
					else { v[k] = p[x * depth / 8] >> (8 - depth - x * depth % 8) & ((1 << depth) - 1); if (kind == 0) v[k] = v[k] * 255 / ((1 << depth) - 1); }
				}
				if (kind == 3) { unsigned char *c = colors[v[0]]; alpha = c[3]; v[2] = c[2]; v[1] = c[1]; v[0] = c[0]; }
				else if (parts < 3) { if (parts == 2) alpha = v[1]; v[1] = v[2] = v[0]; }
				else if (parts == 4) alpha = v[3];
				if (alpha < 255) for (k = 0; k < 3; k++) v[k] = (v[k] * alpha + 200 * (255 - alpha)) / 255;
				dot(x0 + x * dx, y0 + y * dy, v[0], v[1], v[2]);
			}
			above = p; p += row;
		}
	}
	free(raw);
	return 1;
}

/* ---- GIF ---- */
static int gif(void) {
	static unsigned short before[4096];
	static unsigned char last[4096], stack[4097];
	long at = 13, all, i;
	int flags = file[10], colors = 0, gw = small2(6), gh = small2(8), x0, y0, iw, ih, clear, end, next, bits, code, old = -1, first = 0, x = 0, y = 0, turn = 0, hold = 0, have = 0, left = 0, start, lace, see = -1;
	if (!room_for(gw, gh)) return 0;
	all = (long)w * h * 3;
	for (i = 0; i < all; i++) dots[i] = 200;
	if (flags & 128) { colors = at; at += 3 << (flags & 7) + 1; }
	while (at < size && file[at] != ',') {
		if (file[at] != '!') return 0;
		if (at + 7 < size && file[at + 1] == 0xf9 && file[at + 3] & 1) see = file[at + 6];
		at += 2;
		while (at < size && file[at]) at += file[at] + 1;
		at++;
	}
	if (at + 11 > size) return 0;
	x0 = small2(at + 1); y0 = small2(at + 3); iw = small2(at + 5); ih = small2(at + 7); flags = file[at + 9]; at += 10;
	lace = flags & 64;
	if (flags & 128) { colors = at; at += 3 << (flags & 7) + 1; }
	if (at >= size || !colors || !iw || !ih) return 0;
	start = file[at++];
	if (start < 1 || start > 8) return 0;
	clear = 1 << start; end = clear + 1; next = end + 1; bits = start + 1;
	for (i = 0; i < clear; i++) last[i] = i;
	while (y < ih) {
		int n = 0, c;
		while (have < bits) {
			if (!left) { if (at >= size || !(left = file[at++])) return 1; }
			if (at >= size) return 1;
			hold |= file[at++] << have; have += 8; left--;
		}
		code = hold & ((1 << bits) - 1); hold >>= bits; have -= bits;
		if (code == end) break;
		if (code == clear) { next = end + 1; bits = start + 1; old = -1; continue; }
		if (code > next || old < 0 && code >= clear) return 0;
		c = code;
		if (code == next) { stack[n++] = first; c = old; }
		while (c >= clear) { if (n > 4095) return 0; stack[n++] = last[c]; c = before[c]; }
		first = stack[n++] = last[c];
		if (old >= 0 && next < 4096) { before[next] = old; last[next++] = first; if (next == 1 << bits && bits < 12) bits++; }
		old = code;
		while (n-- > 0 && y < ih) {
			long p = colors + stack[n] * 3;
			if (stack[n] != see && x0 + x < w && y0 + y < h && p + 3 <= size) dot(x0 + x, y0 + y, file[p], file[p + 1], file[p + 2]);
			if (++x < iw) continue;
			x = 0;
			if (!lace) { y++; continue; }
			y += turn == 0 ? 8 : 8 >> turn - 1;
			while (y >= ih && turn < 3) { turn++; y = 8 >> turn; }
		}
	}
	return 1;
}

/* ---- BMP and PPM ---- */
static int bmp(void) {
	long at = (unsigned)small4(10), head = (unsigned)small4(14), row;
	int bits = small2(28), pack = small4(30), high = small4(22), x, y, down = high < 0;
	wrong = "it is packed in a way this program can't read";
	if (head < 40 || pack != 0 && !(pack == 3 && bits == 32) || bits != 1 && bits != 4 && bits != 8 && bits != 24 && bits != 32) return 0;
	wrong = "it is damaged";
	if (!room_for(small4(18), down ? -(long)high : high)) return 0;
	row = ((long)w * bits + 31) / 32 * 4;
	for (y = 0; y < h; y++) for (x = 0; x < w; x++) {
		long p = at + row * y + (long)x * bits / 8;
		if (p + (bits + 7) / 8 > size) continue;
		if (bits < 24) p = 14 + head + 4L * (file[p] >> (8 - bits - x * bits % 8) & ((1 << bits) - 1));
		if (p + 3 <= size) dot(x, down ? y : h - 1 - y, file[p + 2], file[p + 1], file[p]);
	}
	return 1;
}
static long ppm_number(long *at) {
	long v = 0;
	while (*at < size && (file[*at] < '0' || file[*at] > '9')) { if (file[*at] == '#') while (*at < size && file[*at] != '\n') ++*at; if (*at < size) ++*at; }
	while (*at < size && file[*at] >= '0' && file[*at] <= '9' && v < 100000) v = v * 10 + file[(*at)++] - '0';
	return v;
}
static int ppm(void) {
	long at = 2, i, n, width = ppm_number(&at), height = ppm_number(&at), most = ppm_number(&at);
	int gray = file[1] == '5';
	if (most < 1 || most > 255 || !room_for(width, height)) return 0;
	at++; n = (long)w * h * 3;
	for (i = 0; i < n; i++) { long p = at + (gray ? i / 3 : i); if (p < size) dots[i] = file[p] * 255 / most; }
	return 1;
}

/* ---- JPEG, also the kind that gets sharper while it loads ---- */
struct part { int id, across, down, table, dc, ac, last, wide, high; short *c; };
static struct part part[3];
static unsigned short quant[4][64];
static struct codes jcodes[8];
static long jat;
static int jhold, jhave, jend, run_left; /* run_left: blocks without anything new */
static const unsigned char ZIGZAG[] = {0,1,8,16,9,2,3,10,17,24,32,25,18,11,4,5,12,19,26,33,40,48,41,34,27,20,13,6,7,14,21,28,35,42,49,56,57,50,43,36,29,22,15,23,30,37,44,51,58,59,52,45,38,31,39,46,53,60,61,54,47,55,62,63};

static int jbit(void) {
	if (!jhave) {
		jhold = 0;
		if (jat < size && !jend) {
			jhold = file[jat];
			if (jhold == 255 && jat + 1 < size && file[jat + 1]) { jend = 1; jhold = 0; } else jat += jhold == 255 ? 2 : 1;
		} else jend = 1;
		jhave = 8;
	}
	return jhold >> --jhave & 1;
}
static int jbits(int n) { int v = 0; while (n--) v = v << 1 | jbit(); return v; }
static int jvalue(int n) { int v; if (!n) return 0; v = jbits(n); return v < 1 << n - 1 ? v - (1 << n) + 1 : v; }
static int jcode(const struct codes *c) {
	int code = 0, first = 0, index = 0, i;
	for (i = 1; i < 17; i++) {
		code |= jbit();
		if (code - first < c->count[i]) return c->symbol[index + code - first];
		index += c->count[i]; first = (first + c->count[i]) << 1; code <<= 1;
	}
	return 0;
}
static void block(struct part *p, short *c, int from, int to, int high, int low) {
	const struct codes *ac = jcodes + 4 + p->ac;
	int k = from, s, r;
	if (!from) {
		if (high) { if (jbit()) c[0] |= 1 << low; }
		else { p->last += jvalue(jcode(jcodes + p->dc) & 15); c[0] = p->last * (1 << low); }
		k = 1;
	}
	if (to < 1) return;
	if (!high) {
		if (run_left) { run_left--; return; }
		while (k <= to) {
			s = jcode(ac); r = s >> 4; s &= 15;
			if (!s) {
				if (r == 15) { k += 16; continue; }
				run_left = (1 << r) - 1 + (r ? jbits(r) : 0);
				return;
			}
			k += r;
			if (k > to) return;
			c[ZIGZAG[k++]] = jvalue(s) * (1 << low);
		}
		return;
	}
	if (!run_left) {
		while (k <= to) {
			int fresh = 0;
			s = jcode(ac); r = s >> 4; s &= 15;
			if (s) fresh = jbit() ? 1 << low : -(1 << low);
			else if (r < 15) { run_left = (1 << r) + (r ? jbits(r) : 0); break; }
			for (; k <= to; k++) {
				short *v = c + ZIGZAG[k];
				if (*v) { if (jbit() && !(*v & 1 << low)) *v += *v > 0 ? 1 << low : -(1 << low); }
				else if (!r--) { if (fresh) *v = fresh; k++; break; }
			}
			if (jend) return;
		}
	}
	if (run_left) {
		for (; k <= to; k++) { short *v = c + ZIGZAG[k]; if (*v && jbit() && !(*v & 1 << low)) *v += *v > 0 ? 1 << low : -(1 << low); }
		run_left--;
	}
}
/* From waves to dots, first along the rows and then along the columns */
static void waves(const short *c, const unsigned short *q, unsigned char *out, int row) {
	static int table[8][8], ready;
	int t[64], x, y, u, v;
	if (!ready) for (ready = 1, x = 0; x < 8; x++) for (u = 0; u < 8; u++) table[x][u] = cos((2 * x + 1) * u * 3.14159265358979 / 16) * (u ? 0.5 : 0.353553390593) * 4096;
	for (v = 0; v < 8; v++) {
		int in[8], any = 0;
		for (u = 0; u < 8; u++) any |= in[u] = c[v * 8 + u] * q[v * 8 + u];
		for (x = 0; x < 8; x++) { long sum = 0; if (any) for (u = 0; u < 8; u++) if (in[u]) sum += (long)in[u] * table[x][u]; t[v * 8 + x] = sum >> 8; }
	}
	for (x = 0; x < 8; x++) for (y = 0; y < 8; y++) {
		long sum = 0;
		int s;
		for (v = 0; v < 8; v++) sum += (long)t[v * 8 + x] * table[y][v];
		s = (int)(sum >> 16) + 128;
		out[y * row + x] = s < 0 ? 0 : s > 255 ? 255 : s;
	}
}
static int limit(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }

static int jpeg(void) {
	long at = 2, need = 0;
	int parts = 0, most_x = 1, most_y = 1, every = 0, i, k, x, y, seen = 0;
	while (at + 4 <= size) {
		int mark, length;
		long stop;
		if (file[at] != 255) { at++; continue; }
		mark = file[at + 1];
		if (mark == 255) { at++; continue; }
		if (mark == 0xd9) break;
		if (mark == 0 || mark == 1 || mark >= 0xd0 && mark <= 0xd8) { at += 2; continue; }
		length = big2(at + 2); stop = at + 2 + length;
		if (length < 2 || stop > size) break;
		at += 4;
		if (mark == 0xdb) while (at < stop) {
			int wide = file[at] >> 4, id = file[at++] & 3;
			if (at + (wide ? 128 : 64) > stop) return 0;
			for (i = 0; i < 64; i++) { quant[id][ZIGZAG[i]] = wide ? big2(at) : file[at]; at += wide ? 2 : 1; }
		} else if (mark == 0xc4) while (at + 17 <= stop) {
			struct codes *c = jcodes + (file[at] >> 4 & 1) * 4 + (file[at] & 3);
			int n = 0, room = 1;
			c->count[0] = 0;
			for (i = 1; i < 17; i++) { int many = file[at + i]; n += many; room = room * 2 - many; if (room < 0) return 0; c->count[i] = many; }
			at += 17;
			if (n > 256 || at + n > stop) return 0;
			for (i = 0; i < n; i++) c->symbol[i] = file[at++];
		} else if (mark == 0xdd) every = big2(at);
		else if (mark >= 0xc0 && mark <= 0xc2) {
			if (parts || stop - at < 6) return 0;
			parts = file[at + 5];
			wrong = "it is packed in a way this program can't read";
			if (file[at] != 8 || parts != 1 && parts != 3) return 0;
			wrong = "it is damaged";
			if (stop - at < 6 + parts * 3 || !room_for(big2(at + 3), big2(at + 1))) return 0;
			for (i = 0; i < parts; i++) {
				struct part *p = part + i;
				p->id = file[at + 6 + i * 3]; p->across = file[at + 7 + i * 3] >> 4; p->down = file[at + 7 + i * 3] & 15; p->table = file[at + 8 + i * 3] & 3;
				if (p->across < 1 || p->across > 4 || p->down < 1 || p->down > 4) return 0;
				if (parts == 1) p->across = p->down = 1;
				if (p->across > most_x) most_x = p->across;
				if (p->down > most_y) most_y = p->down;
			}
			for (i = 0; i < parts; i++) {
				struct part *p = part + i;
				p->wide = (w + most_x * 8 - 1) / (most_x * 8) * p->across; p->high = (h + most_y * 8 - 1) / (most_y * 8) * p->down;
				p->c = grab(need = (long)p->wide * p->high * 128);
				if (!p->c) { wrong = "it is too large for the memory of this computer"; return 0; }
			}
		} else if (mark > 0xc2 && mark < 0xd0 && mark != 0xc8 && mark != 0xcc) { wrong = "it is packed in a way this program can't read"; return 0; }
		else if (mark == 0xda) {
			struct part *use[3];
			int n = file[at], from, to, high, low, count, blocks_x, blocks_y;
			if (!parts || n < 1 || n > parts || stop - at < 4 + n * 2) return 0;
			for (i = 0; i < n; i++) {
				for (k = 0; k < parts && part[k].id != file[at + 1 + i * 2]; k++);
				if (k == parts) return 0;
				use[i] = part + k; use[i]->dc = file[at + 2 + i * 2] >> 4 & 3; use[i]->ac = file[at + 2 + i * 2] & 3; use[i]->last = 0;
			}
			from = file[at + 1 + n * 2]; to = file[at + 2 + n * 2]; high = file[at + 3 + n * 2] >> 4; low = file[at + 3 + n * 2] & 15;
			if (from > to || to > 63 || low > 13 || from && n > 1) return 0;
			jat = stop; jhave = jend = run_left = 0; count = 0;
			blocks_x = n > 1 ? part[0].wide / part[0].across : ((w * use[0]->across + most_x - 1) / most_x + 7) / 8;
			blocks_y = n > 1 ? part[0].high / part[0].down : ((h * use[0]->down + most_y - 1) / most_y + 7) / 8;
			for (y = 0; y < blocks_y; y++) for (x = 0; x < blocks_x; x++) {
				if (every && count && count % every == 0) { /* Starts anew at the next mark */
					while (jat + 1 < size && !(file[jat] == 255 && file[jat + 1] >= 0xd0 && file[jat + 1] <= 0xd7)) { if (file[jat] == 255 && file[jat + 1] && file[jat + 1] != 255) break; jat++; }
					if (jat + 1 < size && file[jat + 1] >= 0xd0 && file[jat + 1] <= 0xd7) jat += 2;
					jhave = jend = run_left = 0;
					for (i = 0; i < n; i++) use[i]->last = 0;
				}
				count++;
				if (n == 1) { block(use[0], use[0]->c + ((long)y * use[0]->wide + x) * 64, from, to, high, low); continue; }
				for (i = 0; i < n; i++) {
					struct part *p = use[i];
					int bx, by;
					for (by = 0; by < p->down; by++) for (bx = 0; bx < p->across; bx++)
						block(p, p->c + ((long)(y * p->down + by) * p->wide + x * p->across + bx) * 64, from, to, high, low);
				}
			}
			seen = 1; stop = jat;
		}
		at = stop;
	}
	if (!seen) return 0;
	for (i = 0; i < parts; i++) { /* The dots go where the waves were. */
		struct part *p = part + i;
		unsigned char *out = (unsigned char *)p->c, *strip = malloc(p->wide * 64);
		if (!strip) return 0;
		for (y = 0; y < p->high; y++) {
			for (x = 0; x < p->wide; x++) waves(p->c + ((long)y * p->wide + x) * 64, quant[p->table], strip + x * 8, p->wide * 8);
			memcpy(out + (long)y * p->wide * 64, strip, p->wide * 64);
		}
		free(strip);
	}
	for (y = 0; y < h; y++) for (x = 0; x < w; x++) {
		int v[3];
		for (i = 0; i < parts; i++) v[i] = ((unsigned char *)part[i].c)[(long)(y * part[i].down / most_y) * part[i].wide * 8 + x * part[i].across / most_x];
		if (parts == 1) { dot(x, y, v[0], v[0], v[0]); continue; }
		v[1] -= 128; v[2] -= 128;
		dot(x, y, limit(v[0] + (v[2] * 359 >> 8)), limit(v[0] - (v[1] * 88 + v[2] * 183 >> 8)), limit(v[0] + (v[1] * 454 >> 8)));
	}
	return 1;
}

/* ---- For other programs ---- */
/* The picture as a printer, a photo fax and a radio take it: 160 by 120 dots, with white around it when it has another shape. */
static int write_ppm(void) {
	int pw = 160, ph = 120, x, y;
	if ((long)w * 120 > (long)h * 160) ph = (long)h * 160 / w; else pw = (long)w * 120 / h;
	if (pw < 1) pw = 1;
	if (ph < 1) ph = 1;
	fputs("P6\n160 120\n255\n", stdout);
	for (y = 0; y < 120; y++) for (x = 0; x < 160; x++) {
		int px = x - (160 - pw) / 2, py = y - (120 - ph) / 2, k;
		long x0, x1, y0, y1, i, j, sum[3] = {0, 0, 0}, n = 0;
		if (px < 0 || py < 0 || px >= pw || py >= ph) { fputs("\377\377\377", stdout); continue; }
		x0 = (long)px * w / pw; x1 = (long)(px + 1) * w / pw; y0 = (long)py * h / ph; y1 = (long)(py + 1) * h / ph;
		if (x1 <= x0) x1 = x0 + 1;
		if (y1 <= y0) y1 = y0 + 1;
		for (j = y0; j < y1; j++) for (i = x0; i < x1; i++, n++) for (k = 0; k < 3; k++) sum[k] += dots[(j * w + i) * 3 + k];
		for (k = 0; k < 3; k++) putchar(sum[k] / n);
	}
	return fflush(stdout) ? 1 : 0;
}

/* ---- On the screen ---- */
static void draw(void) {
	static const unsigned char MIX[] = {0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5};
	static unsigned char tile[128 * 128];
	int sw = w, sh = h, x, y, tx, ty, left, top;
	if (sw > screen_w) { sh = (long)sh * screen_w / sw; sw = screen_w; }
	if (sh > screen_h) { sw = (long)sw * screen_h / sh; sh = screen_h; }
	if (sw < 1) sw = 1;
	if (sh < 1) sh = 1;
	while (sw * 2 <= screen_w && sh * 2 <= screen_h && sw < w * 4) { sw *= 2; sh *= 2; }
	left = (screen_w - sw) / 2; top = (screen_h - sh) / 2;
	fill(0, 0, screen_w, screen_h, BLACK);
	for (ty = 0; ty < sh; ty += 128) for (tx = 0; tx < sw; tx += 128) {
		int tw = sw - tx < 128 ? sw - tx : 128, th = sh - ty < 128 ? sh - ty : 128;
		for (y = 0; y < th; y++) for (x = 0; x < tw; x++) {
			unsigned char *p = dots + ((long)(ty + y) * h / sh * w + (long)(tx + x) * w / sw) * 3;
			int d = MIX[(y & 3) * 4 + (x & 3)];
			if (screen_colors < 200) tile[y * tw + x] = p[0] * 3 + p[1] * 6 + p[2] > 80 + d * 160 ? WHITE : BLACK;
			else { d = d * 3; tile[y * tw + x] = RGB((p[0] + d) / 51 > 5 ? 5 : (p[0] + d) / 51, (p[1] + d) / 51 > 5 ? 5 : (p[1] + d) / 51, (p[2] + d) / 51 > 5 ? 5 : (p[2] + d) / 51); }
		}
		make_sprite(0, tw, th, tile);
		sprite(0, left + tx, top + ty, 1);
	}
	show();
}

int main(int argc, char **argv) {
	FILE *f;
	struct stat s;
	struct event e;
	int good, only = argc > 2 && !strcmp(argv[1], "size"), ppm_out = argc > 2 && !strcmp(argv[1], "ppm");
	const char *name = argv[argc - 1];
	if (argc < 2) { puts("view FILE         show a picture: .png .jpg .gif .bmp .ppm\nview size FILE    only tell how large it is\nview ppm FILE > NEW.ppm    make a small picture for the printer or the radio\nAny key goes back."); return 0; }
	f = fopen(name, "r");
	if (!f || stat(name, &s) || S_ISDIR(s.st_mode)) { fprintf(stderr, "view: there is no file called %s\n", name); return 1; }
	file = grab(s.st_size + 1);
	if (!file) { fprintf(stderr, "view: can't show %s, it is empty or too large for the memory of this computer\n", name); return 1; }
	size = fread(file, 1, s.st_size, f);
	fclose(f);
	if (size < 14) good = 0;
	else if (!memcmp(file, "\211PNG\r\n\032\n", 8)) good = png();
	else if (file[0] == 255 && file[1] == 0xd8) good = jpeg();
	else if (!memcmp(file, "GIF8", 4)) good = gif();
	else if (file[0] == 'B' && file[1] == 'M') good = bmp();
	else if (file[0] == 'P' && (file[1] == '5' || file[1] == '6')) good = ppm();
	else { good = 0; wrong = "it isn't a picture this program knows"; }
	if (!good) { fprintf(stderr, "view: can't show %s, %s\n", name, wrong); return 1; }
	if (only) { long i, sum = 0; for (i = 0; i < (long)w * h * 3; i++) sum += dots[i]; printf("%d x %d, brightness %ld\n", w, h, sum / ((long)w * h * 3)); return 0; }
	if (ppm_out) return write_ppm();
	if (!screen_open()) { fputs("view: this computer has no graphics card\n", stderr); return 1; }
	draw();
	for (;;) {
		if (!next_event(&e)) { nap(50); continue; }
		if (e.type == KEY || e.buttons) break;
	}
	screen_close();
	return 0;
}
