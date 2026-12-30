package kompsos.atrf.client;

import java.util.Arrays;

/**
 * Reads MP3 files. The method and the tables come from minimp3 by lieff (CC0, see THIRD-PARTY.md), written again in Java so that a damaged file
 * can do no more than cause an ordinary error. Only layer 3 is read, which is what .mp3 stands for.
 */
final class Mp3 {
    /** Takes the sound as it is read: samples of all channels in turn, from -1 to 1. */
    interface Out {
        /** Returns false to stop. */
        boolean block(float[] samples, int count, int channels, int rate);
    }

    private static final int RESERVOIR = 511, LARGEST_FREE = 2304, MATCHES = 10;
    private static final int[] KBPS_1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320}, KBPS_2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160};
    private static final int[] RATES = {44100, 48000, 32000};

    /** What the file says about half a frame of one channel. */
    private static final class Part {
        int[] bands;
        int length, bigValues, compress, gain, kind, longBands, shortBands, preflag, scale, count1, share;
        boolean mixed;
        final int[] tables = new int[3], regions = new int[3], subGain = new int[3];
    }

    private final byte[] file;
    // The frame before this one.
    private int before = -1, free, saved;
    private final byte[] reservoir = new byte[RESERVOIR];
    private final float[][] overlap = new float[2][288];
    private final float[] state = new float[15 * 64];
    // This frame.
    private byte[] bits;
    private int at, limit;
    private final byte[] main = new byte[RESERVOIR + LARGEST_FREE + 8];
    private final Part[] parts = {new Part(), new Part(), new Part(), new Part()};
    private final float[] lines = new float[1152 + 64], scales = new float[40], spare = new float[576 + 64], work = new float[33 * 64], out = new float[2304];
    private final int[][] positions = new int[2][40];

    private Mp3(byte[] file) {
        this.file = file;
    }

    static void read(byte[] file, Out out) {
        new Mp3(file).run(out);
    }

    private void run(Out to) {
        int pos = 0;
        while (pos + 10 < file.length && file[pos] == 'I' && file[pos + 1] == 'D' && file[pos + 2] == '3') { // Titles and cover pictures.
            pos += 10 + ((file[pos + 6] & 127) << 21 | (file[pos + 7] & 127) << 14 | (file[pos + 8] & 127) << 7 | file[pos + 9] & 127);
            if (pos < 0) return;
        }
        while (pos < file.length - 4) {
            int size = 0;
            if (before >= 0 && same(before, pos)) {
                size = bytes(pos, free) + padding(pos);
                if (pos + size != file.length && (pos + size + 4 > file.length || !same(pos, pos + size))) size = 0;
            }
            if (size == 0) { // The start, or something else is in between.
                forget();
                pos = find(pos);
                if (pos < 0) return;
                size = bytes(pos, free) + padding(pos);
                if (pos + size > file.length) return;
            }
            before = pos;
            boolean good;
            try {
                good = frame(pos, size);
            } catch (ArrayIndexOutOfBoundsException e) { // Damaged. The next frame starts afresh.
                good = false;
                forget();
            }
            final int channels = mono(pos) ? 1 : 2;
            if (good && !to.block(out, samples(pos), channels, rate(pos))) return;
            pos += size;
        }
    }

    private void forget() {
        before = -1;
        free = saved = 0;
        for (float[] each : overlap) Arrays.fill(each, 0);
        Arrays.fill(state, 0);
    }

    // ---------------------------------------------------------------- headers

    private int head(int pos, int i) {
        return file[pos + i] & 255;
    }

    private boolean valid(int pos) {
        return head(pos, 0) == 255 && ((head(pos, 1) & 0xF0) == 0xF0 || (head(pos, 1) & 0xFE) == 0xE2) && (head(pos, 1) >> 1 & 3) == 1
                && head(pos, 2) >> 4 != 15 && (head(pos, 2) >> 2 & 3) != 3;
    }

    private boolean same(int a, int b) {
        return valid(b) && ((head(a, 1) ^ head(b, 1)) & 0xFE) == 0 && ((head(a, 2) ^ head(b, 2)) & 0x0C) == 0 && head(a, 2) >> 4 == 0 == (head(b, 2) >> 4 == 0);
    }

    private boolean first(int pos) {
        return (head(pos, 1) & 8) != 0;
    }

    private boolean mono(int pos) {
        return (head(pos, 3) & 0xC0) == 0xC0;
    }

    private int rate(int pos) {
        return RATES[head(pos, 2) >> 2 & 3] >> (first(pos) ? 0 : 1) >> ((head(pos, 1) & 16) != 0 ? 0 : 1);
    }

    private int samples(int pos) {
        return first(pos) ? 1152 : 576;
    }

    private int bytes(int pos, int free) {
        final int bytes = samples(pos) * (first(pos) ? KBPS_1 : KBPS_2)[head(pos, 2) >> 4] * 125 / rate(pos);
        return bytes != 0 ? bytes : free;
    }

    private int padding(int pos) {
        return head(pos, 2) >> 1 & 1;
    }

    /** The next place where several frames follow each other, or -1. */
    private int find(int pos) {
        for (; pos < file.length - 4; pos++) {
            if (!valid(pos)) continue;
            int bytes = bytes(pos, free), whole = bytes + padding(pos);
            for (int k = 4; bytes == 0 && k < LARGEST_FREE && pos + 2 * k < file.length - 4; k++) {
                if (!same(pos, pos + k)) continue;
                final int size = k - padding(pos), next = size + padding(pos + k);
                if (pos + k + next + 4 > file.length || !same(pos, pos + k + next)) continue;
                whole = k;
                free = bytes = size;
            }
            if (bytes != 0 && pos + whole <= file.length && (pos + whole == file.length || follows(pos, bytes))) return pos;
            free = 0;
        }
        return -1;
    }

    private boolean follows(int pos, int free) {
        int next = pos;
        for (int n = 0; n < MATCHES; n++) {
            next += bytes(next, free) + padding(next);
            if (next + 4 > file.length || file[next] == 0 && file[next + 1] == 0 && file[next + 2] == 0 && file[next + 3] == 0
                    || next + 128 == file.length && file[next] == 'T' && file[next + 1] == 'A' && file[next + 2] == 'G') return n > 0;
            if (!same(pos, next)) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- one frame

    private int bits(int n) {
        final int shift = at & 7;
        int p = at >> 3, left = n + shift, all = 0;
        if ((at += n) > limit) return 0;
        int next = bits[p++] & 255 >> shift;
        while ((left -= 8) > 0) {
            all |= next << left;
            next = bits[p++] & 255;
        }
        return all | next >> -left;
    }

    /** Returns false when it needs sound data from a frame that isn't there. */
    private boolean frame(int pos, int size) {
        final int channels = mono(pos) ? 1 : 2;
        bits = file;
        at = (pos + 4) * 8;
        limit = (pos + size) * 8;
        if ((head(pos, 1) & 1) == 0) bits(16);
        final int back = sideInfo(pos);
        if (back < 0 || at > limit) {
            forget();
            return false;
        }
        final int have = Math.min(saved, back), here = (limit - at) / 8;
        System.arraycopy(reservoir, Math.max(0, saved - back), main, 0, have);
        System.arraycopy(file, at / 8, main, have, here);
        final boolean good = saved >= back;
        bits = main;
        at = 0;
        limit = (have + here) * 8;
        if (good) {
            for (int half = 0; half < (first(pos) ? 2 : 1); half++) {
                Arrays.fill(lines, 0);
                half(pos, half * channels, channels);
                synthesize(channels, half * 576 * channels);
            }
        }
        final int used = (at + 7) / 8, rest = Math.clamp(limit / 8 - used, 0, RESERVOIR);
        System.arraycopy(main, limit / 8 - rest, reservoir, 0, rest);
        saved = rest;
        return good;
    }

    private int sideInfo(int pos) {
        final boolean first = first(pos), mono = mono(pos);
        int row = (head(pos, 2) >> 2 & 3) + ((head(pos, 1) >> 3 & 1) + (head(pos, 1) >> 4 & 1)) * 3;
        if (row != 0) row--;
        int count = mono ? 1 : 2, share = 0, sum = 0;
        final int back;
        if (first) {
            count *= 2;
            back = bits(9);
            share = bits(7 + count);
        } else back = bits(8 + count) >> count;
        for (int i = 0; i < count; i++) {
            final Part p = parts[i];
            if (mono) share <<= 4;
            p.length = bits(12);
            sum += p.length;
            p.bigValues = bits(9);
            if (p.bigValues > 288) return -1;
            p.gain = bits(8);
            p.compress = bits(first ? 4 : 9);
            p.bands = LONG[row];
            p.longBands = 22;
            p.shortBands = 0;
            final int tables;
            if (bits(1) != 0) {
                p.kind = bits(2);
                if (p.kind == 0) return -1;
                p.mixed = bits(1) != 0;
                p.regions[0] = 7;
                p.regions[1] = 255;
                if (p.kind == 2) {
                    share &= 0x0F0F;
                    if (!p.mixed) {
                        p.regions[0] = 8;
                        p.bands = SHORT[row];
                        p.longBands = 0;
                        p.shortBands = 39;
                    } else {
                        p.bands = MIXED[row];
                        p.longBands = first ? 8 : 6;
                        p.shortBands = 30;
                    }
                }
                tables = bits(10) << 5;
                for (int k = 0; k < 3; k++) p.subGain[k] = bits(3);
            } else {
                p.kind = 0;
                p.mixed = false;
                tables = bits(15);
                p.regions[0] = bits(4);
                p.regions[1] = bits(3);
                p.regions[2] = 255;
            }
            p.tables[0] = tables >> 10;
            p.tables[1] = tables >> 5 & 31;
            p.tables[2] = tables & 31;
            p.preflag = first ? bits(1) : p.compress >= 500 ? 1 : 0;
            p.scale = bits(1);
            p.count1 = bits(1);
            p.share = share >> 12 & 15;
            share <<= 4;
        }
        return sum + at > limit + back * 8 ? -1 : back;
    }

    private void half(int pos, int part, int channels) {
        for (int c = 0; c < channels; c++) {
            final int end = at + parts[part + c].length;
            scaleFactors(pos, parts[part + c], c);
            huffman(c * 576, parts[part + c], end);
        }
        if ((head(pos, 3) & 0x10) != 0 && channels == 2) intensity(pos, parts[part], parts[part + 1]);
        else if ((head(pos, 3) & 0xE0) == 0x60) middleAndSide(0, 576);
        final int row = (head(pos, 2) >> 2 & 3) + ((head(pos, 1) >> 3 & 1) + (head(pos, 1) >> 4 & 1)) * 3;
        for (int c = 0; c < channels; c++) {
            final Part p = parts[part + c];
            final int longOnes = (p.mixed ? 2 : 0) << (row == 2 ? 1 : 0), from = c * 576;
            if (p.shortBands != 0) reorder(from + longOnes * 18, p.bands, p.longBands);
            for (int b = 0, x = from; b < (p.shortBands != 0 ? longOnes - 1 : 31); b++, x += 18) {
                for (int i = 0; i < 8; i++) {
                    final float u = lines[x + 18 + i], d = lines[x + 17 - i];
                    lines[x + 18 + i] = u * ALIAS[0][i] - d * ALIAS[1][i];
                    lines[x + 17 - i] = u * ALIAS[1][i] + d * ALIAS[0][i];
                }
            }
            if (longOnes > 0) longBlocks(from, overlap[c], 0, WINDOW[0], longOnes);
            if (p.kind == 2) shortBlocks(from + 18 * longOnes, overlap[c], 9 * longOnes, 32 - longOnes);
            else longBlocks(from + 18 * longOnes, overlap[c], 9 * longOnes, WINDOW[p.kind == 3 ? 1 : 0], 32 - longOnes);
            for (int b = 18; b < 576; b += 36) for (int i = 1; i < 18; i += 2) lines[from + b + i] = -lines[from + b + i];
        }
    }

    // ---------------------------------------------------------------- numbers

    private static float power(float y, int quarters) {
        do {
            final int e = Math.min(120, quarters);
            y *= FRACTION[e & 3] * (1 << 30 >> (e >> 2));
            quarters -= e;
        } while (quarters > 0);
        return y;
    }

    private void scaleFactors(int pos, Part p, int channel) {
        final int[] counts = PARTITIONS[(p.shortBands != 0 ? 1 : 0) + (p.longBands == 0 ? 1 : 0)], size = new int[4], factor = new int[44], old = positions[channel];
        int first = 0, share = p.share;
        final int shift = p.scale + 1;
        if (first(pos)) {
            final int both = SIZES[p.compress];
            size[0] = size[1] = both >> 2;
            size[2] = size[3] = both & 3;
        } else {
            final int side = (head(pos, 3) & 0x10) != 0 && channel == 1 ? 1 : 0;
            int k = side * 12;
            for (int left = p.compress >> side; left >= 0; k += 4) {
                int all = 1;
                for (int i = 3; i >= 0; i--) {
                    size[i] = left / all % MOD[k + i];
                    all *= MOD[k + i];
                }
                left -= all;
            }
            first = k;
            share = -16;
        }
        for (int i = 0, to = 0; i < 4 && counts[first + i] != 0; i++, share *= 2) {
            final int count = counts[first + i];
            for (int k = 0; k < count; k++, to++) {
                if ((share & 8) != 0) factor[to] = old[to];
                else {
                    factor[to] = size[i] == 0 ? 0 : bits(size[i]);
                    old[to] = size[i] != 0 && share < 0 && factor[to] == (1 << size[i]) - 1 ? 255 : factor[to];
                }
            }
            if (i == 3 || counts[first + i + 1] == 0) factor[to] = factor[to + 1] = factor[to + 2] = 0;
        }
        if (p.shortBands != 0) {
            for (int i = 0; i < p.shortBands; i++) factor[p.longBands + i] += p.subGain[i % 3] << 3 - shift;
        } else if (p.preflag != 0) {
            for (int i = 0; i < 10; i++) factor[11 + i] += PREAMP[i];
        }
        final float gain = power(1 << 11, 44 - (p.gain - 214 - ((head(pos, 3) & 0xE0) == 0x60 ? 2 : 0)));
        for (int i = 0; i < p.longBands + p.shortBands; i++) scales[i] = power(gain, (factor[i] & 255) << shift);
    }

    private static float power43(int x) {
        if (x < 129) return POW43[16 + x];
        int times = 256;
        if (x < 1024) {
            times = 16;
            x <<= 3;
        }
        final int sign = 2 * x & 64;
        final float rest = (float) ((x & 63) - sign) / ((x & ~63) + sign);
        return POW43[16 + (x + sign >> 6)] * (1 + rest * (4F / 3 + rest * (2F / 9))) * times;
    }

    // The bits that come next, for the Huffman codes.
    private int cache, cacheShift, cacheNext, cacheEnd;

    private void flush(int n) {
        cache <<= n;
        cacheShift += n;
    }

    private void fill() {
        while (cacheShift >= 0 && cacheNext < cacheEnd) {
            cache |= (bits[cacheNext++] & 255) << cacheShift;
            cacheShift -= 8;
        }
    }

    private int place() {
        return cacheNext * 8 - 24 + cacheShift;
    }

    private void huffman(int to, Part p, int end) {
        cacheNext = at / 8;
        cacheEnd = limit / 8;
        cacheShift = (at & 7) - 8;
        cache = 0;
        for (int i = 0; i < 4; i++) cache = cache << 8 | (cacheNext + i < cacheEnd ? bits[cacheNext + i] & 255 : 0);
        cache <<= at & 7;
        cacheNext += 4;

        int left = p.bigValues, region = 0, band = 0, scale = 0, pairs = 0;
        float one = 0;
        while (left > 0 && place() <= end) {
            final int table = p.tables[region], tree = TREE[table], extra = EXTRA[table];
            int bands = p.regions[region++];
            do {
                pairs = p.bands[band++] / 2;
                one = scales[scale++];
                for (int n = Math.min(left, pairs); n > 0; n--) {
                    int wide = 5, leaf = TREES[tree + (cache >>> 27)];
                    if (place() > end) break;
                    while (leaf < 0) {
                        flush(wide);
                        wide = leaf & 7;
                        leaf = TREES[tree + (cache >>> 32 - wide) - (leaf >> 3)];
                    }
                    flush(leaf >> 8);
                    for (int j = 0; j < 2; j++, leaf >>= 4) {
                        int value = leaf & 15;
                        if (value == 15 && extra != 0) {
                            value += cache >>> 32 - extra;
                            flush(extra);
                            fill();
                            lines[to++] = one * power43(value) * (cache < 0 ? -1 : 1);
                        } else lines[to++] = POW43[16 + value - 16 * (cache >>> 31)] * one;
                        flush(value != 0 ? 1 : 0);
                    }
                    fill();
                }
            } while ((left -= pairs) > 0 && --bands >= 0);
        }
        // Then the small values, four at a time.
        final int[] tree = p.count1 != 0 ? TREE33 : TREE32;
        int n = 1 - left;
        quads:
        for (; ; to += 4) {
            int leaf = tree[cache >>> 28];
            if ((leaf & 8) == 0) leaf = tree[(leaf >> 3) + (cache << 4 >>> 32 - (leaf & 3))];
            flush(leaf & 7);
            if (place() > end) break;
            for (int i = 0; i < 4; i++) {
                if ((i & 1) == 0 && --n == 0) {
                    n = p.bands[band++] / 2;
                    if (n == 0) break quads;
                    one = scales[scale++];
                }
                if ((leaf & 128 >> i) != 0) {
                    lines[to + i] = cache < 0 ? -one : one;
                    flush(1);
                }
            }
            fill();
        }
        at = end;
    }

    // ---------------------------------------------------------------- two channels

    private void middleAndSide(int from, int count) {
        for (int i = from; i < from + count; i++) {
            final float a = lines[i], b = lines[i + 576];
            lines[i] = a + b;
            lines[i + 576] = a - b;
        }
    }

    private void intensity(int pos, Part p, Part right) {
        final int[] where = positions[1], top = {-1, -1, -1};
        final int bands = p.longBands + p.shortBands, blocks = p.shortBands != 0 ? 3 : 1;
        final boolean first = first(pos), both = (head(pos, 3) & 0x20) != 0;
        for (int i = 0, x = 576; i < bands; x += p.bands[i++]) {
            for (int k = 0; k < p.bands[i]; k++) if (lines[x + k] != 0) top[i % 3] = i;
        }
        if (p.longBands != 0) top[0] = top[1] = top[2] = Math.max(Math.max(top[0], top[1]), top[2]);
        for (int i = 0; i < blocks; i++) {
            final int last = bands - blocks + i, previous = last - blocks;
            where[last] = top[i] >= previous ? first ? 3 : 0 : where[previous];
        }
        for (int i = 0, x = 0; p.bands[i] != 0; x += p.bands[i++]) {
            final int at = where[i];
            if (i > top[i % 3] && at < (first ? 7 : 64)) {
                final float scale = both ? 1.41421356F : 1;
                float l = 1, r;
                if (first) {
                    l = PAN[2 * at];
                    r = PAN[2 * at + 1];
                } else {
                    r = power(1, (at + 1 >> 1) << (right.compress & 1));
                    if ((at & 1) != 0) {
                        l = r;
                        r = 1;
                    }
                }
                for (int k = x; k < x + p.bands[i]; k++) {
                    lines[k + 576] = lines[k] * r * scale;
                    lines[k] *= l * scale;
                }
            } else if (both) middleAndSide(x, p.bands[i]);
        }
    }

    // ---------------------------------------------------------------- from frequencies to sound

    private void reorder(int from, int[] bands, int band) {
        int to = 0;
        for (int x = from, wide; (wide = bands[band]) != 0; band += 3, x += 3 * wide) {
            for (int i = 0; i < wide; i++) for (int k = 0; k < 3; k++) spare[to++] = lines[x + i + k * wide];
        }
        System.arraycopy(spare, 0, lines, from, to);
    }

    private static void cosine9(float[] y) {
        float s0 = y[0], s2 = y[2], s4 = y[4], s6 = y[6], s8 = y[8];
        float t0 = s0 + s6 * 0.5F;
        s0 -= s6;
        float t4 = (s4 + s2) * 0.93969262F, t2 = (s8 + s2) * 0.76604444F;
        s6 = (s4 - s8) * 0.17364818F;
        s4 += s8 - s2;
        s2 = s0 - s4 * 0.5F;
        y[4] = s4 + s0;
        s8 = t0 - t2 + s6;
        s0 = t0 - t4 + t2;
        s4 = t0 + t4 - s6;
        float s1 = y[1], s3 = y[3], s5 = y[5], s7 = y[7];
        s3 *= 0.86602540F;
        t0 = (s5 + s1) * 0.98480775F;
        t4 = (s5 - s7) * 0.34202014F;
        t2 = (s1 + s7) * 0.64278761F;
        s1 = (s1 - s5 - s7) * 0.86602540F;
        s5 = t0 - s3 - t2;
        s7 = t4 - s3 - t0;
        s3 = t4 + s3 - t2;
        y[0] = s4 - s7;
        y[1] = s2 + s1;
        y[2] = s0 - s3;
        y[3] = s8 + s5;
        y[5] = s8 - s5;
        y[6] = s0 + s3;
        y[7] = s2 - s1;
        y[8] = s4 + s7;
    }

    private void longBlocks(int x, float[] over, int o, float[] window, int count) {
        final float[] co = new float[9], si = new float[9];
        for (; count > 0; count--, x += 18, o += 9) {
            co[0] = -lines[x];
            si[0] = lines[x + 17];
            for (int i = 0; i < 4; i++) {
                final float a = lines[x + 4 * i + 1], b = lines[x + 4 * i + 2], c = lines[x + 4 * i + 3], d = lines[x + 4 * i + 4];
                si[8 - 2 * i] = a - b;
                co[1 + 2 * i] = a + b;
                si[7 - 2 * i] = d - c;
                co[2 + 2 * i] = -(c + d);
            }
            cosine9(co);
            cosine9(si);
            for (int i = 1; i < 9; i += 2) si[i] = -si[i];
            for (int i = 0; i < 9; i++) {
                final float old = over[o + i], sum = co[i] * TWIST9[9 + i] + si[i] * TWIST9[i];
                over[o + i] = co[i] * TWIST9[i] - si[i] * TWIST9[9 + i];
                lines[x + i] = old * window[i] - sum * window[9 + i];
                lines[x + 17 - i] = old * window[9 + i] + sum * window[i];
            }
        }
    }

    private static void cosine3(float x0, float x1, float x2, float[] to) {
        final float m = x1 * 0.86602540F, a = x0 - x2 * 0.5F;
        to[1] = x0 + x2;
        to[0] = a + m;
        to[2] = a - m;
    }

    private static void block12(float[] x, int n, float[] to, int t, float[] over, int o) {
        final float[] co = new float[3], si = new float[3];
        cosine3(-x[n], x[n + 6] + x[n + 3], x[n + 12] + x[n + 9], co);
        cosine3(x[n + 15], x[n + 12] - x[n + 9], x[n + 6] - x[n + 3], si);
        si[1] = -si[1];
        for (int i = 0; i < 3; i++) {
            final float old = over[o + i], sum = co[i] * TWIST3[3 + i] + si[i] * TWIST3[i];
            over[o + i] = co[i] * TWIST3[i] - si[i] * TWIST3[3 + i];
            to[t + i] = old * TWIST3[2 - i] - sum * TWIST3[5 - i];
            to[t + 5 - i] = old * TWIST3[5 - i] + sum * TWIST3[2 - i];
        }
    }

    private void shortBlocks(int x, float[] over, int o, int count) {
        final float[] copy = new float[18];
        for (; count > 0; count--, x += 18, o += 9) {
            System.arraycopy(lines, x, copy, 0, 18);
            System.arraycopy(over, o, lines, x, 6);
            block12(copy, 0, lines, x + 6, over, o + 6);
            block12(copy, 1, lines, x + 12, over, o + 6);
            block12(copy, 2, over, o, over, o + 6);
        }
    }

    private void synthesize(int channels, int to) {
        final float[] t = new float[32];
        for (int c = 0; c < channels; c++) for (int k = 0; k < 18; k++) cosine32(c * 576 + k, t);
        System.arraycopy(state, 0, work, 0, state.length);
        for (int i = 0; i < 18; i += 2) pair(i, to + 32 * channels * i, channels, i * 64);
        for (int i = 0; i < state.length; i += channels == 1 ? 2 : 1) state[i] = work[18 * 64 + i];
    }

    private void cosine32(int y, float[] t) {
        for (int i = 0; i < 8; i++) {
            final float x0 = lines[y + i * 18], x1 = lines[y + (15 - i) * 18], x2 = lines[y + (16 + i) * 18], x3 = lines[y + (31 - i) * 18];
            final float t0 = x0 + x3, t1 = x1 + x2, t2 = (x1 - x2) * SEC[3 * i], t3 = (x0 - x3) * SEC[3 * i + 1];
            t[i] = t0 + t1;
            t[i + 8] = (t0 - t1) * SEC[3 * i + 2];
            t[i + 16] = t3 + t2;
            t[i + 24] = (t3 - t2) * SEC[3 * i + 2];
        }
        for (int x = 0; x < 32; x += 8) {
            float x0 = t[x], x1 = t[x + 1], x2 = t[x + 2], x3 = t[x + 3], x4 = t[x + 4], x5 = t[x + 5], x6 = t[x + 6], x7 = t[x + 7], xt;
            xt = x0 - x7;
            x0 += x7;
            x7 = x1 - x6;
            x1 += x6;
            x6 = x2 - x5;
            x2 += x5;
            x5 = x3 - x4;
            x3 += x4;
            x4 = x0 - x3;
            x0 += x3;
            x3 = x1 - x2;
            x1 += x2;
            t[x] = x0 + x1;
            t[x + 4] = (x0 - x1) * 0.70710677F;
            x5 = x5 + x6;
            x6 = (x6 + x7) * 0.70710677F;
            x7 = x7 + xt;
            x3 = (x3 + x4) * 0.70710677F;
            x5 -= x7 * 0.198912367F;
            x7 += x5 * 0.382683432F;
            x5 -= x7 * 0.198912367F;
            x0 = xt - x6;
            xt += x6;
            t[x + 1] = (xt + x7) * 0.50979561F;
            t[x + 2] = (x4 + x3) * 0.54119611F;
            t[x + 3] = (x0 - x5) * 0.60134488F;
            t[x + 5] = (x0 + x5) * 0.89997619F;
            t[x + 6] = (x4 - x3) * 1.30656302F;
            t[x + 7] = (xt - x7) * 2.56291556F;
        }
        for (int i = 0; i < 7; i++, y += 72) {
            lines[y] = t[i];
            lines[y + 18] = t[16 + i] + t[24 + i] + t[25 + i];
            lines[y + 36] = t[8 + i] + t[9 + i];
            lines[y + 54] = t[17 + i] + t[24 + i] + t[25 + i];
        }
        lines[y] = t[7];
        lines[y + 18] = t[23] + t[31];
        lines[y + 36] = t[15];
        lines[y + 54] = t[31];
    }

    private void edge(int to, int channels, int z) {
        final float[] w = work;
        out[to] = ((w[z + 14 * 64] - w[z]) * 29 + (w[z + 64] + w[z + 13 * 64]) * 213 + (w[z + 12 * 64] - w[z + 2 * 64]) * 459 + (w[z + 3 * 64] + w[z + 11 * 64]) * 2037
                + (w[z + 10 * 64] - w[z + 4 * 64]) * 5153 + (w[z + 5 * 64] + w[z + 9 * 64]) * 6574 + (w[z + 8 * 64] - w[z + 6 * 64]) * 37489 + w[z + 7 * 64] * 75038) / 32768;
        z += 2;
        out[to + 16 * channels] = (w[z + 14 * 64] * 104 + w[z + 12 * 64] * 1567 + w[z + 10 * 64] * 9727 + w[z + 8 * 64] * 64019
                - w[z + 6 * 64] * 9975 - w[z + 4 * 64] * 45 + w[z + 2 * 64] * 146 - w[z] * 5) / 32768;
    }

    /** Makes 64 samples of each channel. */
    private void pair(int left, int to, int channels, int lin) {
        final int right = left + 576 * (channels - 1), toRight = to + channels - 1, z = lin + 15 * 64;
        work[z + 60] = lines[left + 288];
        work[z + 61] = lines[right + 288];
        work[z + 62] = lines[left];
        work[z + 63] = lines[right];
        work[z + 124] = lines[left + 289];
        work[z + 125] = lines[right + 289];
        work[z + 126] = lines[left + 1];
        work[z + 127] = lines[right + 1];
        edge(toRight, channels, lin + 61);
        edge(toRight + 32 * channels, channels, lin + 125);
        edge(to, channels, lin + 60);
        edge(to + 32 * channels, channels, lin + 124);
        final float[] a = new float[4], b = new float[4];
        for (int i = 14, w = 0; i >= 0; i--) {
            work[z + 4 * i] = lines[left + 18 * (31 - i)];
            work[z + 4 * i + 1] = lines[right + 18 * (31 - i)];
            work[z + 4 * i + 2] = lines[left + 1 + 18 * (31 - i)];
            work[z + 4 * i + 3] = lines[right + 1 + 18 * (31 - i)];
            work[z + 4 * (i + 16)] = lines[left + 1 + 18 * (1 + i)];
            work[z + 4 * (i + 16) + 1] = lines[right + 1 + 18 * (1 + i)];
            work[z + 4 * (i - 16) + 2] = lines[left + 18 * (1 + i)];
            work[z + 4 * (i - 16) + 3] = lines[right + 18 * (1 + i)];
            for (int j = 0; j < 4; j++) a[j] = b[j] = 0;
            for (int k = 0; k < 8; k++, w += 2) {
                final float w0 = WIN[w], w1 = WIN[w + 1];
                final int sign = k == 0 || (k & 1) == 0 ? 1 : -1;
                for (int j = 0; j < 4; j++) {
                    final float vz = work[z + 4 * i - k * 64 + j], vy = work[z + 4 * i - (15 - k) * 64 + j];
                    b[j] += vz * w1 + vy * w0;
                    a[j] += sign * (vz * w0 - vy * w1);
                }
            }
            // The left one last: with one channel both go to the same place, and only the left one is right.
            out[toRight + (15 - i) * channels] = a[1] / 32768;
            out[toRight + (17 + i) * channels] = b[1] / 32768;
            out[toRight + (47 - i) * channels] = a[3] / 32768;
            out[toRight + (49 + i) * channels] = b[3] / 32768;
            out[to + (15 - i) * channels] = a[0] / 32768;
            out[to + (17 + i) * channels] = b[0] / 32768;
            out[to + (47 - i) * channels] = a[2] / 32768;
            out[to + (49 + i) * channels] = b[2] / 32768;
        }
    }

    // ---------------------------------------------------------------- tables, straight from minimp3

    private static final int[][] LONG = {
            {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54, 0},
            {12, 12, 12, 12, 12, 12, 16, 20, 24, 28, 32, 40, 48, 56, 64, 76, 90, 2, 2, 2, 2, 2, 0},
            {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54, 0},
            {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 18, 22, 26, 32, 38, 46, 54, 62, 70, 76, 36, 0},
            {6, 6, 6, 6, 6, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32, 38, 46, 52, 60, 68, 58, 54, 0},
            {4, 4, 4, 4, 4, 4, 6, 6, 8, 8, 10, 12, 16, 20, 24, 28, 34, 42, 50, 54, 76, 158, 0},
            {4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 10, 12, 16, 18, 22, 28, 34, 40, 46, 54, 54, 192, 0},
            {4, 4, 4, 4, 4, 4, 6, 6, 8, 10, 12, 16, 20, 24, 30, 38, 46, 56, 68, 84, 102, 26, 0}};
    private static final int[][] SHORT = {
            {4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0},
            {8, 8, 8, 8, 8, 8, 8, 8, 8, 12, 12, 12, 16, 16, 16, 20, 20, 20, 24, 24, 24, 28, 28, 28, 36, 36, 36, 2, 2, 2, 2, 2, 2, 2, 2, 2, 26, 26, 26, 0},
            {4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 14, 14, 14, 18, 18, 18, 26, 26, 26, 32, 32, 32, 42, 42, 42, 18, 18, 18, 0},
            {4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 32, 32, 32, 44, 44, 44, 12, 12, 12, 0},
            {4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0},
            {4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 22, 22, 22, 30, 30, 30, 56, 56, 56, 0},
            {4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 6, 6, 6, 10, 10, 10, 12, 12, 12, 14, 14, 14, 16, 16, 16, 20, 20, 20, 26, 26, 26, 66, 66, 66, 0},
            {4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 12, 12, 12, 16, 16, 16, 20, 20, 20, 26, 26, 26, 34, 34, 34, 42, 42, 42, 12, 12, 12, 0}};
    private static final int[][] MIXED = {
            {6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0},
            {12, 12, 12, 12, 12, 12, 12, 12, 12, 16, 16, 16, 20, 20, 20, 24, 24, 24, 28, 28, 28, 36, 36, 36, 2, 2, 2, 2, 2, 2, 2, 2, 2, 26, 26, 26, 0},
            {6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 14, 14, 14, 18, 18, 18, 26, 26, 26, 32, 32, 32, 42, 42, 42, 18, 18, 18, 0},
            {6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 32, 32, 32, 44, 44, 44, 12, 12, 12, 0},
            {6, 6, 6, 6, 6, 6, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 24, 24, 24, 30, 30, 30, 40, 40, 40, 18, 18, 18, 0},
            {4, 4, 4, 4, 4, 4, 6, 6, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 10, 12, 12, 12, 14, 14, 14, 18, 18, 18, 22, 22, 22, 30, 30, 30, 56, 56, 56, 0},
            {4, 4, 4, 4, 4, 4, 6, 6, 4, 4, 4, 6, 6, 6, 6, 6, 6, 10, 10, 10, 12, 12, 12, 14, 14, 14, 16, 16, 16, 20, 20, 20, 26, 26, 26, 66, 66, 66, 0},
            {4, 4, 4, 4, 4, 4, 6, 6, 4, 4, 4, 6, 6, 6, 8, 8, 8, 12, 12, 12, 16, 16, 16, 20, 20, 20, 26, 26, 26, 34, 34, 34, 42, 42, 42, 12, 12, 12, 0}};
    private static final int[][] PARTITIONS = {
            {6, 5, 5, 5, 6, 5, 5, 5, 6, 5, 7, 3, 11, 10, 0, 0, 7, 7, 7, 0, 6, 6, 6, 3, 8, 8, 5, 0},
            {8, 9, 6, 12, 6, 9, 9, 9, 6, 9, 12, 6, 15, 18, 0, 0, 6, 15, 12, 0, 6, 12, 9, 6, 6, 18, 9, 0},
            {9, 9, 6, 12, 9, 9, 9, 9, 9, 9, 12, 6, 18, 18, 0, 0, 12, 12, 12, 0, 12, 9, 9, 6, 15, 12, 9, 0}};
    private static final int[] SIZES = {
            0, 1, 2, 3, 12, 5, 6, 7, 9, 10, 11, 13, 14, 15, 18, 19};
    private static final int[] MOD = {
            5, 5, 4, 4, 5, 5, 4, 1, 4, 3, 1, 1, 5, 6, 6, 1, 4, 4, 4, 1, 4, 3, 1, 1};
    private static final int[] PREAMP = {
            1, 1, 1, 1, 2, 2, 3, 3, 3, 2};
    private static final float[] FRACTION = {
            9.31322575e-10f, 7.83145814e-10f, 6.58544508e-10f, 5.53767716e-10f};
    private static final float[] POW43 = {
            0, -1, -2.519842f, -4.326749f, -6.349604f, -8.549880f, -10.902724f, -13.390518f, -16.000000f, -18.720754f, -21.544347f, -24.463781f,
            -27.473142f, -30.567351f, -33.741992f, -36.993181f, 0, 1, 2.519842f, 4.326749f, 6.349604f, 8.549880f, 10.902724f, 13.390518f, 16.000000f,
            18.720754f, 21.544347f, 24.463781f, 27.473142f, 30.567351f, 33.741992f, 36.993181f, 40.317474f, 43.711787f, 47.173345f, 50.699631f,
            54.288352f, 57.937408f, 61.644865f, 65.408941f, 69.227979f, 73.100443f, 77.024898f, 81.000000f, 85.024491f, 89.097188f, 93.216975f,
            97.382800f, 101.593667f, 105.848633f, 110.146801f, 114.487321f, 118.869381f, 123.292209f, 127.755065f, 132.257246f, 136.798076f,
            141.376907f, 145.993119f, 150.646117f, 155.335327f, 160.060199f, 164.820202f, 169.614826f, 174.443577f, 179.305980f, 184.201575f,
            189.129918f, 194.090580f, 199.083145f, 204.107210f, 209.162385f, 214.248292f, 219.364564f, 224.510845f, 229.686789f, 234.892058f,
            240.126328f, 245.389280f, 250.680604f, 256.000000f, 261.347174f, 266.721841f, 272.123723f, 277.552547f, 283.008049f, 288.489971f,
            293.998060f, 299.532071f, 305.091761f, 310.676898f, 316.287249f, 321.922592f, 327.582707f, 333.267377f, 338.976394f, 344.709550f,
            350.466646f, 356.247482f, 362.051866f, 367.879608f, 373.730522f, 379.604427f, 385.501143f, 391.420496f, 397.362314f, 403.326427f,
            409.312672f, 415.320884f, 421.350905f, 427.402579f, 433.475750f, 439.570269f, 445.685987f, 451.822757f, 457.980436f, 464.158883f,
            470.357960f, 476.577530f, 482.817459f, 489.077615f, 495.357868f, 501.658090f, 507.978156f, 514.317941f, 520.677324f, 527.056184f,
            533.454404f, 539.871867f, 546.308458f, 552.764065f, 559.238575f, 565.731879f, 572.243870f, 578.774440f, 585.323483f, 591.890898f,
            598.476581f, 605.080431f, 611.702349f, 618.342238f, 625.000000f, 631.675540f, 638.368763f, 645.079578f};
    private static final short[] TREES = {
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 785, 785, 785, 785, 784, 784, 784, 784,
            513, 513, 513, 513, 513, 513, 513, 513, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, -255, 1313, 1298,
            1282, 785, 785, 785, 785, 784, 784, 784, 784, 769, 769, 769, 769, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256,
            256, 256, 290, 288, -255, 1313, 1298, 1282, 769, 769, 769, 769, 529, 529, 529, 529, 529, 529, 529, 529, 528, 528, 528, 528, 528, 528, 528,
            528, 512, 512, 512, 512, 512, 512, 512, 512, 290, 288, -253, -318, -351, -367, 785, 785, 785, 785, 784, 784, 784, 784, 769, 769, 769, 769,
            256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 819, 818, 547, 547, 275, 275, 275, 275, 561, 560, 515,
            546, 289, 274, 288, 258, -254, -287, 1329, 1299, 1314, 1312, 1057, 1057, 1042, 1042, 1026, 1026, 784, 784, 784, 784, 529, 529, 529, 529,
            529, 529, 529, 529, 769, 769, 769, 769, 768, 768, 768, 768, 563, 560, 306, 306, 291, 259, -252, -413, -477, -542, 1298, -575, 1041, 1041,
            784, 784, 784, 784, 769, 769, 769, 769, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, -383, -399, 1107,
            1092, 1106, 1061, 849, 849, 789, 789, 1104, 1091, 773, 773, 1076, 1075, 341, 340, 325, 309, 834, 804, 577, 577, 532, 532, 516, 516, 832,
            818, 803, 816, 561, 561, 531, 531, 515, 546, 289, 289, 288, 258, -252, -429, -493, -559, 1057, 1057, 1042, 1042, 529, 529, 529, 529, 529,
            529, 529, 529, 784, 784, 784, 784, 769, 769, 769, 769, 512, 512, 512, 512, 512, 512, 512, 512, -382, 1077, -415, 1106, 1061, 1104, 849,
            849, 789, 789, 1091, 1076, 1029, 1075, 834, 834, 597, 581, 340, 340, 339, 324, 804, 833, 532, 532, 832, 772, 818, 803, 817, 787, 816, 771,
            290, 290, 290, 290, 288, 258, -253, -349, -414, -447, -463, 1329, 1299, -479, 1314, 1312, 1057, 1057, 1042, 1042, 1026, 1026, 785, 785,
            785, 785, 784, 784, 784, 784, 769, 769, 769, 769, 768, 768, 768, 768, -319, 851, 821, -335, 836, 850, 805, 849, 341, 340, 325, 336, 533,
            533, 579, 579, 564, 564, 773, 832, 578, 548, 563, 516, 321, 276, 306, 291, 304, 259, -251, -572, -733, -830, -863, -879, 1041, 1041, 784,
            784, 784, 784, 769, 769, 769, 769, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, -511, -527, -543, 1396,
            1351, 1381, 1366, 1395, 1335, 1380, -559, 1334, 1138, 1138, 1063, 1063, 1350, 1392, 1031, 1031, 1062, 1062, 1364, 1363, 1120, 1120, 1333,
            1348, 881, 881, 881, 881, 375, 374, 359, 373, 343, 358, 341, 325, 791, 791, 1123, 1122, -703, 1105, 1045, -719, 865, 865, 790, 790, 774,
            774, 1104, 1029, 338, 293, 323, 308, -799, -815, 833, 788, 772, 818, 803, 816, 322, 292, 307, 320, 561, 531, 515, 546, 289, 274, 288, 258,
            -251, -525, -605, -685, -765, -831, -846, 1298, 1057, 1057, 1312, 1282, 785, 785, 785, 785, 784, 784, 784, 784, 769, 769, 769, 769, 512,
            512, 512, 512, 512, 512, 512, 512, 1399, 1398, 1383, 1367, 1382, 1396, 1351, -511, 1381, 1366, 1139, 1139, 1079, 1079, 1124, 1124, 1364,
            1349, 1363, 1333, 882, 882, 882, 882, 807, 807, 807, 807, 1094, 1094, 1136, 1136, 373, 341, 535, 535, 881, 775, 867, 822, 774, -591, 324,
            338, -671, 849, 550, 550, 866, 864, 609, 609, 293, 336, 534, 534, 789, 835, 773, -751, 834, 804, 308, 307, 833, 788, 832, 772, 562, 562,
            547, 547, 305, 275, 560, 515, 290, 290, -252, -397, -477, -557, -622, -653, -719, -735, -750, 1329, 1299, 1314, 1057, 1057, 1042, 1042,
            1312, 1282, 1024, 1024, 785, 785, 785, 785, 784, 784, 784, 784, 769, 769, 769, 769, -383, 1127, 1141, 1111, 1126, 1140, 1095, 1110, 869,
            869, 883, 883, 1079, 1109, 882, 882, 375, 374, 807, 868, 838, 881, 791, -463, 867, 822, 368, 263, 852, 837, 836, -543, 610, 610, 550, 550,
            352, 336, 534, 534, 865, 774, 851, 821, 850, 805, 593, 533, 579, 564, 773, 832, 578, 578, 548, 548, 577, 577, 307, 276, 306, 291, 516,
            560, 259, 259, -250, -2107, -2507, -2764, -2909, -2974, -3007, -3023, 1041, 1041, 1040, 1040, 769, 769, 769, 769, 256, 256, 256, 256, 256,
            256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, -767, -1052, -1213, -1277, -1358, -1405, -1469, -1535, -1550, -1582, -1614, -1647,
            -1662, -1694, -1726, -1759, -1774, -1807, -1822, -1854, -1886, 1565, -1919, -1935, -1951, -1967, 1731, 1730, 1580, 1717, -1983, 1729,
            1564, -1999, 1548, -2015, -2031, 1715, 1595, -2047, 1714, -2063, 1610, -2079, 1609, -2095, 1323, 1323, 1457, 1457, 1307, 1307, 1712, 1547,
            1641, 1700, 1699, 1594, 1685, 1625, 1442, 1442, 1322, 1322, -780, -973, -910, 1279, 1278, 1277, 1262, 1276, 1261, 1275, 1215, 1260, 1229,
            -959, 974, 974, 989, 989, -943, 735, 478, 478, 495, 463, 506, 414, -1039, 1003, 958, 1017, 927, 942, 987, 957, 431, 476, 1272, 1167, 1228,
            -1183, 1256, -1199, 895, 895, 941, 941, 1242, 1227, 1212, 1135, 1014, 1014, 490, 489, 503, 487, 910, 1013, 985, 925, 863, 894, 970, 955,
            1012, 847, -1343, 831, 755, 755, 984, 909, 428, 366, 754, 559, -1391, 752, 486, 457, 924, 997, 698, 698, 983, 893, 740, 740, 908, 877,
            739, 739, 667, 667, 953, 938, 497, 287, 271, 271, 683, 606, 590, 712, 726, 574, 302, 302, 738, 736, 481, 286, 526, 725, 605, 711, 636,
            724, 696, 651, 589, 681, 666, 710, 364, 467, 573, 695, 466, 466, 301, 465, 379, 379, 709, 604, 665, 679, 316, 316, 634, 633, 436, 436,
            464, 269, 424, 394, 452, 332, 438, 363, 347, 408, 393, 448, 331, 422, 362, 407, 392, 421, 346, 406, 391, 376, 375, 359, 1441, 1306, -2367,
            1290, -2383, 1337, -2399, -2415, 1426, 1321, -2431, 1411, 1336, -2447, -2463, -2479, 1169, 1169, 1049, 1049, 1424, 1289, 1412, 1352, 1319,
            -2495, 1154, 1154, 1064, 1064, 1153, 1153, 416, 390, 360, 404, 403, 389, 344, 374, 373, 343, 358, 372, 327, 357, 342, 311, 356, 326, 1395,
            1394, 1137, 1137, 1047, 1047, 1365, 1392, 1287, 1379, 1334, 1364, 1349, 1378, 1318, 1363, 792, 792, 792, 792, 1152, 1152, 1032, 1032,
            1121, 1121, 1046, 1046, 1120, 1120, 1030, 1030, -2895, 1106, 1061, 1104, 849, 849, 789, 789, 1091, 1076, 1029, 1090, 1060, 1075, 833, 833,
            309, 324, 532, 532, 832, 772, 818, 803, 561, 561, 531, 560, 515, 546, 289, 274, 288, 258, -250, -1179, -1579, -1836, -1996, -2124, -2253,
            -2333, -2413, -2477, -2542, -2574, -2607, -2622, -2655, 1314, 1313, 1298, 1312, 1282, 785, 785, 785, 785, 1040, 1040, 1025, 1025, 768,
            768, 768, 768, -766, -798, -830, -862, -895, -911, -927, -943, -959, -975, -991, -1007, -1023, -1039, -1055, -1070, 1724, 1647, -1103,
            -1119, 1631, 1767, 1662, 1738, 1708, 1723, -1135, 1780, 1615, 1779, 1599, 1677, 1646, 1778, 1583, -1151, 1777, 1567, 1737, 1692, 1765,
            1722, 1707, 1630, 1751, 1661, 1764, 1614, 1736, 1676, 1763, 1750, 1645, 1598, 1721, 1691, 1762, 1706, 1582, 1761, 1566, -1167, 1749, 1629,
            767, 766, 751, 765, 494, 494, 735, 764, 719, 749, 734, 763, 447, 447, 748, 718, 477, 506, 431, 491, 446, 476, 461, 505, 415, 430, 475,
            445, 504, 399, 460, 489, 414, 503, 383, 474, 429, 459, 502, 502, 746, 752, 488, 398, 501, 473, 413, 472, 486, 271, 480, 270, -1439, -1455,
            1357, -1471, -1487, -1503, 1341, 1325, -1519, 1489, 1463, 1403, 1309, -1535, 1372, 1448, 1418, 1476, 1356, 1462, 1387, -1551, 1475, 1340,
            1447, 1402, 1386, -1567, 1068, 1068, 1474, 1461, 455, 380, 468, 440, 395, 425, 410, 454, 364, 467, 466, 464, 453, 269, 409, 448, 268, 432,
            1371, 1473, 1432, 1417, 1308, 1460, 1355, 1446, 1459, 1431, 1083, 1083, 1401, 1416, 1458, 1445, 1067, 1067, 1370, 1457, 1051, 1051, 1291,
            1430, 1385, 1444, 1354, 1415, 1400, 1443, 1082, 1082, 1173, 1113, 1186, 1066, 1185, 1050, -1967, 1158, 1128, 1172, 1097, 1171, 1081,
            -1983, 1157, 1112, 416, 266, 375, 400, 1170, 1142, 1127, 1065, 793, 793, 1169, 1033, 1156, 1096, 1141, 1111, 1155, 1080, 1126, 1140, 898,
            898, 808, 808, 897, 897, 792, 792, 1095, 1152, 1032, 1125, 1110, 1139, 1079, 1124, 882, 807, 838, 881, 853, 791, -2319, 867, 368, 263,
            822, 852, 837, 866, 806, 865, -2399, 851, 352, 262, 534, 534, 821, 836, 594, 594, 549, 549, 593, 593, 533, 533, 848, 773, 579, 579, 564,
            578, 548, 563, 276, 276, 577, 576, 306, 291, 516, 560, 305, 305, 275, 259, -251, -892, -2058, -2620, -2828, -2957, -3023, -3039, 1041,
            1041, 1040, 1040, 769, 769, 769, 769, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, 256, -511, -527, -543,
            -559, 1530, -575, -591, 1528, 1527, 1407, 1526, 1391, 1023, 1023, 1023, 1023, 1525, 1375, 1268, 1268, 1103, 1103, 1087, 1087, 1039, 1039,
            1523, -604, 815, 815, 815, 815, 510, 495, 509, 479, 508, 463, 507, 447, 431, 505, 415, 399, -734, -782, 1262, -815, 1259, 1244, -831,
            1258, 1228, -847, -863, 1196, -879, 1253, 987, 987, 748, -767, 493, 493, 462, 477, 414, 414, 686, 669, 478, 446, 461, 445, 474, 429, 487,
            458, 412, 471, 1266, 1264, 1009, 1009, 799, 799, -1019, -1276, -1452, -1581, -1677, -1757, -1821, -1886, -1933, -1997, 1257, 1257, 1483,
            1468, 1512, 1422, 1497, 1406, 1467, 1496, 1421, 1510, 1134, 1134, 1225, 1225, 1466, 1451, 1374, 1405, 1252, 1252, 1358, 1480, 1164, 1164,
            1251, 1251, 1238, 1238, 1389, 1465, -1407, 1054, 1101, -1423, 1207, -1439, 830, 830, 1248, 1038, 1237, 1117, 1223, 1148, 1236, 1208, 411,
            426, 395, 410, 379, 269, 1193, 1222, 1132, 1235, 1221, 1116, 976, 976, 1192, 1162, 1177, 1220, 1131, 1191, 963, 963, -1647, 961, 780,
            -1663, 558, 558, 994, 993, 437, 408, 393, 407, 829, 978, 813, 797, 947, -1743, 721, 721, 377, 392, 844, 950, 828, 890, 706, 706, 812, 859,
            796, 960, 948, 843, 934, 874, 571, 571, -1919, 690, 555, 689, 421, 346, 539, 539, 944, 779, 918, 873, 932, 842, 903, 888, 570, 570, 931,
            917, 674, 674, -2575, 1562, -2591, 1609, -2607, 1654, 1322, 1322, 1441, 1441, 1696, 1546, 1683, 1593, 1669, 1624, 1426, 1426, 1321, 1321,
            1639, 1680, 1425, 1425, 1305, 1305, 1545, 1668, 1608, 1623, 1667, 1592, 1638, 1666, 1320, 1320, 1652, 1607, 1409, 1409, 1304, 1304, 1288,
            1288, 1664, 1637, 1395, 1395, 1335, 1335, 1622, 1636, 1394, 1394, 1319, 1319, 1606, 1621, 1392, 1392, 1137, 1137, 1137, 1137, 345, 390,
            360, 375, 404, 373, 1047, -2751, -2767, -2783, 1062, 1121, 1046, -2799, 1077, -2815, 1106, 1061, 789, 789, 1105, 1104, 263, 355, 310, 340,
            325, 354, 352, 262, 339, 324, 1091, 1076, 1029, 1090, 1060, 1075, 833, 833, 788, 788, 1088, 1028, 818, 818, 803, 803, 561, 561, 531, 531,
            816, 771, 546, 546, 289, 274, 288, 258, -253, -317, -381, -446, -478, -509, 1279, 1279, -811, -1179, -1451, -1756, -1900, -2028, -2189,
            -2253, -2333, -2414, -2445, -2511, -2526, 1313, 1298, -2559, 1041, 1041, 1040, 1040, 1025, 1025, 1024, 1024, 1022, 1007, 1021, 991, 1020,
            975, 1019, 959, 687, 687, 1018, 1017, 671, 671, 655, 655, 1016, 1015, 639, 639, 758, 758, 623, 623, 757, 607, 756, 591, 755, 575, 754,
            559, 543, 543, 1009, 783, -575, -621, -685, -749, 496, -590, 750, 749, 734, 748, 974, 989, 1003, 958, 988, 973, 1002, 942, 987, 957, 972,
            1001, 926, 986, 941, 971, 956, 1000, 910, 985, 925, 999, 894, 970, -1071, -1087, -1102, 1390, -1135, 1436, 1509, 1451, 1374, -1151, 1405,
            1358, 1480, 1420, -1167, 1507, 1494, 1389, 1342, 1465, 1435, 1450, 1326, 1505, 1310, 1493, 1373, 1479, 1404, 1492, 1464, 1419, 428, 443,
            472, 397, 736, 526, 464, 464, 486, 457, 442, 471, 484, 482, 1357, 1449, 1434, 1478, 1388, 1491, 1341, 1490, 1325, 1489, 1463, 1403, 1309,
            1477, 1372, 1448, 1418, 1433, 1476, 1356, 1462, 1387, -1439, 1475, 1340, 1447, 1402, 1474, 1324, 1461, 1371, 1473, 269, 448, 1432, 1417,
            1308, 1460, -1711, 1459, -1727, 1441, 1099, 1099, 1446, 1386, 1431, 1401, -1743, 1289, 1083, 1083, 1160, 1160, 1458, 1445, 1067, 1067,
            1370, 1457, 1307, 1430, 1129, 1129, 1098, 1098, 268, 432, 267, 416, 266, 400, -1887, 1144, 1187, 1082, 1173, 1113, 1186, 1066, 1050, 1158,
            1128, 1143, 1172, 1097, 1171, 1081, 420, 391, 1157, 1112, 1170, 1142, 1127, 1065, 1169, 1049, 1156, 1096, 1141, 1111, 1155, 1080, 1126,
            1154, 1064, 1153, 1140, 1095, 1048, -2159, 1125, 1110, 1137, -2175, 823, 823, 1139, 1138, 807, 807, 384, 264, 368, 263, 868, 838, 853,
            791, 867, 822, 852, 837, 866, 806, 865, 790, -2319, 851, 821, 836, 352, 262, 850, 805, 849, -2399, 533, 533, 835, 820, 336, 261, 578, 548,
            563, 577, 532, 532, 832, 772, 562, 562, 547, 547, 305, 275, 560, 515, 290, 290, 288, 258};
    private static final int[] TREE32 = {
            130, 162, 193, 209, 44, 28, 76, 140, 9, 9, 9, 9, 9, 9, 9, 9, 190, 254, 222, 238, 126, 94, 157, 157, 109, 61, 173, 205};
    private static final int[] TREE33 = {
            252, 236, 220, 204, 188, 172, 156, 140, 124, 108, 92, 76, 60, 44, 28, 12};
    private static final int[] TREE = {
            0, 32, 64, 98, 0, 132, 180, 218, 292, 364, 426, 538, 648, 746, 0, 1126, 1460, 1460, 1460, 1460, 1460, 1460, 1460, 1460, 1842, 1842, 1842,
            1842, 1842, 1842, 1842, 1842};
    private static final int[] EXTRA = {
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 6, 8, 10, 13, 4, 5, 6, 7, 8, 9, 11, 13};
    private static final float[] PAN = {
            0, 1, 0.21132487f, 0.78867513f, 0.36602540f, 0.63397460f, 0.5f, 0.5f, 0.63397460f, 0.36602540f, 0.78867513f, 0.21132487f, 1, 0};
    private static final float[][] ALIAS = {
            {0.85749293f, 0.88174200f, 0.94962865f, 0.98331459f, 0.99551782f, 0.99916056f, 0.99989920f, 0.99999316f},
            {0.51449576f, 0.47173197f, 0.31337745f, 0.18191320f, 0.09457419f, 0.04096558f, 0.01419856f, 0.00369997f}};
    private static final float[] TWIST9 = {
            0.73727734f, 0.79335334f, 0.84339145f, 0.88701083f, 0.92387953f, 0.95371695f, 0.97629601f, 0.99144486f, 0.99904822f, 0.67559021f,
            0.60876143f, 0.53729961f, 0.46174861f, 0.38268343f, 0.30070580f, 0.21643961f, 0.13052619f, 0.04361938f};
    private static final float[] TWIST3 = {
            0.79335334f, 0.92387953f, 0.99144486f, 0.60876143f, 0.38268343f, 0.13052619f};
    private static final float[][] WINDOW = {
            {0.99904822f, 0.99144486f, 0.97629601f, 0.95371695f, 0.92387953f, 0.88701083f, 0.84339145f, 0.79335334f, 0.73727734f, 0.04361938f, 0.13052619f, 0.21643961f, 0.30070580f, 0.38268343f, 0.46174861f, 0.53729961f, 0.60876143f, 0.67559021f},
            {1, 1, 1, 1, 1, 1, 0.99144486f, 0.92387953f, 0.79335334f, 0, 0, 0, 0, 0, 0, 0.13052619f, 0.38268343f, 0.60876143f}};
    private static final float[] SEC = {
            10.19000816f, 0.50060302f, 0.50241929f, 3.40760851f, 0.50547093f, 0.52249861f, 2.05778098f, 0.51544732f, 0.56694406f, 1.48416460f,
            0.53104258f, 0.64682180f, 1.16943991f, 0.55310392f, 0.78815460f, 0.97256821f, 0.58293498f, 1.06067765f, 0.83934963f, 0.62250412f,
            1.72244716f, 0.74453628f, 0.67480832f, 5.10114861f};
    private static final float[] WIN = {
            -1, 26, -31, 208, 218, 401, -519, 2063, 2000, 4788, -5517, 7134, 5959, 35640, -39336, 74992, -1, 24, -35, 202, 222, 347, -581, 2080, 1952,
            4425, -5879, 7640, 5288, 33791, -41176, 74856, -1, 21, -38, 196, 225, 294, -645, 2087, 1893, 4063, -6237, 8092, 4561, 31947, -43006,
            74630, -1, 19, -41, 190, 227, 244, -711, 2085, 1822, 3705, -6589, 8492, 3776, 30112, -44821, 74313, -1, 17, -45, 183, 228, 197, -779,
            2075, 1739, 3351, -6935, 8840, 2935, 28289, -46617, 73908, -1, 16, -49, 176, 228, 153, -848, 2057, 1644, 3004, -7271, 9139, 2037, 26482,
            -48390, 73415, -2, 14, -53, 169, 227, 111, -919, 2032, 1535, 2663, -7597, 9389, 1082, 24694, -50137, 72835, -2, 13, -58, 161, 224, 72,
            -991, 2001, 1414, 2330, -7910, 9592, 70, 22929, -51853, 72169, -2, 11, -63, 154, 221, 36, -1064, 1962, 1280, 2006, -8209, 9750, -998,
            21189, -53534, 71420, -2, 10, -68, 147, 215, 2, -1137, 1919, 1131, 1692, -8491, 9863, -2122, 19478, -55178, 70590, -3, 9, -73, 139, 208,
            -29, -1210, 1870, 970, 1388, -8755, 9935, -3300, 17799, -56778, 69679, -3, 8, -79, 132, 200, -57, -1283, 1817, 794, 1095, -8998, 9966,
            -4533, 16155, -58333, 68692, -4, 7, -85, 125, 189, -83, -1356, 1759, 605, 814, -9219, 9959, -5818, 14548, -59838, 67629, -4, 7, -91, 117,
            177, -106, -1428, 1698, 402, 545, -9416, 9916, -7154, 12980, -61289, 66494, -5, 6, -97, 111, 163, -127, -1498, 1634, 185, 288, -9585,
            9838, -8540, 11455, -62684, 65290};
}
