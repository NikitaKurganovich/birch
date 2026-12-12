/* Hand-written C facade for the interop sample; see gtk_res.h. */
#include "gtk_res.h"
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>

int birch_res_sample_register(void) { return 1; }
void birch_res_sample_free_string(char *value) { free(value); }

char *birch_res_string_native_resource_status(const char *locale, const char *arg1) {
    (void)locale;
    int size = snprintf(NULL, 0, "Shared native resource: hello, %s!", arg1);
    if (size < 0) return NULL;
    char *result = (char *)malloc((size_t)size + 1);
    if (result) snprintf(result, (size_t)size + 1, "Shared native resource: hello, %s!", arg1);
    return result;
}
