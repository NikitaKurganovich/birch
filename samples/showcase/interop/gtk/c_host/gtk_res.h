/* Hand-written C facade for the interop sample (mirrors the desktop emitter's
 * shape; the birch_res_sample_ prefix avoids colliding with the birch-gtk
 * bridge's own birch_gtk_* symbols exported by libbirch_interop_gtk). */
#ifndef BIRCH_GTK_RES_H
#define BIRCH_GTK_RES_H

#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif

int birch_res_sample_register(void);
void birch_res_sample_free_string(char *value);
char *birch_res_string_native_resource_status(const char *locale, const char *arg1);

#ifdef __cplusplus
}
#endif
#endif
