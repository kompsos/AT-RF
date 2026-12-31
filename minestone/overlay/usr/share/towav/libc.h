/* The parts of the C library that the sound readers need. The system has the library, but not its header files. */
#ifndef LIBC_H
#define LIBC_H
typedef unsigned long size_t;
typedef long ssize_t, ptrdiff_t, intptr_t;
typedef unsigned long uintptr_t;
typedef signed char int8_t;
typedef unsigned char uint8_t;
typedef short int16_t;
typedef unsigned short uint16_t;
typedef int int32_t;
typedef unsigned uint32_t;
typedef long int64_t;
typedef unsigned long uint64_t;
typedef int wchar_t;
typedef struct { long state[2]; } mbstate_t;
typedef struct file FILE;
#ifndef NULL
#define NULL ((void *)0)
#endif
#define EOF (-1)
#define SEEK_SET 0
#define SEEK_CUR 1
#define SEEK_END 2
#define INT_MAX 2147483647
#define INT_MIN (-INT_MAX - 1)
#define UINT_MAX 4294967295u
#define EINVAL 22
#define ENOENT 2
#define assert(x) ((void)0)
extern FILE *const stdin, *const stdout, *const stderr;
int *__errno_location(void);
#define errno (*__errno_location())
int printf(const char *, ...), fprintf(FILE *, const char *, ...), snprintf(char *, size_t, const char *, ...), puts(const char *), fputs(const char *, FILE *);
int fputc(int, FILE *), fgetc(FILE *), fflush(FILE *), fclose(FILE *), feof(FILE *), ferror(FILE *), fseek(FILE *, long, int);
long ftell(FILE *);
void rewind(FILE *);
FILE *fopen(const char *, const char *);
char *fgets(char *, int, FILE *);
int statvfs(const char *, void *);
long atol(const char *);
size_t fread(void *, size_t, size_t, FILE *), fwrite(const void *, size_t, size_t, FILE *);
void *malloc(size_t), *realloc(void *, size_t), free(void *), exit(int), _exit(int), qsort(void *, size_t, size_t, int (*)(const void *, const void *));
int abs(int);
void *memcpy(void *, const void *, size_t), *memmove(void *, const void *, size_t), *memset(void *, int, size_t);
int memcmp(const void *, const void *, size_t), strcmp(const char *, const char *);
size_t strlen(const char *), wcslen(const wchar_t *), wcsrtombs(char *, const wchar_t **, size_t, mbstate_t *);
char *strcat(char *, const char *), *strrchr(const char *, int);
double sin(double), cos(double), floor(double), exp(double), log(double), pow(double, double), ldexp(double, int);
int unlink(const char *), access(const char *, int);
void (*signal(int, void (*)(int)))(int);
/* Our compiler has no alloca. stb_vorbis only asks for it when it gets no memory of its own, and towav gives it some. */
#define alloca(size) ((void *)0)
#endif
