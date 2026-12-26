#ifndef ZOMDROID_LAZY_ZERO_H
#define ZOMDROID_LAZY_ZERO_H

#include <stddef.h>

/* memset and bzero that leave large zeroed blocks unallocated; see lazy_zero.c. The destination
 * of a large zero fill has to be heap memory. */
void* lazy_zero_memset(void* dst, int value, size_t size);
void lazy_zero_bzero(void* dst, size_t size);

/* 0 with ZOMDROID_LIGHT_ZERO=0. */
int lazy_zero_enabled(void);

/* Points the memset import of the loaded ELF library that contains `inside` at lazy_zero_memset.
 * Returns 1 when done; otherwise the library is exactly as it was. */
int lazy_zero_hook(const void* inside);

#endif
