/*
 * zip and unzip in one program: it does what the name says that it was started with.
 * zip puts files together without making them smaller, which every other computer can read. unzip also reads packed ones.
 */
#include <minestone.h>
#include <unpack.h>

static unsigned number(const unsigned char *p, int n) { unsigned v = 0; while (n--) v = v << 8 | p[n]; return v; }
static unsigned check(unsigned sum, const unsigned char *p, long n) {
	static unsigned table[256];
	unsigned i, k;
	if (!table[1]) for (i = 0; i < 256; i++) { unsigned v = i; for (k = 0; k < 8; k++) v = v & 1 ? v >> 1 ^ 0xedb88320 : v >> 1; table[i] = v; }
	sum = ~sum;
	while (n-- > 0) sum = table[(sum ^ *p++) & 255] ^ sum >> 8;
	return ~sum;
}

/* ---- unzip ---- */
/* Only names that stay in the folder where the files go */
static int harmless(const char *s) {
	const char *p = s;
	if (!*s || *s == '/') return 0;
	for (;;) {
		const char *end = strchr(p, '/');
		int n = end ? end - p : strlen(p);
		if (n == 2 && !memcmp(p, "..", 2)) return 0;
		if (!end) return 1;
		p = end + 1;
	}
}
static void folders(char *path) {
	char *p;
	for (p = path + 1; *p; p++) if (*p == '/') { *p = 0; mkdir(path, 0755); *p = '/'; }
}
static int unzip(int argc, char **argv) {
	int list = argc > 1 && !strcmp(argv[1], "list"), bad = 0, many, i;
	const char *name = argc > 1 + list ? argv[1 + list] : 0, *to = !list && argc > 2 ? argv[2] : ".";
	unsigned char *all;
	struct stat s;
	FILE *f;
	long n, end, at;
	if (!name) { puts("unzip FILE.zip [FOLDER]    unpack all files, here or in a folder\nunzip list FILE.zip        only show what is in it"); return 0; }
	f = fopen(name, "r");
	if (!f || stat(name, &s) || S_ISDIR(s.st_mode)) { fprintf(stderr, "unzip: there is no file called %s\n", name); return 1; }
	all = grab(s.st_size);
	if (!all) { fprintf(stderr, "unzip: %s is empty or too large for the memory of this computer\n", name); return 1; }
	n = fread(all, 1, s.st_size, f);
	fclose(f);
	for (end = n - 22; end >= 0 && end > n - 66000 && memcmp(all + end, "PK\5\6", 4); end--);
	if (end < 0 || memcmp(all + end, "PK\5\6", 4)) { fprintf(stderr, "unzip: %s isn't a zip file, or a piece of it is missing\n", name); return 1; }
	many = number(all + end + 10, 2); at = number(all + end + 16, 4);
	if (!list && argc > 2) mkdir(to, 0755);
	for (i = 0; i < many; i++) {
		static char inside[300], path[700];
		unsigned flags, how, sum;
		long packed, size, from, length;
		unsigned char *out;
		if (at < 0 || at + 46 > n || memcmp(all + at, "PK\1\2", 4)) { fprintf(stderr, "unzip: the list of files in %s is damaged\n", name); return 1; }
		flags = number(all + at + 8, 2); how = number(all + at + 10, 2); sum = number(all + at + 16, 4);
		packed = number(all + at + 20, 4); size = number(all + at + 24, 4); length = number(all + at + 28, 2); from = number(all + at + 42, 4);
		if (at + 46 + length > n) { fprintf(stderr, "unzip: the list of files in %s is damaged\n", name); return 1; }
		if (length > 299) { fputs("unzip: left out a file with a very long name\n", stderr); bad = 1; at += 46 + length + number(all + at + 30, 2) + number(all + at + 32, 2); continue; }
		memcpy(inside, all + at + 46, length); inside[length] = 0;
		at += 46 + length + number(all + at + 30, 2) + number(all + at + 32, 2);
		{ char *c; for (c = inside; *c; c++) if (*c == '\\') *c = '/'; else if ((unsigned char)*c < 32) *c = '_'; }
		length = strlen(inside);
		if (list) { printf("%10ld  %s\n", size, inside); continue; }
		if (!harmless(inside)) { fprintf(stderr, "unzip: left out %s, it wants to go outside of the folder\n", inside); bad = 1; continue; }
		snprintf(path, sizeof path, "%s/%s", to, inside);
		folders(path);
		if (inside[length - 1] == '/') continue;
		if (flags & 1 || how != 0 && how != 8) { fprintf(stderr, "unzip: can't read %s, it %s\n", inside, flags & 1 ? "has a password" : "is packed in another way"); bad = 1; continue; }
		if (from + 30 > n || memcmp(all + from, "PK\3\4", 4) || (from += 30 + number(all + from + 26, 2) + number(all + from + 28, 2)) + packed > n) { fprintf(stderr, "unzip: %s is damaged\n", inside); bad = 1; continue; }
		out = all + from;
		if (how == 8 && size) {
			out = grab(size);
			if (!out) { fprintf(stderr, "unzip: %s is too large for the memory of this computer\n", inside); bad = 1; continue; }
			if (unpack(all + from, packed, out, size) != size) { free(out); fprintf(stderr, "unzip: %s is damaged\n", inside); bad = 1; continue; }
		} else if (how == 0) size = packed;
		if (check(0, out, size) != sum) { fprintf(stderr, "unzip: %s is damaged\n", inside); bad = 1; }
		else {
			f = fopen(path, "w");
			if (!f || fwrite(out, 1, size, f) != size | fclose(f)) { fprintf(stderr, "unzip: can't write %s, is the disk full?\n", path); return 1; }
			puts(inside);
		}
		if (how == 8 && size) free(out);
	}
	return bad;
}

/* ---- zip ---- */
static FILE *zip_file;
static unsigned char *index_buf;
static long index_n, zip_at;
static int zip_count, zip_bad;
static struct stat zip_self;

static void set(unsigned char *p, unsigned long v, int n) { while (n--) { *p++ = v; v >>= 8; } }
static void add(const char *path) {
	static unsigned char buf[16384];
	unsigned char head[46];
	const char *name = path;
	struct stat s;
	FILE *f;
	long n, size = 0;
	unsigned sum = 0;
	int length;
	while (*name == '/' || !strncmp(name, "./", 2) || !strncmp(name, "../", 3)) name += *name == '/' ? 1 : name[1] == '/' ? 2 : 3;
	if (stat(path, &s)) { fprintf(stderr, "zip: there is no file called %s\n", path); zip_bad = 1; return; }
	if (S_ISDIR(s.st_mode)) {
		void *d = opendir(path);
		struct dirent *e;
		while (d && (e = readdir(d))) {
			char *inside;
			if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, "..")) continue;
			inside = malloc(strlen(path) + strlen(e->d_name) + 2);
			sprintf(inside, "%s/%s", path, e->d_name);
			add(inside);
			free(inside);
		}
		if (d) closedir(d);
		return;
	}
	if ((s.st_mode & 0170000) != 0100000 || s.st_dev == zip_self.st_dev && s.st_ino == zip_self.st_ino) return; /* Devices would never end, and neither would the zip itself. */
	length = strlen(name);
	if (length > 299 || zip_count == 65535) { fprintf(stderr, "zip: left out %s\n", path); zip_bad = 1; return; }
	f = fopen(path, "r");
	if (!f) { fprintf(stderr, "zip: can't read %s\n", path); zip_bad = 1; return; }
	while ((n = fread(buf, 1, sizeof buf, f)) > 0) { sum = check(sum, buf, n); size += n; }
	memset(head, 0, sizeof head);
	memcpy(head, "PK\1\2", 4); set(head + 4, 20, 2); set(head + 6, 20, 2); set(head + 14, 0x21, 2); set(head + 16, sum, 4); set(head + 20, size, 4); set(head + 24, size, 4); set(head + 28, length, 2); set(head + 42, zip_at, 4);
	index_buf = realloc(index_buf, index_n + 46 + length);
	memcpy(index_buf + index_n, head, 46); memcpy(index_buf + index_n + 46, name, length); index_n += 46 + length;
	memmove(head + 4, head + 6, 26); memcpy(head, "PK\3\4", 4); set(head + 28, 0, 2);
	fwrite(head, 1, 30, zip_file); fwrite(name, 1, length, zip_file);
	fseek(f, 0, 0);
	for (n = 0; n < size; ) {
		long got = fread(buf, 1, size - n < sizeof buf ? size - n : sizeof buf, f);
		if (got <= 0 || fwrite(buf, 1, got, zip_file) != got) { fprintf(stderr, "zip: could not copy %s, is the disk full?\n", path); exit(1); }
		n += got;
	}
	fclose(f);
	zip_at += 30 + length + size; zip_count++;
	puts(name);
}
static int zip(int argc, char **argv) {
	unsigned char tail[22];
	int i;
	if (argc < 3) { puts("zip NEW.zip FILES    put files and folders together in one file"); return 0; }
	if (!access(argv[1], 0)) { fprintf(stderr, "zip: there is already a file called %s\n", argv[1]); return 1; }
	zip_file = fopen(argv[1], "w");
	if (!zip_file) { fprintf(stderr, "zip: can't write %s\n", argv[1]); return 1; }
	stat(argv[1], &zip_self);
	for (i = 2; i < argc; i++) add(argv[i]);
	memset(tail, 0, sizeof tail);
	memcpy(tail, "PK\5\6", 4); set(tail + 8, zip_count, 2); set(tail + 10, zip_count, 2); set(tail + 12, index_n, 4); set(tail + 16, zip_at, 4);
	if (fwrite(index_buf, 1, index_n, zip_file) != index_n | fwrite(tail, 1, 22, zip_file) != 22 | fclose(zip_file)) { fputs("zip: could not finish, is the disk full?\n", stderr); return 1; }
	return zip_bad;
}

int main(int argc, char **argv) {
	const char *name = strrchr(argv[0], '/');
	name = name ? name + 1 : argv[0];
	return strcmp(name, "zip") ? unzip(argc, argv) : zip(argc, argv);
}
