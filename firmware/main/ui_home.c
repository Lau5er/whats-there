#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "nvs.h"
#include "panel.h"
#include "pictures.h"
#include "scanner.h"
#include "store.h"
#include "ui.h"
#include "update.h"

// The pages once the panel is signed in. Everything here runs in LVGL's task or holds its lock.

enum { PANTRY, SHOPPING, PAGE_COUNT };
static const char *const page_titles[] = {"Vorrat", "Einkaufsliste"};
static const char *const tab_map[] = {LV_SYMBOL_HOME "  Vorrat", SYMBOL_CART "  Einkauf", ""};

static const char *const filter_map[] = {"Alle", "Kühlschrank", "Tiefkühler", "Schrank", ""};
static const char *const filter_keys[] = {"", "fridge", "freezer", "cupboard"};

// Same order as the categories in store.c, plus "none".
static const char *const category_names[] = {
    "Obst & Gemüse", "Brot & Backwaren", "Milchprodukte & Eier", "Fleisch & Fisch", "Tiefkühl", "Vorräte & Konserven",
    "Snacks & Süßes", "Getränke", "Haushalt", "Sonstiges", "Ohne Bereich"};

// Seven whole rows fit between the filter and the tabs; the pantry list stops at whole rows.
#define ROW_HEIGHT 101
#define ROW_GAP 11

typedef struct {
    char id[ID_SIZE];
    bool group; // stands for the item and its alternatives
    lv_obj_t *name, *detail, *value;
} row_t;

static lv_obj_t *title, *status, *tabs, *filter, *list_picker;
static lv_obj_t *pages[PAGE_COUNT]; // the scrolling lists
static row_t *rows[PAGE_COUNT];     // what the buttons in them refer to
static bool stale;                  // the lists no longer show what is in the store
static int page;
static uint32_t filter_index;
static char open_group[ID_SIZE]; // an item of the group whose alternatives are shown, or empty
static lv_obj_t *search_button, *put_button, *search_bar, *search_field, *search_keys;
static char shown_list[ID_SIZE];
static const char *account_name, *server_address;

// ---------- remembered choice ----------

static uint32_t load_filter(void)
{
    nvs_handle_t nvs;
    uint8_t value = 0;
    if (nvs_open("panel", NVS_READONLY, &nvs) == ESP_OK) {
        nvs_get_u8(nvs, "filter", &value);
        nvs_close(nvs);
    }
    return value < 4 ? value : 0;
}

static void save_filter(void)
{
    nvs_handle_t nvs;
    if (nvs_open("panel", NVS_READWRITE, &nvs) != ESP_OK) return;
    nvs_set_u8(nvs, "filter", filter_index);
    nvs_commit(nvs);
    nvs_close(nvs);
}

// ---------- rows ----------

lv_obj_t *ui_box(lv_obj_t *parent, lv_flex_flow_t flow)
{
    lv_obj_t *obj = lv_obj_create(parent);
    lv_obj_remove_style_all(obj);
    lv_obj_set_flex_flow(obj, flow);
    lv_obj_remove_flag(obj, LV_OBJ_FLAG_SCROLLABLE | LV_OBJ_FLAG_CLICKABLE);
    return obj;
}

static lv_obj_t *card(lv_obj_t *parent)
{
    lv_obj_t *obj = ui_box(parent, LV_FLEX_FLOW_ROW);
    lv_obj_set_size(obj, LV_PCT(100), ROW_HEIGHT);
    lv_obj_set_flex_align(obj, LV_FLEX_ALIGN_START, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_style_bg_color(obj, SURFACE, 0);
    lv_obj_set_style_bg_opa(obj, LV_OPA_COVER, 0);
    lv_obj_set_style_radius(obj, 12, 0);
    lv_obj_set_style_pad_hor(obj, 16, 0);
    lv_obj_set_style_pad_column(obj, 12, 0);
    return obj;
}

// Name above a smaller line of details, taking the width the other parts of the card leave.
static void add_texts(lv_obj_t *parent, row_t *row, const char *name)
{
    lv_obj_t *texts = ui_box(parent, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_height(texts, LV_SIZE_CONTENT);
    lv_obj_set_flex_grow(texts, 1);
    row->name = ui_text(texts, name, &font_24);
    lv_label_set_long_mode(row->name, LV_LABEL_LONG_MODE_DOTS);
    lv_obj_set_style_max_height(row->name, 2 * lv_font_get_line_height(&font_24), 0);
    lv_obj_set_style_text_align(row->name, LV_TEXT_ALIGN_LEFT, 0);
    row->detail = ui_text(texts, "", &font_20);
    lv_label_set_long_mode(row->detail, LV_LABEL_LONG_MODE_DOTS);
    lv_obj_set_height(row->detail, lv_font_get_line_height(&font_20));
    lv_obj_set_style_text_align(row->detail, LV_TEXT_ALIGN_LEFT, 0);
    lv_obj_set_style_text_color(row->detail, TEXT_MEDIUM, 0);
}

void ui_picture(lv_obj_t *parent, const char *url)
{
    lv_obj_t *frame = ui_box(parent, LV_FLEX_FLOW_ROW);
    lv_obj_set_size(frame, PICTURE_SIZE, PICTURE_SIZE);
    lv_obj_set_style_radius(frame, 10, 0);
    lv_obj_set_style_bg_color(frame, TURQUOISE_LIGHT, 0);
    lv_obj_set_style_bg_opa(frame, LV_OPA_COVER, 0);
    const lv_image_dsc_t *image = picture(url);
    if (!image) {
        if (!picture_loading(url)) return;
        lv_obj_t *spinner = lv_spinner_create(frame);
        lv_obj_set_size(spinner, 32, 32);
        lv_obj_set_style_arc_width(spinner, 4, LV_PART_MAIN);
        lv_obj_set_style_arc_width(spinner, 4, LV_PART_INDICATOR);
        lv_obj_set_flex_align(frame, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
        return;
    }
    lv_obj_set_style_clip_corner(frame, true, 0);
    lv_image_set_src(lv_image_create(frame), image);
}

static void set_detail(const row_t *row, const char *value)
{
    lv_label_set_text(row->detail, value);
    lv_obj_set_flag(row->detail, LV_OBJ_FLAG_HIDDEN, !value[0]);
}

static bool is_open(const pantry_item_t *item)
{
    const pantry_item_t *open = open_group[0] ? pantry_find(open_group) : NULL;
    return open && pantry_together(open, item);
}

static void show_pantry_item(const row_t *row, const pantry_item_t *item)
{
    // The target and what is on the list are the group's; its alternatives only show their own stock.
    bool alternative = !row->group && pantry_grouped(item);
    int quantity = row->group ? pantry_total(item) : pantry_quantity(item);
    int wanted = alternative ? -1 : pantry_target(item), on_list = alternative ? 0 : pantry_on_list(item);
    bool low = wanted >= 0 && quantity < wanted;
    char target[24] = "", cart[24] = "", detail[64];
    if (wanted > 0) snprintf(target, sizeof target, "Soll %d", wanted);
    if (on_list) snprintf(cart, sizeof cart, SYMBOL_CART " %d", on_list);
    const char *arrow = !row->group ? "" : is_open(item) ? LV_SYMBOL_UP "    " : LV_SYMBOL_DOWN "    ";
    snprintf(detail, sizeof detail, "%s%s%s%s", arrow, cart, cart[0] && target[0] ? "    " : "", target);
    set_detail(row, detail);
    lv_label_set_text_fmt(row->value, "%d", quantity);
    lv_obj_set_style_text_color(row->value, low ? WARNING : TEXT_DARK, 0);
}

static void show_shopping_item(const row_t *row, const shopping_item_t *item)
{
    bool bought = shopping_bought(item);
    lv_label_set_text(row->value, bought ? LV_SYMBOL_OK : "");
    lv_obj_t *check = lv_obj_get_parent(row->value);
    lv_obj_set_style_bg_opa(check, bought ? LV_OPA_COVER : LV_OPA_TRANSP, 0);
    lv_obj_set_style_text_decor(row->name, bought ? LV_TEXT_DECOR_STRIKETHROUGH : LV_TEXT_DECOR_NONE, 0);
    lv_obj_set_style_text_color(row->name, bought ? TEXT_MEDIUM : TEXT_DARK, 0);
}

static void on_step(lv_event_t *e)
{
    const row_t *row = lv_event_get_user_data(e);
    const pantry_item_t *item = pantry_find(row->id);
    if (!item) return;
    bool more = lv_obj_has_flag(lv_event_get_target_obj(e), LV_OBJ_FLAG_USER_1);
    const pantry_item_t *which = row->group ? more ? NULL : pantry_only_one_left(item) : item;
    if (!which) { // has to be chosen
        strcpy(open_group, item->id);
        stale = true;
        return;
    }
    pantry_change(which->id, more ? 1 : -1);
    show_pantry_item(row, item);
    if (pantry_grouped(item)) stale = true; // the total, or the alternative's own row
    panel_sync_soon();
}

static void on_group(lv_event_t *e)
{
    const row_t *row = lv_event_get_user_data(e);
    const pantry_item_t *item = pantry_find(row->id);
    if (item) strcpy(open_group, is_open(item) ? "" : item->id);
    stale = true;
}

static void on_tick(lv_event_t *e)
{
    const row_t *row = lv_event_get_user_data(e);
    shopping_item_t *item = shopping_find(row->id);
    if (!item) return;
    shopping_set_bought(row->id, !shopping_bought(item));
    show_shopping_item(row, item);
    panel_sync_soon();
}

// ---------- onto the shopping list ----------

static char add_id[ID_SIZE]; // the pantry item the dialog is about
static int add_count;
static lv_obj_t *add_number;

static void on_close(lv_event_t *e)
{
    lv_msgbox_close_async(lv_event_get_user_data(e));
}

static lv_obj_t *open_dialog(const char *heading)
{
    lv_obj_t *dialog = lv_msgbox_create(NULL);
    lv_obj_set_width(dialog, LV_PCT(90));
    lv_msgbox_add_title(dialog, heading);
    lv_obj_add_event_cb(lv_obj_get_parent(dialog), on_close, LV_EVENT_CLICKED, dialog); // a tap beside it
    return dialog;
}

static void on_add_step(lv_event_t *e)
{
    int next = add_count + (lv_obj_has_flag(lv_event_get_target_obj(e), LV_OBJ_FLAG_USER_1) ? 1 : -1);
    if (next >= 1 && next <= 99) add_count = next;
    lv_label_set_text_fmt(add_number, "%d", add_count);
}

void ui_home_changed(void)
{
    stale = true;
    panel_sync_soon();
}

bool ui_home_has_list(void)
{
    return shown_list[0];
}

void ui_home_add_to_list(const char *pantry_id, int count)
{
    shopping_add(shown_list, pantry_id, count);
    ui_home_changed();
}

static void on_add(lv_event_t *e)
{
    ui_home_add_to_list(add_id, add_count);
    on_close(e);
}

static void on_item(lv_event_t *e)
{
    const row_t *row = lv_event_get_user_data(e);
    const pantry_item_t *item = pantry_find(row->id);
    if (!item) return;
    lv_obj_t *dialog = open_dialog(pantry_title(item));
    const char *list = NULL;
    for (int i = 0; i < store.list_count; i++) if (!strcmp(store.lists[i].id, shown_list)) list = store.lists[i].name;
    if (!list) {
        lv_msgbox_add_text(dialog, "Es gibt keine mit dem Haushalt geteilte Einkaufsliste.");
    } else {
        strcpy(add_id, item->id);
        int on_list = pantry_on_list(item), missing = pantry_target(item) - pantry_total(item) - on_list;
        add_count = missing > 1 ? missing : 1;
        lv_obj_t *text = lv_msgbox_add_text(dialog, "");
        if (on_list) lv_label_set_text_fmt(text, "Auf „%s“ setzen? %d stehen schon auf einer Liste.", list, on_list);
        else lv_label_set_text_fmt(text, "Auf „%s“ setzen?", list);
        lv_obj_t *steps = ui_box(lv_msgbox_get_content(dialog), LV_FLEX_FLOW_ROW);
        lv_obj_set_size(steps, LV_PCT(100), 90);
        lv_obj_set_flex_align(steps, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
        for (int up = 0; up < 2; up++) {
            lv_obj_t *b = ui_button(steps, up ? LV_SYMBOL_PLUS : LV_SYMBOL_MINUS, LV_EVENT_CLICKED, on_add_step, NULL);
            lv_obj_set_style_pad_all(b, 0, 0);
            lv_obj_set_size(b, 72, 60);
            lv_obj_set_flag(b, LV_OBJ_FLAG_USER_1, up);
            if (up) break;
            add_number = ui_text(steps, "", &font_28);
            lv_obj_set_width(add_number, 90);
            lv_label_set_text_fmt(add_number, "%d", add_count);
        }
    }
    lv_obj_add_event_cb(lv_msgbox_add_footer_button(dialog, "Abbrechen"), on_close, LV_EVENT_CLICKED, dialog);
    if (list) lv_obj_add_event_cb(lv_msgbox_add_footer_button(dialog, "Auf die Liste"), on_add, LV_EVENT_CLICKED, dialog);
    lv_obj_set_height(lv_msgbox_get_footer(dialog), 76);
}

static lv_obj_t *add_step(lv_obj_t *parent, const row_t *row, const char *symbol, bool up)
{
    lv_obj_t *b = ui_button(parent, symbol, LV_EVENT_CLICKED, on_step, (void *)row);
    lv_obj_set_style_pad_all(b, 0, 0);
    lv_obj_set_size(b, 64, 60);
    lv_obj_set_ext_click_area(b, 6);
    lv_obj_set_flag(b, LV_OBJ_FLAG_USER_1, up);
    return b;
}

static void add_hint(lv_obj_t *parent, const char *value)
{
    lv_obj_t *hint = ui_text(parent, value, &font_20);
    lv_obj_set_style_text_color(hint, TEXT_MEDIUM, 0);
    lv_obj_set_style_pad_top(hint, 60, 0);
}

static bool searching(void)
{
    return !lv_obj_has_flag(search_bar, LV_OBJ_FLAG_HIDDEN);
}

// The search is about the page that is open.
static bool searching_on(int which)
{
    return page == which && searching();
}

// A group and its open alternatives look like one block: each row reaches under the next one, down to the [last].
static void join_rows(lv_obj_t *c, bool group, bool last)
{
    lv_obj_set_style_bg_color(c, GROUPED, 0);
    lv_obj_set_style_border_color(c, TURQUOISE, 0);
    lv_obj_set_style_border_width(c, 6, 0);
    lv_obj_set_style_border_side(c, LV_BORDER_SIDE_LEFT, 0);
    if (!group) lv_obj_set_style_pad_left(c, 40, 0);
    if (last) return;
    const int under = ROW_GAP + 14;
    lv_obj_set_height(c, ROW_HEIGHT + under);
    lv_obj_set_style_pad_bottom(c, under, 0);
    lv_obj_set_style_margin_bottom(c, -under, 0);
}

static void add_pantry_row(row_t *row, const pantry_item_t *item, bool group, bool last)
{
    strcpy(row->id, item->id);
    row->group = group;
    lv_obj_t *c = card(pages[PANTRY]);
    if (pantry_grouped(item)) join_rows(c, group, last);
    lv_obj_add_flag(c, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_set_style_bg_color(c, TURQUOISE_LIGHT, LV_STATE_PRESSED);
    lv_obj_add_event_cb(c, group ? on_group : on_item, LV_EVENT_CLICKED, row);
    ui_picture(c, item->picture);
    add_texts(c, row, group ? item->group : item->name);
    add_step(c, row, LV_SYMBOL_MINUS, false);
    row->value = ui_text(c, "", &font_28);
    lv_obj_set_width(row->value, 44);
    add_step(c, row, LV_SYMBOL_PLUS, true);
    show_pantry_item(row, item);
}

static bool is_wanted(const pantry_item_t *item)
{
    // A search looks everywhere, whatever place is chosen.
    return searching_on(PANTRY) ? pantry_matches(item, lv_textarea_get_text(search_field))
                       : !filter_index || !strcmp(item->location, filter_keys[filter_index]);
}

static void fill_pantry(void)
{
    row_t *row = rows[PANTRY] = calloc(2 * store.pantry_count + 1, sizeof *row);
    if (!row) abort();
    for (int i = 0, next; i < store.pantry_count; i = next) {
        const pantry_item_t *item = &store.pantry[i];
        bool wanted = false;
        for (next = i; next < store.pantry_count && pantry_together(item, &store.pantry[next]); next++) wanted |= is_wanted(&store.pantry[next]);
        if (!wanted) continue;
        if (next - i > 1) add_pantry_row(row++, item, true, !is_open(item));
        for (int j = i; j < next && (next - i == 1 || is_open(item)); j++) add_pantry_row(row++, &store.pantry[j], false, j == next - 1);
    }
    if (row == rows[PANTRY]) add_hint(pages[PANTRY], searching_on(PANTRY) ? "Nichts gefunden." : filter_index ? "Hier ist nichts eingetragen." : "Der Vorrat ist leer. Neue Artikel legst du in der App an.");
}

// The list last picked, else the one the server puts restock items on.
static void choose_list(void)
{
    const char *wanted[] = {shown_list, store.restock_list, store.list_count ? store.lists[0].id : ""};
    for (int w = 0; w < 3; w++)
        for (int i = 0; i < store.list_count; i++)
            if (!strcmp(store.lists[i].id, wanted[w])) {
                if (wanted[w] != shown_list) strcpy(shown_list, wanted[w]);
                lv_dropdown_clear_options(list_picker);
                for (int j = 0; j < store.list_count; j++) lv_dropdown_add_option(list_picker, store.lists[j].name, LV_DROPDOWN_POS_LAST);
                lv_dropdown_set_selected(list_picker, i);
                return;
            }
    shown_list[0] = 0;
}

static void fill_shopping(void)
{
    choose_list();
    row_t *row = rows[SHOPPING] = calloc(store.shopping_count + 1, sizeof *row);
    if (!row) abort();
    int category = -1;
    for (int i = 0; i < store.shopping_count; i++) {
        const shopping_item_t *item = &store.shopping[i];
        if (strcmp(item->list, shown_list)) continue;
        if (searching_on(SHOPPING) && !shopping_matches(item, lv_textarea_get_text(search_field))) continue;
        if (item->category != category) {
            category = item->category;
            lv_obj_t *heading = ui_text(pages[SHOPPING], category_names[category], &font_20);
            lv_obj_set_style_text_align(heading, LV_TEXT_ALIGN_LEFT, 0);
            lv_obj_set_style_text_color(heading, TURQUOISE_DARK, 0);
            lv_obj_set_style_pad_top(heading, 8, 0);
        }
        strcpy(row->id, item->id);
        lv_obj_t *c = card(pages[SHOPPING]);
        lv_obj_add_flag(c, LV_OBJ_FLAG_CLICKABLE);
        lv_obj_add_event_cb(c, on_tick, LV_EVENT_CLICKED, row);
        lv_obj_t *check = ui_box(c, LV_FLEX_FLOW_ROW);
        lv_obj_set_size(check, 36, 36);
        lv_obj_set_flex_align(check, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
        lv_obj_set_style_radius(check, 6, 0);
        lv_obj_set_style_border_width(check, 3, 0);
        lv_obj_set_style_border_color(check, TURQUOISE, 0);
        lv_obj_set_style_bg_color(check, TURQUOISE, 0);
        row->value = ui_text(check, "", &font_20);
        lv_obj_set_style_text_color(row->value, SURFACE, 0);
        ui_picture(c, shopping_picture(item));
        add_texts(c, row, item->name);
        set_detail(row, item->note ? item->note : "");
        lv_obj_t *quantity = ui_text(c, "", &font_28);
        lv_obj_set_width(quantity, 56);
        lv_label_set_text_fmt(quantity, "%d", shopping_quantity(item));
        show_shopping_item(row++, item);
    }
    if (row == rows[SHOPPING]) add_hint(pages[SHOPPING], searching_on(SHOPPING) ? "Nichts gefunden." : shown_list[0] ? "Nichts einzukaufen." : "Es gibt keine mit dem Haushalt geteilte Einkaufsliste.");
}

// The list stops with a whole row at the top; the last one to stop at is the one that shows the end of the list.
static void set_stops(void)
{
    lv_obj_t *list = pages[PANTRY];
    lv_obj_update_layout(list);
    int32_t count = lv_obj_get_child_count(list), fit = (lv_obj_get_content_height(list) + ROW_GAP) / (ROW_HEIGHT + ROW_GAP);
    for (int32_t i = 0; i < count; i++) lv_obj_set_flag(lv_obj_get_child(list, i), LV_OBJ_FLAG_SNAPPABLE, i == 0 || i <= count - fit);
}

static void rebuild(int which)
{
    int32_t scrolled = lv_obj_get_scroll_y(pages[which]);
    lv_obj_clean(pages[which]);
    free(rows[which]); // only now: the buttons pointed into it
    if (which == PANTRY) fill_pantry();
    else fill_shopping();
    if (which == PANTRY) set_stops();
    lv_obj_update_layout(pages[which]);
    lv_obj_scroll_to_y(pages[which], scrolled, LV_ANIM_OFF);
}

// ---------- search ----------

static void show_keys(bool visible)
{
    lv_obj_set_flag(search_keys, LV_OBJ_FLAG_HIDDEN, !visible);
    lv_obj_set_flag(tabs, LV_OBJ_FLAG_HIDDEN, visible); // room for the list
    set_stops();
}

static void show_search(bool open)
{
    if (open == searching()) return;
    lv_obj_set_flag(search_bar, LV_OBJ_FLAG_HIDDEN, !open);
    lv_obj_set_flag(filter, LV_OBJ_FLAG_HIDDEN, open || page != PANTRY);
    lv_textarea_set_text(search_field, ""); // redraws the list
    show_keys(open);
}

static void on_search(lv_event_t *e)
{
    show_search(!searching());
}

static void on_search_field(lv_event_t *e)
{
    if (lv_event_get_code(e) == LV_EVENT_VALUE_CHANGED) {
        lv_obj_scroll_to_y(pages[page], 0, LV_ANIM_OFF);
        rebuild(page);
    } else {
        show_keys(lv_event_get_code(e) == LV_EVENT_CLICKED); // else done or cancelled on the keyboard
    }
}

// Lower case only: the search does not care. No digits: names are found without them.
static const char *const key_map[] = {
    "q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ü", "\n",
    "a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä", "\n",
    "y", "x", "c", "v", "b", "n", "m", "ß", LV_SYMBOL_BACKSPACE, "\n",
    " ", LV_SYMBOL_OK, ""};
#define KEY(width) ((lv_buttonmatrix_ctrl_t)(LV_BUTTONMATRIX_CTRL_POPOVER | (width)))
#define WIDE(width) ((lv_buttonmatrix_ctrl_t)(width))
static const lv_buttonmatrix_ctrl_t key_widths[] = {
    KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1),
    KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1), KEY(1),
    KEY(2), KEY(2), KEY(2), KEY(2), KEY(2), KEY(2), KEY(2), KEY(2), WIDE(5),
    WIDE(4), WIDE(1)};

static void add_search(lv_obj_t *screen)
{
    search_bar = ui_box(screen, LV_FLEX_FLOW_ROW);
    lv_obj_set_size(search_bar, LV_PCT(100), 72);
    lv_obj_set_flex_align(search_bar, LV_FLEX_ALIGN_START, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_style_pad_hor(search_bar, 14, 0);
    lv_obj_set_style_pad_column(search_bar, 10, 0);
    search_field = lv_textarea_create(search_bar);
    lv_textarea_set_one_line(search_field, true);
    lv_textarea_set_max_length(search_field, 30);
    lv_textarea_set_placeholder_text(search_field, "Suchen (ein Buchstabe: fängt so an)");
    lv_obj_set_flex_grow(search_field, 1);
    lv_obj_t *close = ui_button(search_bar, LV_SYMBOL_CLOSE, LV_EVENT_CLICKED, on_search, NULL);
    lv_obj_set_style_pad_all(close, 0, 0);
    lv_obj_set_size(close, 64, 52);
    lv_obj_add_flag(search_bar, LV_OBJ_FLAG_HIDDEN);
}

static void add_search_keys(lv_obj_t *screen)
{
    search_keys = lv_keyboard_create(screen);
    lv_obj_set_size(search_keys, LV_PCT(100), 272);
    lv_keyboard_set_map(search_keys, LV_KEYBOARD_MODE_TEXT_LOWER, key_map, key_widths);
    lv_keyboard_set_textarea(search_keys, search_field);
    lv_obj_add_flag(search_keys, LV_OBJ_FLAG_HIDDEN);
    lv_obj_add_event_cb(search_field, on_search_field, LV_EVENT_VALUE_CHANGED, NULL);
    lv_obj_add_event_cb(search_field, on_search_field, LV_EVENT_CLICKED, NULL);
    lv_obj_add_event_cb(search_field, on_search_field, LV_EVENT_READY, NULL);
}

// ---------- pages ----------

static void show_page(int next)
{
    if (next != page) show_search(false);
    page = next;
    lv_label_set_text(title, page_titles[page]);
    for (int i = 0; i < PAGE_COUNT; i++) lv_obj_set_flag(pages[i], LV_OBJ_FLAG_HIDDEN, i != page);
    lv_obj_set_flag(filter, LV_OBJ_FLAG_HIDDEN, page != PANTRY || searching());
    lv_obj_set_flag(list_picker, LV_OBJ_FLAG_HIDDEN, page != SHOPPING || store.list_count < 2);
    lv_buttonmatrix_set_button_ctrl(tabs, page, LV_BUTTONMATRIX_CTRL_CHECKED);
}

// Redraws when nobody is touching the screen: no row moves away under a finger.
static void refresh(lv_timer_t *timer)
{
    lv_obj_set_flag(put_button, LV_OBJ_FLAG_HIDDEN, !scanner_present());
    lv_indev_t *touch = lv_indev_get_next(NULL);
    if (!stale || (touch && (lv_indev_get_state(touch) == LV_INDEV_STATE_PRESSED || lv_indev_get_scroll_obj(touch)))) return;
    if (lv_dropdown_is_open(list_picker)) return;
    stale = false;
    rebuild(PANTRY);
    rebuild(SHOPPING);
    show_page(page);
}

static void on_tab(lv_event_t *e)
{
    uint32_t next = lv_buttonmatrix_get_selected_button(tabs);
    if (next < PAGE_COUNT) show_page(next);
}

static void on_filter(lv_event_t *e)
{
    uint32_t next = lv_buttonmatrix_get_selected_button(filter);
    if (next > 3 || next == filter_index) return;
    filter_index = next;
    save_filter();
    lv_obj_scroll_to_y(pages[PANTRY], 0, LV_ANIM_OFF);
    rebuild(PANTRY);
}

static void on_pick_list(lv_event_t *e)
{
    uint32_t i = lv_dropdown_get_selected(list_picker);
    if (i >= store.list_count) return;
    strcpy(shown_list, store.lists[i].id);
    stale = true;
}

static void on_update(lv_event_t *e)
{
    panel_update();
    on_close(e);
}

static void on_put(lv_event_t *e)
{
    ui_scan_put();
}

static void on_beep(lv_event_t *e)
{
    scanner_set_beep(lv_buttonmatrix_get_selected_button(lv_event_get_target_obj(e)));
}

static void on_rests(lv_event_t *e)
{
    scanner_set_rests(lv_obj_has_state(lv_event_get_target_obj(e), LV_STATE_CHECKED));
}

static lv_obj_t *choice(lv_obj_t *parent, const char *const *map, int32_t height, lv_event_cb_t action);

static void add_scanner_settings(lv_obj_t *dialog)
{
    static const char *const volumes[] = {"Aus", "Leise", "Mittel", "Laut", ""};
    lv_msgbox_add_text(dialog, "Scanner, Lautstärke:");
    lv_obj_t *beep = choice(lv_msgbox_get_content(dialog), volumes, 64, on_beep);
    lv_buttonmatrix_set_button_ctrl(beep, scanner_beep(), LV_BUTTONMATRIX_CTRL_CHECKED);
    lv_obj_t *rests = lv_checkbox_create(lv_msgbox_get_content(dialog));
    lv_checkbox_set_text(rests, "Scanner aus, wenn das Display aus ist");
    lv_obj_set_state(rests, LV_STATE_CHECKED, scanner_rests());
    lv_obj_add_event_cb(rests, on_rests, LV_EVENT_VALUE_CHANGED, NULL);
}

static void on_settings(lv_event_t *e)
{
    lv_obj_t *dialog = open_dialog("Panel");
    lv_obj_t *text = lv_msgbox_add_text(dialog, "");
    lv_label_set_text_fmt(text, "Angemeldet als %s\n%s\nVersion %s\n\n„Neu einrichten“ gedrückt halten, um WLAN und Anmeldung zu löschen.", account_name, server_address, update_version());
    if (scanner_present()) add_scanner_settings(dialog);
    lv_obj_add_event_cb(lv_msgbox_add_footer_button(dialog, "Neu einrichten"), ui_on_reset, LV_EVENT_LONG_PRESSED, NULL);
    lv_obj_add_event_cb(lv_msgbox_add_footer_button(dialog, "Update"), on_update, LV_EVENT_CLICKED, dialog);
    lv_obj_add_event_cb(lv_msgbox_add_footer_button(dialog, "Schließen"), on_close, LV_EVENT_CLICKED, dialog);
    lv_obj_set_height(lv_msgbox_get_footer(dialog), 76);
}

static lv_obj_t *choice(lv_obj_t *parent, const char *const *map, int32_t height, lv_event_cb_t action)
{
    lv_obj_t *matrix = lv_buttonmatrix_create(parent);
    lv_buttonmatrix_set_map(matrix, map);
    lv_buttonmatrix_set_button_ctrl_all(matrix, LV_BUTTONMATRIX_CTRL_CHECKABLE | LV_BUTTONMATRIX_CTRL_NO_REPEAT);
    lv_buttonmatrix_set_one_checked(matrix, true);
    lv_obj_set_size(matrix, LV_PCT(100), height);
    lv_obj_set_style_pad_all(matrix, 6, 0);
    lv_obj_set_style_pad_gap(matrix, 6, 0);
    lv_obj_set_style_border_width(matrix, 0, 0);
    lv_obj_set_style_bg_opa(matrix, LV_OPA_TRANSP, 0);
    lv_obj_set_style_text_font(matrix, &font_20, LV_PART_ITEMS);
    lv_obj_set_style_radius(matrix, 12, LV_PART_ITEMS);
    lv_obj_set_style_shadow_width(matrix, 0, LV_PART_ITEMS);
    lv_obj_set_style_bg_color(matrix, TURQUOISE_LIGHT, LV_PART_ITEMS | LV_STATE_CHECKED);
    lv_obj_set_style_text_color(matrix, TURQUOISE_DARK, LV_PART_ITEMS | LV_STATE_CHECKED);
    lv_obj_add_event_cb(matrix, action, LV_EVENT_VALUE_CHANGED, NULL);
    return matrix;
}

void ui_home(const char *account, const char *server)
{
    account_name = account;
    server_address = server;
    ui_lock();
    filter_index = load_filter();
    lv_obj_t *screen = ui_screen();
    lv_obj_set_style_pad_all(screen, 0, 0);
    lv_obj_set_style_pad_row(screen, 0, 0);

    lv_obj_t *header = ui_box(screen, LV_FLEX_FLOW_ROW);
    lv_obj_set_size(header, LV_PCT(100), 72);
    lv_obj_set_flex_align(header, LV_FLEX_ALIGN_START, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_style_bg_color(header, TURQUOISE, 0);
    lv_obj_set_style_bg_opa(header, LV_OPA_COVER, 0);
    lv_obj_set_style_pad_hor(header, 14, 0);
    lv_obj_set_style_pad_column(header, 10, 0);
    lv_obj_set_style_text_color(header, SURFACE, 0);
    extern const uint8_t logo[] asm("_binary_logo_small_png_start"), logo_end[] asm("_binary_logo_small_png_end");
    static lv_image_dsc_t image;
    ui_png(header, &image, logo, logo_end);
    title = ui_text(header, "", &font_28);
    lv_obj_set_width(title, LV_SIZE_CONTENT);
    status = ui_text(header, "", &font_20);
    lv_obj_set_width(status, 0);
    lv_obj_set_flex_grow(status, 1);
    put_button = ui_button(header, SYMBOL_BOX, LV_EVENT_CLICKED, on_put, NULL);
    search_button = ui_button(header, SYMBOL_SEARCH, LV_EVENT_CLICKED, on_search, NULL);
    lv_obj_t *settings = ui_button(header, LV_SYMBOL_SETTINGS, LV_EVENT_CLICKED, on_settings, NULL);
    lv_obj_t *const buttons[] = {put_button, search_button, settings};
    for (int i = 0; i < 3; i++) { // narrow: all three fit beside the longer title and "Offline"
        lv_obj_set_style_shadow_width(buttons[i], 0, 0);
        lv_obj_set_style_pad_hor(buttons[i], 17, 0);
    }

    filter = choice(screen, filter_map, 72, on_filter);
    lv_buttonmatrix_set_button_ctrl(filter, filter_index, LV_BUTTONMATRIX_CTRL_CHECKED);
    add_search(screen);
    list_picker = lv_dropdown_create(screen);
    lv_obj_set_width(list_picker, LV_PCT(94));
    lv_obj_set_style_margin_top(list_picker, 10, 0);
    lv_obj_add_event_cb(list_picker, on_pick_list, LV_EVENT_VALUE_CHANGED, NULL);

    for (int i = 0; i < PAGE_COUNT; i++) {
        pages[i] = ui_box(screen, LV_FLEX_FLOW_COLUMN);
        lv_obj_set_width(pages[i], LV_PCT(100));
        lv_obj_set_flex_grow(pages[i], 1);
        // Clickable, or a finger between the buttons would scroll nothing.
        lv_obj_add_flag(pages[i], LV_OBJ_FLAG_SCROLLABLE | LV_OBJ_FLAG_CLICKABLE);
        lv_obj_set_scroll_dir(pages[i], LV_DIR_VER);
        lv_obj_set_style_pad_all(pages[i], 14, 0);
        lv_obj_set_style_pad_bottom(pages[i], 0, 0);
        lv_obj_set_style_pad_row(pages[i], ROW_GAP, 0);
    }
    lv_obj_set_scroll_snap_y(pages[PANTRY], LV_SCROLL_SNAP_START);
    add_hint(pages[PANTRY], "Lade ...");

    tabs = choice(screen, tab_map, 88, on_tab);
    lv_obj_set_style_bg_color(tabs, SURFACE, 0);
    lv_obj_set_style_bg_opa(tabs, LV_OPA_COVER, 0);
    lv_obj_set_style_radius(tabs, 0, 0);
    add_search_keys(screen);
    show_page(PANTRY);
    lv_timer_create(refresh, 200, NULL);
    ui_unlock();
}

bool ui_home_ready(void)
{
    return tabs;
}

void ui_home_sleep(void)
{
    if (!tabs) return;
    show_search(false);
    show_page(PANTRY);
}

void ui_home_update(bool data_changed, const char *offline_reason)
{
    stale |= data_changed;
    lv_label_set_text(status, offline_reason ? LV_SYMBOL_WARNING "  Offline" : "");
}
