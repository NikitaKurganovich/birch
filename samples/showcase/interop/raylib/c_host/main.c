#define _POSIX_C_SOURCE 200809L
#include <raylib.h>
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <time.h>
#include "birch_interop_raylib.h"

typedef struct {
    void *birch;
    int is_dark;
    int is_saving;
    int native_clicks;
    float orbit_angle;
    float slot_slider;
    char status[128];
} GameHostState;

static int64_t monotonic_nanos(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000000000LL + (int64_t)ts.tv_nsec;
}

static void sync_birch(GameHostState *st) {
    birch_interop_raylib_update(
        st->birch,
        "Ada Lovelace",
        "ada@analytical.org",
        "Pro",
        st->is_dark,
        st->is_saving,
        st->native_clicks
    );
    birch_interop_raylib_set_device_theme(st->birch, st->is_dark);
}

static void on_edit_profile(void *ud) {
    GameHostState *st = (GameHostState *)ud;
    snprintf(st->status, sizeof(st->status), "onEditProfileClick()");
}

static void on_open_billing(void *ud) {
    GameHostState *st = (GameHostState *)ud;
    snprintf(st->status, sizeof(st->status), "onOpenBilling()");
}

static void on_toggle_theme(void *ud, int dark) {
    GameHostState *st = (GameHostState *)ud;
    st->is_dark = dark ? 1 : 0;
    snprintf(st->status, sizeof(st->status), "onToggleTheme(%d)", st->is_dark);
    sync_birch(st);
}

static void on_logout(void *ud) {
    GameHostState *st = (GameHostState *)ud;
    snprintf(st->status, sizeof(st->status), "onLogout()");
}

static void slot_measure(void *ud, float *out_w, float *out_h) {
    (void)ud;
    *out_w = 290.0f;
    *out_h = 74.0f;
}

static void slot_draw(void *ud, float x, float y, float w, float h) {
    GameHostState *st = (GameHostState *)ud;
    DrawRectangleRounded((Rectangle){x, y, w, h}, 0.15f, 6, (Color){61, 90, 254, 28});
    DrawText("Native C raylib Slot inside Birch", (int)x + 8, (int)y + 6, 13, st->is_dark ? RAYWHITE : DARKGRAY);

    Rectangle bar = {x + 8, y + 32, w - 110, 14};
    DrawRectangleRec(bar, LIGHTGRAY);
    DrawRectangle((int)bar.x, (int)bar.y, (int)(bar.width * st->slot_slider), (int)bar.height, BLUE);

    Rectangle btn = {x + w - 92, y + 26, 84, 28};
    DrawRectangleRounded(btn, 0.25f, 6, BLUE);
    DrawText("Native +1", (int)btn.x + 12, (int)btn.y + 7, 13, WHITE);
}

static int slot_input(
    void *ud,
    float x,
    float y,
    float w,
    float h,
    float mx,
    float my,
    int left_clicked,
    float wx,
    float wy
) {
    (void)h;
    (void)wx;
    GameHostState *st = (GameHostState *)ud;
    Rectangle bar = {x + 8, y + 28, w - 110, 22};
    Rectangle btn = {x + w - 92, y + 26, 84, 28};

    if (CheckCollisionPointRec((Vector2){mx, my}, bar)) {
        st->slot_slider = fminf(1.0f, fmaxf(0.0f, (mx - bar.x) / bar.width));
        return 1;
    }
    if (left_clicked && CheckCollisionPointRec((Vector2){mx, my}, btn)) {
        st->native_clicks += 1;
        snprintf(st->status, sizeof(st->status), "Native C raylib slot clicked (%d)", st->native_clicks);
        sync_birch(st);
        return 1;
    }
    if (wy != 0.0f) {
        st->slot_slider = fminf(1.0f, fmaxf(0.0f, st->slot_slider + wy * 0.05f));
        return 1;
    }
    return 0;
}

int main(void) {
    SetConfigFlags(FLAG_VSYNC_HINT | FLAG_MSAA_4X_HINT | FLAG_WINDOW_HIGHDPI);
    InitWindow(980, 640, "Birch Interop Showcase — raylib C Host");
    SetTargetFPS(60);

    GameHostState st = {
        .birch = NULL,
        .is_dark = 0,
        .is_saving = 0,
        .native_clicks = 0,
        .orbit_angle = 0.0f,
        .slot_slider = 0.6f,
        .status = "Ready",
    };

    st.birch = birch_interop_raylib_mount(
        "Ada Lovelace",
        "ada@analytical.org",
        "Pro",
        st.is_dark,
        st.is_saving,
        st.native_clicks,
        on_edit_profile,
        on_open_billing,
        on_toggle_theme,
        on_logout,
        NULL,
        &st
    );
    birch_interop_raylib_set_slot(st.birch, "native-widget", &st, slot_measure, slot_draw, slot_input, NULL);

    while (!WindowShouldClose()) {
        float sw = (float)GetScreenWidth();
        float sh = (float)GetScreenHeight();
        float panel_w = 380.0f;
        float px = sw - panel_w - 16.0f;
        float py = 16.0f;
        float pw = panel_w;
        float ph = sh - 32.0f;

        birch_interop_raylib_tick(st.birch, monotonic_nanos());
        int consumed = birch_interop_raylib_handle_input(st.birch, px, py, pw, ph);
        if (!consumed) {
            if (IsMouseButtonDown(MOUSE_BUTTON_LEFT)) {
                st.orbit_angle += GetMouseDelta().x * 0.01f;
            }
            if (IsKeyPressed(KEY_BACKSPACE)) {
                birch_interop_raylib_dispatch_back(st.birch);
            }
            st.orbit_angle += GetFrameTime() * (0.5f + st.slot_slider);
        }
        birch_interop_raylib_layout(st.birch, px, py, pw, ph);

        BeginDrawing();
        ClearBackground(st.is_dark ? (Color){18, 20, 26, 255} : (Color){240, 243, 249, 255});

        /* Host native scene on the left */
        DrawText("Native C raylib Host Scene", 24, 24, 22, st.is_dark ? RAYWHITE : DARKGRAY);
        DrawText("Drag left canvas to rotate; Birch panel handles right-side input.", 24, 54, 15, GRAY);
        DrawText(TextFormat("Host status: %s", st.status), 24, 82, 16, BLUE);
        float cx = (sw - panel_w) * 0.5f;
        float cy = sh * 0.55f;
        DrawCircleLines((int)cx, (int)cy, 90.0f + st.slot_slider * 40.0f, BLUE);
        DrawPoly((Vector2){cx, cy}, 6, 70.0f, st.orbit_angle * 57.2958f, Fade(BLUE, 0.45f));

        /* Embedded Birch UserAreaScreen panel on the right */
        birch_interop_raylib_draw(st.birch, px, py, pw, ph);
        EndDrawing();
    }

    birch_interop_raylib_dispose(st.birch);
    CloseWindow();
    return 0;
}
