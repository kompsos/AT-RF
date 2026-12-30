package kompsos.atrf.client;

import java.io.IOException;

/** Reads FLAC sound files, from the published description of the format (RFC 9639). */
final class Flac {
    /** Gets one block of sound at a time. */
    interface Out {
        void block(int[][] channels, int count, int rate, int bits);
    }

    private final byte[] data;
    private int at, left;
    private long bits;

    private Flac(byte[] data) {
        this.data = data;
    }

    static void read(byte[] data, Out out) throws IOException {
        try {
            new Flac(data).all(out);
        } catch (IndexOutOfBoundsException | NegativeArraySizeException e) {
            throw new IOException("Damaged FLAC file", e);
        }
    }

    private long take(int count) {
        while (left < count) {
            bits = bits << 8 | data[at++] & 0xFF;
            left += 8;
        }
        left -= count;
        return bits >>> left & (1L << count) - 1;
    }

    private int number(int count) {
        return (int) take(count);
    }

    private int signed(int count) {
        return count == 0 ? 0 : (int) (take(count) << 64 - count >> 64 - count);
    }

    private int zeros() {
        int n = 0;
        while (take(1) == 0) n++;
        return n;
    }

    private void all(Out out) throws IOException {
        if (data.length > 10 && data[0] == 'I' && data[1] == 'D' && data[2] == '3') at = 10 + (data[6] << 21 | data[7] << 14 | data[8] << 7 | data[9]);
        if (take(32) != 0x664C6143) throw new IOException("Not a FLAC file");
        int rate = 0, bits = 0;
        for (boolean last = false; !last; ) {
            last = take(1) == 1;
            final int kind = number(7), size = number(24), next = at + size;
            if (kind == 0) {
                at += 10;
                rate = number(20);
                number(3);
                bits = number(5) + 1;
            }
            left = 0;
            at = next;
        }
        if (rate == 0) throw new IOException("Damaged FLAC file");
        while (at + 10 < data.length && (data[at] & 0xFF) == 0xFF && (data[at + 1] & 0xFE) == 0xF8) frame(out, rate, bits);
    }

    private void frame(Out out, int rate, int bits) throws IOException {
        take(16);
        final int sizeCode = number(4), rateCode = number(4), layout = number(4), depth = number(3);
        take(1);
        for (int first = number(8), more = Integer.numberOfLeadingZeros(~first << 24); more > 1; more--) take(8); // The number of the frame.
        final int count = switch (sizeCode) {
            case 0 -> throw new IOException("Damaged FLAC file");
            case 1 -> 192;
            case 6 -> number(8) + 1;
            case 7 -> number(16) + 1;
            default -> sizeCode < 6 ? 576 << sizeCode - 2 : 256 << sizeCode - 8;
        };
        if (rateCode == 12) take(8);
        else if (rateCode > 12) take(16);
        take(8);
        final int own = new int[]{bits, 8, 12, bits, 16, 20, 24, 32}[depth], channels = layout < 8 ? layout + 1 : 2;
        if (layout > 10 || own > 24) throw new IOException("This kind of FLAC file can't be read");
        final int[][] sound = new int[channels][count];
        for (int c = 0; c < channels; c++) subframe(sound[c], own + (layout == 8 && c == 1 || layout == 9 && c == 0 || layout == 10 && c == 1 ? 1 : 0));
        for (int i = 0; layout >= 8 && i < count; i++) {
            final int a = sound[0][i], b = sound[1][i];
            if (layout == 8) sound[1][i] = a - b;
            else if (layout == 9) sound[0][i] = a + b;
            else {
                final int mid = a << 1 | b & 1;
                sound[0][i] = mid + b >> 1;
                sound[1][i] = mid - b >> 1;
            }
        }
        left = 0;
        at += 2;
        out.block(sound, count, rate, own);
    }

    private void subframe(int[] s, int bits) throws IOException {
        take(1);
        final int kind = number(6), wasted = take(1) == 1 ? zeros() + 1 : 0;
        bits -= wasted;
        if (kind == 0) java.util.Arrays.fill(s, signed(bits));
        else if (kind == 1) for (int i = 0; i < s.length; i++) s[i] = signed(bits);
        else if (kind >= 8 && kind <= 12) {
            final int order = kind - 8;
            for (int i = 0; i < order; i++) s[i] = signed(bits);
            rest(s, order);
            final int[][] factors = {{}, {1}, {2, -1}, {3, -3, 1}, {4, -6, 4, -1}};
            predict(s, factors[order], 0);
        } else if (kind >= 32) {
            final int order = kind - 31;
            for (int i = 0; i < order; i++) s[i] = signed(bits);
            final int precision = number(4) + 1, shift = signed(5);
            if (shift < 0) throw new IOException("Damaged FLAC file");
            final int[] factors = new int[order];
            for (int i = 0; i < order; i++) factors[i] = signed(precision);
            rest(s, order);
            predict(s, factors, shift);
        } else throw new IOException("Damaged FLAC file");
        if (wasted > 0) for (int i = 0; i < s.length; i++) s[i] <<= wasted;
    }

    private static void predict(int[] s, int[] factors, int shift) {
        for (int i = factors.length; i < s.length; i++) {
            long sum = 0;
            for (int k = 0; k < factors.length; k++) sum += (long) factors[k] * s[i - 1 - k];
            s[i] += (int) (sum >> shift);
        }
    }

    /** What the prediction missed, in Rice codes. */
    private void rest(int[] s, int order) throws IOException {
        final int method = number(2), parts = 1 << number(4), wide = method == 0 ? 4 : 5;
        if (method > 1) throw new IOException("Damaged FLAC file");
        for (int part = 0, i = order; part < parts; part++) {
            final int rice = number(wide), end = s.length / parts * (part + 1);
            if (rice == (1 << wide) - 1) {
                final int raw = number(5);
                while (i < end) s[i++] = signed(raw);
            } else while (i < end) {
                final int v = zeros() << rice | number(rice);
                s[i++] = v >>> 1 ^ -(v & 1);
            }
        }
    }
}
