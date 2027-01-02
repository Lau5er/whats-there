#pragma once
#include "lvgl.h"

// Shared by the screens (ui.c). The app's light colours (AppColors.kt).
#define TURQUOISE lv_color_hex(0x008577)
#define TURQUOISE_DARK lv_color_hex(0x00695E)
#define TURQUOISE_LIGHT lv_color_hex(0xC8F2EC)
#define GROUPED lv_color_hex(0xDDF3EF) // items that belong together
#define BACKGROUND lv_color_hex(0xF5F7F7)
#define SURFACE lv_color_hex(0xFFFFFF)
#define TEXT_DARK lv_color_hex(0x1A1C1C)
#define TEXT_MEDIUM lv_color_hex(0x5B6261)
#define WARNING lv_color_hex(0xC62828)

// Montserrat with umlauts; symbols come from LVGL's own fonts. Made with lv_font_conv, see the files.
LV_FONT_DECLARE(font_20)
LV_FONT_DECLARE(font_24)
LV_FONT_DECLARE(font_28)
#define SYMBOL_CART "\xEF\x81\xBA"
#define SYMBOL_BOX "\xEF\x92\x9E" // an open box: putting things in
#define SYMBOL_SEARCH "\xEF\x80\x82"

lv_obj_t *ui_text(lv_obj_t *parent, const char *value, const lv_font_t *font);
lv_obj_t *ui_button(lv_obj_t *parent, const char *label, lv_event_code_t when, lv_event_cb_t action, void *data);
lv_obj_t *ui_screen(void); // a new, empty screen that replaces the current one
void ui_on_reset(lv_event_t *e);
void ui_png(lv_obj_t *parent, lv_image_dsc_t *image, const uint8_t *start, const uint8_t *end); // image has to stay
lv_obj_t *ui_cover(void); // an empty page over everything else
lv_obj_t *ui_box(lv_obj_t *parent, lv_flex_flow_t flow);
void ui_picture(lv_obj_t *parent, const char *url);

// For the scan page; all of these while holding the lock.
bool ui_home_ready(void);
void ui_home_changed(void); // the store was: redraw the lists and tell the server
bool ui_home_has_list(void);
void ui_home_add_to_list(const char *pantry_id, int count);
void ui_scan_put(void); // opens it for putting things in
