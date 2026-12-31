/*
 * towav: turns MP3, OGG and FLAC sound into a .wav file that play understands: one channel, and as many samples in a second as the sound card plays,
 * or fewer when the disk has little room or the sound has no more.
 * The hard work is done by minimp3 (lieff), stb_vorbis (Sean Barrett) and dr_flac (David Reid).
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <unistd.h>
#include <signal.h>
#define MINIMP3_NO_SIMD
#define MINIMP3_ONLY_MP3
#define MINIMP3_IMPLEMENTATION
#define get_bits mp3_get_bits /* stb_vorbis has one too */
#include "minimp3.h"
#undef get_bits
#define DR_FLAC_IMPLEMENTATION
#define DR_FLAC_NO_SIMD
#define DR_FLAC_NO_OGG
#include "dr_flac.h"
#define STB_VORBIS_NO_PUSHDATA_API
#include "stb_vorbis.c"

static unsigned made_rate; /* samples in a second of the new file */
static FILE *out;
static const char *name;
static unsigned tick, made;
static int sum, parts, last_shown = -1;

static void stop(int number) { if (name) unlink(name); _exit(1); }
static void fail(const char *why) { fprintf(stderr, "towav: %s\n", why); stop(0); }
static void number(unsigned value, int bytes) { while (bytes--) { fputc(value & 255, out); value >>= 8; } }

/* The best rate for a sound with so many samples. */
static void choose(double samples, unsigned rate) {
	unsigned long disk[32]; /* of these numbers, 1 is the size of a block and 4 is how many are free */
	double room = 0;
	char word[20];
	FILE *f;
	if (made_rate || !rate) return;
	f = fopen("/mnt/atrf/sound/rate", "r");
	if (f) { if (fgets(word, sizeof word, f)) made_rate = atol(word); fclose(f); }
	if (made_rate < 11025) made_rate = 22050; /* no card: it is for the radio or another computer */
	while (made_rate > 11025 && made_rate > rate) made_rate /= 2;
	if (!statvfs(name, disk)) room = disk[1] * (double)disk[4] * 0.95;
	while (made_rate > 11025 && samples / rate * made_rate * 2 > room) made_rate /= 2;
}

/* The mean of everything that falls on one sample, or a line between two when the rates are close to each other. */
static void add(const short *pcm, int count, int channels, unsigned rate) {
	static int before;
	int i, c, all;
	if (channels < 1 || !rate) return;
	choose(0, rate);
	for (i = 0; i < count; i++) {
		for (all = c = 0; c < channels; c++) all += *pcm++;
		all /= channels;
		sum += all; parts++;
		for (tick += made_rate; tick >= rate; tick -= rate) {
			static int last;
			if (rate != made_rate && rate < made_rate * 2) last = all - (long)(all - before) * (tick - rate) / made_rate;
			else if (parts) last = sum / parts;
			sum = parts = 0;
			number(last, 2); made++;
		}
		before = all;
	}
	if (ferror(out)) fail("there is no room for the .wav file");
	if ((int)(made / made_rate) != last_shown) { last_shown = made / made_rate; printf("\r%d:%02d", last_shown / 60, last_shown % 60); fflush(stdout); }
}

static void mp3(FILE *f) {
	static mp3dec_t dec;
	static unsigned char buf[32768];
	static short pcm[MINIMP3_MAX_SAMPLES_PER_FRAME];
	mp3dec_frame_info_t info;
	int have = 0, n, end = 0;
	long length;
	fseek(f, 0, 2); length = ftell(f); fseek(f, 0, 0);
	if (fread(buf, 1, 10, f) == 10 && !memcmp(buf, "ID3", 3)) /* titles and pictures */
		fseek(f, 10 + ((buf[6] & 127) << 21 | (buf[7] & 127) << 14 | (buf[8] & 127) << 7 | buf[9] & 127), 0);
	else fseek(f, 0, 0);
	mp3dec_init(&dec);
	for (;;) {
		if (!end && have < 16384) {
			n = fread(buf + have, 1, sizeof buf - have, f);
			if (n <= 0) end = 1; else have += n;
		}
		n = mp3dec_decode_frame(&dec, buf, have, pcm, &info);
		if (info.frame_bytes <= 0) break;
		if (n && info.bitrate_kbps) choose(length * 8.0 / 1000 / info.bitrate_kbps * info.hz, info.hz);
		if (n) add(pcm, n, info.channels, info.hz);
		have -= info.frame_bytes;
		memmove(buf, buf + info.frame_bytes, have);
	}
}
static void flac(const char *path) {
	static short pcm[4096];
	drflac *f = drflac_open_file(path, 0);
	int n;
	if (!f) fail("this is not a FLAC file that I can read");
	if (f->channels > 8) fail("too many channels");
	choose(f->totalPCMFrameCount, f->sampleRate);
	while ((n = drflac_read_pcm_frames_s16(f, 4096 / f->channels, pcm)) > 0) add(pcm, n, f->channels, f->sampleRate);
}
static void ogg(const char *path) {
	static short pcm[4096];
	int bad, n;
	stb_vorbis_alloc room;
	stb_vorbis_info info;
	stb_vorbis *f;
	room.alloc_buffer_length_in_bytes = 1 << 20;
	room.alloc_buffer = malloc(1 << 20);
	if (!room.alloc_buffer) fail("there is not enough memory");
	f = stb_vorbis_open_filename(path, &bad, &room);
	if (!f) fail("this is not an OGG file that I can read");
	info = stb_vorbis_get_info(f);
	choose(stb_vorbis_stream_length_in_samples(f), info.sample_rate);
	while ((n = stb_vorbis_get_samples_short_interleaved(f, info.channels, pcm, 4096)) > 0) add(pcm, n, info.channels, info.sample_rate);
}

int main(int argc, char **argv) {
	unsigned char head[4];
	char path[600], *dot, *slash;
	FILE *f;
	if (argc < 2) { puts("towav FILE [NEW.wav]    turn an MP3, OGG or FLAC file into a .wav file, for play and radio play"); return 0; }
	f = fopen(argv[1], "rb");
	if (!f || fread(head, 1, 4, f) != 4) { fprintf(stderr, "towav: I can't read %s\n", argv[1]); return 1; }
	rewind(f);
	if (!memcmp(head, "RIFF", 4)) { fputs("towav: it is a .wav file already\n", stderr); return 1; }
	snprintf(path, 500, "%s", argc > 2 ? argv[2] : argv[1]);
	if (argc < 3) {
		slash = strrchr(path, '/'); dot = strrchr(path, '.');
		if (dot && dot > (slash ? slash : path)) *dot = 0;
		strcat(path, ".wav");
	}
	if (!access(path, 0)) { fprintf(stderr, "towav: %s is there already\n", path); return 1; }
	out = fopen(path, "wb");
	if (!out && argc < 3) { /* From a CD it goes to where you are. */
		slash = strrchr(path, '/');
		if (slash) memmove(path, slash + 1, strlen(slash));
		if (!access(path, 0)) { fprintf(stderr, "towav: %s is there already\n", path); return 1; }
		out = fopen(path, "wb");
	}
	if (!out) { fprintf(stderr, "towav: I can't write %s\n", path); return 1; }
	name = path;
	signal(2, stop); signal(15, stop);
	fwrite("RIFF\0\0\0\0WAVEfmt ", 1, 16, out);
	number(16, 4); number(1, 2); number(1, 2); number(0, 4); number(0, 4); number(2, 2); number(16, 2);
	fwrite("data\0\0\0\0", 1, 8, out);
	if (!memcmp(head, "fLaC", 4)) flac(argv[1]);
	else if (!memcmp(head, "OggS", 4)) ogg(argv[1]);
	else mp3(f);
	if (!made) fail("I found no sound in it");
	fseek(out, 4, 0); number(36 + made * 2, 4);
	fseek(out, 24, 0); number(made_rate, 4); number(made_rate * 2, 4);
	fseek(out, 40, 0); number(made * 2, 4);
	if (fclose(out)) fail("there is no room for the .wav file");
	printf("\r%s\n", path);
	return 0;
}
