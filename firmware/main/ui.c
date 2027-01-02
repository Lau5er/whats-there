#include "bsp/esp-bsp.h"
#include "panel.h"
#include "scanner.h"
#include "ui.h"

// Portrait: which long edge is on top.
#define ROTATION LV_DISPLAY_ROTATION_90
#define SLEEP_AFTER_MS (5 * 60 * 1000)

static bool asleep;
static lv_obj_t *fields[4]; // Wi-Fi name, Wi-Fi password, server, invite code
static lv_obj_t *networks; // NULL while the form is closed
static lv_obj_t *keyboard;
static lv_obj_t *form_error;

lv_obj_t *ui_text(lv_obj_t *parent, const char *value, const lv_font_t *font)
{
    lv_obj_t *label = lv_label_create(parent);
    lv_label_set_text(label, value);
    lv_obj_set_style_text_font(label, font, 0);
    lv_obj_set_style_text_align(label, LV_TEXT_ALIGN_CENTER, 0);
    lv_obj_set_width(label, LV_PCT(100));
    return label;
}

lv_obj_t *ui_button(lv_obj_t *parent, const char *label, lv_event_code_t when, lv_event_cb_t action, void *data)
{
    lv_obj_t *b = lv_button_create(parent);
    lv_obj_set_style_pad_all(b, 18, 0);
    lv_obj_set_style_pad_hor(b, 32, 0);
    lv_obj_set_style_radius(b, LV_RADIUS_CIRCLE, 0);
    lv_obj_remove_flag(b, LV_OBJ_FLAG_SCROLL_ON_FOCUS); // a tap must not move the list
    lv_obj_center(lv_label_create(b));
    lv_label_set_text(lv_obj_get_child(b, 0), label);
    lv_obj_add_event_cb(b, action, when, data);
    return b;
}

lv_obj_t *ui_screen(void)
{
    lv_obj_t *screen = lv_obj_create(NULL);
    lv_obj_set_style_text_font(screen, &font_20, 0);
    lv_obj_set_style_bg_color(screen, BACKGROUND, 0);
    lv_obj_set_style_text_color(screen, TEXT_DARK, 0);
    lv_obj_set_style_pad_all(screen, 24, 0);
    lv_obj_set_style_pad_row(screen, 14, 0);
    lv_obj_set_flex_flow(screen, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_flex_align(screen, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_screen_load_anim(screen, LV_SCREEN_LOAD_ANIM_NONE, 0, 0, true);
    return screen;
}

static void on_connect(lv_event_t *e)
{
    if (!setup_submit(lv_textarea_get_text(fields[0]), lv_textarea_get_text(fields[1]),
                      lv_textarea_get_text(fields[2]), lv_textarea_get_text(fields[3])))
        lv_label_set_text(form_error, "Bitte alles eintragen. Die Serveradresse beginnt mit https://");
}

static void on_focus(lv_event_t *e)
{
    lv_keyboard_set_textarea(keyboard, lv_event_get_target_obj(e));
}

static void on_network(lv_event_t *e)
{
    char name[33];
    if (lv_dropdown_get_selected(networks) == 0) return; // the hint
    lv_dropdown_get_selected_str(networks, name, sizeof name);
    lv_textarea_set_text(fields[0], name);
    lv_obj_send_event(fields[1], LV_EVENT_FOCUSED, NULL); // the password is next
}

static void on_form_deleted(lv_event_t *e)
{
    networks = NULL;
}

static void on_close_form(lv_event_t *e)
{
    lv_obj_delete_async(lv_event_get_user_data(e));
}

// Covers the setup screen, which goes on waiting for the app underneath.
static void on_by_hand(lv_event_t *e)
{
    static const char *const names[] = {"WLAN-Name", "WLAN-Passwort", "Serveradresse", "Einladungscode"};
    lv_obj_t *form = lv_obj_create(lv_screen_active());
    lv_obj_add_flag(form, LV_OBJ_FLAG_FLOATING);
    lv_obj_set_size(form, lv_display_get_horizontal_resolution(NULL), lv_display_get_vertical_resolution(NULL));
    lv_obj_center(form);
    lv_obj_set_style_pad_all(form, 12, 0);
    lv_obj_set_style_pad_row(form, 10, 0);
    lv_obj_add_event_cb(form, on_form_deleted, LV_EVENT_DELETE, NULL);
    lv_obj_set_style_radius(form, 0, 0);
    lv_obj_set_style_border_width(form, 0, 0);
    lv_obj_set_style_bg_color(form, BACKGROUND, 0);
    lv_obj_set_flex_flow(form, LV_FLEX_FLOW_ROW_WRAP);
    lv_obj_set_flex_align(form, LV_FLEX_ALIGN_SPACE_BETWEEN, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_START);

    networks = lv_dropdown_create(form);
    lv_dropdown_set_options(networks, "Suche WLANs ...");
    lv_obj_set_width(networks, LV_PCT(100));
    lv_obj_add_event_cb(networks, on_network, LV_EVENT_VALUE_CHANGED, NULL);

    keyboard = lv_keyboard_create(form);
    for (int i = 0; i < 4; i++) {
        fields[i] = lv_textarea_create(form);
        lv_textarea_set_one_line(fields[i], true);
        lv_textarea_set_placeholder_text(fields[i], names[i]);
        lv_textarea_set_max_length(fields[i], i == 2 ? 128 : i == 1 ? 63 : 32);
        lv_obj_set_width(fields[i], LV_PCT(48));
        lv_obj_add_event_cb(fields[i], on_focus, LV_EVENT_FOCUSED, NULL);
    }
    lv_textarea_set_password_mode(fields[1], true);
    lv_textarea_set_text(fields[2], "https://");
    form_error = ui_text(form, "", &font_20);
    lv_obj_set_style_text_color(form_error, WARNING, 0);
    ui_button(form, "Abbrechen", LV_EVENT_CLICKED, on_close_form, form);
    ui_button(form, "Verbinden", LV_EVENT_CLICKED, on_connect, NULL);
    lv_obj_move_to_index(keyboard, -1);
    lv_obj_set_size(keyboard, LV_PCT(100), 320);
    lv_keyboard_set_textarea(keyboard, fields[0]);
    setup_request_scan();
}

void ui_on_reset(lv_event_t *e)
{
    panel_reset();
}

void ui_lock(void)
{
    bsp_display_lock(0);
}

void ui_unlock(void)
{
    bsp_display_unlock();
}

bool ui_is_asleep(void)
{
    return asleep;
}

// Lies on top of everything while the display is dark: the touch that wakes it must not press a button.
static lv_obj_t *night;

static void wake(void)
{
    lv_display_trigger_activity(NULL);
    if (!asleep) return;
    asleep = false;
    bsp_display_backlight_on();
    scanner_sleep(false);
    panel_sync_soon();
}

void ui_wake(void)
{
    wake();
    lv_obj_add_flag(night, LV_OBJ_FLAG_HIDDEN);
}

static void on_night(lv_event_t *e)
{
    if (lv_event_get_code(e) == LV_EVENT_PRESSED) wake();
    else lv_obj_add_flag(night, LV_OBJ_FLAG_HIDDEN);
}

static void check_sleep(lv_timer_t *timer)
{
    if (asleep || lv_display_get_inactive_time(NULL) < SLEEP_AFTER_MS) return;
    asleep = true;
    ui_home_sleep();
    bsp_display_backlight_off();
    scanner_sleep(true);
    lv_obj_remove_flag(night, LV_OBJ_FLAG_HIDDEN);
}

void ui_init(void)
{
    lv_display_t *display = bsp_display_start();
    ESP_ERROR_CHECK(display ? ESP_OK : ESP_FAIL);
    bsp_display_lock(0);
    bsp_display_rotate(display, ROTATION);
    night = lv_obj_create(lv_layer_sys());
    lv_obj_remove_style_all(night);
    lv_obj_set_size(night, LV_PCT(100), LV_PCT(100));
    lv_obj_add_flag(night, LV_OBJ_FLAG_HIDDEN);
    lv_obj_add_event_cb(night, on_night, LV_EVENT_PRESSED, NULL);
    lv_obj_add_event_cb(night, on_night, LV_EVENT_RELEASED, NULL);
    lv_timer_create(check_sleep, 1000, NULL);
    lv_obj_set_style_text_font(lv_layer_top(), &font_20, 0); // dialogs
    lv_display_set_theme(display, lv_theme_default_init(display, TURQUOISE, TURQUOISE_DARK, false, &font_20));
    bsp_display_unlock();
    ESP_ERROR_CHECK(bsp_display_backlight_on());
}

void ui_setup(const char *code, const char *error)
{
    bsp_display_lock(0);
    lv_obj_t *screen = ui_screen();
    ui_text(screen, "Panel einrichten", &font_28);
    ui_text(screen, "In der App unter Haushalte auf \"Panel einrichten\" tippen und den Code scannen oder abtippen:", &font_20);
    lv_obj_t *qr = lv_qrcode_create(screen);
    lv_qrcode_set_size(qr, 200);
    lv_qrcode_set_quiet_zone(qr, true);
    lv_qrcode_set_data(qr, code);
    lv_obj_set_style_text_color(ui_text(screen, code, &lv_font_montserrat_48), TURQUOISE, 0);
    lv_obj_set_style_text_color(ui_text(screen, error, &font_20), WARNING, 0);
    ui_button(screen, "Von Hand eingeben", LV_EVENT_CLICKED, on_by_hand, NULL);
    bsp_display_unlock();
}

void ui_networks(const char *names)
{
    bsp_display_lock(0);
    if (networks) {
        static char options[1100];
        snprintf(options, sizeof options, names[0] ? "WLAN in der Liste antippen\n%s" : "Kein WLAN gefunden, Name unten eintippen", names);
        lv_dropdown_set_options(networks, options);
    }
    bsp_display_unlock();
}

void ui_png(lv_obj_t *parent, lv_image_dsc_t *image, const uint8_t *start, const uint8_t *end)
{
    *image = (lv_image_dsc_t){.header = {.magic = LV_IMAGE_HEADER_MAGIC, .cf = LV_COLOR_FORMAT_RAW_ALPHA}, .data = start, .data_size = end - start};
    lv_image_set_src(lv_image_create(parent), image);
}

void ui_status(const char *title, const char *detail)
{
    extern const uint8_t logo[] asm("_binary_logo_png_start"), logo_end[] asm("_binary_logo_png_end");
    static lv_image_dsc_t image;
    bsp_display_lock(0);
    lv_obj_t *screen = ui_screen();
    ui_png(screen, &image, logo, logo_end);
    ui_text(screen, title, &font_28);
    ui_text(screen, detail, &font_20);
    // Held, not tapped: it deletes the panel's settings.
    ui_button(screen, "Neu einrichten (halten)", LV_EVENT_LONG_PRESSED, ui_on_reset, NULL);
    bsp_display_unlock();
}

lv_obj_t *ui_cover(void)
{
    lv_obj_t *page = lv_obj_create(lv_layer_top());
    lv_obj_set_size(page, LV_PCT(100), LV_PCT(100));
    lv_obj_set_style_radius(page, 0, 0);
    lv_obj_set_style_border_width(page, 0, 0);
    lv_obj_set_style_bg_color(page, BACKGROUND, 0);
    lv_obj_set_style_text_color(page, TEXT_DARK, 0);
    lv_obj_set_style_pad_row(page, 28, 0);
    lv_obj_set_flex_flow(page, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_flex_align(page, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    return page;
}

static bool updating;

static lv_obj_t *removed_page;

bool ui_is_blocked(void)
{
    return updating || removed_page;
}

void ui_removed(bool removed)
{
    if (!removed) {
        if (removed_page) lv_obj_delete(removed_page);
        removed_page = NULL;
    } else if (!removed_page) {
        removed_page = ui_cover();
        lv_obj_set_style_text_color(ui_text(removed_page, "Dieses Panel wurde entfernt", &font_28), WARNING, 0);
        ui_text(removed_page, "Es hat keinen Zugriff mehr auf den Haushalt. Zum Weiterbenutzen neu einrichten.", &font_24);
        ui_button(removed_page, "Neu einrichten (halten)", LV_EVENT_LONG_PRESSED, ui_on_reset, NULL);
    }
}

void ui_update(const char *text, int percent)
{
    static lv_obj_t *page, *message, *bar, *number;
    bsp_display_lock(0);
    updating = text;
    if (!text) {
        if (page) lv_obj_delete(page);
        page = NULL;
    } else {
        if (!page) {
            page = ui_cover();
            lv_obj_set_style_text_color(ui_text(page, "Update", &font_28), TURQUOISE, 0);
            message = ui_text(page, "", &font_24);
            bar = lv_bar_create(page);
            lv_obj_set_size(bar, LV_PCT(80), 18);
            number = ui_text(page, "", &font_28);
        }
        lv_label_set_text(message, text);
        lv_obj_set_flag(bar, LV_OBJ_FLAG_HIDDEN, percent < 0);
        lv_obj_set_flag(number, LV_OBJ_FLAG_HIDDEN, percent < 0);
        lv_bar_set_value(bar, percent, LV_ANIM_OFF);
        lv_label_set_text_fmt(number, "%d %%", percent);
    }
    bsp_display_unlock();
}
