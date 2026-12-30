#ifndef BIRCH_GTK_BRIDGE_H
#define BIRCH_GTK_BRIDGE_H

#include <stdint.h>
#include <stddef.h>

#ifndef BIRCH_GTK_HAS_REAL_TYPES
typedef struct _GtkWidget GtkWidget;
typedef struct _GtkApplication GtkApplication;
typedef struct _GdkDisplay GdkDisplay;
typedef struct _GdkFrameClock GdkFrameClock;
typedef struct _GtkCssProvider GtkCssProvider;
typedef struct _GtkSettings GtkSettings;
#endif

typedef void (*BirchGtkMeasureFn)(
    GtkWidget *widget,
    int orientation,
    int for_size,
    int *min_out,
    int *nat_out,
    void *user_data
);
typedef void (*BirchGtkAllocateFn)(GtkWidget *widget, int width, int height, void *user_data);
typedef int (*BirchGtkTickFn)(GtkWidget *widget, GdkFrameClock *frame_clock, void *user_data);
typedef int (*BirchGtkSourceFn)(void *user_data);
typedef void (*BirchGtkDestroyFn)(void *user_data);
typedef void (*BirchGtkVoidFn)(void *user_data);
typedef int (*BirchGtkBoolFn)(void *user_data);
typedef int (*BirchGtkBoolArgFn)(int value, void *user_data);
typedef void (*BirchGtkClickFn)(double x, double y, void *user_data);
typedef int (*BirchGtkKeyFn)(uint32_t keyval, void *user_data);

/* Application & Window */
int birch_gtk_init_check(void);
GtkApplication *birch_gtk_application_new(const char *application_id);
uint64_t birch_gtk_application_on_activate(
    GtkApplication *app,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
int birch_gtk_application_run(GtkApplication *app);
void birch_gtk_application_quit(GtkApplication *app);

GtkWidget *birch_gtk_window_new(void);
GtkWidget *birch_gtk_application_window_new(GtkApplication *app);
void birch_gtk_window_set_title(GtkWidget *window, const char *title);
void birch_gtk_window_set_default_size(GtkWidget *window, int width, int height);
void birch_gtk_window_set_child(GtkWidget *window, GtkWidget *child);
void birch_gtk_window_present(GtkWidget *window);
void birch_gtk_window_close(GtkWidget *window);
uint64_t birch_gtk_window_on_close_request(
    GtkWidget *window,
    BirchGtkBoolFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
int birch_gtk_widget_get_width(GtkWidget *widget);
int birch_gtk_widget_get_height(GtkWidget *widget);
int birch_gtk_widget_get_mapped(GtkWidget *widget);
uint64_t birch_gtk_widget_on_map(
    GtkWidget *widget,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
uint64_t birch_gtk_widget_on_unmap(
    GtkWidget *widget,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void birch_gtk_widget_set_expand(GtkWidget *widget, int hexpand, int vexpand);

/* GObject refcounting & signals */
void *birch_gtk_object_ref_sink(void *obj);
void *birch_gtk_object_ref(void *obj);
void birch_gtk_object_unref(void *obj);
uint32_t birch_gtk_object_ref_count(void *obj);
void birch_gtk_signal_disconnect(void *instance, uint64_t handler_id);

/* Custom container & widget tree */
GtkWidget *birch_gtk_container_new(
    BirchGtkMeasureFn measure_cb,
    BirchGtkAllocateFn allocate_cb,
    void *user_data
);
void birch_gtk_container_clear_callbacks(GtkWidget *container);
void birch_gtk_widget_insert_after(GtkWidget *child, GtkWidget *parent, GtkWidget *previous_sibling);
void birch_gtk_widget_unparent(GtkWidget *child);
GtkWidget *birch_gtk_widget_get_parent(GtkWidget *widget);
void birch_gtk_widget_allocate_child(
    GtkWidget *child,
    float x,
    float y,
    float width,
    float height,
    float scale_x,
    float scale_y
);
void birch_gtk_widget_measure(
    GtkWidget *widget,
    int orientation,
    int for_size,
    int *min_out,
    int *nat_out
);
void birch_gtk_widget_queue_allocate(GtkWidget *widget);
void birch_gtk_widget_queue_resize(GtkWidget *widget);
void birch_gtk_widget_set_opacity(GtkWidget *widget, double opacity);
void birch_gtk_widget_set_sensitive(GtkWidget *widget, int sensitive);
void birch_gtk_widget_set_overflow_hidden(GtkWidget *widget, int hidden);
void birch_gtk_widget_set_name(GtkWidget *widget, const char *name);
void birch_gtk_widget_add_css_class(GtkWidget *widget, const char *css_class);
void birch_gtk_widget_remove_css_class(GtkWidget *widget, const char *css_class);
int birch_gtk_widget_has_css_class(GtkWidget *widget, const char *css_class);
void birch_gtk_widget_set_align(GtkWidget *widget, int halign, int valign);
int birch_gtk_widget_is_rtl(GtkWidget *widget);
void birch_gtk_widget_set_direction(GtkWidget *widget, int dir);
int birch_gtk_widget_compute_bounds(
    GtkWidget *widget,
    GtkWidget *target,
    float *x_out,
    float *y_out,
    float *w_out,
    float *h_out
);
void birch_gtk_widget_set_visible(GtkWidget *widget, int visible);
void birch_gtk_widget_set_can_target(GtkWidget *widget, int can_target);
void birch_gtk_widget_set_focusable(GtkWidget *widget, int focusable);
void birch_gtk_widget_grab_focus(GtkWidget *widget);
void *birch_gtk_widget_add_click_controller(
    GtkWidget *widget,
    int field_tap,
    BirchGtkClickFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void *birch_gtk_widget_add_key_controller(
    GtkWidget *widget,
    int capture,
    BirchGtkKeyFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void birch_gtk_widget_remove_controller(GtkWidget *widget, void *controller);
uint32_t birch_gtk_key_escape(void);

/* Leaf & native widgets */
GtkWidget *birch_gtk_label_new(const char *text);

/* GtkPicture (native image widget) */
GtkWidget *birch_gtk_image_new(void);
void birch_gtk_image_set_from_file(GtkWidget *image, const char *path);
void birch_gtk_image_set_from_uri(GtkWidget *image, const char *uri);
void birch_gtk_image_set_from_bytes(GtkWidget *image, const unsigned char *data, size_t len);
void birch_gtk_image_clear(GtkWidget *image);
void birch_gtk_image_set_content_fit(GtkWidget *image, int fit);
void birch_gtk_image_set_alternative_text(GtkWidget *image, const char *text);
int birch_gtk_fetch_uri_bytes(
    const char *uri,
    const char *const *headers,
    size_t header_count,
    unsigned char **out_data,
    size_t *out_len
);
void birch_gtk_free_bytes(unsigned char *data);
int birch_gtk_image_get_texture_size(GtkWidget *image, int *width_out, int *height_out);
void birch_gtk_image_set_from_texture(GtkWidget *image, void *texture);

/* Font registration via Fontconfig (weak-linked; no-ops when unavailable) */
char *birch_gtk_font_register_file(const char *path, const char *family_hint);
char *birch_gtk_font_register_bytes(const unsigned char *data, size_t len, const char *family_hint);
char *birch_gtk_font_family_from_pango_font(void *font);
void birch_gtk_free_string(char *s);
void birch_gtk_label_set_text(GtkWidget *label, const char *text);
const char *birch_gtk_label_get_text(GtkWidget *label);
void birch_gtk_label_set_align(GtkWidget *label, int align);
void birch_gtk_label_set_wrap(GtkWidget *label, int wrap);

GtkWidget *birch_gtk_button_new(void);
void birch_gtk_button_set_child(GtkWidget *button, GtkWidget *child);
uint64_t birch_gtk_button_on_clicked(
    GtkWidget *button,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void birch_gtk_button_emit_clicked(GtkWidget *button);

GtkWidget *birch_gtk_switch_new(void);
void birch_gtk_switch_set_active(GtkWidget *sw, int active);
int birch_gtk_switch_get_active(GtkWidget *sw);
uint64_t birch_gtk_switch_on_state_set(
    GtkWidget *sw,
    BirchGtkBoolArgFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);

GtkWidget *birch_gtk_check_button_new(void);
void birch_gtk_check_button_set_active(GtkWidget *btn, int active);
int birch_gtk_check_button_get_active(GtkWidget *btn);
void birch_gtk_check_button_set_group(GtkWidget *btn, GtkWidget *group);
uint64_t birch_gtk_check_button_on_toggled(
    GtkWidget *btn,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);

GtkWidget *birch_gtk_hbox_new(int spacing);
void birch_gtk_box_append(GtkWidget *box, GtkWidget *child);
void birch_gtk_box_insert_after(GtkWidget *box, GtkWidget *child, GtkWidget *previous_sibling);
void birch_gtk_box_remove(GtkWidget *box, GtkWidget *child);
void birch_gtk_box_reorder_after(GtkWidget *box, GtkWidget *child, GtkWidget *previous_sibling);

/* Text editors and GTK input settings */
#define BIRCH_GTK_INPUT_PURPOSE_FREE_FORM 0
#define BIRCH_GTK_INPUT_PURPOSE_DIGITS 2
#define BIRCH_GTK_INPUT_PURPOSE_NUMBER 3
#define BIRCH_GTK_INPUT_PURPOSE_PHONE 4
#define BIRCH_GTK_INPUT_PURPOSE_URL 5
#define BIRCH_GTK_INPUT_PURPOSE_EMAIL 6
#define BIRCH_GTK_INPUT_PURPOSE_PASSWORD 8
#define BIRCH_GTK_INPUT_PURPOSE_PIN 9

#define BIRCH_GTK_INPUT_HINT_NONE 0
#define BIRCH_GTK_INPUT_HINT_SPELLCHECK (1 << 0)
#define BIRCH_GTK_INPUT_HINT_NO_SPELLCHECK (1 << 1)
#define BIRCH_GTK_INPUT_HINT_WORD_COMPLETION (1 << 2)
#define BIRCH_GTK_INPUT_HINT_UPPERCASE_CHARS (1 << 4)
#define BIRCH_GTK_INPUT_HINT_UPPERCASE_WORDS (1 << 5)
#define BIRCH_GTK_INPUT_HINT_UPPERCASE_SENTENCES (1 << 6)
#define BIRCH_GTK_INPUT_HINT_PRIVATE (1 << 11)

#define BIRCH_GTK_WRAP_NONE 0
#define BIRCH_GTK_WRAP_CHAR 1
#define BIRCH_GTK_WRAP_WORD 2
#define BIRCH_GTK_WRAP_WORD_CHAR 3

GtkWidget *birch_gtk_entry_new(void);
void birch_gtk_entry_set_text(GtkWidget *entry, const char *text);
const char *birch_gtk_entry_get_text(GtkWidget *entry);
void birch_gtk_entry_set_placeholder(GtkWidget *entry, const char *text);
void birch_gtk_entry_set_visibility(GtkWidget *entry, int visible);
int birch_gtk_entry_get_visibility(GtkWidget *entry);
void birch_gtk_entry_set_editable(GtkWidget *entry, int editable);
int birch_gtk_entry_get_editable(GtkWidget *entry);
void birch_gtk_entry_set_alignment(GtkWidget *entry, float alignment);
void birch_gtk_entry_set_input_purpose(GtkWidget *entry, int purpose);
int birch_gtk_entry_get_input_purpose(GtkWidget *entry);
void birch_gtk_entry_set_input_hints(GtkWidget *entry, int hints);
int birch_gtk_entry_get_input_hints(GtkWidget *entry);
void birch_gtk_entry_set_position(GtkWidget *entry, int position);
void birch_gtk_entry_select_region(GtkWidget *entry, int anchor, int cursor);
void birch_gtk_entry_emit_activate(GtkWidget *entry);
GtkWidget *birch_gtk_text_view_new(void);
void birch_gtk_text_view_set_text(GtkWidget *view, const char *text);
/* Owned UTF-8 result. Release with birch_gtk_text_free. */
char *birch_gtk_text_view_get_text(GtkWidget *view);
void birch_gtk_text_free(char *text);
void birch_gtk_text_view_set_placeholder(GtkWidget *view, const char *text);
void birch_gtk_text_view_set_editable(GtkWidget *view, int editable);
int birch_gtk_text_view_get_editable(GtkWidget *view);
void birch_gtk_text_view_set_alignment(GtkWidget *view, float alignment);
void birch_gtk_text_view_set_wrap_mode(GtkWidget *view, int mode);
void birch_gtk_text_view_set_input_purpose(GtkWidget *view, int purpose);
int birch_gtk_text_view_get_input_purpose(GtkWidget *view);
void birch_gtk_text_view_set_input_hints(GtkWidget *view, int hints);
int birch_gtk_text_view_get_input_hints(GtkWidget *view);
int birch_gtk_text_view_get_line_height(GtkWidget *view);
int birch_gtk_text_view_count_lines(GtkWidget *view, const char *displayed_text, int width_px, float letter_spacing_px);
void birch_gtk_editor_get_selection(GtkWidget *editor, int *anchor, int *cursor);
void birch_gtk_editor_select_region(GtkWidget *editor, int anchor, int cursor);
void birch_gtk_editor_grab_focus(GtkWidget *editor);
void *birch_gtk_editor_connect(
    GtkWidget *editor,
    BirchGtkVoidFn changed,
    BirchGtkVoidFn selection,
    BirchGtkBoolFn activate,
    BirchGtkBoolArgFn focus,
    BirchGtkBoolArgFn preedit,
    BirchGtkVoidFn mapped,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void birch_gtk_editor_disconnect(void *bundle);
void birch_gtk_editor_emit_preedit(GtkWidget *editor, const char *text);
void birch_gtk_editor_insert_at_cursor(GtkWidget *editor, const char *text);
int birch_gtk_widget_contains_focus(GtkWidget *widget);
void birch_gtk_widget_clear_focus(GtkWidget *widget);
void birch_gtk_widget_set_accessible_label(GtkWidget *widget, const char *label);
void birch_gtk_widget_set_accessible_invalid(GtkWidget *widget, int invalid);
GtkWidget *birch_gtk_widget_get_prev_sibling(GtkWidget *widget);
void birch_gtk_widget_emit_click(GtkWidget *widget, double x, double y);

GtkWidget *birch_gtk_scrolled_window_new(void);
void birch_gtk_scrolled_window_set_child(GtkWidget *sw, GtkWidget *child);
/* Scrollbar policy: 0 = NEVER, 1 = AUTOMATIC, 2 = ALWAYS */
void birch_gtk_scrolled_window_set_policy(GtkWidget *sw, int h_policy, int v_policy);
double birch_gtk_scrolled_window_get_vscroll(GtkWidget *sw);
void birch_gtk_scrolled_window_set_vscroll(GtkWidget *sw, double value);
double birch_gtk_scrolled_window_get_hscroll(GtkWidget *sw);
void birch_gtk_scrolled_window_set_hscroll(GtkWidget *sw, double value);
uint64_t birch_gtk_scrolled_window_on_vscroll_changed(
    GtkWidget *sw,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void birch_gtk_scrolled_window_disconnect_vscroll(GtkWidget *sw, uint64_t handler_id);
uint64_t birch_gtk_scrolled_window_on_hscroll_changed(
    GtkWidget *sw,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void birch_gtk_scrolled_window_disconnect_hscroll(GtkWidget *sw, uint64_t handler_id);

/* CSS providers */
GdkDisplay *birch_gtk_widget_get_display(GtkWidget *widget);
GdkDisplay *birch_gtk_display_get_default(void);
GtkCssProvider *birch_gtk_css_provider_new(void);
void birch_gtk_css_provider_load_string(GtkCssProvider *provider, const char *css);
int birch_gtk_css_provider_load_path(GtkCssProvider *provider, const char *path);
void birch_gtk_display_add_css_provider(
    GdkDisplay *display,
    GtkCssProvider *provider,
    unsigned int priority
);
void birch_gtk_display_remove_css_provider(GdkDisplay *display, GtkCssProvider *provider);

/* Frame clock & GLib main loop */
uint32_t birch_gtk_widget_add_tick_callback(
    GtkWidget *widget,
    BirchGtkTickFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
void birch_gtk_widget_remove_tick_callback(GtkWidget *widget, uint32_t id);
int64_t birch_gtk_frame_clock_get_frame_time_nanos(GdkFrameClock *clock);
int64_t birch_gtk_monotonic_time_nanos(void);
uint32_t birch_gtk_idle_add(BirchGtkSourceFn cb, void *user_data, BirchGtkDestroyFn destroy);
uint32_t birch_gtk_timeout_add(
    uint32_t interval_ms,
    BirchGtkSourceFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);
int birch_gtk_source_remove(uint32_t source_id);
int birch_gtk_main_context_iteration(int may_block);

/* Device theme / GtkSettings */
GtkSettings *birch_gtk_settings_get_default(void);
int birch_gtk_settings_is_dark(GtkSettings *settings);
uint64_t birch_gtk_settings_on_theme_change(
    GtkSettings *settings,
    const char *prop_name,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
);

#endif
