/*
 * Unpacks what is inside .zip, .gz and .png files. Include minestone.h first.
 * Files can come from anywhere, so nothing here trusts a length that a file gives.
 */
#ifndef UNPACK_H
#define UNPACK_H

/* Memory that this computer really has free, or NULL. Linux itself would promise more than there is. */
static void *grab(long size) {
	FILE *f = fopen("/proc/meminfo", "r");
	char line[80];
	long free_kb = 0;
	if (size <= 0) { if (f) fclose(f); return 0; }
	while (f && fgets(line, sizeof line, f)) if (sscanf(line, "MemAvailable: %ld", &free_kb) == 1) break;
	if (f) fclose(f);
	if (free_kb && size / 1024 + 1024 > free_kb) return 0;
	return calloc(1, size);
}

struct bits { const unsigned char *in; long n, at; unsigned long hold; int have, over; };
struct codes { unsigned short count[17], symbol[288]; }; /* A .jpg has codes of up to 16 bits, the others up to 15. */

static int take_bits(struct bits *b, int n) {
	int v;
	while (b->have < n) {
		if (b->at < b->n) b->hold |= (unsigned long)b->in[b->at++] << b->have; else if (++b->over > 8) { b->have = n; break; }
		b->have += 8;
	}
	v = b->hold & ((1UL << n) - 1);
	b->hold >>= n; b->have -= n;
	return v;
}
static int make_codes(struct codes *c, const unsigned char *length, int n) {
	int i, left = 1, at[16];
	memset(c->count, 0, sizeof c->count);
	for (i = 0; i < n; i++) c->count[length[i]]++;
	c->count[0] = 0;
	for (i = 1; i < 16; i++) { left = left * 2 - c->count[i]; if (left < 0) return 0; }
	for (at[1] = 0, i = 1; i < 15; i++) at[i + 1] = at[i] + c->count[i];
	for (i = 0; i < n; i++) if (length[i]) c->symbol[at[length[i]]++] = i;
	return 1;
}
static int next_code(struct bits *b, const struct codes *c) {
	int code = 0, first = 0, index = 0, i;
	for (i = 1; i < 16; i++) {
		code |= take_bits(b, 1);
		if (code - first < c->count[i]) return c->symbol[index + code - first];
		index += c->count[i]; first = (first + c->count[i]) << 1; code <<= 1;
	}
	return -1;
}

/* Unpacks "deflate". Returns how many bytes came out, or -1 when the data is damaged or doesn't fit in the room. */
static long unpack(const unsigned char *in, long n, unsigned char *out, long room) {
	static const unsigned short BASE[] = {3,4,5,6,7,8,9,10,11,13,15,17,19,23,27,31,35,43,51,59,67,83,99,115,131,163,195,227,258}, FAR[] = {1,2,3,4,5,7,9,13,17,25,33,49,65,97,129,193,257,385,513,769,1025,1537,2049,3073,4097,6145,8193,12289,16385,24577};
	static const unsigned char MORE[] = {0,0,0,0,0,0,0,0,1,1,1,1,2,2,2,2,3,3,3,3,4,4,4,4,5,5,5,5,0}, ORDER[] = {16,17,18,0,8,7,9,6,10,5,11,4,12,3,13,2,14,1,15};
	static struct codes letters, places;
	struct bits b;
	unsigned char length[320];
	long done = 0;
	int last, kind, i, k, s;
	memset(&b, 0, sizeof b);
	b.in = in; b.n = n;
	do {
		last = take_bits(&b, 1); kind = take_bits(&b, 2);
		if (b.over || kind == 3) return -1;
		if (kind == 0) {
			long size;
			take_bits(&b, b.have & 7);
			size = take_bits(&b, 16);
			if ((take_bits(&b, 16) ^ size) != 0xffff) return -1;
			if (size > room - done) return -1;
			while (size-- > 0) out[done++] = take_bits(&b, 8);
			if (b.over) return -1;
			continue;
		}
		if (kind == 1) {
			for (i = 0; i < 288; i++) length[i] = i < 144 ? 8 : i < 256 ? 9 : i < 280 ? 7 : 8;
			make_codes(&letters, length, 288);
			memset(length, 5, 30);
			make_codes(&places, length, 30);
		} else {
			int many = take_bits(&b, 5) + 257, far = take_bits(&b, 5) + 1, few = take_bits(&b, 4) + 4;
			if (many > 286 || far > 30) return -1;
			memset(length, 0, sizeof length);
			for (i = 0; i < few; i++) length[ORDER[i]] = take_bits(&b, 3);
			if (!make_codes(&letters, length, 19)) return -1;
			for (i = 0; i < many + far; ) {
				s = next_code(&b, &letters);
				if (s < 0) return -1;
				if (s < 16) { length[i++] = s; continue; }
				if (s == 16 && !i) return -1;
				k = s == 16 ? 3 + take_bits(&b, 2) : s == 17 ? 3 + take_bits(&b, 3) : 11 + take_bits(&b, 7);
				s = s == 16 ? length[i - 1] : 0;
				if (i + k > many + far) return -1;
				while (k--) length[i++] = s;
			}
			if (!make_codes(&letters, length, many) || !make_codes(&places, length + many, far)) return -1;
		}
		while ((s = next_code(&b, &letters)) != 256) {
			long far;
			if (s < 0 || b.over) return -1;
			if (s < 256) { if (done >= room) return -1; out[done++] = s; continue; }
			if ((s -= 257) > 28) return -1;
			k = BASE[s] + take_bits(&b, MORE[s]);
			s = next_code(&b, &places);
			if (s < 0 || s > 29) return -1;
			far = FAR[s] + take_bits(&b, s < 4 ? 0 : s / 2 - 1);
			if (far > done || k > room - done) return -1;
			for (; k--; done++) out[done] = out[done - far];
		}
	} while (!last);
	return done;
}
#endif
