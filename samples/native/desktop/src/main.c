#include <math.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <raylib.h>
#include <rlgl.h>

/*
 * Native C11 + raylib replica of Birch's DemoSelection sample app
 * (CounterApp, AnimationDemo, LayoutGallery, ScrollDemo).
 *
 * Designed to compile cleanly on Linux, macOS, and Windows (MinGW / MSVC)
 * using only C11 standard library headers plus raylib and rlgl.
 */

typedef enum DemoScreen {
    SCREEN_COUNTER = 0,
    SCREEN_ANIMATION = 1,
    SCREEN_LAYOUT = 2,
    SCREEN_SCROLL = 3
} DemoScreen;

typedef enum Align1D {
    ALIGN_FILL = 0,
    ALIGN_START = 1,
    ALIGN_CENTER = 2,
    ALIGN_END = 3
} Align1D;

typedef enum ArrangeMode {
    ARR_SPACED_BY = 0,
    ARR_START = 1,
    ARR_END = 2,
    ARR_CENTER = 3,
    ARR_SPACE_BETWEEN = 4,
    ARR_SPACE_AROUND = 5,
    ARR_SPACE_EVENLY = 6
} ArrangeMode;

typedef struct FrameRect {
    float x;
    float y;
    float w;
    float h;
} FrameRect;

typedef struct Size2D {
    float w;
    float h;
} Size2D;

typedef struct ThemePalette {
    Color windowBg;
    Color text;
    Color buttonBg;
    Color buttonHoverBg;
    Color buttonBorder;
    Color buttonText;
    Color demoFill;
    Color demoBorder;
} ThemePalette;

typedef struct DemoButton {
    FrameRect frame;
    const char *label;
    int id;
} DemoButton;

typedef struct AppState {
    DemoScreen screen;

    /* Counter */
    int count;

    /* Animation */
    float scaleTarget;
    float scaleCurrent;
    float scaleVelocity;

    int panelTarget;
    int panelPrev;
    bool crossfading;
    float crossfadeElapsed;

    bool visibleTarget;
    bool visAnimating;
    float visFrom;
    float visTo;
    float visElapsed;
    float visAlpha;

    float gapFrom;
    float gapTo;
    float gapElapsed;
    bool gapAnimating;
    float gapCurrent;

    /* Scroll offsets */
    float layoutScrollY;
    float layoutContentH;
    FrameRect layoutViewport;

    float scrollDemoY;
    float scrollDemoContentH;
    FrameRect scrollDemoViewport;

    /* Fonts */
    Font fontRegular;
    Font fontSemiBold;
    bool ownsRegular;
    bool ownsSemiBold;

    /* Frame buttons for hit-testing */
    DemoButton buttons[16];
    int buttonCount;
} AppState;

static const float BTN_PAD_H = 16.0f;
static const float BTN_PAD_V = 10.0f;
static const float BTN_CORNER_RADIUS = 8.0f;

static ThemePalette light_palette(void) {
    ThemePalette p;
    p.windowBg = (Color){255, 255, 255, 255};
    p.text = (Color){27, 27, 31, 255};
    p.buttonBg = (Color){61, 90, 255, 255};
    p.buttonHoverBg = (Color){78, 105, 255, 255};
    p.buttonBorder = (Color){42, 66, 201, 255};
    p.buttonText = (Color){255, 255, 255, 255};
    p.demoFill = (Color){51, 128, 230, 20};
    p.demoBorder = (Color){61, 90, 254, 255};
    return p;
}

static Color with_alpha(Color c, float alpha) {
    if (alpha < 0.0f) alpha = 0.0f;
    if (alpha > 1.0f) alpha = 1.0f;
    c.a = (unsigned char)lroundf((float)c.a * alpha);
    return c;
}

static float roundness_of(float w, float h, float radius) {
    float minDim = w < h ? w : h;
    if (minDim <= 0.0f || radius <= 0.0f) return 0.0f;
    float r = (2.0f * radius) / minDim;
    return r > 1.0f ? 1.0f : r;
}

static bool point_in_rect(FrameRect r, Vector2 pt) {
    return pt.x >= r.x && pt.x < r.x + r.w && pt.y >= r.y && pt.y < r.y + r.h;
}

static void load_font_pair(AppState *app) {
    const char *appDir = GetApplicationDirectory();
    const char *relRegular[] = {
        "fonts/NotoSans-Regular.ttf",
        "../../../birch-raylib/fonts/NotoSans-Regular.ttf",
        "birch-raylib/fonts/NotoSans-Regular.ttf",
        "../../../../birch-raylib/fonts/NotoSans-Regular.ttf"
    };
    const char *relSemiBold[] = {
        "fonts/NotoSans-SemiBold.ttf",
        "../../../birch-raylib/fonts/NotoSans-SemiBold.ttf",
        "birch-raylib/fonts/NotoSans-SemiBold.ttf",
        "../../../../birch-raylib/fonts/NotoSans-SemiBold.ttf"
    };

    app->fontRegular = GetFontDefault();
    app->fontSemiBold = GetFontDefault();
    app->ownsRegular = false;
    app->ownsSemiBold = false;

    for (size_t i = 0; i < sizeof(relRegular) / sizeof(relRegular[0]); i++) {
        const char *candidates[2] = {
            relRegular[i],
            TextFormat("%s%s", appDir, relRegular[i])
        };
        for (int c = 0; c < 2; c++) {
            if (FileExists(candidates[c])) {
                Font f = LoadFontEx(candidates[c], 64, NULL, 0);
                if (f.texture.id != 0) {
                    SetTextureFilter(f.texture, TEXTURE_FILTER_BILINEAR);
                    app->fontRegular = f;
                    app->ownsRegular = true;
                    break;
                }
            }
        }
        if (app->ownsRegular) break;
    }

    for (size_t i = 0; i < sizeof(relSemiBold) / sizeof(relSemiBold[0]); i++) {
        const char *candidates[2] = {
            relSemiBold[i],
            TextFormat("%s%s", appDir, relSemiBold[i])
        };
        for (int c = 0; c < 2; c++) {
            if (FileExists(candidates[c])) {
                Font f = LoadFontEx(candidates[c], 64, NULL, 0);
                if (f.texture.id != 0) {
                    SetTextureFilter(f.texture, TEXTURE_FILTER_BILINEAR);
                    app->fontSemiBold = f;
                    app->ownsSemiBold = true;
                    break;
                }
            }
        }
        if (app->ownsSemiBold) break;
    }

    if (!app->ownsSemiBold && app->ownsRegular) {
        app->fontSemiBold = app->fontRegular;
    }
}

static Font font_for_weight(const AppState *app, bool bold) {
    return bold ? app->fontSemiBold : app->fontRegular;
}

static Size2D measure_text(const AppState *app, const char *text, float fontSize, bool bold) {
    Font font = font_for_weight(app, bold);
    Vector2 m = MeasureTextEx(font, text, fontSize, 1.0f);
    float minH = fontSize * 1.25f;
    return (Size2D){m.x, m.y > minH ? m.y : minH};
}

static void draw_text_at(const AppState *app, const char *text, float x, float y, float fontSize, bool bold, Color color) {
    Font font = font_for_weight(app, bold);
    DrawTextEx(font, text, (Vector2){x, y}, fontSize, 1.0f, color);
}

static Size2D measure_button(const AppState *app, const char *label) {
    Size2D ts = measure_text(app, label, 16.0f, false);
    return (Size2D){ts.w + BTN_PAD_H * 2.0f, ts.h + BTN_PAD_V * 2.0f};
}

static void register_button(AppState *app, int id, const char *label, FrameRect frame) {
    if (app->buttonCount < (int)(sizeof(app->buttons) / sizeof(app->buttons[0]))) {
        app->buttons[app->buttonCount++] = (DemoButton){frame, label, id};
    }
}

static void draw_button(const AppState *app, const ThemePalette *pal, const DemoButton *btn, Vector2 mouse) {
    Rectangle rec = {btn->frame.x, btn->frame.y, btn->frame.w, btn->frame.h};
    float roundness = roundness_of(rec.width, rec.height, BTN_CORNER_RADIUS);
    bool hovered = point_in_rect(btn->frame, mouse);
    Color bg = hovered ? pal->buttonHoverBg : pal->buttonBg;
    DrawRectangleRounded(rec, roundness, 8, bg);
    DrawRectangleRoundedLinesEx(rec, roundness, 8, 1.0f, pal->buttonBorder);

    Size2D ts = measure_text(app, btn->label, 16.0f, false);
    float tx = btn->frame.x + (btn->frame.w - ts.w) * 0.5f;
    float ty = btn->frame.y + (btn->frame.h - ts.h) * 0.5f;
    draw_text_at(app, btn->label, tx, ty, 16.0f, false, pal->buttonText);
}

static float cubic_bezier(float x1, float y1, float x2, float y2, float fraction) {
    if (fraction <= 0.0f) return 0.0f;
    if (fraction >= 1.0f) return 1.0f;

    float cx = 3.0f * x1;
    float bx = 3.0f * (x2 - x1) - cx;
    float ax = 1.0f - cx - bx;
    float cy = 3.0f * y1;
    float by = 3.0f * (y2 - y1) - cy;
    float ay = 1.0f - cy - by;

    float t = fraction;
    for (int i = 0; i < 8; i++) {
        float x = ((ax * t + bx) * t + cx) * t - fraction;
        if (fabsf(x) <= 1e-6f) {
            return ((ay * t + by) * t + cy) * t;
        }
        float dx = (3.0f * ax * t + 2.0f * bx) * t + cx;
        if (fabsf(dx) < 1e-6f) break;
        t -= x / dx;
        if (t < 0.0f || t > 1.0f) break;
    }

    float lo = 0.0f;
    float hi = 1.0f;
    for (int i = 0; i < 24; i++) {
        float mid = (lo + hi) * 0.5f;
        float x = ((ax * mid + bx) * mid + cx) * mid;
        if (x < fraction) lo = mid;
        else hi = mid;
    }
    t = (lo + hi) * 0.5f;
    return ((ay * t + by) * t + cy) * t;
}

static float fast_out_slow_in(float fraction) {
    return cubic_bezier(0.4f, 0.0f, 0.2f, 1.0f, fraction);
}

static void step_animations(AppState *app, float dt) {
    if (dt < 0.0f) dt = 0.0f;
    if (dt > 0.1f) dt = 0.1f;

    /* Critically damped spring: stiffness = 400, dampingRatio = 1 */
    if (fabsf(app->scaleTarget - app->scaleCurrent) > 0.0001f || fabsf(app->scaleVelocity) > 0.0001f) {
        const double omega0 = 20.0; /* sqrt(400) */
        double x0 = (double)app->scaleCurrent - (double)app->scaleTarget;
        double v0 = (double)app->scaleVelocity;
        double a = x0;
        double b = v0 + omega0 * x0;
        double env = exp(-omega0 * (double)dt);
        double x1 = env * (a + b * (double)dt);
        double v1 = env * (b - omega0 * (a + b * (double)dt));
        app->scaleCurrent = app->scaleTarget + (float)x1;
        app->scaleVelocity = (float)v1;
        if (fabsf(app->scaleTarget - app->scaleCurrent) <= 0.01f && fabsf(app->scaleVelocity) <= 0.01f) {
            app->scaleCurrent = app->scaleTarget;
            app->scaleVelocity = 0.0f;
        }
    }

    if (app->crossfading) {
        app->crossfadeElapsed += dt;
        if (app->crossfadeElapsed >= 0.30f) {
            app->crossfadeElapsed = 0.30f;
            app->crossfading = false;
            app->panelPrev = app->panelTarget;
        }
    }

    if (app->visAnimating) {
        app->visElapsed += dt;
        float f = app->visElapsed / 0.15f;
        if (f >= 1.0f) {
            app->visAlpha = app->visTo;
            app->visAnimating = false;
        } else {
            float eased = fast_out_slow_in(f);
            app->visAlpha = app->visFrom + (app->visTo - app->visFrom) * eased;
        }
    }

    if (app->gapAnimating) {
        app->gapElapsed += dt;
        float f = app->gapElapsed / 0.20f;
        if (f >= 1.0f) {
            app->gapCurrent = app->gapTo;
            app->gapAnimating = false;
        } else {
            float eased = fast_out_slow_in(f);
            app->gapCurrent = app->gapFrom + (app->gapTo - app->gapFrom) * eased;
        }
    }
}

static void format_two_decimals(float value, char *buf, size_t bufSize) {
    int hundredths = (int)(value * 100.0f);
    const char *sign = hundredths < 0 ? "-" : "";
    int absVal = hundredths < 0 ? -hundredths : hundredths;
    snprintf(buf, bufSize, "%s%d.%d%d", sign, absVal / 100, (absVal % 100) / 10, absVal % 10);
}

enum {
    BTN_NAV_COUNTER = 100,
    BTN_NAV_ANIMATION = 101,
    BTN_NAV_LAYOUT = 102,
    BTN_NAV_SCROLL = 103,
    BTN_DECREMENT = 200,
    BTN_INCREMENT = 201,
    BTN_GROW = 300,
    BTN_SHRINK = 301,
    BTN_PANEL_ONE = 302,
    BTN_PANEL_TWO = 303,
    BTN_TOGGLE_VIS = 304,
    BTN_SCROLL_DUMMY = 400
};

static void handle_button_click(AppState *app, int id) {
    switch (id) {
        case BTN_NAV_COUNTER:
            app->screen = SCREEN_COUNTER;
            break;
        case BTN_NAV_ANIMATION:
            app->screen = SCREEN_ANIMATION;
            break;
        case BTN_NAV_LAYOUT:
            app->screen = SCREEN_LAYOUT;
            break;
        case BTN_NAV_SCROLL:
            app->screen = SCREEN_SCROLL;
            break;
        case BTN_DECREMENT:
            app->count--;
            break;
        case BTN_INCREMENT:
            app->count++;
            break;
        case BTN_GROW:
            app->scaleTarget *= 1.25f;
            break;
        case BTN_SHRINK:
            app->scaleTarget /= 1.25f;
            break;
        case BTN_PANEL_ONE:
            if (app->panelTarget != 0) {
                app->panelPrev = app->panelTarget;
                app->panelTarget = 0;
                app->crossfading = true;
                app->crossfadeElapsed = 0.0f;
            }
            break;
        case BTN_PANEL_TWO:
            if (app->panelTarget != 1) {
                app->panelPrev = app->panelTarget;
                app->panelTarget = 1;
                app->crossfading = true;
                app->crossfadeElapsed = 0.0f;
            }
            break;
        case BTN_TOGGLE_VIS:
            app->visibleTarget = !app->visibleTarget;
            app->visFrom = app->visAlpha;
            app->visTo = app->visibleTarget ? 1.0f : 0.0f;
            app->visElapsed = 0.0f;
            app->visAnimating = true;

            app->gapFrom = app->gapCurrent;
            app->gapTo = app->visibleTarget ? 16.0f : 0.0f;
            app->gapElapsed = 0.0f;
            app->gapAnimating = true;
            break;
        case BTN_SCROLL_DUMMY:
        default:
            break;
    }
}

static void draw_demo_box_bg_border(FrameRect r, const ThemePalette *pal) {
    Rectangle rec = {r.x, r.y, r.w, r.h};
    DrawRectangleRec(rec, pal->demoFill);
    DrawRectangleLinesEx(rec, 1.0f, pal->demoBorder);
}

static void draw_arrangement_section(
    const AppState *app,
    const ThemePalette *pal,
    float x,
    float y,
    float w,
    const char *caption,
    ArrangeMode mode,
    float explicitHeight,
    Align1D crossAlign,
    float scrollOffset,
    float *outHeight
) {
    Size2D capSize = measure_text(app, caption, 12.0f, false);
    float rowY = y + capSize.h + 2.0f;

    const char *items[3] = {"A", "BB", "CCC"};
    Size2D itemSizes[3];
    float totalTextW = 0.0f;
    float maxTextH = 0.0f;
    for (int i = 0; i < 3; i++) {
        itemSizes[i] = measure_text(app, items[i], 16.0f, false);
        totalTextW += itemSizes[i].w;
        if (itemSizes[i].h > maxTextH) maxTextH = itemSizes[i].h;
    }
    float rowH = explicitHeight > 0.0f ? explicitHeight : maxTextH;
    float totalSectionH = (rowY - y) + rowH;
    if (outHeight) *outHeight = totalSectionH;

    draw_text_at(app, caption, x, y - scrollOffset, 12.0f, false, pal->text);

    FrameRect rowFrame = {x, rowY - scrollOffset, w, rowH};
    draw_demo_box_bg_border(rowFrame, pal);

    float usedW = totalTextW + (mode == ARR_SPACED_BY ? 8.0f * 2.0f : 0.0f);
    float freeW = w - usedW;
    if (freeW < 0.0f) freeW = 0.0f;

    float offset = 0.0f;
    float gap = 0.0f;
    switch (mode) {
        case ARR_SPACED_BY: offset = 0.0f; gap = 8.0f; break;
        case ARR_START: offset = 0.0f; gap = 0.0f; break;
        case ARR_END: offset = freeW; gap = 0.0f; break;
        case ARR_CENTER: offset = freeW * 0.5f; gap = 0.0f; break;
        case ARR_SPACE_BETWEEN: offset = 0.0f; gap = freeW / 2.0f; break;
        case ARR_SPACE_AROUND: offset = freeW / 6.0f; gap = freeW / 3.0f; break;
        case ARR_SPACE_EVENLY: offset = freeW / 4.0f; gap = freeW / 4.0f; break;
    }

    float cursorX = x + offset;
    for (int i = 0; i < 3; i++) {
        float iy = rowY - scrollOffset;
        if (crossAlign == ALIGN_CENTER) {
            iy += (rowH - itemSizes[i].h) * 0.5f;
        } else if (crossAlign == ALIGN_END) {
            iy += rowH - itemSizes[i].h;
        }
        draw_text_at(app, items[i], cursorX, iy, 16.0f, false, pal->text);
        cursorX += itemSizes[i].w + gap;
    }
}

static void render_counter(AppState *app, const ThemePalette *pal, FrameRect area, Vector2 mouse) {
    float innerX = area.x + 24.0f;
    float innerW = fmaxf(0.0f, area.w - 48.0f);
    float cursorY = area.y + 24.0f;

    Size2D titleSz = measure_text(app, "Birch Counter", 28.0f, true);
    draw_text_at(app, "Birch Counter", innerX + (innerW - titleSz.w) * 0.5f, cursorY, 28.0f, true, pal->text);
    cursorY += titleSz.h + 16.0f;

    char tapsBuf[64];
    snprintf(tapsBuf, sizeof(tapsBuf), "Taps: %d", app->count);
    Size2D tapsSz = measure_text(app, tapsBuf, 18.0f, false);
    draw_text_at(app, tapsBuf, innerX + (innerW - tapsSz.w) * 0.5f, cursorY, 18.0f, false, pal->text);
    cursorY += tapsSz.h + 16.0f;

    Size2D decSz = measure_button(app, "Decrement");
    Size2D incSz = measure_button(app, "Increment");
    float rowW = decSz.w + 10.0f + incSz.w + 20.0f;
    float rowX = innerX + (innerW - rowW) * 0.5f;
    float btnY = cursorY + 10.0f;

    DemoButton decBtn = {{rowX + 10.0f, btnY, decSz.w, decSz.h}, "Decrement", BTN_DECREMENT};
    DemoButton incBtn = {{rowX + 10.0f + decSz.w + 10.0f, btnY, incSz.w, incSz.h}, "Increment", BTN_INCREMENT};
    register_button(app, decBtn.id, decBtn.label, decBtn.frame);
    register_button(app, incBtn.id, incBtn.label, incBtn.frame);
    draw_button(app, pal, &decBtn, mouse);
    draw_button(app, pal, &incBtn, mouse);
}

static void render_animation(AppState *app, const ThemePalette *pal, FrameRect area, Vector2 mouse) {
    float innerX = area.x + 16.0f;
    float innerW = fmaxf(0.0f, area.w - 32.0f);
    float cursorY = area.y + 16.0f;

    Size2D titleSz = measure_text(app, "Animation demo", 16.0f, true);
    draw_text_at(app, "Animation demo", innerX + (innerW - titleSz.w) * 0.5f, cursorY, 16.0f, true, pal->text);
    cursorY += titleSz.h + 12.0f;

    char scaleNum[32];
    format_two_decimals(app->scaleCurrent, scaleNum, sizeof(scaleNum));
    char scaleText[64];
    snprintf(scaleText, sizeof(scaleText), "scale: %s", scaleNum);
    Size2D scaleSz = measure_text(app, scaleText, 16.0f, false);
    draw_text_at(app, scaleText, innerX + (innerW - scaleSz.w) * 0.5f, cursorY, 16.0f, false, pal->text);
    cursorY += scaleSz.h + 12.0f;

    Size2D growSz = measure_button(app, "grow");
    Size2D shrinkSz = measure_button(app, "shrink");
    float row1W = growSz.w + 12.0f + shrinkSz.w;
    float row1X = innerX + (innerW - row1W) * 0.5f;
    DemoButton growBtn = {{row1X, cursorY, growSz.w, growSz.h}, "grow", BTN_GROW};
    DemoButton shrinkBtn = {{row1X + growSz.w + 12.0f, cursorY, shrinkSz.w, shrinkSz.h}, "shrink", BTN_SHRINK};
    register_button(app, growBtn.id, growBtn.label, growBtn.frame);
    register_button(app, shrinkBtn.id, shrinkBtn.label, shrinkBtn.frame);
    draw_button(app, pal, &growBtn, mouse);
    draw_button(app, pal, &shrinkBtn, mouse);
    cursorY += fmaxf(growSz.h, shrinkSz.h) + 12.0f;

    float outerW = app->scaleCurrent * 100.0f;
    float outerH = app->scaleCurrent * 60.0f;
    float outerX = innerX + (innerW - outerW) * 0.5f;
    float outerY = cursorY;

    float boxW = 100.0f;
    float boxH = 60.0f;
    float boxX = outerX + (outerW - boxW) * 0.5f;
    float boxY = outerY + (outerH - boxH) * 0.5f;
    float cx = boxX + boxW * 0.5f;
    float cy = boxY + boxH * 0.5f;

    rlPushMatrix();
    rlTranslatef(cx, cy, 0.0f);
    rlScalef(app->scaleCurrent, app->scaleCurrent, 1.0f);
    rlTranslatef(-cx, -cy, 0.0f);
    Rectangle boxRec = {boxX, boxY, boxW, boxH};
    DrawRectangleRounded(boxRec, roundness_of(boxW, boxH, 8.0f), 8, (Color){61, 90, 254, 255});
    Size2D labelSz = measure_text(app, "size", 12.0f, false);
    draw_text_at(app, "size", boxX + (boxW - labelSz.w) * 0.5f, boxY + (boxH - labelSz.h) * 0.5f, 12.0f, false, WHITE);
    rlPopMatrix();

    cursorY += outerH + 12.0f;

    Size2D oneSz = measure_button(app, "one");
    Size2D twoSz = measure_button(app, "two");
    float row2W = oneSz.w + twoSz.w;
    float row2X = innerX + (innerW - row2W) * 0.5f;
    DemoButton oneBtn = {{row2X, cursorY, oneSz.w, oneSz.h}, "one", BTN_PANEL_ONE};
    DemoButton twoBtn = {{row2X + oneSz.w, cursorY, twoSz.w, twoSz.h}, "two", BTN_PANEL_TWO};
    register_button(app, oneBtn.id, oneBtn.label, oneBtn.frame);
    register_button(app, twoBtn.id, twoBtn.label, twoBtn.frame);
    draw_button(app, pal, &oneBtn, mouse);
    draw_button(app, pal, &twoBtn, mouse);
    cursorY += fmaxf(oneSz.h, twoSz.h) + 12.0f;

    const char *p1 = "panel one";
    const char *p2 = "panel two";
    Size2D p1Sz = measure_text(app, p1, 20.0f, false);
    Size2D p2Sz = measure_text(app, p2, 20.0f, false);
    float slotW = fmaxf(p1Sz.w, p2Sz.w);
    float slotH = fmaxf(p1Sz.h, p2Sz.h);
    float slotX = innerX + (innerW - slotW) * 0.5f;

    if (app->crossfading) {
        float frac = fast_out_slow_in(app->crossfadeElapsed / 0.30f);
        const char *oldStr = app->panelPrev == 0 ? p1 : p2;
        const char *newStr = app->panelTarget == 0 ? p1 : p2;
        Size2D oldSz = app->panelPrev == 0 ? p1Sz : p2Sz;
        Size2D newSz = app->panelTarget == 0 ? p1Sz : p2Sz;
        draw_text_at(app, oldStr, slotX + (slotW - oldSz.w) * 0.5f, cursorY, 20.0f, false, with_alpha(pal->text, 1.0f - frac));
        draw_text_at(app, newStr, slotX + (slotW - newSz.w) * 0.5f, cursorY, 20.0f, false, with_alpha(pal->text, frac));
    } else {
        const char *curStr = app->panelTarget == 0 ? p1 : p2;
        Size2D curSz = app->panelTarget == 0 ? p1Sz : p2Sz;
        draw_text_at(app, curStr, slotX + (slotW - curSz.w) * 0.5f, cursorY, 20.0f, false, pal->text);
    }
    cursorY += slotH + 12.0f;

    const char *visBtnLabel = app->visibleTarget ? "hide" : "show";
    Size2D visBtnSz = measure_button(app, visBtnLabel);
    DemoButton visBtn = {{innerX + (innerW - visBtnSz.w) * 0.5f, cursorY, visBtnSz.w, visBtnSz.h}, visBtnLabel, BTN_TOGGLE_VIS};
    register_button(app, visBtn.id, visBtn.label, visBtn.frame);
    draw_button(app, pal, &visBtn, mouse);
    cursorY += visBtnSz.h + 12.0f;

    if (app->visibleTarget || app->visAlpha > 0.001f) {
        const char *msg = "now you see me";
        Size2D msgSz = measure_text(app, msg, 16.0f, false);
        draw_text_at(app, msg, innerX + (innerW - msgSz.w) * 0.5f, cursorY, 16.0f, false, with_alpha(pal->text, app->visAlpha));
        cursorY += msgSz.h + 12.0f;
    }
    (void)cursorY;
}

static void render_layout_gallery(AppState *app, const ThemePalette *pal, FrameRect area) {
    app->layoutViewport = area;
    float innerX = area.x + 16.0f;
    float innerW = fmaxf(0.0f, area.w - 32.0f);
    float startY = area.y + 16.0f;
    float cursorY = startY;
    float s = app->layoutScrollY;

    BeginScissorMode((int)area.x, (int)area.y, (int)fmaxf(0.0f, area.w), (int)fmaxf(0.0f, area.h));

    Size2D title1 = measure_text(app, "Layout gallery", 20.0f, false);
    draw_text_at(app, "Layout gallery", innerX, cursorY - s, 20.0f, false, pal->text);
    cursorY += title1.h + 12.0f;

    struct {
        const char *name;
        ArrangeMode mode;
        float h;
        Align1D align;
    } sections[9] = {
        {"SpacedBy(8)", ARR_SPACED_BY, 0.0f, ALIGN_FILL},
        {"Start", ARR_START, 0.0f, ALIGN_FILL},
        {"End", ARR_END, 0.0f, ALIGN_FILL},
        {"Center", ARR_CENTER, 0.0f, ALIGN_FILL},
        {"SpaceBetween", ARR_SPACE_BETWEEN, 0.0f, ALIGN_FILL},
        {"SpaceAround", ARR_SPACE_AROUND, 0.0f, ALIGN_FILL},
        {"SpaceEvenly", ARR_SPACE_EVENLY, 0.0f, ALIGN_FILL},
        {"SpacedBy(8, Center)", ARR_SPACED_BY, 56.0f, ALIGN_CENTER},
        {"SpacedBy(8, End)", ARR_SPACED_BY, 56.0f, ALIGN_END}
    };

    for (int i = 0; i < 9; i++) {
        float sh = 0.0f;
        draw_arrangement_section(app, pal, innerX, cursorY, innerW, sections[i].name, sections[i].mode, sections[i].h, sections[i].align, s, &sh);
        cursorY += sh + 12.0f;
    }

    Size2D title2 = measure_text(app, "Cross-axis alignment (Row)", 20.0f, false);
    draw_text_at(app, "Cross-axis alignment (Row)", innerX, cursorY - s, 20.0f, false, pal->text);
    cursorY += title2.h + 12.0f;

    float thirdW = innerW / 3.0f;
    Align1D crossModes[3] = {ALIGN_START, ALIGN_CENTER, ALIGN_END};
    Size2D xySz = measure_text(app, "Xy", 16.0f, false);
    for (int i = 0; i < 3; i++) {
        FrameRect box = {innerX + thirdW * (float)i, cursorY - s, thirdW, 48.0f};
        draw_demo_box_bg_border(box, pal);
        float ty = box.y;
        if (crossModes[i] == ALIGN_CENTER) ty += (48.0f - xySz.h) * 0.5f;
        else if (crossModes[i] == ALIGN_END) ty += 48.0f - xySz.h;
        draw_text_at(app, "Xy", box.x, ty, 16.0f, false, pal->text);
    }
    cursorY += 48.0f + 12.0f;

    Size2D title3 = measure_text(app, "SpacedBy with alignment override", 20.0f, false);
    draw_text_at(app, "SpacedBy with alignment override", innerX, cursorY - s, 20.0f, false, pal->text);
    cursorY += title3.h + 12.0f;

    Size2D tallSz = measure_text(app, "tall\nbox", 12.0f, false);
    Size2D centSz = measure_text(app, "centered", 16.0f, false);
    FrameRect rCent = {innerX, cursorY - s, innerW, 64.0f};
    draw_demo_box_bg_border(rCent, pal);
    draw_text_at(app, "tall\nbox", innerX, rCent.y + (64.0f - tallSz.h) * 0.5f, 12.0f, false, pal->text);
    draw_text_at(app, "centered", innerX + tallSz.w + 8.0f, rCent.y + (64.0f - centSz.h) * 0.5f, 16.0f, false, pal->text);
    cursorY += 64.0f + 12.0f;

    Size2D endSz = measure_text(app, "end-aligned", 16.0f, false);
    FrameRect rEnd = {innerX, cursorY - s, innerW, 64.0f};
    draw_demo_box_bg_border(rEnd, pal);
    draw_text_at(app, "tall\nbox", innerX, rEnd.y + (64.0f - tallSz.h), 12.0f, false, pal->text);
    draw_text_at(app, "end-aligned", innerX + tallSz.w + 8.0f, rEnd.y + (64.0f - endSz.h), 16.0f, false, pal->text);
    cursorY += 64.0f + 12.0f;

    Size2D title4 = measure_text(app, "Box anchors", 20.0f, false);
    draw_text_at(app, "Box anchors", innerX, cursorY - s, 20.0f, false, pal->text);
    cursorY += title4.h + 12.0f;

    Size2D oSz = measure_text(app, "O", 12.0f, false);
    float cellW = (innerW - 16.0f) / 3.0f;
    for (int row = 0; row < 3; row++) {
        for (int col = 0; col < 3; col++) {
            float bx = innerX + (cellW + 8.0f) * (float)col;
            float by = cursorY - s;
            FrameRect cell = {bx, by, cellW, 48.0f};
            draw_demo_box_bg_border(cell, pal);

            float ox = bx;
            if (col == 1) ox += (cellW - oSz.w) * 0.5f;
            else if (col == 2) ox += cellW - oSz.w;

            float oy = by;
            if (row == 1) oy += (48.0f - oSz.h) * 0.5f;
            else if (row == 2) oy += 48.0f - oSz.h;

            draw_text_at(app, "O", ox, oy, 12.0f, false, pal->text);
        }
        cursorY += 48.0f + (row < 2 ? 8.0f : 12.0f);
    }

    Size2D title5 = measure_text(app, "Box grow child fills", 20.0f, false);
    draw_text_at(app, "Box grow child fills", innerX, cursorY - s, 20.0f, false, pal->text);
    cursorY += title5.h + 12.0f;

    FrameRect fillBox = {innerX, cursorY - s, innerW, 88.0f};
    draw_demo_box_bg_border(fillBox, pal);
    Size2D fillsSz = measure_text(app, "fills the Box", 16.0f, false);
    draw_text_at(
        app,
        "fills the Box",
        innerX + (innerW - fillsSz.w) * 0.5f,
        fillBox.y + (88.0f - fillsSz.h) * 0.5f,
        16.0f,
        false,
        pal->text
    );
    cursorY += 88.0f;

    EndScissorMode();

    app->layoutContentH = cursorY - startY;
    float maxScroll = fmaxf(0.0f, app->layoutContentH - fmaxf(0.0f, area.h - 32.0f));
    if (app->layoutScrollY < 0.0f) app->layoutScrollY = 0.0f;
    if (app->layoutScrollY > maxScroll) app->layoutScrollY = maxScroll;
}

static void render_scroll_demo(AppState *app, const ThemePalette *pal, FrameRect area, Vector2 mouse) {
    float innerX = area.x + 16.0f;
    float innerW = fmaxf(0.0f, area.w - 32.0f);
    float topY = area.y + 16.0f;
    float bottomY = area.y + area.h - 16.0f;

    Size2D titleSz = measure_text(app, "Scroll demo", 20.0f, false);
    draw_text_at(app, "Scroll demo", innerX, topY, 20.0f, false, pal->text);

    Size2D btnSz = measure_button(app, "Scroll");
    DemoButton scrollBtn = {{innerX, bottomY - btnSz.h, innerW, btnSz.h}, "Scroll", BTN_SCROLL_DUMMY};
    register_button(app, scrollBtn.id, scrollBtn.label, scrollBtn.frame);

    float vpY = topY + titleSz.h + 12.0f;
    float vpH = fmaxf(0.0f, (scrollBtn.frame.y - 12.0f) - vpY);
    FrameRect vp = {innerX, vpY, innerW, vpH};
    app->scrollDemoViewport = vp;

    BeginScissorMode((int)vp.x, (int)vp.y, (int)fmaxf(0.0f, vp.w), (int)fmaxf(0.0f, vp.h));
    float cursorY = vp.y;
    for (int i = 0; i < 60; i++) {
        char rowLabel[24];
        snprintf(rowLabel, sizeof(rowLabel), "row %d", i);
        Size2D rowSz = measure_text(app, rowLabel, 16.0f, false);
        float drawY = cursorY - app->scrollDemoY;
        if (drawY + rowSz.h >= vp.y && drawY <= vp.y + vp.h) {
            draw_text_at(app, rowLabel, vp.x, drawY, 16.0f, false, pal->text);
        }
        cursorY += rowSz.h + (i < 59 ? 6.0f : 0.0f);
    }
    EndScissorMode();

    DrawRectangleLinesEx((Rectangle){vp.x, vp.y, vp.w, vp.h}, 1.0f, pal->demoBorder);

    app->scrollDemoContentH = cursorY - vp.y;
    float maxScroll = fmaxf(0.0f, app->scrollDemoContentH - vp.h);
    if (app->scrollDemoY < 0.0f) app->scrollDemoY = 0.0f;
    if (app->scrollDemoY > maxScroll) app->scrollDemoY = maxScroll;

    draw_button(app, pal, &scrollBtn, mouse);
}

int main(void) {
    SetTraceLogLevel(LOG_WARNING);
    SetConfigFlags(FLAG_VSYNC_HINT | FLAG_MSAA_4X_HINT | FLAG_WINDOW_HIGHDPI);
    InitWindow(420, 520, "Birch Demo (Native)");
    SetTargetFPS(60);

    AppState app;
    memset(&app, 0, sizeof(app));
    app.screen = SCREEN_COUNTER;
    app.scaleTarget = 1.0f;
    app.scaleCurrent = 1.0f;
    app.visibleTarget = true;
    app.visAlpha = 1.0f;
    app.gapCurrent = 16.0f;
    load_font_pair(&app);

    ThemePalette pal = light_palette();

    while (!WindowShouldClose()) {
        float dt = GetFrameTime();
        step_animations(&app, dt);

        Vector2 mouse = GetMousePosition();
        float wheel = GetMouseWheelMove();
        if (wheel != 0.0f) {
            if (app.screen == SCREEN_LAYOUT) {
                float maxScroll = fmaxf(0.0f, app.layoutContentH - fmaxf(0.0f, app.layoutViewport.h - 32.0f));
                app.layoutScrollY -= wheel * 48.0f;
                if (app.layoutScrollY < 0.0f) app.layoutScrollY = 0.0f;
                if (app.layoutScrollY > maxScroll) app.layoutScrollY = maxScroll;
            } else if (app.screen == SCREEN_SCROLL) {
                float maxScroll = fmaxf(0.0f, app.scrollDemoContentH - app.scrollDemoViewport.h);
                app.scrollDemoY -= wheel * 48.0f;
                if (app.scrollDemoY < 0.0f) app.scrollDemoY = 0.0f;
                if (app.scrollDemoY > maxScroll) app.scrollDemoY = maxScroll;
            }
        }

        if (IsMouseButtonPressed(MOUSE_BUTTON_LEFT)) {
            for (int i = app.buttonCount - 1; i >= 0; i--) {
                if (point_in_rect(app.buttons[i].frame, mouse)) {
                    handle_button_click(&app, app.buttons[i].id);
                    break;
                }
            }
        }

        app.buttonCount = 0;

        float winW = (float)GetScreenWidth();
        float winH = (float)GetScreenHeight();
        float pad = 4.0f;
        float contentX = pad;
        float contentY = pad;
        float contentW = fmaxf(0.0f, winW - pad * 2.0f);
        float contentH = fmaxf(0.0f, winH - pad * 2.0f);

        const char *navLabels[4] = {"Counter", "Animation", "Layout", "Scroll"};
        int navIds[4] = {BTN_NAV_COUNTER, BTN_NAV_ANIMATION, BTN_NAV_LAYOUT, BTN_NAV_SCROLL};
        Size2D navSizes[4];
        float navUsedW = 0.0f;
        float navMaxH = 0.0f;
        for (int i = 0; i < 4; i++) {
            navSizes[i] = measure_button(&app, navLabels[i]);
            navUsedW += navSizes[i].w;
            if (navSizes[i].h > navMaxH) navMaxH = navSizes[i].h;
        }
        float navFree = fmaxf(0.0f, contentW - navUsedW);
        float navOffset = navFree / 8.0f;
        float navGap = navFree / 4.0f;

        BeginDrawing();
        ClearBackground(pal.windowBg);

        float navX = contentX + navOffset;
        for (int i = 0; i < 4; i++) {
            DemoButton b = {{navX, contentY, navSizes[i].w, navSizes[i].h}, navLabels[i], navIds[i]};
            register_button(&app, b.id, b.label, b.frame);
            draw_button(&app, &pal, &b, mouse);
            navX += navSizes[i].w + navGap;
        }

        float bodyY = contentY + navMaxH + 6.0f;
        FrameRect bodyArea = {contentX, bodyY, contentW, fmaxf(0.0f, contentY + contentH - bodyY)};

        switch (app.screen) {
            case SCREEN_COUNTER:
                render_counter(&app, &pal, bodyArea, mouse);
                break;
            case SCREEN_ANIMATION:
                render_animation(&app, &pal, bodyArea, mouse);
                break;
            case SCREEN_LAYOUT:
                render_layout_gallery(&app, &pal, bodyArea);
                break;
            case SCREEN_SCROLL:
                render_scroll_demo(&app, &pal, bodyArea, mouse);
                break;
        }

        EndDrawing();
    }

    if (app.ownsSemiBold && app.fontSemiBold.texture.id != app.fontRegular.texture.id) {
        UnloadFont(app.fontSemiBold);
    }
    if (app.ownsRegular) {
        UnloadFont(app.fontRegular);
    }
    CloseWindow();
    return 0;
}
