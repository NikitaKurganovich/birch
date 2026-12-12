#include <gtk/gtk.h>
#include <stdio.h>
#include <stdlib.h>
#include "birch_interop_gtk.h"
#include "gtk_res.h"

typedef struct {
    void *birch_handle;
    GtkWidget *status_label;
    GtkWidget *name_entry;
    GtkWidget *dark_check;
    GtkWidget *saving_check;
    int is_dark;
    int is_saving;
    int native_clicks;
    char display_name[128];
} HostAppState;

static void sync_birch_props(HostAppState *st) {
    if (!st->birch_handle) return;
    birch_interop_gtk_update(
        st->birch_handle,
        st->display_name,
        "ada@analytical.org",
        "Pro",
        st->is_dark,
        st->is_saving,
        st->native_clicks
    );
    birch_interop_gtk_set_device_theme(st->birch_handle, st->is_dark ? 2 : 1);
}

static void on_edit_profile(void *ud) {
    HostAppState *st = (HostAppState *)ud;
    gtk_label_set_text(GTK_LABEL(st->status_label), "Host status: onEditProfileClick()");
}

static void on_open_billing(void *ud) {
    HostAppState *st = (HostAppState *)ud;
    gtk_label_set_text(GTK_LABEL(st->status_label), "Host status: onOpenBilling()");
}

static void on_toggle_theme(void *ud, int dark) {
    HostAppState *st = (HostAppState *)ud;
    st->is_dark = dark ? 1 : 0;
    gtk_check_button_set_active(GTK_CHECK_BUTTON(st->dark_check), st->is_dark);
    gtk_label_set_text(GTK_LABEL(st->status_label), dark ? "Host status: Dark mode" : "Host status: Light mode");
    sync_birch_props(st);
}

static void on_logout(void *ud) {
    HostAppState *st = (HostAppState *)ud;
    gtk_label_set_text(GTK_LABEL(st->status_label), "Host status: onLogout()");
}

static void on_destroy_user_data(void *ud) {
    free(ud);
}

static void on_name_changed(GtkEditable *editable, gpointer ud) {
    HostAppState *st = (HostAppState *)ud;
    const char *text = gtk_editable_get_text(editable);
    snprintf(st->display_name, sizeof(st->display_name), "%s", text ? text : "");
    sync_birch_props(st);
}

static void on_dark_toggled(GtkCheckButton *btn, gpointer ud) {
    HostAppState *st = (HostAppState *)ud;
    st->is_dark = gtk_check_button_get_active(btn) ? 1 : 0;
    sync_birch_props(st);
}

static void on_saving_toggled(GtkCheckButton *btn, gpointer ud) {
    HostAppState *st = (HostAppState *)ud;
    st->is_saving = gtk_check_button_get_active(btn) ? 1 : 0;
    sync_birch_props(st);
}

static void on_dispatch_back_clicked(GtkButton *btn, gpointer ud) {
    (void)btn;
    HostAppState *st = (HostAppState *)ud;
    int consumed = birch_interop_gtk_dispatch_back(st->birch_handle);
    gtk_label_set_text(
        GTK_LABEL(st->status_label),
        consumed ? "Host status: Back consumed by Birch" : "Host status: Back not consumed"
    );
}

static void on_native_slot_clicked(GtkButton *btn, gpointer ud) {
    (void)btn;
    HostAppState *st = (HostAppState *)ud;
    st->native_clicks += 1;
    char buf[96];
    snprintf(buf, sizeof(buf), "Host status: Native C GTK4 slot clicked (%d)", st->native_clicks);
    gtk_label_set_text(GTK_LABEL(st->status_label), buf);
    sync_birch_props(st);
}

static gboolean on_window_close(GtkWindow *win, gpointer ud) {
    (void)win;
    HostAppState *st = (HostAppState *)ud;
    if (st->birch_handle) {
        void *h = st->birch_handle;
        st->birch_handle = NULL;
        birch_interop_gtk_dispose(h);
    }
    return FALSE;
}

static void on_activate(GtkApplication *app, gpointer ud) {
    (void)ud;
    HostAppState *st = (HostAppState *)calloc(1, sizeof(HostAppState));
    snprintf(st->display_name, sizeof(st->display_name), "%s", "Ada Lovelace");

    GtkWidget *window = gtk_application_window_new(app);
    gtk_window_set_title(GTK_WINDOW(window), "Birch Interop Showcase — GTK4 C Host");
    gtk_window_set_default_size(GTK_WINDOW(window), 820, 620);

    GtkWidget *outer = gtk_box_new(GTK_ORIENTATION_HORIZONTAL, 16);
    gtk_widget_set_margin_top(outer, 16);
    gtk_widget_set_margin_bottom(outer, 16);
    gtk_widget_set_margin_start(outer, 16);
    gtk_widget_set_margin_end(outer, 16);

    GtkWidget *sidebar = gtk_box_new(GTK_ORIENTATION_VERTICAL, 10);
    gtk_widget_set_size_request(sidebar, 260, -1);

    GtkWidget *heading = gtk_label_new("Native C GTK4 Host");
    char *resource_status = birch_res_string_native_resource_status("en", "C host");
    st->status_label = gtk_label_new(resource_status ? resource_status : "Host status: Ready");
    birch_res_sample_free_string(resource_status);
    gtk_label_set_wrap(GTK_LABEL(st->status_label), TRUE);

    st->name_entry = gtk_entry_new();
    gtk_editable_set_text(GTK_EDITABLE(st->name_entry), st->display_name);
    g_signal_connect(st->name_entry, "changed", G_CALLBACK(on_name_changed), st);

    st->dark_check = gtk_check_button_new_with_label("Dark Mode");
    g_signal_connect(st->dark_check, "toggled", G_CALLBACK(on_dark_toggled), st);

    st->saving_check = gtk_check_button_new_with_label("Saving");
    g_signal_connect(st->saving_check, "toggled", G_CALLBACK(on_saving_toggled), st);

    GtkWidget *back_btn = gtk_button_new_with_label("Dispatch Back");
    g_signal_connect(back_btn, "clicked", G_CALLBACK(on_dispatch_back_clicked), st);

    gtk_box_append(GTK_BOX(sidebar), heading);
    gtk_box_append(GTK_BOX(sidebar), st->status_label);
    gtk_box_append(GTK_BOX(sidebar), st->name_entry);
    gtk_box_append(GTK_BOX(sidebar), st->dark_check);
    gtk_box_append(GTK_BOX(sidebar), st->saving_check);
    gtk_box_append(GTK_BOX(sidebar), back_btn);

    GtkWidget *birch_widget = NULL;
    st->birch_handle = birch_interop_gtk_mount(
        st->display_name,
        "ada@analytical.org",
        "Pro",
        st->is_dark,
        st->is_saving,
        st->native_clicks,
        on_edit_profile,
        on_open_billing,
        on_toggle_theme,
        on_logout,
        on_destroy_user_data,
        st,
        &birch_widget
    );

    /* Reverse interop: inject a native C GTK4 widget into Birch's "native-widget" slot */
    GtkWidget *slot_box = gtk_box_new(GTK_ORIENTATION_VERTICAL, 6);
    GtkWidget *slot_lbl = gtk_label_new("Native C GtkScale + GtkButton inside Birch");
    GtkWidget *scale = gtk_scale_new_with_range(GTK_ORIENTATION_HORIZONTAL, 0.0, 100.0, 1.0);
    gtk_range_set_value(GTK_RANGE(scale), 55.0);
    GtkWidget *slot_btn = gtk_button_new_with_label("Native GTK4 Slot +1");
    g_signal_connect(slot_btn, "clicked", G_CALLBACK(on_native_slot_clicked), st);
    gtk_box_append(GTK_BOX(slot_box), slot_lbl);
    gtk_box_append(GTK_BOX(slot_box), scale);
    gtk_box_append(GTK_BOX(slot_box), slot_btn);
    birch_interop_gtk_set_slot(st->birch_handle, "native-widget", slot_box);

    gtk_box_append(GTK_BOX(outer), sidebar);
    gtk_widget_set_hexpand(birch_widget, TRUE);
    gtk_widget_set_vexpand(birch_widget, TRUE);
    gtk_box_append(GTK_BOX(outer), birch_widget);
    gtk_window_set_child(GTK_WINDOW(window), outer);
    g_signal_connect(window, "close-request", G_CALLBACK(on_window_close), st);
    gtk_window_present(GTK_WINDOW(window));
}

int main(int argc, char **argv) {
    GtkApplication *app = gtk_application_new("dev.babananick.birch.sample.interop.gtk", G_APPLICATION_NON_UNIQUE);
    g_signal_connect(app, "activate", G_CALLBACK(on_activate), NULL);
    int status = g_application_run(G_APPLICATION(app), argc, argv);
    g_object_unref(app);
    return status;
}
