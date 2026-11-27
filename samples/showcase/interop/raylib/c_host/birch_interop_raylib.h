#ifndef BIRCH_INTEROP_RAYLIB_H
#define BIRCH_INTEROP_RAYLIB_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef void (*BirchRaylibVoidCallback)(void *user_data);
typedef void (*BirchRaylibBoolCallback)(void *user_data, int dark);
typedef void (*BirchRaylibSlotMeasureCallback)(void *slot_user_data, float *out_w, float *out_h);
typedef void (*BirchRaylibSlotDrawCallback)(void *slot_user_data, float x, float y, float w, float h);
typedef int (*BirchRaylibSlotInputCallback)(
    void *slot_user_data,
    float x,
    float y,
    float w,
    float h,
    float mouse_x,
    float mouse_y,
    int left_clicked,
    float wheel_x,
    float wheel_y
);

void *birch_interop_raylib_mount(
    const char *display_name,
    const char *email,
    const char *plan_name,
    int is_dark,
    int is_saving,
    int native_clicks,
    BirchRaylibVoidCallback on_edit_profile,
    BirchRaylibVoidCallback on_open_billing,
    BirchRaylibBoolCallback on_toggle_theme,
    BirchRaylibVoidCallback on_logout,
    BirchRaylibVoidCallback on_destroy_user_data,
    void *user_data
);

void birch_interop_raylib_update(
    void *handle,
    const char *display_name,
    const char *email,
    const char *plan_name,
    int is_dark,
    int is_saving,
    int native_clicks
);

void birch_interop_raylib_set_device_theme(void *handle, int is_dark);

void birch_interop_raylib_set_slot(
    void *handle,
    const char *slot_name,
    void *slot_user_data,
    BirchRaylibSlotMeasureCallback measure_cb,
    BirchRaylibSlotDrawCallback draw_cb,
    BirchRaylibSlotInputCallback input_cb,
    BirchRaylibVoidCallback destroy_cb
);

void birch_interop_raylib_tick(void *handle, int64_t now_nanos);

int birch_interop_raylib_handle_input(void *handle, float x, float y, float w, float h);

void birch_interop_raylib_layout(void *handle, float x, float y, float w, float h);

void birch_interop_raylib_draw(void *handle, float x, float y, float w, float h);

int birch_interop_raylib_dispatch_back(void *handle);

void birch_interop_raylib_dispose(void *handle);

#ifdef __cplusplus
}
#endif

#endif
