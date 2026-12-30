#ifndef BIRCH_GTK_BRIDGE_IMPL_H
#define BIRCH_GTK_BRIDGE_IMPL_H

#define BIRCH_GTK_HAS_REAL_TYPES 1
#include <gtk/gtk.h>
#include <glib/gstdio.h>
#include <ctype.h>
#include <math.h>
#include <string.h>
#if !defined(_WIN32)
#include <dlfcn.h>
#endif

/* -------------------------------------------------------------------------
 * Custom GtkWidget subclass: BirchGtkContainer
 * ------------------------------------------------------------------------- */

#define BIRCH_TYPE_GTK_CONTAINER (birch_gtk_container_get_type())
G_DECLARE_FINAL_TYPE(BirchGtkContainer, birch_gtk_container, BIRCH, GTK_CONTAINER, GtkWidget)

struct _BirchGtkContainer {
    GtkWidget parent_instance;
    BirchGtkMeasureFn measure_cb;
    BirchGtkAllocateFn allocate_cb;
    void *user_data;
};

G_DEFINE_TYPE(BirchGtkContainer, birch_gtk_container, GTK_TYPE_WIDGET)

static void birch_gtk_container_dispose(GObject *object) {
    BirchGtkContainer *self = BIRCH_GTK_CONTAINER(object);
    self->measure_cb = NULL;
    self->allocate_cb = NULL;
    self->user_data = NULL;

    GtkWidget *child;
    while ((child = gtk_widget_get_first_child(GTK_WIDGET(object))) != NULL) {
        gtk_widget_unparent(child);
    }

    G_OBJECT_CLASS(birch_gtk_container_parent_class)->dispose(object);
}

static void birch_gtk_container_measure(
    GtkWidget *widget,
    GtkOrientation orientation,
    int for_size,
    int *minimum,
    int *natural,
    int *minimum_baseline,
    int *natural_baseline
) {
    BirchGtkContainer *self = BIRCH_GTK_CONTAINER(widget);
    int min_v = 0;
    int nat_v = 0;
    if (self->measure_cb != NULL) {
        self->measure_cb(widget, (int)orientation, for_size, &min_v, &nat_v, self->user_data);
    }
    if (min_v < 0) min_v = 0;
    if (nat_v < min_v) nat_v = min_v;
    if (minimum) *minimum = min_v;
    if (natural) *natural = nat_v;
    if (minimum_baseline) *minimum_baseline = -1;
    if (natural_baseline) *natural_baseline = -1;
}

static void birch_gtk_container_size_allocate(
    GtkWidget *widget,
    int width,
    int height,
    int baseline
) {
    (void)baseline;
    BirchGtkContainer *self = BIRCH_GTK_CONTAINER(widget);
    if (self->allocate_cb != NULL) {
        self->allocate_cb(widget, width, height, self->user_data);
    }
}

static GtkSizeRequestMode birch_gtk_container_get_request_mode(GtkWidget *widget) {
    (void)widget;
    return GTK_SIZE_REQUEST_CONSTANT_SIZE;
}

static void birch_gtk_container_class_init(BirchGtkContainerClass *klass) {
    GObjectClass *object_class = G_OBJECT_CLASS(klass);
    GtkWidgetClass *widget_class = GTK_WIDGET_CLASS(klass);

    object_class->dispose = birch_gtk_container_dispose;
    widget_class->measure = birch_gtk_container_measure;
    widget_class->size_allocate = birch_gtk_container_size_allocate;
    widget_class->get_request_mode = birch_gtk_container_get_request_mode;

    gtk_widget_class_set_css_name(widget_class, "birch-node");
    gtk_widget_class_set_accessible_role(widget_class, GTK_ACCESSIBLE_ROLE_GENERIC);
}

static void birch_gtk_container_init(BirchGtkContainer *self) {
    self->measure_cb = NULL;
    self->allocate_cb = NULL;
    self->user_data = NULL;
}

/* -------------------------------------------------------------------------
 * Callback trampolines
 * ------------------------------------------------------------------------- */

typedef struct {
    BirchGtkVoidFn void_fn;
    BirchGtkBoolFn bool_fn;
    BirchGtkBoolArgFn bool_arg_fn;
    BirchGtkSourceFn source_fn;
    BirchGtkTickFn tick_fn;
    BirchGtkClickFn click_fn;
    gboolean field_tap;
    BirchGtkKeyFn key_fn;
    BirchGtkDestroyFn destroy_fn;
    void *user_data;
} BirchClosure;

static void birch_closure_destroy_notify(gpointer data) {
    BirchClosure *c = (BirchClosure *)data;
    if (!c) return;
    if (c->destroy_fn) c->destroy_fn(c->user_data);
    g_free(c);
}

static void birch_signal_closure_notify(gpointer data, GClosure *closure) {
    (void)closure;
    birch_closure_destroy_notify(data);
}

static void birch_on_activate_trampoline(GApplication *app, gpointer user_data) {
    (void)app;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->void_fn) c->void_fn(c->user_data);
}

static gboolean birch_on_close_request_trampoline(GtkWindow *window, gpointer user_data) {
    (void)window;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->bool_fn) return c->bool_fn(c->user_data) ? TRUE : FALSE;
    return FALSE;
}

static void birch_on_clicked_trampoline(GtkButton *button, gpointer user_data) {
    (void)button;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->void_fn) c->void_fn(c->user_data);
}

static gboolean birch_on_switch_state_set_trampoline(GtkSwitch *sw, gboolean state, gpointer user_data) {
    (void)sw;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->bool_arg_fn) return c->bool_arg_fn(state ? 1 : 0, c->user_data) ? TRUE : FALSE;
    return FALSE;
}

static void birch_on_check_button_toggled_trampoline(GtkCheckButton *btn, gpointer user_data) {
    (void)btn;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->void_fn) c->void_fn(c->user_data);
}

static void birch_on_adjustment_changed_trampoline(GtkAdjustment *adj, gpointer user_data) {
    (void)adj;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->void_fn) c->void_fn(c->user_data);
}

static void birch_on_notify_trampoline(GObject *obj, GParamSpec *pspec, gpointer user_data) {
    (void)obj;
    (void)pspec;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->void_fn) c->void_fn(c->user_data);
}

static void birch_on_widget_signal_trampoline(GtkWidget *widget, gpointer user_data) {
    (void)widget;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->void_fn) c->void_fn(c->user_data);
}

static gboolean birch_source_trampoline(gpointer user_data) {
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->source_fn) return c->source_fn(c->user_data) ? G_SOURCE_CONTINUE : G_SOURCE_REMOVE;
    return G_SOURCE_REMOVE;
}

static gboolean birch_tick_trampoline(GtkWidget *widget, GdkFrameClock *clock, gpointer user_data) {
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->tick_fn) return c->tick_fn(widget, clock, c->user_data) ? G_SOURCE_CONTINUE : G_SOURCE_REMOVE;
    return G_SOURCE_REMOVE;
}

static gboolean birch_widget_is_field_tap(GtkWidget *container, double x, double y);

static void birch_on_gesture_pressed_trampoline(
    GtkGestureClick *gesture,
    gint n_press,
    gdouble x,
    gdouble y,
    gpointer user_data
) {
    (void)n_press;
    BirchClosure *c = (BirchClosure *)user_data;
    if (!c || !c->click_fn) return;
    if (c->field_tap &&
        !birch_widget_is_field_tap(gtk_event_controller_get_widget(GTK_EVENT_CONTROLLER(gesture)), x, y)) {
        return;
    }
    gtk_gesture_set_state(GTK_GESTURE(gesture), GTK_EVENT_SEQUENCE_CLAIMED);
    c->click_fn((double)x, (double)y, c->user_data);
}

static gboolean birch_on_key_pressed_trampoline(
    GtkEventControllerKey *controller,
    guint keyval,
    guint keycode,
    GdkModifierType state,
    gpointer user_data
) {
    (void)controller;
    (void)keycode;
    (void)state;
    BirchClosure *c = (BirchClosure *)user_data;
    if (c && c->key_fn) return c->key_fn((uint32_t)keyval, c->user_data) ? TRUE : FALSE;
    return FALSE;
}

/* -------------------------------------------------------------------------
 * Application & Window
 * ------------------------------------------------------------------------- */

int birch_gtk_init_check(void) {
    return gtk_init_check() ? 1 : 0;
}

GtkApplication *birch_gtk_application_new(const char *application_id) {
#if GLIB_CHECK_VERSION(2, 74, 0)
    GApplicationFlags default_flags = G_APPLICATION_DEFAULT_FLAGS;
#else
    GApplicationFlags default_flags = G_APPLICATION_FLAGS_NONE;
#endif
    if (application_id != NULL && application_id[0] != '\0') {
        return gtk_application_new(application_id, default_flags);
    }
    return gtk_application_new(NULL, G_APPLICATION_NON_UNIQUE);
}

uint64_t birch_gtk_application_on_activate(
    GtkApplication *app,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->void_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint64_t)g_signal_connect_data(
        app,
        "activate",
        G_CALLBACK(birch_on_activate_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
}

int birch_gtk_application_run(GtkApplication *app) {
    return g_application_run(G_APPLICATION(app), 0, NULL);
}

void birch_gtk_application_quit(GtkApplication *app) {
    if (app) g_application_quit(G_APPLICATION(app));
}

GtkWidget *birch_gtk_window_new(void) {
    return gtk_window_new();
}

GtkWidget *birch_gtk_application_window_new(GtkApplication *app) {
    return gtk_application_window_new(app);
}

void birch_gtk_window_set_title(GtkWidget *window, const char *title) {
    gtk_window_set_title(GTK_WINDOW(window), title ? title : "");
}

void birch_gtk_window_set_default_size(GtkWidget *window, int width, int height) {
    gtk_window_set_default_size(GTK_WINDOW(window), width, height);
}

void birch_gtk_window_set_child(GtkWidget *window, GtkWidget *child) {
    gtk_window_set_child(GTK_WINDOW(window), child);
}

void birch_gtk_window_present(GtkWidget *window) {
    gtk_window_present(GTK_WINDOW(window));
}

void birch_gtk_window_close(GtkWidget *window) {
    gtk_window_close(GTK_WINDOW(window));
}

uint64_t birch_gtk_window_on_close_request(
    GtkWidget *window,
    BirchGtkBoolFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->bool_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint64_t)g_signal_connect_data(
        window,
        "close-request",
        G_CALLBACK(birch_on_close_request_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
}

int birch_gtk_widget_get_width(GtkWidget *widget) {
    return widget ? gtk_widget_get_width(widget) : 0;
}

int birch_gtk_widget_get_height(GtkWidget *widget) {
    return widget ? gtk_widget_get_height(widget) : 0;
}

int birch_gtk_widget_get_mapped(GtkWidget *widget) {
    return (widget && gtk_widget_get_mapped(widget)) ? 1 : 0;
}

static uint64_t birch_connect_widget_signal(
    GtkWidget *widget,
    const char *signal_name,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!widget || !signal_name) {
        if (destroy) destroy(user_data);
        return 0ULL;
    }
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->void_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint64_t)g_signal_connect_data(
        widget,
        signal_name,
        G_CALLBACK(birch_on_widget_signal_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
}

uint64_t birch_gtk_widget_on_map(
    GtkWidget *widget,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    return birch_connect_widget_signal(widget, "map", cb, user_data, destroy);
}

uint64_t birch_gtk_widget_on_unmap(
    GtkWidget *widget,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    return birch_connect_widget_signal(widget, "unmap", cb, user_data, destroy);
}

void birch_gtk_widget_set_expand(GtkWidget *widget, int hexpand, int vexpand) {
    if (!widget) return;
    gtk_widget_set_hexpand(widget, hexpand ? TRUE : FALSE);
    gtk_widget_set_vexpand(widget, vexpand ? TRUE : FALSE);
}

/* -------------------------------------------------------------------------
 * GObject refcounting & signals
 * ------------------------------------------------------------------------- */

void *birch_gtk_object_ref_sink(void *obj) {
    return obj ? g_object_ref_sink(obj) : NULL;
}

void *birch_gtk_object_ref(void *obj) {
    return obj ? g_object_ref(obj) : NULL;
}

void birch_gtk_object_unref(void *obj) {
    if (obj) g_object_unref(obj);
}

uint32_t birch_gtk_object_ref_count(void *obj) {
    if (!obj) return 0u;
    return (uint32_t)G_OBJECT(obj)->ref_count;
}

void birch_gtk_signal_disconnect(void *instance, uint64_t handler_id) {
    if (instance && handler_id != 0 && g_signal_handler_is_connected(instance, (gulong)handler_id)) {
        g_signal_handler_disconnect(instance, (gulong)handler_id);
    }
}

/* -------------------------------------------------------------------------
 * Custom container & widget tree
 * ------------------------------------------------------------------------- */

GtkWidget *birch_gtk_container_new(
    BirchGtkMeasureFn measure_cb,
    BirchGtkAllocateFn allocate_cb,
    void *user_data
) {
    BirchGtkContainer *container = (BirchGtkContainer *)g_object_new(BIRCH_TYPE_GTK_CONTAINER, NULL);
    container->measure_cb = measure_cb;
    container->allocate_cb = allocate_cb;
    container->user_data = user_data;
    return GTK_WIDGET(container);
}

void birch_gtk_container_clear_callbacks(GtkWidget *container) {
    if (!container || !BIRCH_IS_GTK_CONTAINER(container)) return;
    BirchGtkContainer *self = BIRCH_GTK_CONTAINER(container);
    self->measure_cb = NULL;
    self->allocate_cb = NULL;
    self->user_data = NULL;
}

void birch_gtk_widget_insert_after(GtkWidget *child, GtkWidget *parent, GtkWidget *previous_sibling) {
    if (!child || !parent) return;
    gtk_widget_insert_after(child, parent, previous_sibling);
}

void birch_gtk_widget_unparent(GtkWidget *child) {
    if (!child) return;
    GtkWidget *parent = gtk_widget_get_parent(child);
    if (!parent) return;
    if (GTK_IS_BUTTON(parent)) {
        gtk_button_set_child(GTK_BUTTON(parent), NULL);
    } else if (GTK_IS_BOX(parent)) {
        gtk_box_remove(GTK_BOX(parent), child);
    } else if (GTK_IS_SCROLLED_WINDOW(parent)) {
        gtk_scrolled_window_set_child(GTK_SCROLLED_WINDOW(parent), NULL);
    } else if (GTK_IS_WINDOW(parent)) {
        gtk_window_set_child(GTK_WINDOW(parent), NULL);
    } else {
        gtk_widget_unparent(child);
    }
}

GtkWidget *birch_gtk_widget_get_parent(GtkWidget *widget) {
    return widget ? gtk_widget_get_parent(widget) : NULL;
}

void birch_gtk_widget_allocate_child(
    GtkWidget *child,
    float x,
    float y,
    float width,
    float height,
    float scale_x,
    float scale_y
) {
    if (!child || !gtk_widget_should_layout(child)) return;

    int w = (int)roundf(width);
    int h = (int)roundf(height);
    if (w < 0) w = 0;
    if (h < 0) h = 0;

    int min_w = 0, nat_w = 0;
    int min_h = 0, nat_h = 0;
    gtk_widget_measure(child, GTK_ORIENTATION_HORIZONTAL, -1, &min_w, &nat_w, NULL, NULL);
    if (w < min_w) w = min_w;
    gtk_widget_measure(child, GTK_ORIENTATION_VERTICAL, w, &min_h, &nat_h, NULL, NULL);
    if (h < min_h) h = min_h;

    graphene_point_t pt = GRAPHENE_POINT_INIT(x, y);
    GskTransform *transform = gsk_transform_translate(NULL, &pt);
    if (scale_x != 1.0f || scale_y != 1.0f) {
        float cx = (float)w * 0.5f;
        float cy = (float)h * 0.5f;
        graphene_point_t to_center = GRAPHENE_POINT_INIT(cx, cy);
        graphene_point_t from_center = GRAPHENE_POINT_INIT(-cx, -cy);
        transform = gsk_transform_translate(transform, &to_center);
        transform = gsk_transform_scale(transform, scale_x, scale_y);
        transform = gsk_transform_translate(transform, &from_center);
    }
    gtk_widget_allocate(child, w, h, -1, transform);
}

void birch_gtk_widget_measure(
    GtkWidget *widget,
    int orientation,
    int for_size,
    int *min_out,
    int *nat_out
) {
    int min_v = 0;
    int nat_v = 0;
    if (widget) {
        int clamped_for = for_size < -1 ? -1 : for_size;
        gtk_widget_measure(
            widget,
            orientation == 0 ? GTK_ORIENTATION_HORIZONTAL : GTK_ORIENTATION_VERTICAL,
            clamped_for,
            &min_v,
            &nat_v,
            NULL,
            NULL
        );
    }
    if (min_out) *min_out = min_v;
    if (nat_out) *nat_out = nat_v;
}

void birch_gtk_widget_queue_allocate(GtkWidget *widget) {
    if (widget) gtk_widget_queue_allocate(widget);
}

void birch_gtk_widget_queue_resize(GtkWidget *widget) {
    if (widget) gtk_widget_queue_resize(widget);
}

void birch_gtk_widget_set_opacity(GtkWidget *widget, double opacity) {
    if (widget) gtk_widget_set_opacity(widget, opacity);
}

void birch_gtk_widget_set_sensitive(GtkWidget *widget, int sensitive) {
    if (widget) gtk_widget_set_sensitive(widget, sensitive ? TRUE : FALSE);
}

void birch_gtk_widget_set_overflow_hidden(GtkWidget *widget, int hidden) {
    if (widget) gtk_widget_set_overflow(widget, hidden ? GTK_OVERFLOW_HIDDEN : GTK_OVERFLOW_VISIBLE);
}

void birch_gtk_widget_set_name(GtkWidget *widget, const char *name) {
    if (widget) gtk_widget_set_name(widget, name);
}

void birch_gtk_widget_add_css_class(GtkWidget *widget, const char *css_class) {
    if (widget && css_class) gtk_widget_add_css_class(widget, css_class);
}

void birch_gtk_widget_remove_css_class(GtkWidget *widget, const char *css_class) {
    if (widget && css_class) gtk_widget_remove_css_class(widget, css_class);
}

int birch_gtk_widget_has_css_class(GtkWidget *widget, const char *css_class) {
    if (!widget || !css_class) return 0;
    return gtk_widget_has_css_class(widget, css_class) ? 1 : 0;
}

static GtkAlign birch_to_gtk_align(int align) {
    switch (align) {
        case 1: return GTK_ALIGN_START;
        case 2: return GTK_ALIGN_CENTER;
        case 3: return GTK_ALIGN_END;
        default: return GTK_ALIGN_FILL;
    }
}

void birch_gtk_widget_set_align(GtkWidget *widget, int halign, int valign) {
    if (!widget) return;
    gtk_widget_set_halign(widget, birch_to_gtk_align(halign));
    gtk_widget_set_valign(widget, birch_to_gtk_align(valign));
}

int birch_gtk_widget_is_rtl(GtkWidget *widget) {
    return (widget && gtk_widget_get_direction(widget) == GTK_TEXT_DIR_RTL) ? 1 : 0;
}

void birch_gtk_widget_set_direction(GtkWidget *widget, int dir) {
    if (!widget) return;
    GtkTextDirection gtk_dir = GTK_TEXT_DIR_NONE;
    if (dir == 1) gtk_dir = GTK_TEXT_DIR_LTR;
    else if (dir == 2) gtk_dir = GTK_TEXT_DIR_RTL;
    gtk_widget_set_direction(widget, gtk_dir);
}

int birch_gtk_widget_compute_bounds(
    GtkWidget *widget,
    GtkWidget *target,
    float *x_out,
    float *y_out,
    float *w_out,
    float *h_out
) {
    if (!widget || !target) return 0;
    graphene_rect_t bounds;
    if (!gtk_widget_compute_bounds(widget, target, &bounds)) return 0;
    if (x_out) *x_out = bounds.origin.x;
    if (y_out) *y_out = bounds.origin.y;
    if (w_out) *w_out = bounds.size.width;
    if (h_out) *h_out = bounds.size.height;
    return 1;
}

/* -------------------------------------------------------------------------
 * Leaf & native widgets
 * ------------------------------------------------------------------------- */

GtkWidget *birch_gtk_label_new(const char *text) {
    return gtk_label_new(text ? text : "");
}

GtkWidget *birch_gtk_image_new(void) {
    return gtk_picture_new();
}

#define BIRCH_MAX_IMAGE_BYTES (32u * 1024u * 1024u)

#if !defined(_WIN32)
typedef void BirchCurlSlist;
typedef void *(*BirchCurlEasyInitFn)(void);
typedef int (*BirchCurlEasySetoptFn)(void *curl, int option, ...);
typedef int (*BirchCurlEasyPerformFn)(void *curl);
typedef void (*BirchCurlEasyCleanupFn)(void *curl);
typedef BirchCurlSlist *(*BirchCurlSlistAppendFn)(BirchCurlSlist *list, const char *string);
typedef void (*BirchCurlSlistFreeAllFn)(BirchCurlSlist *list);

typedef struct {
    void *handle;
    BirchCurlEasyInitFn easy_init;
    BirchCurlEasySetoptFn easy_setopt;
    BirchCurlEasyPerformFn easy_perform;
    BirchCurlEasyCleanupFn easy_cleanup;
    BirchCurlSlistAppendFn slist_append;
    BirchCurlSlistFreeAllFn slist_free_all;
} BirchCurlApi;

static BirchCurlApi birch_curl_api = {0};

static int birch_ensure_curl_api(void) {
    static gsize init_guard = 0;
    if (g_once_init_enter(&init_guard)) {
#if defined(__APPLE__)
        void *h = dlopen("libcurl.4.dylib", RTLD_LAZY | RTLD_LOCAL);
        if (!h) h = dlopen("libcurl.dylib", RTLD_LAZY | RTLD_LOCAL);
#else
        void *h = dlopen("libcurl.so.4", RTLD_LAZY | RTLD_LOCAL);
        if (!h) h = dlopen("libcurl.so", RTLD_LAZY | RTLD_LOCAL);
#endif
        if (h) {
            BirchCurlEasyInitFn p_init = (BirchCurlEasyInitFn)dlsym(h, "curl_easy_init");
            BirchCurlEasySetoptFn p_setopt = (BirchCurlEasySetoptFn)dlsym(h, "curl_easy_setopt");
            BirchCurlEasyPerformFn p_perform = (BirchCurlEasyPerformFn)dlsym(h, "curl_easy_perform");
            BirchCurlEasyCleanupFn p_cleanup = (BirchCurlEasyCleanupFn)dlsym(h, "curl_easy_cleanup");
            BirchCurlSlistAppendFn p_slist_append = (BirchCurlSlistAppendFn)dlsym(h, "curl_slist_append");
            BirchCurlSlistFreeAllFn p_slist_free_all = (BirchCurlSlistFreeAllFn)dlsym(h, "curl_slist_free_all");
            if (p_init && p_setopt && p_perform && p_cleanup && p_slist_append && p_slist_free_all) {
                birch_curl_api.handle = h;
                birch_curl_api.easy_init = p_init;
                birch_curl_api.easy_setopt = p_setopt;
                birch_curl_api.easy_perform = p_perform;
                birch_curl_api.easy_cleanup = p_cleanup;
                birch_curl_api.slist_append = p_slist_append;
                birch_curl_api.slist_free_all = p_slist_free_all;
            } else {
                dlclose(h);
            }
        }
        g_once_init_leave(&init_guard, 1);
    }
    return birch_curl_api.easy_init != NULL;
}

static size_t birch_curl_write_cb(void *contents, size_t size, size_t nmemb, void *userp) {
    if (!contents || !userp) return 0;
    if (size != 0 && nmemb > ((size_t)-1) / size) return 0;
    size_t chunk = size * nmemb;
    if (chunk == 0) return 0;
    GByteArray *arr = (GByteArray *)userp;
    if (chunk > (size_t)BIRCH_MAX_IMAGE_BYTES || (size_t)arr->len > (size_t)BIRCH_MAX_IMAGE_BYTES - chunk) {
        return 0;
    }
    g_byte_array_append(arr, (const guint8 *)contents, (guint)chunk);
    return chunk;
}
#endif

int birch_gtk_fetch_uri_bytes(
    const char *uri,
    const char *const *headers,
    size_t header_count,
    unsigned char **out_data,
    size_t *out_len
) {
    if (out_data) *out_data = NULL;
    if (out_len) *out_len = 0;
    if (!uri || !*uri || !out_data || !out_len) return 0;

#if !defined(_WIN32)
    if ((g_ascii_strncasecmp(uri, "http://", 7) == 0 || g_ascii_strncasecmp(uri, "https://", 8) == 0) &&
        birch_ensure_curl_api()) {
        void *easy = birch_curl_api.easy_init();
        if (!easy) return 0;
        GByteArray *arr = g_byte_array_new();
        BirchCurlSlist *slist = NULL;
        for (size_t i = 0; i < header_count; i++) {
            if (headers && headers[i] && *headers[i]) {
                slist = birch_curl_api.slist_append(slist, headers[i]);
            }
        }
        birch_curl_api.easy_setopt(easy, 10002 /* CURLOPT_URL */, uri);
        birch_curl_api.easy_setopt(easy, 20011 /* CURLOPT_WRITEFUNCTION */, birch_curl_write_cb);
        birch_curl_api.easy_setopt(easy, 10001 /* CURLOPT_WRITEDATA */, (void *)arr);
        birch_curl_api.easy_setopt(easy, 52 /* CURLOPT_FOLLOWLOCATION */, 1L);
        birch_curl_api.easy_setopt(easy, 68 /* CURLOPT_MAXREDIRS */, 10L);
        birch_curl_api.easy_setopt(easy, 78 /* CURLOPT_CONNECTTIMEOUT */, 15L);
        birch_curl_api.easy_setopt(easy, 13 /* CURLOPT_TIMEOUT */, 30L);
        birch_curl_api.easy_setopt(easy, 45 /* CURLOPT_FAILONERROR */, 1L);
        birch_curl_api.easy_setopt(easy, 99 /* CURLOPT_NOSIGNAL */, 1L);
        birch_curl_api.easy_setopt(easy, 10018 /* CURLOPT_USERAGENT */, "BirchGTK/1.0");
        if (slist) {
            birch_curl_api.easy_setopt(easy, 10023 /* CURLOPT_HTTPHEADER */, (void *)slist);
        }
        int rc = birch_curl_api.easy_perform(easy);
        birch_curl_api.easy_cleanup(easy);
        if (slist) birch_curl_api.slist_free_all(slist);
        if (rc == 0 && arr->len > 0 && arr->len <= (guint)BIRCH_MAX_IMAGE_BYTES) {
            size_t len = (size_t)arr->len;
            *out_data = (unsigned char *)g_byte_array_free(arr, FALSE);
            *out_len = len;
            return 1;
        }
        g_byte_array_free(arr, TRUE);
        return 0;
    }
#else
    (void)headers;
    (void)header_count;
#endif

    GFile *file = g_file_new_for_uri(uri);
    if (!file) return 0;
    GError *err = NULL;
    GBytes *gbytes = g_file_load_bytes(file, NULL, NULL, &err);
    g_object_unref(file);
    if (err) g_error_free(err);
    if (!gbytes) return 0;
    gsize glen = 0;
    gconstpointer raw = g_bytes_get_data(gbytes, &glen);
    if (!raw || glen == 0 || glen > (gsize)BIRCH_MAX_IMAGE_BYTES) {
        g_bytes_unref(gbytes);
        return 0;
    }
    unsigned char *copy = (unsigned char *)g_malloc(glen);
    if (!copy) {
        g_bytes_unref(gbytes);
        return 0;
    }
    memcpy(copy, raw, glen);
    g_bytes_unref(gbytes);
    *out_data = copy;
    *out_len = (size_t)glen;
    return 1;
}

void birch_gtk_free_bytes(unsigned char *data) {
    if (data) g_free(data);
}

void birch_gtk_image_set_from_file(GtkWidget *image, const char *path) {
    if (!image) return;
    GtkPicture *pic = GTK_PICTURE(image);
    if (!path || !*path || !g_file_test(path, G_FILE_TEST_IS_REGULAR)) {
        gtk_picture_set_paintable(pic, NULL);
        return;
    }
    gchar *contents = NULL;
    gsize length = 0;
    GError *err = NULL;
    if (g_file_get_contents(path, &contents, &length, &err)) {
        if (contents && length > 0 && length <= (gsize)BIRCH_MAX_IMAGE_BYTES) {
            GBytes *bytes = g_bytes_new_take(contents, length);
            GError *tex_err = NULL;
            GdkTexture *tex = gdk_texture_new_from_bytes(bytes, &tex_err);
            g_bytes_unref(bytes);
            if (tex) {
                gtk_picture_set_paintable(pic, GDK_PAINTABLE(tex));
                g_object_unref(tex);
                return;
            }
            if (tex_err) g_error_free(tex_err);
        } else {
            g_free(contents);
        }
    }
    if (err) g_error_free(err);
    gtk_picture_set_filename(pic, path);
}

void birch_gtk_image_set_from_uri(GtkWidget *image, const char *uri) {
    if (!image) return;
    unsigned char *data = NULL;
    size_t len = 0;
    if (birch_gtk_fetch_uri_bytes(uri, NULL, 0, &data, &len) && data && len > 0) {
        birch_gtk_image_set_from_bytes(image, data, len);
        birch_gtk_free_bytes(data);
    } else {
        birch_gtk_image_clear(image);
    }
}

void birch_gtk_image_set_from_bytes(GtkWidget *image, const unsigned char *data, size_t len) {
    if (!image) return;
    GtkPicture *pic = GTK_PICTURE(image);
    if (!data || len == 0) {
        gtk_picture_set_paintable(pic, NULL);
        return;
    }
    GBytes *bytes = g_bytes_new(data, len);
    GError *err = NULL;
    GdkTexture *tex = gdk_texture_new_from_bytes(bytes, &err);
    g_bytes_unref(bytes);
    if (tex) {
        gtk_picture_set_paintable(pic, GDK_PAINTABLE(tex));
        g_object_unref(tex);
    } else {
        gtk_picture_set_paintable(pic, NULL);
        if (err) g_error_free(err);
    }
}

int birch_gtk_image_get_texture_size(GtkWidget *image, int *width_out, int *height_out) {
    if (width_out) *width_out = 0;
    if (height_out) *height_out = 0;
    if (!image) return 0;
    GdkPaintable *p = gtk_picture_get_paintable(GTK_PICTURE(image));
    if (!p || !GDK_IS_TEXTURE(p)) return 0;
    GdkTexture *tex = GDK_TEXTURE(p);
    if (width_out) *width_out = gdk_texture_get_width(tex);
    if (height_out) *height_out = gdk_texture_get_height(tex);
    return 1;
}

void birch_gtk_image_clear(GtkWidget *image) {
    gtk_picture_set_paintable(GTK_PICTURE(image), NULL);
}

void birch_gtk_image_set_content_fit(GtkWidget *image, int fit) {
    gtk_picture_set_content_fit(GTK_PICTURE(image), (GtkContentFit)fit);
}

void birch_gtk_image_set_alternative_text(GtkWidget *image, const char *text) {
    gtk_picture_set_alternative_text(GTK_PICTURE(image), text);
}

void birch_gtk_image_set_from_texture(GtkWidget *image, void *texture) {
    if (!image) return;
    GtkPicture *pic = GTK_PICTURE(image);
    if (texture && GDK_IS_TEXTURE(texture)) {
        gtk_picture_set_paintable(pic, GDK_PAINTABLE((GdkTexture *)texture));
    } else {
        gtk_picture_set_paintable(pic, NULL);
    }
}

/* Fontconfig is weak-linked: GTK4 bundles on some platforms ship without it,
 * and a missing symbol must degrade to "use the family hint" rather than
 * failing to link the whole binary.
 *
 * The declarations must match <fontconfig/fontconfig.h> exactly — they are
 * hand-written because the cinterop include paths carry GTK4/Pango headers but
 * not fontconfig's. Verified against fontconfig 2.x:
 *   FcBool FcConfigAppFontAddFile (FcConfig *config, const FcChar8 *file);
 *   FcBool FcConfigBuildFonts    (FcConfig *config);
 *   FcFontSet *FcConfigGetFonts  (FcConfig *config, FcSetName set);
 *   FcResult FcPatternGetString  (const FcPattern *p, const char *object, int n, FcChar8 **s);
 * `FcBool` is `int`, `FcChar8` is `unsigned char`, `FcResultMatch` is 0, and
 * `FcSetName` is an enum (`FcSetApplication == 1`). `FcFontSet` is a public,
 * stable struct: { int nfont; int sfont; FcPattern **fonts; } — there are no
 * exported `FcSetSize`/`FcSetEltGetPattern` symbols, so iteration goes through
 * the struct members.
 *
 * Skipped entirely when the real <fontconfig/fontconfig.h> is already in scope
 * (its include guard is `_FONTCONFIG_H_`), which would otherwise redeclare
 * `FcFontSet` with a colliding definition. */
#ifndef _FONTCONFIG_H_
typedef struct FcConfig FcConfig;
typedef struct FcPattern FcPattern;
typedef struct {
    int nfont;
    int sfont;
    FcPattern **fonts;
} FcFontSet;
#endif /* !_FONTCONFIG_H_ */

typedef struct _PangoFontMap PangoFontMap;
typedef struct _PangoFcFontMap PangoFcFontMap;

typedef FcConfig *(*BirchFcConfigGetCurrentFn)(void);
typedef int (*BirchFcConfigAppFontAddFileFn)(FcConfig *config, const unsigned char *file);
typedef int (*BirchFcConfigBuildFontsFn)(FcConfig *config);
typedef FcFontSet *(*BirchFcConfigGetFontsFn)(FcConfig *config, int set_name);
typedef int (*BirchFcPatternGetStringFn)(const FcPattern *p, const char *object, int n, unsigned char **s);
typedef PangoFontMap *(*BirchPangoCairoFontMapGetDefaultFn)(void);
typedef void (*BirchPangoFcFontMapConfigChangedFn)(PangoFcFontMap *fcfontmap);

typedef struct {
    int initialized;
    BirchFcConfigGetCurrentFn fc_config_get_current;
    BirchFcConfigAppFontAddFileFn fc_config_app_font_add_file;
    BirchFcConfigBuildFontsFn fc_config_build_fonts;
    BirchFcConfigGetFontsFn fc_config_get_fonts;
    BirchFcPatternGetStringFn fc_pattern_get_string;
    BirchPangoCairoFontMapGetDefaultFn pango_cairo_font_map_get_default;
    BirchPangoFcFontMapConfigChangedFn pango_fc_font_map_config_changed;
} BirchFontSymbols;

static BirchFontSymbols birch_font_symbols = {0};

static void birch_gtk_init_font_symbols(void) {
    if (birch_font_symbols.initialized) return;
    birch_font_symbols.initialized = 1;
#ifndef _WIN32
    void *self = dlopen(NULL, RTLD_LAZY);
    void *fc_handle = self;
    if (fc_handle && !dlsym(fc_handle, "FcConfigGetCurrent")) {
        fc_handle = NULL;
    }
    if (!fc_handle) {
#ifdef __APPLE__
        fc_handle = dlopen("libfontconfig.1.dylib", RTLD_LAZY | RTLD_LOCAL);
        if (!fc_handle) fc_handle = dlopen("libfontconfig.dylib", RTLD_LAZY | RTLD_LOCAL);
#else
        fc_handle = dlopen("libfontconfig.so.1", RTLD_LAZY | RTLD_LOCAL);
        if (!fc_handle) fc_handle = dlopen("libfontconfig.so", RTLD_LAZY | RTLD_LOCAL);
#endif
    }
    if (fc_handle) {
        birch_font_symbols.fc_config_get_current =
            (BirchFcConfigGetCurrentFn)dlsym(fc_handle, "FcConfigGetCurrent");
        birch_font_symbols.fc_config_app_font_add_file =
            (BirchFcConfigAppFontAddFileFn)dlsym(fc_handle, "FcConfigAppFontAddFile");
        birch_font_symbols.fc_config_build_fonts =
            (BirchFcConfigBuildFontsFn)dlsym(fc_handle, "FcConfigBuildFonts");
        birch_font_symbols.fc_config_get_fonts =
            (BirchFcConfigGetFontsFn)dlsym(fc_handle, "FcConfigGetFonts");
        birch_font_symbols.fc_pattern_get_string =
            (BirchFcPatternGetStringFn)dlsym(fc_handle, "FcPatternGetString");
    }
    if (self) {
        birch_font_symbols.pango_cairo_font_map_get_default =
            (BirchPangoCairoFontMapGetDefaultFn)dlsym(self, "pango_cairo_font_map_get_default");
        birch_font_symbols.pango_fc_font_map_config_changed =
            (BirchPangoFcFontMapConfigChangedFn)dlsym(self, "pango_fc_font_map_config_changed");
    }
#endif
}

static void birch_gtk_notify_pango_fontconfig_changed(void) {
    birch_gtk_init_font_symbols();
    if (!birch_font_symbols.pango_cairo_font_map_get_default ||
        !birch_font_symbols.pango_fc_font_map_config_changed) {
        return;
    }
    PangoFontMap *font_map = birch_font_symbols.pango_cairo_font_map_get_default();
    if (!font_map) return;
    GType fc_type = g_type_from_name("PangoFcFontMap");
    if (fc_type != 0 && g_type_check_instance_is_a((GTypeInstance *)font_map, fc_type)) {
        birch_font_symbols.pango_fc_font_map_config_changed((PangoFcFontMap *)font_map);
    }
}

static char *birch_gtk_font_discover_family(const char *path) {
    birch_gtk_init_font_symbols();
    if (!birch_font_symbols.fc_config_get_current ||
        !birch_font_symbols.fc_config_get_fonts ||
        !birch_font_symbols.fc_pattern_get_string) {
        return NULL;
    }
    FcConfig *config = birch_font_symbols.fc_config_get_current();
    if (!config) return NULL;
    /* FcSetApplication == 1 */
    FcFontSet *set = birch_font_symbols.fc_config_get_fonts(config, 1);
    if (!set || !set->fonts) return NULL;
    char *canon_path = g_canonicalize_filename(path, NULL);
    if (!canon_path) return NULL;
    char *result = NULL;
    for (int i = 0; i < set->nfont; i++) {
        FcPattern *pattern = set->fonts[i];
        if (!pattern) continue;
        unsigned char *file = NULL;
        /* FcResultMatch == 0 */
        if (birch_font_symbols.fc_pattern_get_string(pattern, "file", 0, &file) != 0 || !file) continue;
        char *canon_file = g_canonicalize_filename((const char *)file, NULL);
        int matched = (canon_file && strcmp(canon_file, canon_path) == 0);
        g_free(canon_file);
        if (!matched) continue;
        unsigned char *family = NULL;
        if (birch_font_symbols.fc_pattern_get_string(pattern, "family", 0, &family) == 0 && family) {
            result = g_strdup((const char *)family);
        }
        break;
    }
    g_free(canon_path);
    return result;
}

char *birch_gtk_font_register_file(const char *path, const char *family_hint) {
    if (!path || !*path) return family_hint ? g_strdup(family_hint) : NULL;
    birch_gtk_init_font_symbols();
    if (birch_font_symbols.fc_config_get_current && birch_font_symbols.fc_config_app_font_add_file) {
        FcConfig *config = birch_font_symbols.fc_config_get_current();
        if (!config) return NULL;
        if (!birch_font_symbols.fc_config_app_font_add_file(config, (const unsigned char *)path)) {
            return NULL;
        }
        if (birch_font_symbols.fc_config_build_fonts) {
            birch_font_symbols.fc_config_build_fonts(config);
        }
        char *family = birch_gtk_font_discover_family(path);
        birch_gtk_notify_pango_fontconfig_changed();
        if (family) return family;
    }
    return family_hint ? g_strdup(family_hint) : NULL;
}

static const char *birch_gtk_font_cache_dir(void) {
    static char *cached_dir = NULL;
    if (cached_dir) return cached_dir;
    const char *user_cache = g_get_user_cache_dir();
    if (user_cache && *user_cache) {
        char *dir = g_build_filename(user_cache, "birch-fonts", NULL);
        if (dir && g_mkdir_with_parents(dir, 0700) == 0) {
            cached_dir = dir;
            return cached_dir;
        }
        g_free(dir);
    }
    GError *err = NULL;
    char *tmp_dir = g_dir_make_tmp("birch-fonts-XXXXXX", &err);
    if (err) g_error_free(err);
    if (tmp_dir) {
        cached_dir = tmp_dir;
    }
    return cached_dir;
}

char *birch_gtk_font_register_bytes(const unsigned char *data, size_t len, const char *family_hint) {
    if (!data || len == 0 || len > (64u * 1024u * 1024u)) {
        return family_hint ? g_strdup(family_hint) : NULL;
    }
    const char *cache_dir = birch_gtk_font_cache_dir();
    if (!cache_dir) return family_hint ? g_strdup(family_hint) : NULL;

    /* Content-addressed private cache file: repeated registrations of the same
     * font reuse one file instead of leaking a random file per call. */
    uint64_t hash = 14695981039346656037ULL;
    for (size_t i = 0; i < len; i++) {
        hash ^= (uint64_t)data[i];
        hash *= 1099511628211ULL;
    }
    char *filename = g_strdup_printf(
        "birch-font-%016llx-%llu.ttf",
        (unsigned long long)hash,
        (unsigned long long)len
    );
    char *path = g_build_filename(cache_dir, filename, NULL);
    g_free(filename);

    int reuse_existing = 0;
    if (!g_file_test(path, G_FILE_TEST_IS_SYMLINK) && g_file_test(path, G_FILE_TEST_IS_REGULAR)) {
        GStatBuf st;
        if (g_stat(path, &st) == 0 && (size_t)st.st_size == len) {
            reuse_existing = 1;
        }
    }
    if (!reuse_existing) {
        GError *err = NULL;
        if (!g_file_set_contents(path, (const gchar *)data, (gssize)len, &err)) {
            if (err) g_error_free(err);
            g_free(path);
            return family_hint ? g_strdup(family_hint) : NULL;
        }
    }
    char *family = birch_gtk_font_register_file(path, family_hint);
    g_free(path);
    return family;
}

char *birch_gtk_font_family_from_pango_font(void *font) {
    if (!font || !PANGO_IS_FONT(font)) return NULL;
    PangoFontDescription *desc = pango_font_describe(PANGO_FONT(font));
    if (!desc) return NULL;
    const char *family = pango_font_description_get_family(desc);
    char *result = (family && *family) ? g_strdup(family) : NULL;
    pango_font_description_free(desc);
    return result;
}

void birch_gtk_free_string(char *s) {
    g_free(s);
}

void birch_gtk_label_set_text(GtkWidget *label, const char *text) {
    if (label) gtk_label_set_text(GTK_LABEL(label), text ? text : "");
}

const char *birch_gtk_label_get_text(GtkWidget *label) {
    return label ? gtk_label_get_text(GTK_LABEL(label)) : "";
}

void birch_gtk_label_set_align(GtkWidget *label, int align) {
    if (!label) return;
    GtkLabel *lbl = GTK_LABEL(label);
    if (align == 1) {
        gtk_label_set_xalign(lbl, 0.5f);
        gtk_label_set_justify(lbl, GTK_JUSTIFY_CENTER);
    } else if (align == 2) {
        gtk_label_set_xalign(lbl, 1.0f);
        gtk_label_set_justify(lbl, GTK_JUSTIFY_RIGHT);
    } else {
        gtk_label_set_xalign(lbl, 0.0f);
        gtk_label_set_justify(lbl, GTK_JUSTIFY_LEFT);
    }
}

void birch_gtk_label_set_wrap(GtkWidget *label, int wrap) {
    if (label) gtk_label_set_wrap(GTK_LABEL(label), wrap ? TRUE : FALSE);
}

GtkWidget *birch_gtk_button_new(void) {
    return gtk_button_new();
}

void birch_gtk_button_set_child(GtkWidget *button, GtkWidget *child) {
    if (button) gtk_button_set_child(GTK_BUTTON(button), child);
}

uint64_t birch_gtk_button_on_clicked(
    GtkWidget *button,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->void_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint64_t)g_signal_connect_data(
        button,
        "clicked",
        G_CALLBACK(birch_on_clicked_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
}

void birch_gtk_button_emit_clicked(GtkWidget *button) {
    if (button) g_signal_emit_by_name(button, "clicked");
}

GtkWidget *birch_gtk_switch_new(void) {
    return gtk_switch_new();
}

void birch_gtk_switch_set_active(GtkWidget *sw, int active) {
    if (!sw) return;
    gboolean desired = active ? TRUE : FALSE;
    if (gtk_switch_get_active(GTK_SWITCH(sw)) != desired) {
        gtk_switch_set_active(GTK_SWITCH(sw), desired);
    }
    if (gtk_switch_get_state(GTK_SWITCH(sw)) != desired) {
        gtk_switch_set_state(GTK_SWITCH(sw), desired);
    }
}

int birch_gtk_switch_get_active(GtkWidget *sw) {
    return (sw && gtk_switch_get_active(GTK_SWITCH(sw))) ? 1 : 0;
}

uint64_t birch_gtk_switch_on_state_set(
    GtkWidget *sw,
    BirchGtkBoolArgFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!sw) {
        if (destroy) destroy(user_data);
        return 0ULL;
    }
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->bool_arg_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint64_t)g_signal_connect_data(
        sw,
        "state-set",
        G_CALLBACK(birch_on_switch_state_set_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
}

GtkWidget *birch_gtk_check_button_new(void) {
    return gtk_check_button_new();
}

void birch_gtk_check_button_set_active(GtkWidget *btn, int active) {
    if (!btn) return;
    gboolean desired = active ? TRUE : FALSE;
    if (gtk_check_button_get_active(GTK_CHECK_BUTTON(btn)) != desired) {
        gtk_check_button_set_active(GTK_CHECK_BUTTON(btn), desired);
    }
}

int birch_gtk_check_button_get_active(GtkWidget *btn) {
    return (btn && gtk_check_button_get_active(GTK_CHECK_BUTTON(btn))) ? 1 : 0;
}

void birch_gtk_check_button_set_group(GtkWidget *btn, GtkWidget *group) {
    if (!btn) return;
    gtk_check_button_set_group(
        GTK_CHECK_BUTTON(btn),
        group ? GTK_CHECK_BUTTON(group) : NULL
    );
}

uint64_t birch_gtk_check_button_on_toggled(
    GtkWidget *btn,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!btn) {
        if (destroy) destroy(user_data);
        return 0ULL;
    }
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->void_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint64_t)g_signal_connect_data(
        btn,
        "toggled",
        G_CALLBACK(birch_on_check_button_toggled_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
}

GtkWidget *birch_gtk_hbox_new(int spacing) {
    return gtk_box_new(GTK_ORIENTATION_HORIZONTAL, spacing);
}

void birch_gtk_box_append(GtkWidget *box, GtkWidget *child) {
    if (box && child) gtk_box_append(GTK_BOX(box), child);
}

void birch_gtk_box_insert_after(GtkWidget *box, GtkWidget *child, GtkWidget *previous_sibling) {
    if (box && child) gtk_box_insert_child_after(GTK_BOX(box), child, previous_sibling);
}

void birch_gtk_box_remove(GtkWidget *box, GtkWidget *child) {
    if (box && child) gtk_box_remove(GTK_BOX(box), child);
}

void birch_gtk_box_reorder_after(GtkWidget *box, GtkWidget *child, GtkWidget *previous_sibling) {
    if (box && child) gtk_box_reorder_child_after(GTK_BOX(box), child, previous_sibling);
}

static void birch_editor_set_text(GtkWidget *editor, const char *text);
static GtkWidget *birch_editor_signal_widget(GtkWidget *editor);

GtkWidget *birch_gtk_entry_new(void) {
    return gtk_entry_new();
}

void birch_gtk_entry_set_text(GtkWidget *entry, const char *text) {
    birch_editor_set_text(entry, text);
}

const char *birch_gtk_entry_get_text(GtkWidget *entry) {
    return gtk_editable_get_text(GTK_EDITABLE(entry));
}

void birch_gtk_entry_set_placeholder(GtkWidget *entry, const char *text) {
    gtk_entry_set_placeholder_text(GTK_ENTRY(entry), text);
}

void birch_gtk_entry_set_visibility(GtkWidget *entry, int visible) {
    gtk_entry_set_visibility(GTK_ENTRY(entry), visible);
}

int birch_gtk_entry_get_visibility(GtkWidget *entry) {
    return gtk_entry_get_visibility(GTK_ENTRY(entry));
}

void birch_gtk_entry_set_editable(GtkWidget *entry, int editable) {
    gtk_editable_set_editable(GTK_EDITABLE(entry), editable);
}

int birch_gtk_entry_get_editable(GtkWidget *entry) {
    return gtk_editable_get_editable(GTK_EDITABLE(entry));
}

void birch_gtk_entry_set_alignment(GtkWidget *entry, float alignment) {
    gtk_entry_set_alignment(GTK_ENTRY(entry), alignment);
}

void birch_gtk_entry_set_input_purpose(GtkWidget *entry, int purpose) {
    gtk_entry_set_input_purpose(GTK_ENTRY(entry), (GtkInputPurpose)purpose);
}

int birch_gtk_entry_get_input_purpose(GtkWidget *entry) {
    return gtk_entry_get_input_purpose(GTK_ENTRY(entry));
}

void birch_gtk_entry_set_input_hints(GtkWidget *entry, int hints) {
    gtk_entry_set_input_hints(GTK_ENTRY(entry), (GtkInputHints)hints);
}

int birch_gtk_entry_get_input_hints(GtkWidget *entry) {
    return gtk_entry_get_input_hints(GTK_ENTRY(entry));
}

void birch_gtk_entry_set_position(GtkWidget *entry, int position) {
    gtk_editable_set_position(GTK_EDITABLE(entry), position);
}

void birch_gtk_entry_select_region(GtkWidget *entry, int anchor, int cursor) {
    gtk_editable_select_region(GTK_EDITABLE(entry), anchor, cursor);
}

void birch_gtk_entry_emit_activate(GtkWidget *entry) {
    g_signal_emit_by_name(entry, "activate");
}

static const char birch_text_view_placeholder_key[] = "birch-text-view-placeholder";
static const char birch_text_view_wrap_mode_key[] = "birch-text-view-wrap-mode";
static const char birch_editor_bundle_key[] = "birch-editor-bundle";
static const char birch_click_controller_key[] = "birch-click-controller";

static void birch_text_view_update_placeholder(GtkTextBuffer *buffer, GtkWidget *label) {
    gtk_widget_set_visible(label,
        gtk_text_buffer_get_char_count(buffer) == 0 &&
        *gtk_label_get_text(GTK_LABEL(label)) != '\0' &&
        !g_object_get_data(G_OBJECT(label), "birch-preediting"));
}

static void birch_text_view_apply_wrap_mode(GtkWidget *view, gpointer user_data) {
    // Selection changes can synchronously lay out the paragraph at zero width before mapping.
    GtkWrapMode mode = GTK_WRAP_NONE;
    if (gtk_widget_get_mapped(view)) {
        mode = GPOINTER_TO_INT(g_object_get_data(G_OBJECT(view), birch_text_view_wrap_mode_key));
    }
    gtk_text_view_set_wrap_mode(GTK_TEXT_VIEW(view), mode);
}

GtkWidget *birch_gtk_text_view_new(void) {
    GtkWidget *view = gtk_text_view_new();
    g_signal_connect(view, "map", G_CALLBACK(birch_text_view_apply_wrap_mode), NULL);
    g_signal_connect(view, "unmap", G_CALLBACK(birch_text_view_apply_wrap_mode), NULL);
    return view;
}

void birch_gtk_text_view_set_placeholder(GtkWidget *view, const char *text) {
    GtkWidget *label = g_object_get_data(G_OBJECT(view), birch_text_view_placeholder_key);
    GtkTextBuffer *buffer = gtk_text_view_get_buffer(GTK_TEXT_VIEW(view));
    if (!label) {
        if (!text || !*text) return;
        label = gtk_label_new(NULL);
        gtk_label_set_xalign(GTK_LABEL(label), 0.0f);
        gtk_widget_set_can_target(label, FALSE);
        gtk_widget_add_css_class(label, "birch-textfield-placeholder");
        gtk_accessible_update_state(GTK_ACCESSIBLE(label), GTK_ACCESSIBLE_STATE_HIDDEN, TRUE, -1);
        gtk_text_view_add_overlay(GTK_TEXT_VIEW(view), label, 0, 0);
        g_object_set_data(G_OBJECT(view), birch_text_view_placeholder_key, label);
        g_signal_connect_object(buffer, "changed", G_CALLBACK(birch_text_view_update_placeholder), label, 0);
    }
    gtk_label_set_text(GTK_LABEL(label), text ? text : "");
    birch_text_view_update_placeholder(buffer, label);
}

void birch_gtk_text_view_set_text(GtkWidget *view, const char *text) {
    birch_editor_set_text(view, text);
}

char *birch_gtk_text_view_get_text(GtkWidget *view) {
    GtkTextBuffer *buffer = gtk_text_view_get_buffer(GTK_TEXT_VIEW(view));
    GtkTextIter start, end;
    gtk_text_buffer_get_bounds(buffer, &start, &end);
    return gtk_text_buffer_get_text(buffer, &start, &end, TRUE);
}

void birch_gtk_text_free(char *text) {
    g_free(text);
}

void birch_gtk_text_view_set_editable(GtkWidget *view, int editable) {
    gtk_text_view_set_editable(GTK_TEXT_VIEW(view), editable);
}

int birch_gtk_text_view_get_editable(GtkWidget *view) {
    return gtk_text_view_get_editable(GTK_TEXT_VIEW(view));
}

void birch_gtk_text_view_set_alignment(GtkWidget *view, float alignment) {
    GtkJustification justification = GTK_JUSTIFY_LEFT;
    if (alignment >= 1.0f) justification = GTK_JUSTIFY_RIGHT;
    else if (alignment > 0.0f) justification = GTK_JUSTIFY_CENTER;
    gtk_text_view_set_justification(GTK_TEXT_VIEW(view), justification);
}

void birch_gtk_text_view_set_wrap_mode(GtkWidget *view, int mode) {
    g_object_set_data(G_OBJECT(view), birch_text_view_wrap_mode_key, GINT_TO_POINTER(mode));
    birch_text_view_apply_wrap_mode(view, NULL);
}

void birch_gtk_text_view_set_input_purpose(GtkWidget *view, int purpose) {
    gtk_text_view_set_input_purpose(GTK_TEXT_VIEW(view), (GtkInputPurpose)purpose);
}

int birch_gtk_text_view_get_input_purpose(GtkWidget *view) {
    return gtk_text_view_get_input_purpose(GTK_TEXT_VIEW(view));
}

void birch_gtk_text_view_set_input_hints(GtkWidget *view, int hints) {
    gtk_text_view_set_input_hints(GTK_TEXT_VIEW(view), (GtkInputHints)hints);
}

int birch_gtk_text_view_get_input_hints(GtkWidget *view) {
    return gtk_text_view_get_input_hints(GTK_TEXT_VIEW(view));
}

int birch_gtk_text_view_get_line_height(GtkWidget *view) {
    PangoLayout *layout = gtk_widget_create_pango_layout(view, "Mg");
    int height;
    pango_layout_get_pixel_size(layout, NULL, &height);
    g_object_unref(layout);
    return height;
}

int birch_gtk_text_view_count_lines(GtkWidget *view, const char *displayed_text, int width_px, float letter_spacing_px) {
    PangoLayout *layout = gtk_widget_create_pango_layout(view, displayed_text ? displayed_text : "");
    if (width_px >= 0 && width_px <= G_MAXINT / PANGO_SCALE) {
        pango_layout_set_width(layout, width_px * PANGO_SCALE);
        pango_layout_set_wrap(layout, PANGO_WRAP_WORD_CHAR);
    }
    double spacing = (double)letter_spacing_px * PANGO_SCALE;
    if (spacing != 0 && isfinite(spacing) && spacing >= G_MININT && spacing <= G_MAXINT) {
        PangoAttrList *existing = pango_layout_get_attributes(layout);
        PangoAttrList *attributes = existing ? pango_attr_list_copy(existing) : pango_attr_list_new();
        pango_attr_list_change(attributes, pango_attr_letter_spacing_new((int)spacing));
        pango_layout_set_attributes(layout, attributes);
        pango_attr_list_unref(attributes);
    }
    int lines = pango_layout_get_line_count(layout);
    g_object_unref(layout);
    return lines;
}

void birch_gtk_editor_grab_focus(GtkWidget *editor) {
    if (GTK_IS_ENTRY(editor)) {
        gtk_entry_grab_focus_without_selecting(GTK_ENTRY(editor));
    } else if (GTK_IS_TEXT_VIEW(editor)) {
        gtk_widget_grab_focus(editor);
    }
}

void birch_gtk_editor_get_selection(GtkWidget *editor, int *anchor, int *cursor) {
    if (GTK_IS_ENTRY(editor)) {
        // GtkEntry's editable properties report ordered bounds. GtkText retains direction.
        g_object_get(birch_editor_signal_widget(editor), "selection-bound", anchor, "cursor-position", cursor, NULL);
    } else {
        GtkTextBuffer *buffer = gtk_text_view_get_buffer(GTK_TEXT_VIEW(editor));
        GtkTextIter iter;
        gtk_text_buffer_get_iter_at_mark(buffer, &iter, gtk_text_buffer_get_selection_bound(buffer));
        *anchor = gtk_text_iter_get_offset(&iter);
        gtk_text_buffer_get_iter_at_mark(buffer, &iter, gtk_text_buffer_get_insert(buffer));
        *cursor = gtk_text_iter_get_offset(&iter);
    }
}

void birch_gtk_editor_select_region(GtkWidget *editor, int anchor, int cursor) {
    if (GTK_IS_ENTRY(editor)) {
        birch_gtk_entry_select_region(editor, anchor, cursor);
    } else {
        GtkTextBuffer *buffer = gtk_text_view_get_buffer(GTK_TEXT_VIEW(editor));
        GtkTextIter anchor_iter, cursor_iter;
        gtk_text_buffer_get_iter_at_offset(buffer, &anchor_iter, anchor);
        gtk_text_buffer_get_iter_at_offset(buffer, &cursor_iter, cursor);
        gtk_text_buffer_select_range(buffer, &cursor_iter, &anchor_iter);
    }
}

static GtkWidget *birch_editor_signal_widget(GtkWidget *editor) {
    return GTK_IS_ENTRY(editor)
        ? GTK_WIDGET(gtk_editable_get_delegate(GTK_EDITABLE(editor)))
        : editor;
}

void birch_gtk_editor_emit_preedit(GtkWidget *editor, const char *text) {
    g_signal_emit_by_name(birch_editor_signal_widget(editor), "preedit-changed", text ? text : "");
}

void birch_gtk_editor_insert_at_cursor(GtkWidget *editor, const char *text) {
    g_signal_emit_by_name(birch_editor_signal_widget(editor), "insert-at-cursor", text ? text : "");
}

typedef struct {
    GtkWidget *editor;
    GtkWidget *signal_widget;
    GtkTextBuffer *buffer;
    GtkEventController *focus_controller;
    GtkEventController *key_controller;
    BirchGtkVoidFn changed;
    BirchGtkVoidFn selection;
    BirchGtkBoolFn activate;
    BirchGtkBoolArgFn focus;
    BirchGtkBoolArgFn preedit;
    BirchGtkVoidFn mapped;
    void *user_data;
    BirchGtkDestroyFn destroy;
    unsigned int refs;
    unsigned int change_depth;
    unsigned int user_action_depth;
    gboolean changed_pending;
    gboolean selection_pending;
    gboolean preediting;
    gboolean disconnected;
} BirchGtkEditorBundle;

static void birch_editor_bundle_unref(BirchGtkEditorBundle *bundle) {
    if (--bundle->refs == 0) {
        if (bundle->destroy) bundle->destroy(bundle->user_data);
        g_free(bundle);
    }
}

static void birch_editor_begin_change(GObject *source, BirchGtkEditorBundle *bundle) {
    bundle->change_depth++;
}

static void birch_editor_end_change(GObject *source, BirchGtkEditorBundle *bundle) {
    if (--bundle->change_depth != 0) return;
    gboolean changed = bundle->changed_pending;
    gboolean selection = bundle->selection_pending;
    bundle->changed_pending = FALSE;
    bundle->selection_pending = FALSE;

    bundle->refs++;
    if (changed && bundle->changed) bundle->changed(bundle->user_data);
    if (!bundle->disconnected && selection && bundle->selection) bundle->selection(bundle->user_data);
    birch_editor_bundle_unref(bundle);
}

static void birch_editor_end_user_action(GObject *source, BirchGtkEditorBundle *bundle) {
    bundle->refs++;
    bundle->user_action_depth++;
    birch_editor_end_change(source, bundle);
    bundle->user_action_depth--;
    birch_editor_bundle_unref(bundle);
}

static void birch_editor_set_text(GtkWidget *editor, const char *text) {
    BirchGtkEditorBundle *bundle = g_object_get_data(G_OBJECT(editor), birch_editor_bundle_key);
    if (bundle) {
        bundle->refs++;
        birch_editor_begin_change(G_OBJECT(editor), bundle);
    }
    if (GTK_IS_ENTRY(editor)) {
        if (bundle && bundle->user_action_depth) {
            // GtkText can emit changed before closing the undo group. Replacing
            // or clearing the editable itself would start an irreversible action.
            GtkEntryBuffer *buffer = gtk_entry_get_buffer(GTK_ENTRY(editor));
            gtk_entry_buffer_delete_text(buffer, 0, -1);
            if (text && *text) gtk_entry_buffer_insert_text(buffer, 0, text, -1);
        } else {
            gtk_editable_set_text(GTK_EDITABLE(editor), text ? text : "");
        }
    } else {
        GtkTextBuffer *buffer = gtk_text_view_get_buffer(GTK_TEXT_VIEW(editor));
        if (bundle && bundle->user_action_depth) {
            // GTK emits end-user-action before closing the undo group.
            GtkTextIter start, end;
            gtk_text_buffer_get_bounds(buffer, &start, &end);
            gtk_text_buffer_delete(buffer, &start, &end);
            if (text && *text) gtk_text_buffer_insert(buffer, &start, text, -1);
        } else {
            gtk_text_buffer_set_text(buffer, text ? text : "", -1);
        }
    }
    if (bundle) {
        if (!bundle->disconnected) birch_editor_end_change(G_OBJECT(editor), bundle);
        birch_editor_bundle_unref(bundle);
    }
}

static void birch_editor_changed(GObject *source, BirchGtkEditorBundle *bundle) {
    if (bundle->change_depth) bundle->changed_pending = TRUE;
    else if (bundle->changed) bundle->changed(bundle->user_data);
}

static void birch_editor_entry_changed(GObject *source, BirchGtkEditorBundle *bundle) {
    bundle->refs++;
    bundle->user_action_depth++;
    birch_editor_changed(source, bundle);
    bundle->user_action_depth--;
    birch_editor_bundle_unref(bundle);
}

static void birch_editor_selection_changed(BirchGtkEditorBundle *bundle) {
    if (bundle->change_depth) bundle->selection_pending = TRUE;
    else if (bundle->selection) bundle->selection(bundle->user_data);
}

static void birch_editor_editable_notify(GObject *source, GParamSpec *property, BirchGtkEditorBundle *bundle) {
    birch_editor_selection_changed(bundle);
}

static void birch_editor_mark_set(
    GtkTextBuffer *buffer,
    const GtkTextIter *iter,
    GtkTextMark *mark,
    BirchGtkEditorBundle *bundle
) {
    if (mark == gtk_text_buffer_get_insert(buffer) || mark == gtk_text_buffer_get_selection_bound(buffer)) {
        birch_editor_selection_changed(bundle);
    }
}

static void birch_editor_focus_enter(GtkEventControllerFocus *controller, BirchGtkEditorBundle *bundle) {
    if (bundle->focus) bundle->focus(TRUE, bundle->user_data);
}

static void birch_editor_focus_leave(GtkEventControllerFocus *controller, BirchGtkEditorBundle *bundle) {
    if (bundle->focus) bundle->focus(FALSE, bundle->user_data);
}

static void birch_editor_mapped(GtkWidget *editor, BirchGtkEditorBundle *bundle) {
    if (bundle->mapped) bundle->mapped(bundle->user_data);
}

static void birch_editor_preedit_changed(GtkWidget *editor, const char *text, BirchGtkEditorBundle *bundle) {
    gboolean preediting = text && *text;
    bundle->preediting = preediting;
    if (bundle->buffer) {
        GtkWidget *label = g_object_get_data(G_OBJECT(editor), birch_text_view_placeholder_key);
        if (label) {
            g_object_set_data(G_OBJECT(label), "birch-preediting", GINT_TO_POINTER(preediting));
            birch_text_view_update_placeholder(bundle->buffer, label);
        }
    }
    if (bundle->preedit) bundle->preedit(preediting, bundle->user_data);
}

static void birch_editor_entry_activate(GtkEntry *entry, BirchGtkEditorBundle *bundle) {
    if (!bundle->preediting && bundle->activate && bundle->activate(bundle->user_data)) {
        g_signal_stop_emission_by_name(entry, "activate");
    }
}

static gboolean birch_editor_text_view_key_pressed(
    GtkEventControllerKey *controller,
    guint keyval,
    guint keycode,
    GdkModifierType state,
    BirchGtkEditorBundle *bundle
) {
    if ((keyval != GDK_KEY_Return && keyval != GDK_KEY_KP_Enter) ||
        (state & (GDK_SHIFT_MASK | GDK_CONTROL_MASK | GDK_ALT_MASK | GDK_SUPER_MASK | GDK_META_MASK)) ||
        bundle->preediting || !bundle->activate || !gtk_text_view_get_editable(GTK_TEXT_VIEW(bundle->editor))) {
        return FALSE;
    }
    GdkEvent *event = gtk_event_controller_get_current_event(GTK_EVENT_CONTROLLER(controller));
    bundle->refs++;
    gboolean handled = event && gtk_text_view_im_context_filter_keypress(GTK_TEXT_VIEW(bundle->editor), event);
    if (!handled && !bundle->disconnected && !bundle->preediting) handled = bundle->activate(bundle->user_data);
    birch_editor_bundle_unref(bundle);
    return handled;
}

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
) {
    if (!editor) {
        if (destroy) destroy(user_data);
        return NULL;
    }
    if (g_object_get_data(G_OBJECT(editor), birch_editor_bundle_key)) {
        if (destroy) destroy(user_data);
        return NULL;
    }
    BirchGtkEditorBundle *bundle = g_new0(BirchGtkEditorBundle, 1);
    bundle->editor = g_object_ref(editor);
    bundle->signal_widget = birch_editor_signal_widget(editor);
    bundle->changed = changed;
    bundle->selection = selection;
    bundle->activate = activate;
    bundle->focus = focus;
    bundle->preedit = preedit;
    bundle->mapped = mapped;
    bundle->user_data = user_data;
    bundle->destroy = destroy;
    bundle->refs = 1;
    g_object_set_data(G_OBJECT(editor), birch_editor_bundle_key, bundle);

    g_signal_connect(bundle->signal_widget, "preedit-changed", G_CALLBACK(birch_editor_preedit_changed), bundle);
    if (mapped) g_signal_connect(editor, "map", G_CALLBACK(birch_editor_mapped), bundle);

    bundle->focus_controller = gtk_event_controller_focus_new();
    g_signal_connect(bundle->focus_controller, "enter", G_CALLBACK(birch_editor_focus_enter), bundle);
    g_signal_connect(bundle->focus_controller, "leave", G_CALLBACK(birch_editor_focus_leave), bundle);
    gtk_widget_add_controller(editor, bundle->focus_controller);

    if (GTK_IS_ENTRY(editor)) {
        g_signal_connect(editor, "changed", G_CALLBACK(birch_editor_entry_changed), bundle);
        g_signal_connect(bundle->signal_widget, "notify::cursor-position", G_CALLBACK(birch_editor_editable_notify), bundle);
        g_signal_connect(bundle->signal_widget, "notify::selection-bound", G_CALLBACK(birch_editor_editable_notify), bundle);
        g_signal_connect(editor, "activate", G_CALLBACK(birch_editor_entry_activate), bundle);
    } else {
        bundle->buffer = g_object_ref(gtk_text_view_get_buffer(GTK_TEXT_VIEW(editor)));
        g_signal_connect(bundle->buffer, "begin-user-action", G_CALLBACK(birch_editor_begin_change), bundle);
        g_signal_connect(bundle->buffer, "end-user-action", G_CALLBACK(birch_editor_end_user_action), bundle);
        g_signal_connect(bundle->buffer, "changed", G_CALLBACK(birch_editor_changed), bundle);
        g_signal_connect(bundle->buffer, "mark-set", G_CALLBACK(birch_editor_mark_set), bundle);
        bundle->key_controller = gtk_event_controller_key_new();
        gtk_event_controller_set_propagation_phase(bundle->key_controller, GTK_PHASE_CAPTURE);
        g_signal_connect(bundle->key_controller, "key-pressed", G_CALLBACK(birch_editor_text_view_key_pressed), bundle);
        gtk_widget_add_controller(editor, bundle->key_controller);
    }
    return bundle;
}

void birch_gtk_editor_disconnect(void *handle) {
    BirchGtkEditorBundle *bundle = handle;
    if (!bundle || bundle->disconnected) return;
    bundle->disconnected = TRUE;
    g_object_set_data(G_OBJECT(bundle->editor), birch_editor_bundle_key, NULL);
    g_signal_handlers_disconnect_by_data(bundle->editor, bundle);
    if (bundle->signal_widget != bundle->editor) {
        g_signal_handlers_disconnect_by_data(bundle->signal_widget, bundle);
    }
    if (bundle->buffer) {
        g_signal_handlers_disconnect_by_data(bundle->buffer, bundle);
        GtkWidget *label = g_object_get_data(G_OBJECT(bundle->editor), birch_text_view_placeholder_key);
        if (label && g_object_get_data(G_OBJECT(label), "birch-preediting")) {
            g_object_set_data(G_OBJECT(label), "birch-preediting", NULL);
            birch_text_view_update_placeholder(bundle->buffer, label);
        }
        g_object_unref(bundle->buffer);
    }
    g_signal_handlers_disconnect_by_data(bundle->focus_controller, bundle);
    gtk_widget_remove_controller(bundle->editor, bundle->focus_controller);
    if (bundle->key_controller) {
        g_signal_handlers_disconnect_by_data(bundle->key_controller, bundle);
        gtk_widget_remove_controller(bundle->editor, bundle->key_controller);
    }
    g_object_unref(bundle->editor);
    birch_editor_bundle_unref(bundle);
}

int birch_gtk_widget_contains_focus(GtkWidget *widget) {
    GtkRoot *root = gtk_widget_get_root(widget);
    GtkWidget *focus = root ? gtk_root_get_focus(root) : NULL;
    return focus && (focus == widget || gtk_widget_is_ancestor(focus, widget));
}

void birch_gtk_widget_clear_focus(GtkWidget *widget) {
    if (birch_gtk_widget_contains_focus(widget)) gtk_root_set_focus(gtk_widget_get_root(widget), NULL);
}

void birch_gtk_widget_set_accessible_label(GtkWidget *widget, const char *label) {
    if (label && *label) {
        gtk_accessible_update_property(GTK_ACCESSIBLE(widget), GTK_ACCESSIBLE_PROPERTY_LABEL, label, -1);
    } else {
        gtk_accessible_reset_property(GTK_ACCESSIBLE(widget), GTK_ACCESSIBLE_PROPERTY_LABEL);
    }
}

void birch_gtk_widget_set_accessible_invalid(GtkWidget *widget, int invalid) {
    gtk_accessible_update_state(GTK_ACCESSIBLE(widget), GTK_ACCESSIBLE_STATE_INVALID,
        invalid ? GTK_ACCESSIBLE_INVALID_TRUE : GTK_ACCESSIBLE_INVALID_FALSE, -1);
}

GtkWidget *birch_gtk_widget_get_prev_sibling(GtkWidget *widget) {
    return gtk_widget_get_prev_sibling(widget);
}

static GtkGestureClick *birch_widget_find_click_controller(GtkWidget *widget) {
    GListModel *controllers = gtk_widget_observe_controllers(widget);
    GtkGestureClick *click = NULL;
    guint count = g_list_model_get_n_items(controllers);
    for (guint index = 0; index < count; index++) {
        GObject *controller = g_list_model_get_item(controllers, index);
        if (g_object_get_data(controller, birch_click_controller_key)) {
            click = GTK_GESTURE_CLICK(controller);
            break;
        }
        g_object_unref(controller);
    }
    g_object_unref(controllers);
    return click;
}

void birch_gtk_widget_emit_click(GtkWidget *widget, double x, double y) {
    GtkGestureClick *click = birch_widget_find_click_controller(widget);
    if (click) {
        g_signal_emit_by_name(click, "pressed", 1, x, y);
        g_object_unref(click);
    }
}

static gboolean birch_widget_is_field_tap(GtkWidget *container, double x, double y) {
    GtkWidget *hit = gtk_widget_pick(container, x, y, GTK_PICK_INSENSITIVE);
    if (!hit) return FALSE;
    for (GtkWidget *widget = hit; widget && widget != container; widget = gtk_widget_get_parent(widget)) {
        if (GTK_IS_BUTTON(widget) || GTK_IS_CHECK_BUTTON(widget) || GTK_IS_SWITCH(widget) ||
            GTK_IS_EDITABLE(widget) || GTK_IS_TEXT_VIEW(widget) || GTK_IS_ACTIONABLE(widget) ||
            GTK_IS_SCROLLBAR(widget) || GTK_IS_RANGE(widget) || GTK_IS_DROP_DOWN(widget) ||
            gtk_widget_class_get_activate_signal(GTK_WIDGET_GET_CLASS(widget))) {
            return FALSE;
        }
        GtkGestureClick *click = birch_widget_find_click_controller(widget);
        if (click) {
            g_object_unref(click);
            return FALSE;
        }
    }
    return TRUE;
}

GtkWidget *birch_gtk_scrolled_window_new(void) {
    GtkWidget *sw = gtk_scrolled_window_new();
    GtkScrolledWindow *scrolled = GTK_SCROLLED_WINDOW(sw);
    gtk_scrolled_window_set_policy(scrolled, GTK_POLICY_NEVER, GTK_POLICY_AUTOMATIC);
    gtk_scrolled_window_set_propagate_natural_width(scrolled, FALSE);
    gtk_scrolled_window_set_propagate_natural_height(scrolled, FALSE);
    gtk_scrolled_window_set_min_content_width(scrolled, 0);
    gtk_scrolled_window_set_min_content_height(scrolled, 0);
    gtk_scrolled_window_set_has_frame(scrolled, FALSE);
    gtk_scrolled_window_set_kinetic_scrolling(scrolled, TRUE);
    return sw;
}

static void birch_scroll_direction_changed(GtkWidget *sw, GtkTextDirection previous, gpointer data) {
    // The viewport can retain its size when logical padding changes sides.
    GtkWidget *child = GTK_WIDGET(data);
    if (gtk_widget_is_ancestor(child, sw)) gtk_widget_queue_allocate(child);
}

void birch_gtk_scrolled_window_set_child(GtkWidget *sw, GtkWidget *child) {
    if (!sw) return;
    gtk_scrolled_window_set_child(GTK_SCROLLED_WINDOW(sw), child);
    if (child) {
        g_signal_connect_object(sw, "direction-changed", G_CALLBACK(birch_scroll_direction_changed), child, 0);
    }
}

double birch_gtk_scrolled_window_get_vscroll(GtkWidget *sw) {
    if (!sw) return 0.0;
    GtkAdjustment *adj = gtk_scrolled_window_get_vadjustment(GTK_SCROLLED_WINDOW(sw));
    return adj ? gtk_adjustment_get_value(adj) : 0.0;
}

void birch_gtk_scrolled_window_set_vscroll(GtkWidget *sw, double value) {
    if (!sw) return;
    GtkAdjustment *adj = gtk_scrolled_window_get_vadjustment(GTK_SCROLLED_WINDOW(sw));
    if (adj) gtk_adjustment_set_value(adj, value);
}

static GtkPolicyType birch_to_gtk_policy(int policy) {
    switch (policy) {
        case 0: return GTK_POLICY_NEVER;
        case 2: return GTK_POLICY_ALWAYS;
        default: return GTK_POLICY_AUTOMATIC;
    }
}

void birch_gtk_scrolled_window_set_policy(GtkWidget *sw, int h_policy, int v_policy) {
    if (!sw) return;
    gtk_scrolled_window_set_policy(
        GTK_SCROLLED_WINDOW(sw),
        birch_to_gtk_policy(h_policy),
        birch_to_gtk_policy(v_policy)
    );
}

double birch_gtk_scrolled_window_get_hscroll(GtkWidget *sw) {
    if (!sw) return 0.0;
    GtkAdjustment *adj = gtk_scrolled_window_get_hadjustment(GTK_SCROLLED_WINDOW(sw));
    return adj ? gtk_adjustment_get_value(adj) : 0.0;
}

void birch_gtk_scrolled_window_set_hscroll(GtkWidget *sw, double value) {
    if (!sw) return;
    GtkAdjustment *adj = gtk_scrolled_window_get_hadjustment(GTK_SCROLLED_WINDOW(sw));
    if (adj) gtk_adjustment_set_value(adj, value);
}

static uint64_t birch_connect_adjustment_changed(
    GtkAdjustment *adj,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!adj) {
        if (destroy) destroy(user_data);
        return 0;
    }
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->void_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint64_t)g_signal_connect_data(
        adj,
        "value-changed",
        G_CALLBACK(birch_on_adjustment_changed_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
}

uint64_t birch_gtk_scrolled_window_on_vscroll_changed(
    GtkWidget *sw,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    GtkAdjustment *adj = sw ? gtk_scrolled_window_get_vadjustment(GTK_SCROLLED_WINDOW(sw)) : NULL;
    return birch_connect_adjustment_changed(adj, cb, user_data, destroy);
}

void birch_gtk_scrolled_window_disconnect_vscroll(GtkWidget *sw, uint64_t handler_id) {
    if (!sw || handler_id == 0) return;
    GtkAdjustment *adj = gtk_scrolled_window_get_vadjustment(GTK_SCROLLED_WINDOW(sw));
    birch_gtk_signal_disconnect(adj, handler_id);
}

uint64_t birch_gtk_scrolled_window_on_hscroll_changed(
    GtkWidget *sw,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    GtkAdjustment *adj = sw ? gtk_scrolled_window_get_hadjustment(GTK_SCROLLED_WINDOW(sw)) : NULL;
    return birch_connect_adjustment_changed(adj, cb, user_data, destroy);
}

void birch_gtk_scrolled_window_disconnect_hscroll(GtkWidget *sw, uint64_t handler_id) {
    if (!sw || handler_id == 0) return;
    GtkAdjustment *adj = gtk_scrolled_window_get_hadjustment(GTK_SCROLLED_WINDOW(sw));
    birch_gtk_signal_disconnect(adj, handler_id);
}

/* -------------------------------------------------------------------------
 * CSS providers
 * ------------------------------------------------------------------------- */

GdkDisplay *birch_gtk_widget_get_display(GtkWidget *widget) {
    return widget ? gtk_widget_get_display(widget) : gdk_display_get_default();
}

GdkDisplay *birch_gtk_display_get_default(void) {
    return gdk_display_get_default();
}

GtkCssProvider *birch_gtk_css_provider_new(void) {
    return gtk_css_provider_new();
}

void birch_gtk_css_provider_load_string(GtkCssProvider *provider, const char *css) {
    if (!provider) return;
    const char *safe = css ? css : "";
#if GTK_CHECK_VERSION(4, 12, 0)
    gtk_css_provider_load_from_string(provider, safe);
#else
    gtk_css_provider_load_from_data(provider, safe, (gssize)strlen(safe));
#endif
}

int birch_gtk_css_provider_load_path(GtkCssProvider *provider, const char *path) {
    if (!provider || !path || !g_file_test(path, G_FILE_TEST_IS_REGULAR)) return 0;
    gtk_css_provider_load_from_path(provider, path);
    return 1;
}

void birch_gtk_display_add_css_provider(
    GdkDisplay *display,
    GtkCssProvider *provider,
    unsigned int priority
) {
    if (display && provider) {
        gtk_style_context_add_provider_for_display(
            display,
            GTK_STYLE_PROVIDER(provider),
            (guint)priority
        );
    }
}

void birch_gtk_display_remove_css_provider(GdkDisplay *display, GtkCssProvider *provider) {
    if (display && provider) {
        gtk_style_context_remove_provider_for_display(display, GTK_STYLE_PROVIDER(provider));
    }
}

/* -------------------------------------------------------------------------
 * Frame clock & GLib main loop
 * ------------------------------------------------------------------------- */

uint32_t birch_gtk_widget_add_tick_callback(
    GtkWidget *widget,
    BirchGtkTickFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!widget) {
        if (destroy) destroy(user_data);
        return 0u;
    }
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->tick_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint32_t)gtk_widget_add_tick_callback(
        widget,
        birch_tick_trampoline,
        c,
        birch_closure_destroy_notify
    );
}

void birch_gtk_widget_remove_tick_callback(GtkWidget *widget, uint32_t id) {
    if (widget && id != 0u) {
        gtk_widget_remove_tick_callback(widget, (guint)id);
    }
}

int64_t birch_gtk_frame_clock_get_frame_time_nanos(GdkFrameClock *clock) {
    if (!clock) return (int64_t)g_get_monotonic_time() * 1000LL;
    return (int64_t)gdk_frame_clock_get_frame_time(clock) * 1000LL;
}

int64_t birch_gtk_monotonic_time_nanos(void) {
    return (int64_t)g_get_monotonic_time() * 1000LL;
}

uint32_t birch_gtk_idle_add(BirchGtkSourceFn cb, void *user_data, BirchGtkDestroyFn destroy) {
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->source_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint32_t)g_idle_add_full(
        G_PRIORITY_HIGH_IDLE,
        birch_source_trampoline,
        c,
        birch_closure_destroy_notify
    );
}

uint32_t birch_gtk_timeout_add(
    uint32_t interval_ms,
    BirchGtkSourceFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->source_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    return (uint32_t)g_timeout_add_full(
        G_PRIORITY_DEFAULT,
        (guint)interval_ms,
        birch_source_trampoline,
        c,
        birch_closure_destroy_notify
    );
}

int birch_gtk_source_remove(uint32_t source_id) {
    if (source_id == 0u) return 0;
    return g_source_remove((guint)source_id) ? 1 : 0;
}

int birch_gtk_main_context_iteration(int may_block) {
    return g_main_context_iteration(NULL, may_block ? TRUE : FALSE) ? 1 : 0;
}

/* -------------------------------------------------------------------------
 * Device theme / GtkSettings
 * ------------------------------------------------------------------------- */

GtkSettings *birch_gtk_settings_get_default(void) {
    return gtk_settings_get_default();
}

static int birch_str_contains_ci(const char *haystack, const char *needle) {
    if (!haystack || !needle || !*needle) return 0;
    for (const char *h = haystack; *h; h++) {
        const char *a = h;
        const char *b = needle;
        while (*a && *b && tolower((unsigned char)*a) == tolower((unsigned char)*b)) {
            a++;
            b++;
        }
        if (*b == '\0') return 1;
    }
    return 0;
}

int birch_gtk_settings_is_dark(GtkSettings *settings) {
    if (!settings) return 0;

#if GTK_CHECK_VERSION(4, 20, 0)
    if (g_object_class_find_property(G_OBJECT_GET_CLASS(settings), "gtk-interface-color-scheme") != NULL) {
        GtkInterfaceColorScheme scheme = GTK_INTERFACE_COLOR_SCHEME_DEFAULT;
        g_object_get(settings, "gtk-interface-color-scheme", &scheme, NULL);
        if (scheme == GTK_INTERFACE_COLOR_SCHEME_DARK) return 1;
        if (scheme == GTK_INTERFACE_COLOR_SCHEME_LIGHT) return 0;
    }
#endif

    if (g_object_class_find_property(G_OBJECT_GET_CLASS(settings), "gtk-application-prefer-dark-theme") != NULL) {
        gboolean prefer_dark = FALSE;
        g_object_get(settings, "gtk-application-prefer-dark-theme", &prefer_dark, NULL);
        if (prefer_dark) return 1;
    }

    if (g_object_class_find_property(G_OBJECT_GET_CLASS(settings), "gtk-theme-name") != NULL) {
        gchar *theme_name = NULL;
        g_object_get(settings, "gtk-theme-name", &theme_name, NULL);
        int is_dark = birch_str_contains_ci(theme_name, "dark");
        g_free(theme_name);
        if (is_dark) return 1;
    }

    return 0;
}

uint64_t birch_gtk_settings_on_theme_change(
    GtkSettings *settings,
    const char *prop_name,
    BirchGtkVoidFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!settings || !prop_name) return 0ULL;
    if (g_object_class_find_property(G_OBJECT_GET_CLASS(settings), prop_name) == NULL) {
        return 0ULL;
    }
    char *signal_name = g_strconcat("notify::", prop_name, NULL);
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->void_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    gulong id = g_signal_connect_data(
        settings,
        signal_name,
        G_CALLBACK(birch_on_notify_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
    g_free(signal_name);
    return (uint64_t)id;
}

void birch_gtk_widget_set_visible(GtkWidget *widget, int visible) {
    if (widget) gtk_widget_set_visible(widget, visible ? TRUE : FALSE);
}

void birch_gtk_widget_set_can_target(GtkWidget *widget, int can_target) {
    if (widget) gtk_widget_set_can_target(widget, can_target ? TRUE : FALSE);
}

void birch_gtk_widget_set_focusable(GtkWidget *widget, int focusable) {
    if (widget) gtk_widget_set_focusable(widget, focusable ? TRUE : FALSE);
}

void birch_gtk_widget_grab_focus(GtkWidget *widget) {
    if (widget) gtk_widget_grab_focus(widget);
}

void *birch_gtk_widget_add_click_controller(
    GtkWidget *widget,
    int field_tap,
    BirchGtkClickFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!widget) {
        if (destroy) destroy(user_data);
        return NULL;
    }
    GtkGesture *gesture = gtk_gesture_click_new();
    g_object_set_data(G_OBJECT(gesture), birch_click_controller_key, GINT_TO_POINTER(TRUE));
    gtk_gesture_single_set_button(GTK_GESTURE_SINGLE(gesture), 0);
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->click_fn = cb;
    c->field_tap = field_tap != 0;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    g_signal_connect_data(
        gesture,
        "pressed",
        G_CALLBACK(birch_on_gesture_pressed_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
    gtk_widget_add_controller(widget, GTK_EVENT_CONTROLLER(gesture));
    return (void *)gesture;
}

void *birch_gtk_widget_add_key_controller(
    GtkWidget *widget,
    int capture,
    BirchGtkKeyFn cb,
    void *user_data,
    BirchGtkDestroyFn destroy
) {
    if (!widget) {
        if (destroy) destroy(user_data);
        return NULL;
    }
    GtkEventController *ctrl = gtk_event_controller_key_new();
    if (capture) {
        gtk_event_controller_set_propagation_phase(ctrl, GTK_PHASE_CAPTURE);
    }
    BirchClosure *c = g_new0(BirchClosure, 1);
    c->key_fn = cb;
    c->destroy_fn = destroy;
    c->user_data = user_data;
    g_signal_connect_data(
        ctrl,
        "key-pressed",
        G_CALLBACK(birch_on_key_pressed_trampoline),
        c,
        birch_signal_closure_notify,
        (GConnectFlags)0
    );
    gtk_widget_add_controller(widget, ctrl);
    return (void *)ctrl;
}

void birch_gtk_widget_remove_controller(GtkWidget *widget, void *controller) {
    if (widget && controller) {
        gtk_widget_remove_controller(widget, GTK_EVENT_CONTROLLER(controller));
    }
}

uint32_t birch_gtk_key_escape(void) {
    return (uint32_t)GDK_KEY_Escape;
}

#endif
