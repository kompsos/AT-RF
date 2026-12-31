/*
 * play: plays a song or a recording.
 * A song is text. Every line is a voice: its number, its wave, how loud, and then notes.
 *   tempo 120
 *   0 bell 70   C4 E4 G4 C5:2 - G4:2
 * A note is a letter, # if it is sharp, and an octave. :2 makes it two beats long and :0.5 half a beat. - is a rest, | does nothing.
 * Lines with the same voice follow each other. A recording is a .wav file with 8 or 16 bits.
 */
#include <minestone.h>

#define MOST 2000
static int by_radio; /* the sound goes to the radio card and not to the speaker */
static const char *room_file = "/mnt/atrf/sound/free";
struct step { float at, until; int voice, key, loud; };
static struct step steps[MOST * 2];
static float ends[8];
static int count;

static int by_time(const void *a, const void *b) {
	const struct step *x = a, *y = b;
	return x->at < y->at ? -1 : x->at > y->at ? 1 : (x->key > 0) - (y->key > 0);
}
static int key_of(const char *s) {
	static const char LETTERS[] = "C D EF G A B";
	const char *p = strchr(LETTERS, *s);
	int key;
	if (!p || *s == ' ') return -1;
	key = p - LETTERS; s++;
	if (*s == '#') { key++; s++; }
	if (*s < '0' || *s > '8') return -1;
	return key + 12 * (*s - '0' + 1);
}

static int song(FILE *f, const char *name) {
	static char line[4096];
	float beat = 0.5, start;
	int number = 0, i;
	long begin;
	for (i = 0; i < 8; i++) wave(i, "square");
	while (fgets(line, sizeof line, f)) {
		char *w = strtok(line, " \t\r\n"), *kind, *loud;
		int voice;
		number++;
		if (!w || *w == '/') continue;
		if (!strcmp(w, "tempo")) { w = strtok(0, " \t\r\n"); if (w && atoi(w) > 0) beat = 60.0 / atoi(w); continue; }
		voice = atoi(w); kind = strtok(0, " \t\r\n"); loud = strtok(0, " \t\r\n");
		if (*w < '0' || *w > '7' || !kind || !loud) { fprintf(stderr, "play: line %d of %s starts with a voice, a wave and how loud\n", number, name); return 1; }
		wave(voice, kind);
		while ((w = strtok(0, " \t\r\n"))) {
			char *colon = strchr(w, ':');
			float beats = colon ? atof(colon + 1) : 1;
			int key;
			if (*w == '|') continue;
			key = *w == '-' ? 0 : key_of(w);
			if (key < 0) { fprintf(stderr, "play: line %d of %s has a note I don't know: %s\n", number, name, w); return 1; }
			start = ends[voice]; ends[voice] += beats * beat;
			if (!key || count + 2 > MOST * 2) continue;
			steps[count].at = start; steps[count].voice = voice; steps[count].key = key; steps[count++].loud = atoi(loud);
			steps[count].at = ends[voice] - 0.03; steps[count].voice = voice; steps[count++].key = 0;
		}
	}
	qsort(steps, count, sizeof *steps, by_time);
	begin = now();
	for (i = 0; i < count; i++) {
		long wait = begin + (long)(steps[i].at * 1000) - now();
		if (wait > 0) nap(wait);
		if (steps[i].key) note(steps[i].voice, steps[i].key, steps[i].loud); else note_off(steps[i].voice);
	}
	return 0;
}

static unsigned number(const unsigned char *p, int n) { unsigned v = 0; while (n--) v = v << 8 | p[n]; return v; }

static FILE *from;
static int channels = 1, bits = 8;
static long left; /* samples in the file that weren't read yet */

/* The next sample, with all channels in one. The file is read piece by piece, because it may be larger than the memory. */
static int sample(void) {
	static unsigned char part[8192];
	static int at, have;
	int all = 0, c;
	if (at == have) {
		int each = bits / 8 * channels;
		have = left > 0 ? fread(part, each, sizeof part / each, from) * each : 0;
		at = 0;
		if (!have) { left = 0; return 0; }
	}
	for (c = 0; c < channels; c++) {
		if (bits == 8) all += (part[at++] - 128) * 256;
		else { all += (short)(part[at] | part[at + 1] << 8); at += 2; }
	}
	left--;
	return channels == 1 ? all : all / channels;
}

static int ask(const char *what, int otherwise) {
	char path[60], word[20];
	FILE *f;
	snprintf(path, sizeof path, "/mnt/atrf/%s/%s", by_radio ? "radio" : "sound", what);
	f = fopen(path, "r");
	if (!f) return otherwise;
	*word = 0;
	fgets(word, sizeof word, f);
	fclose(f);
	return atoi(word);
}

static int recording(FILE *f, const char *name) {
	unsigned char head[24];
	static short out[8192];
	int rate = 11025, card = ask("rate", 0), n, fd;
	unsigned size = 0;
	long at = 0;
	int a, b;
	fseek(f, 12, 0);
	while (fread(head, 1, 8, f) == 8) {
		size = number(head + 4, 4);
		if (!memcmp(head, "data", 4)) break;
		if (!memcmp(head, "fmt ", 4)) {
			if (size < 16 || fread(head, 1, 16, f) != 16) break;
			channels = number(head + 2, 2); rate = number(head + 4, 4); bits = number(head + 14, 2); size -= 16;
			if (number(head, 2) != 1 || bits != 8 && bits != 16 || channels < 1 || channels > 16 || rate < 1) { fprintf(stderr, "play: %s is packed in a way this program can't read\n", name); return 1; }
		}
		fseek(f, (long)size + (size & 1), 1); size = 0;
	}
	from = f;
	left = size / (bits / 8 * channels);
	if (!left) { fprintf(stderr, "play: there is no sound in %s\n", name); return 1; }
	fd = open(by_radio ? "/mnt/atrf/radio/fine" : "/mnt/atrf/sound/fine", 1);
	if (fd < 0 || card < 1) { fputs("play: the card doesn't answer\n", stderr); return 1; }
	a = sample(); b = sample();
	while (left > 0) {
		for (n = 0; n < sizeof out / sizeof *out && left > 0; n++) {
			if (rate == card) { out[n] = a; a = b; b = sample(); }
			else if (rate < card * 2) { /* a line between two samples */
				out[n] = a + (b - a) * at / card;
				for (at += rate; at >= card; at -= card) { a = b; b = sample(); }
			} else { /* the mean of all that fall on this one */
				long sum = 0;
				int count = 0;
				for (at += rate; at >= card; at -= card) { sum += a; count++; a = b; b = sample(); }
				out[n] = sum / count;
			}
		}
		while (ask("room", 0) < n * 2) nap(100);
		write(fd, out, n * 2);
	}
	nap(1500);
	return 0;
}

static void stop(int number) {
	int fd;
	if (!by_radio) sound("quiet\n");
	else if ((fd = open("/mnt/atrf/radio/control", 1)) >= 0) write(fd, "stop\n", 5);
	exit(0);
}

int main(int argc, char **argv) {
	char head[4], path[300];
	FILE *f;
	int bad;
	if (argc < 2) {
		puts("play FILE                    play a song or a .wav recording\nplay stop                    be quiet\nThese songs came with the computer:");
		fflush(stdout);
		return system("ls /usr/share/songs/*.song | sed 's#.*/#  play #; s#.song$##'");
	}
	if (argc > 2 && !strcmp(argv[1], "radio")) { by_radio = 1; room_file = "/mnt/atrf/radio/free"; argv++; }
	f = fopen(room_file, "r");
	if (!f || !fgets(path, sizeof path, f) || *path == 'n') { fprintf(stderr, "play: this computer has no %s card\n", by_radio ? "radio" : "sound"); return 1; }
	fclose(f);
	signal(2, stop); signal(15, stop);
	if (!strcmp(argv[1], "stop")) { system("killall play 2>/dev/null"); stop(0); }
	f = fopen(argv[1], "r");
	if (!f) { snprintf(path, sizeof path, "/usr/share/songs/%s.song", argv[1]); f = fopen(path, "r"); }
	if (!f) { fprintf(stderr, "play: there is no song called %s\n", argv[1]); return 1; }
	bad = fread(head, 1, 4, f) == 4 && !memcmp(head, "RIFF", 4);
	fseek(f, 0, 0);
	if (by_radio && !bad) { fputs("play: only .wav recordings can go by radio\n", stderr); return 1; }
	bad = bad ? recording(f, argv[1]) : song(f, argv[1]);
	if (bad && !by_radio) sound("quiet\n");
	return bad;
}
