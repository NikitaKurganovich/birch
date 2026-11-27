#ifndef BIRCH_INTEROP_GTK_H
#define BIRCH_INTEROP_GTK_H

#include <gtk/gtk.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef void (*BirchVoidCallback)(void *user_data);
typedef void (*BirchToggleCallback)(void *user_data, int dark);

void *birch_interop_gtk_mount(
    const char *display_name,
    const char *email,
    const char *plan_name,
    int is_dark,
    int is_saving,
    int native_clicks,
    BirchVoidCallback on_edit_profile,
    BirchVoidCallback on_open_billing,
    BirchToggleCallback on_toggle_theme,
    BirchVoidCallback on_logout,
    BirchVoidCallback on_destroy_user_data,
    void *user_data,
    GtkWidget **out_widget
);

void birch_interop_gtk_update(
    void *handle,
    const char *display_name,
    const char *email,
    const char *plan_name,
    int is_dark,
    int is_saving,
    int native_clicks
);

/* mode: 0 = follow GtkSettings, 1 = Light, 2 = Dark */
void birch_interop_gtk_set_device_theme(void *handle, int mode);

void birch_interop_gtk_set_slot(void *handle, const char *slot_name, GtkWidget *widget);

int birch_interop_gtk_dispatch_back(void *handle);

void birch_interop_gtk_dispose(void *handle);

#ifdef __cplusplus
}
#endif

#endif
