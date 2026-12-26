/*
 * The game's lighting library makes result tables for 64 levels, twice each, as soon as a world is
 * entered: 288 bytes for every square of the loaded area, all written with zeros. That is 500 to
 * 800 MB, and nearly all of it is never touched again, because most levels are empty. Android has
 * to find real memory for every page and then push it to swap, at the moment a world is loading.
 *
 * Fresh memory from the kernel reads as zeros already. So a large zero fill gives the whole pages
 * back instead (MADV_DONTNEED on private anonymous memory: the next read is zero, and a page is
 * allocated only when somebody writes to it) and writes just the edges.
 */
#include "lazy_zero.h"

#include <elf.h>
#include <errno.h>
#include <link.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

#include "logger.h"

#define LOG_TAG "zomdroid-lazy-zero"

#define LARGE ((size_t)256 << 10)
#define REPORT_STEP ((size_t)128 << 20)

static _Atomic size_t skipped_total;

/* A volatile read: the compiler must not assume what the kernel has just changed. */
static int reads_zero(uintptr_t at) { return *(const volatile uint64_t*)at == 0; }

void* lazy_zero_memset(void* dst, int value, size_t size) {
    if ((value & 0xff) != 0 || size < LARGE) return memset(dst, value, size);

    const uintptr_t page = (uintptr_t)getpagesize();
    /* bionic tags heap pointers in the top byte; the kernel wants plain addresses. */
    const uintptr_t begin = (uintptr_t)dst & (((uintptr_t)1 << 56) - 1);
    const uintptr_t end = begin + size;
    const uintptr_t first = (begin + page - 1) & ~(page - 1);
    const uintptr_t last = end & ~(page - 1);

    const int saved_errno = errno;
    const int done = madvise((void*)first, last - first, MADV_DONTNEED) == 0
                     && reads_zero(first) && reads_zero(last - sizeof(uint64_t));
    errno = saved_errno;
    if (!done) return memset(dst, 0, size);

    memset(dst, 0, first - begin);
    memset((char*)dst + (last - begin), 0, end - last);

    const size_t before = atomic_fetch_add(&skipped_total, last - first);
    const size_t now = before + (last - first);
    if (before / REPORT_STEP != now / REPORT_STEP) {
        LOGI("[light-zero] %zu MB of zeros not written so far", now >> 20);
        printf("[light-zero] %zu MB of zeros not written so far\n", now >> 20);
    }
    return dst;
}

void lazy_zero_bzero(void* dst, size_t size) { lazy_zero_memset(dst, 0, size); }

int lazy_zero_enabled(void) {
    const char* value = getenv("ZOMDROID_LIGHT_ZERO");
    return value == NULL || strcmp(value, "0") != 0;
}

typedef struct {
    uintptr_t inside;
    int hooked;
} hook_request_t;

static int executable_overlaps(const struct dl_phdr_info* info, uintptr_t from, uintptr_t to) {
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr)* ph = &info->dlpi_phdr[i];
        if (ph->p_type != PT_LOAD || !(ph->p_flags & PF_X)) continue;
        const uintptr_t begin = info->dlpi_addr + ph->p_vaddr;
        if (begin < to && from < begin + ph->p_memsz) return 1;
    }
    return 0;
}

static int hook_table(const struct dl_phdr_info* info, const ElfW(Rela)* rela, size_t bytes,
                      const ElfW(Sym)* symbols, const char* strings) {
    int hooked = 0;
    const uintptr_t page = (uintptr_t)getpagesize();
    for (size_t i = 0; rela != NULL && i < bytes / sizeof(*rela); i++) {
        const uint32_t type = ELF64_R_TYPE(rela[i].r_info);
        if (type != R_AARCH64_JUMP_SLOT && type != R_AARCH64_GLOB_DAT) continue;
        if (strcmp(strings + symbols[ELF64_R_SYM(rela[i].r_info)].st_name, "memset") != 0) continue;
        const uintptr_t slot = info->dlpi_addr + rela[i].r_offset;
        const uintptr_t start = slot & ~(page - 1);
        if (executable_overlaps(info, start, start + page)) continue;
        /* Read-only after relocation. Left writable: the page may be shared with plain data. */
        if (mprotect((void*)start, page, PROT_READ | PROT_WRITE) != 0) continue;
        __atomic_store_n((uintptr_t*)slot, (uintptr_t)lazy_zero_memset, __ATOMIC_RELEASE);
        hooked = 1;
    }
    return hooked;
}

static int hook_visitor(struct dl_phdr_info* info, size_t size, void* data) {
    (void)size;
    hook_request_t* request = data;
    int ours = 0;
    const ElfW(Dyn)* dyn = NULL;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr)* ph = &info->dlpi_phdr[i];
        const uintptr_t begin = info->dlpi_addr + ph->p_vaddr;
        if (ph->p_type == PT_LOAD && request->inside >= begin && request->inside < begin + ph->p_memsz) ours = 1;
        if (ph->p_type == PT_DYNAMIC) dyn = (const ElfW(Dyn)*)begin;
    }
    if (!ours) return 0;
    const ElfW(Sym)* symbols = NULL;
    const char* strings = NULL;
    const ElfW(Rela)* plt = NULL;
    const ElfW(Rela)* rela = NULL;
    size_t plt_bytes = 0;
    size_t rela_bytes = 0;
    for (; dyn != NULL && dyn->d_tag != DT_NULL; dyn++) {
        const uintptr_t at = info->dlpi_addr + dyn->d_un.d_ptr;
        switch (dyn->d_tag) {
            case DT_SYMTAB:   symbols = (const ElfW(Sym)*)at; break;
            case DT_STRTAB:   strings = (const char*)at; break;
            case DT_JMPREL:   plt = (const ElfW(Rela)*)at; break;
            case DT_RELA:     rela = (const ElfW(Rela)*)at; break;
            case DT_PLTRELSZ: plt_bytes = dyn->d_un.d_val; break;
            case DT_RELASZ:   rela_bytes = dyn->d_un.d_val; break;
            default: break;
        }
    }
    if (symbols != NULL && strings != NULL) {
        request->hooked |= hook_table(info, plt, plt_bytes, symbols, strings);
        request->hooked |= hook_table(info, rela, rela_bytes, symbols, strings);
    }
    return 1;
}

int lazy_zero_hook(const void* inside) {
    if (inside == NULL || !lazy_zero_enabled()) return 0;
    hook_request_t request = { (uintptr_t)inside, 0 };
    dl_iterate_phdr(hook_visitor, &request);
    return request.hooked;
}
