#include <stdio.h>
#include <string.h>

#include "esp_timer.h"
#include "panel.h"
#include "store.h"
#include "ui.h"

// The page that appears when something is scanned. Taking out is the normal case; putting in has to be chosen and
// ends by itself, so that nobody books the wrong way by accident.

#define TAKING_MS (10 * 1000)
#define PUTTING_MS (60 * 1000)
#define SAME_US (1500 * 1000LL) // a package held in front of the scanner is read again and again

static lv_obj_t *page;
static lv_timer_t *closing;
static bool putting;
static char code[16];    // empty = nothing scanned yet
static char id[ID_SIZE]; // the item it belongs to, or empty
static int booked;       // what "Rückgängig" takes back
static bool undone;

static void draw(void);

// For the buttons: drawing deletes them, which has to wait until their event is over.
static void redraw(void *arg)
{
    draw();
}

static void close_page(void)
{
    lv_obj_delete_async(page);
    page = NULL;
    lv_timer_delete(closing);
    closing = NULL;
    putting = false;
}

static void on_time(lv_timer_t *timer)
{
    close_page();
}

static void book(int delta)
{
    const pantry_item_t *item = pantry_find(id);
    if (!item) return;
    int before = pantry_quantity(item);
    pantry_change(id, delta);
    booked += pantry_quantity(item) - before;
    ui_home_changed();
}

static void on_close(lv_event_t *e)
{
    close_page();
}

static void on_undo(lv_event_t *e)
{
    book(-booked);
    booked = 0;
    undone = true;
    lv_async_call(redraw, NULL);
}

static void on_more(lv_event_t *e)
{
    undone = false;
    book(1);
    lv_async_call(redraw, NULL);
}

static void on_put(lv_event_t *e)
{
    ui_scan_put();
}

// How many are still missing on the shopping list.
static int missing(const pantry_item_t *item)
{
    int target = pantry_target(item), wanted = target > 0 ? target : target < 0 ? 1 : 0;
    return wanted - pantry_total(item) - pantry_on_list(item);
}

static void on_list(lv_event_t *e)
{
    const pantry_item_t *item = pantry_find(id);
    if (item) ui_home_add_to_list(id, missing(item));
    lv_async_call(redraw, NULL);
}

static void line(const char *value, const lv_font_t *font, lv_color_t color)
{
    lv_obj_set_style_text_color(ui_text(page, value, font), color, 0);
}

static void button(const char *label, lv_event_cb_t action, bool quiet)
{
    lv_obj_t *b = ui_button(page, label, LV_EVENT_CLICKED, action, NULL);
    lv_obj_set_width(b, LV_PCT(80));
    if (!quiet) return;
    lv_obj_set_style_bg_color(b, TURQUOISE_LIGHT, 0);
    lv_obj_set_style_text_color(b, TURQUOISE_DARK, 0);
    lv_obj_set_style_shadow_width(b, 0, 0);
}

static void draw(void)
{
    if (!page) {
        page = ui_cover();
        closing = lv_timer_create(on_time, TAKING_MS, NULL);
    }
    lv_timer_set_period(closing, putting ? PUTTING_MS : TAKING_MS);
    lv_timer_reset(closing);
    lv_obj_clean(page);

    const pantry_item_t *item = id[0] ? pantry_find(id) : NULL;
    line(putting ? LV_SYMBOL_DOWNLOAD "  Einräumen" : "Herausnehmen", &font_28, TURQUOISE);
    if (!code[0]) {
        line("Packungen nacheinander vor den Scanner halten.", &font_24, TEXT_DARK);
    } else if (!item) {
        line("Nicht im Vorrat", &font_28, WARNING);
        line(code, &font_24, TEXT_DARK);
        line("Neue Artikel legst du in der App an.", &font_20, TEXT_MEDIUM);
    } else {
        ui_picture(page, item->picture);
        line(item->name, &font_28, TEXT_DARK);
        char text[64];
        int quantity = pantry_quantity(item), total = pantry_total(item), on_any_list = pantry_on_list(item);
        snprintf(text, sizeof text, "%d", quantity);
        line(text, &lv_font_montserrat_48, total < pantry_target(item) || !total ? WARNING : TURQUOISE);
        line(undone ? "Rückgängig gemacht" : !booked ? "Stand schon auf 0" : putting ? "jetzt da" : "noch da", &font_24, TEXT_DARK);
        if (pantry_grouped(item)) {
            snprintf(text, sizeof text, "%.40s zusammen: %d", item->group, total);
            line(text, &font_20, TEXT_MEDIUM);
        }
        if (on_any_list) {
            snprintf(text, sizeof text, SYMBOL_CART "  %d auf der Einkaufsliste", on_any_list);
            line(text, &font_20, TEXT_MEDIUM);
        }
        if (putting) button(LV_SYMBOL_PLUS "  Noch eins", on_more, false);
        else if (ui_home_has_list() && missing(item) > 0) button(SYMBOL_CART "  Auf die Liste", on_list, false);
        if (booked) button("Rückgängig", on_undo, true);
    }
    if (!putting) button(LV_SYMBOL_DOWNLOAD "  Einräumen", on_put, true);
    button(putting ? "Fertig" : "Schließen", on_close, true);
}

void ui_scan_put(void)
{
    putting = true;
    code[0] = id[0] = 0;
    booked = 0;
    undone = false;
    lv_async_call(redraw, NULL);
}

void ui_scan(const char *scanned)
{
    static int64_t seen;
    static char last[16];
    ui_lock();
    // During an update or without access to the household, what is booked would be lost.
    if (ui_home_ready() && !ui_is_blocked()) {
        int64_t now = esp_timer_get_time();
        bool again = !strcmp(last, scanned) && now - seen < SAME_US;
        seen = now;
        strlcpy(last, scanned, sizeof last);
        ui_wake();
        if (!again) {
            strlcpy(code, scanned, sizeof code);
            const pantry_item_t *item = pantry_find_barcode(code, !putting);
            strcpy(id, item ? item->id : "");
            booked = 0;
            undone = false;
            book(putting ? 1 : -1);
            draw();
        }
    }
    ui_unlock();
}
