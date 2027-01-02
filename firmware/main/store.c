#include "store.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>

store_t store;
static double cursor;

// The app's order of aisles (Categories.kt); items without one come last.
static const char *const categories[] = {"produce", "bakery", "dairy", "meat_fish", "frozen", "staples", "snacks", "drinks", "household", "other"};
#define CATEGORY_COUNT ((int)(sizeof categories / sizeof *categories))

// ---------- reading JSON ----------

static const char *text(const cJSON *row, const char *field)
{
    return cJSON_GetStringValue(cJSON_GetObjectItemCaseSensitive(row, field)); // NULL if missing or null
}

static void copy_text(char *to, size_t size, const cJSON *row, const char *field)
{
    const char *value = text(row, field);
    snprintf(to, size, "%s", value ? value : "");
}

static int number(const cJSON *row, const char *field, int otherwise)
{
    const cJSON *value = cJSON_GetObjectItemCaseSensitive(row, field);
    return cJSON_IsNumber(value) ? value->valueint : otherwise;
}

static bool flag(const cJSON *row, const char *field)
{
    return cJSON_IsTrue(cJSON_GetObjectItemCaseSensitive(row, field));
}

static void replace(char **to, const char *value)
{
    free(*to);
    *to = value ? strdup(value) : NULL;
}

static void *grow(void *rows, int count, size_t size)
{
    void *more = realloc(rows, (count + 1) * size);
    if (!more) abort();
    memset((char *)more + count * size, 0, size);
    return more;
}

// ---------- order ----------

// Lower case, umlauts as their base letter: the order of a German dictionary, as in the app (PantrySort.kt).
static void sort_key(const char *name, char *key, size_t size)
{
    size_t n = 0;
    for (const unsigned char *c = (const unsigned char *)name; *c && n + 2 < size; c++) {
        if (*c == 0xC3 && c[1]) {
            c++;
            switch (*c) {
                case 0x84: case 0xA4: key[n++] = 'a'; continue;
                case 0x96: case 0xB6: key[n++] = 'o'; continue;
                case 0x9C: case 0xBC: key[n++] = 'u'; continue;
                case 0x9F: key[n++] = 's'; key[n++] = 's'; continue;
                default: key[n++] = (char)0xC3; key[n++] = (char)*c; continue;
            }
        }
        key[n++] = *c >= 'A' && *c <= 'Z' ? *c + 32 : (char)*c;
    }
    key[n] = 0;
}

static int compare(const char *name_a, const char *name_b, const char *id_a, const char *id_b)
{
    char a[128], b[128];
    sort_key(name_a, a, sizeof a);
    sort_key(name_b, b, sizeof b);
    int order = strcmp(a, b);
    return order ? order : strcmp(id_a, id_b);
}

static int by_name(const void *x, const void *y)
{
    const pantry_item_t *a = x, *b = y;
    int order = compare(a->group ? a->group : a->name, b->group ? b->group : b->name, "", "");
    if (!order) order = !a->group - !b->group; // nothing else in between
    if (!order && a->group) order = strcmp(a->group, b->group);
    if (!order && a->group) order = strcmp(a->household, b->household);
    return order ? order : compare(a->name, b->name, a->id, b->id);
}

static int by_category(const void *x, const void *y)
{
    const shopping_item_t *a = x, *b = y;
    return a->category != b->category ? a->category - b->category : compare(a->name, b->name, a->id, b->id);
}

static int by_list_name(const void *x, const void *y)
{
    const shopping_list_t *a = x, *b = y;
    return compare(a->name, b->name, a->id, b->id);
}

// ---------- pantry ----------

pantry_item_t *pantry_find(const char *id)
{
    for (int i = 0; i < store.pantry_count; i++)
        if (!strcmp(store.pantry[i].id, id)) return &store.pantry[i];
    return NULL;
}

pantry_item_t *pantry_find_barcode(const char *barcode, bool take)
{
    // The same number comes with or without leading zeros, depending on who reads it (UPC-A, EAN-13).
    barcode += strspn(barcode, "0");
    pantry_item_t *found = NULL;
    for (int i = 0; i < store.pantry_count; i++) {
        pantry_item_t *item = &store.pantry[i];
        if (!item->barcode || strcmp(item->barcode + strspn(item->barcode, "0"), barcode)) continue;
        if (!take || pantry_quantity(item) > 0) return item;
        if (!found) found = item;
    }
    return found;
}

// In any case, umlauts also as their base letter. A single letter has to start a word: a quick way to what begins with it.
static bool matches(const char *value, const char *typed)
{
    char name[256], part[64]; // names have up to 200 characters
    sort_key(value, name, sizeof name);
    sort_key(typed, part, sizeof part);
    const char *at = strstr(name, part);
    if (part[0] && !part[1]) while (at && at != name && !strchr(" (-", at[-1])) at = strstr(at + 1, part);
    return at;
}

bool pantry_matches(const pantry_item_t *item, const char *typed)
{
    return matches(item->name, typed) || (item->group && matches(item->group, typed));
}

bool shopping_matches(const shopping_item_t *item, const char *typed)
{
    return matches(item->name, typed) || (item->note && matches(item->note, typed));
}

int pantry_quantity(const pantry_item_t *item)
{
    int quantity = item->quantity + item->sent + item->pending;
    return quantity > 0 ? quantity : 0;
}

void pantry_change(const char *id, int delta)
{
    pantry_item_t *item = pantry_find(id);
    if (item && pantry_quantity(item) + delta >= 0) item->pending += delta;
}

// As the app matches them (findMatchingActive in Daos.kt), after the server's own link.
static bool same_product(const pantry_item_t *pantry, const shopping_item_t *shopping)
{
    if (shopping->restock_for[0]) return !strcmp(shopping->restock_for, pantry->id);
    if (pantry->barcode && shopping->barcode) return !strcmp(pantry->barcode, shopping->barcode);
    return !strcasecmp(pantry->name, shopping->name);
}

bool pantry_together(const pantry_item_t *a, const pantry_item_t *b)
{
    return a == b || (a->group && b->group && !strcmp(a->group, b->group) && !strcmp(a->household, b->household));
}

// The next one after [last] (NULL = the first) that belongs together with [item].
static pantry_item_t *next_together(const pantry_item_t *item, const pantry_item_t *last)
{
    for (int i = last ? last - store.pantry + 1 : 0; i < store.pantry_count; i++)
        if (pantry_together(item, &store.pantry[i])) return &store.pantry[i];
    return NULL;
}

bool pantry_grouped(const pantry_item_t *item)
{
    return next_together(item, next_together(item, NULL));
}

const char *pantry_title(const pantry_item_t *item)
{
    return pantry_grouped(item) ? item->group : item->name;
}

int pantry_total(const pantry_item_t *item)
{
    int sum = 0;
    for (const pantry_item_t *i = next_together(item, NULL); i; i = next_together(item, i)) sum += pantry_quantity(i);
    return sum;
}

int pantry_target(const pantry_item_t *item)
{
    int target = -1;
    for (const pantry_item_t *i = next_together(item, NULL); i; i = next_together(item, i))
        if (i->target > target) target = i->target;
    return target;
}

pantry_item_t *pantry_only_one_left(const pantry_item_t *item)
{
    pantry_item_t *left = NULL;
    for (pantry_item_t *i = next_together(item, NULL); i; i = next_together(item, i)) {
        if (!pantry_quantity(i)) continue;
        if (left) return NULL;
        left = i;
    }
    return left;
}

// Is this what to buy for the item or one of its alternatives?
static bool is_for(const pantry_item_t *item, const shopping_item_t *shopping)
{
    if (!shopping->restock_for[0] && pantry_grouped(item) && !strcasecmp(item->group, shopping->name)) return true;
    for (const pantry_item_t *i = next_together(item, NULL); i; i = next_together(item, i))
        if (same_product(i, shopping)) return true;
    return false;
}

int pantry_on_list(const pantry_item_t *item)
{
    int sum = 0;
    for (int i = 0; i < store.shopping_count; i++)
        if (!shopping_bought(&store.shopping[i]) && is_for(item, &store.shopping[i])) sum += shopping_quantity(&store.shopping[i]);
    return sum;
}

static void remove_pantry(int i)
{
    free(store.pantry[i].name);
    free(store.pantry[i].group);
    free(store.pantry[i].barcode);
    free(store.pantry[i].picture);
    store.pantry[i] = store.pantry[--store.pantry_count];
}

static void apply_pantry(const cJSON *row)
{
    const char *id = text(row, "id"), *name = text(row, "name");
    if (!id || !name) return;
    pantry_item_t *item = pantry_find(id);
    if (flag(row, "isDeleted")) {
        if (item) remove_pantry(item - store.pantry);
        return;
    }
    if (!item) {
        store.pantry = grow(store.pantry, store.pantry_count, sizeof *item);
        item = &store.pantry[store.pantry_count++];
        copy_text(item->id, sizeof item->id, row, "id");
    }
    copy_text(item->household, sizeof item->household, row, "householdId");
    copy_text(item->location, sizeof item->location, row, "location");
    replace(&item->name, name);
    replace(&item->group, text(row, "groupName"));
    replace(&item->barcode, text(row, "barcode"));
    replace(&item->picture, text(row, "imageUrl"));
    item->quantity = number(row, "quantity", 0);
    item->target = number(row, "targetQuantity", -1);
}

// ---------- shopping ----------

shopping_item_t *shopping_find(const char *id)
{
    for (int i = 0; i < store.shopping_count; i++)
        if (!strcmp(store.shopping[i].id, id)) return &store.shopping[i];
    return NULL;
}

bool shopping_bought(const shopping_item_t *item)
{
    return item->pending >= 0 ? item->pending : item->sent >= 0 ? item->sent : item->bought;
}

// As in the app (pantryPhotoFor): the household's own photo of it in the pantry, else the product picture.
const char *shopping_picture(const shopping_item_t *item)
{
    for (int i = 0; i < store.pantry_count; i++) {
        const char *photo = store.pantry[i].picture;
        if (photo && photo[0] == '/' && same_product(&store.pantry[i], item)) return photo;
    }
    return item->picture;
}

void shopping_set_bought(const char *id, bool bought)
{
    shopping_item_t *item = shopping_find(id);
    if (item) item->pending = bought;
}

static void remove_shopping(int i)
{
    free(store.shopping[i].name);
    free(store.shopping[i].barcode);
    free(store.shopping[i].note);
    free(store.shopping[i].picture);
    store.shopping[i] = store.shopping[--store.shopping_count];
}

int shopping_quantity(const shopping_item_t *item)
{
    return item->quantity + item->more_sent + item->more_pending;
}

static shopping_item_t *new_shopping(const char *id)
{
    store.shopping = grow(store.shopping, store.shopping_count, sizeof *store.shopping);
    shopping_item_t *item = &store.shopping[store.shopping_count++];
    snprintf(item->id, sizeof item->id, "%s", id);
    item->sent = item->pending = -1;
    return item;
}

void shopping_add(const char *list, const char *pantry_id, int quantity)
{
    const pantry_item_t *pantry = pantry_find(pantry_id);
    if (!pantry || !list[0] || quantity < 1) return;
    for (int i = 0; i < store.shopping_count; i++) {
        shopping_item_t *item = &store.shopping[i];
        if (strcmp(item->list, list) || shopping_bought(item) || !is_for(pantry, item)) continue;
        item->more_pending += quantity;
        return;
    }
    char id[ID_SIZE];
    new_uuid(id);
    shopping_item_t *item = new_shopping(id);
    item->state = NEW;
    snprintf(item->list, sizeof item->list, "%s", list);
    replace(&item->name, pantry_title(pantry));
    replace(&item->barcode, pantry_grouped(pantry) ? NULL : pantry->barcode); // any of them will do
    replace(&item->picture, pantry->picture);
    item->category = CATEGORY_COUNT;
    item->more_pending = quantity;
    qsort(store.shopping, store.shopping_count, sizeof *store.shopping, by_category);
}

static void apply_shopping(const cJSON *row)
{
    const char *id = text(row, "id"), *name = text(row, "name"), *category = text(row, "category");
    if (!id || !name) return;
    shopping_item_t *item = shopping_find(id);
    if (flag(row, "isDeleted")) {
        if (item) remove_shopping(item - store.shopping);
        return;
    }
    if (!item) item = new_shopping(id);
    item->state = ON_SERVER;
    copy_text(item->list, sizeof item->list, row, "listId");
    copy_text(item->restock_for, sizeof item->restock_for, row, "restockForPantryItemId");
    replace(&item->name, name);
    replace(&item->barcode, text(row, "barcode"));
    replace(&item->note, text(row, "note"));
    replace(&item->picture, text(row, "imageUrl"));
    item->quantity = number(row, "quantity", 1);
    item->bought = flag(row, "isBought");
    for (item->category = 0; item->category < CATEGORY_COUNT; item->category++)
        if (category && !strcmp(category, categories[item->category])) break;
}

static void remove_list(int i)
{
    free(store.lists[i].name);
    store.lists[i] = store.lists[--store.list_count];
}

static void apply_list(const cJSON *row)
{
    const char *id = text(row, "id"), *name = text(row, "name");
    if (!id || !name) return;
    int i = 0;
    while (i < store.list_count && strcmp(store.lists[i].id, id)) i++;
    if (flag(row, "isDeleted")) {
        if (i < store.list_count) remove_list(i);
        return;
    }
    if (i == store.list_count) {
        store.lists = grow(store.lists, store.list_count++, sizeof *store.lists);
        copy_text(store.lists[i].id, sizeof store.lists[i].id, row, "id");
    }
    replace(&store.lists[i].name, name);
}

// ---------- sync ----------

static bool contains(const cJSON *ids, const char *id)
{
    const cJSON *row;
    cJSON_ArrayForEach(row, ids) {
        const char *value = cJSON_IsObject(row) ? text(row, "id") : cJSON_GetStringValue(row);
        if (value && !strcmp(value, id)) return true;
    }
    return false;
}

static cJSON *new_op(cJSON *ops, const char *id)
{
    char op_id[ID_SIZE];
    new_uuid(op_id);
    cJSON *op = cJSON_CreateObject();
    cJSON_AddStringToObject(op, "opId", op_id);
    cJSON_AddStringToObject(op, "id", id);
    cJSON_AddItemToArray(ops, op);
    return op;
}

char *store_request(void)
{
    cJSON *body = cJSON_CreateObject();
    cJSON_AddNumberToObject(body, "cursor", cursor);
    cJSON *ops = cJSON_AddArrayToObject(body, "pantryItemOps");
    for (int i = 0; i < store.pantry_count; i++) {
        pantry_item_t *item = &store.pantry[i];
        if (!item->pending) continue;
        cJSON_AddNumberToObject(new_op(ops, item->id), "quantityDelta", item->pending);
        item->sent = item->pending;
        item->pending = 0;
    }
    ops = cJSON_AddArrayToObject(body, "shoppingItemOps");
    for (int i = 0; i < store.shopping_count; i++) {
        shopping_item_t *item = &store.shopping[i];
        if (item->pending < 0 && !item->more_pending) continue;
        cJSON *op = new_op(ops, item->id);
        cJSON *fields = cJSON_AddArrayToObject(op, "fields");
        if (item->state == NEW) {
            cJSON_AddItemToArray(fields, cJSON_CreateString("listId"));
            cJSON_AddStringToObject(op, "listId", item->list);
            cJSON_AddItemToArray(fields, cJSON_CreateString("name"));
            cJSON_AddStringToObject(op, "name", item->name);
            if (item->barcode) {
                cJSON_AddItemToArray(fields, cJSON_CreateString("barcode"));
                cJSON_AddStringToObject(op, "barcode", item->barcode);
            }
            item->state = NEW_SENT;
        }
        if (item->pending >= 0) {
            cJSON_AddItemToArray(fields, cJSON_CreateString("isBought"));
            cJSON_AddBoolToObject(op, "isBought", item->pending);
        }
        if (item->more_pending) cJSON_AddNumberToObject(op, "quantityDelta", item->more_pending);
        item->sent = item->pending;
        item->pending = -1;
        item->more_sent = item->more_pending;
        item->more_pending = 0;
    }
    char *json = cJSON_PrintUnformatted(body);
    cJSON_Delete(body);
    if (!json) abort();
    return json;
}

// The request is settled: what it changed now comes from the server, if it was accepted.
static void forget_sent(void)
{
    for (int i = 0; i < store.pantry_count; i++) store.pantry[i].sent = 0;
    for (int i = 0; i < store.shopping_count; i++) {
        store.shopping[i].sent = -1;
        store.shopping[i].more_sent = 0;
    }
}

// New items the server did not take; called after its rows were applied.
static void drop_refused(void)
{
    for (int i = store.shopping_count - 1; i >= 0; i--)
        if (store.shopping[i].state == NEW_SENT) remove_shopping(i);
    if (store.shopping_count) qsort(store.shopping, store.shopping_count, sizeof *store.shopping, by_category);
}

void store_rejected(void)
{
    forget_sent();
    drop_refused();
}

bool store_apply(const cJSON *response)
{
    const cJSON *row;
    const cJSON *households = cJSON_GetObjectItemCaseSensitive(response, "households");
    const cJSON *list_ids = cJSON_GetObjectItemCaseSensitive(response, "shoppingListIds");
    const cJSON *pantry = cJSON_GetObjectItemCaseSensitive(response, "pantryItems");
    const cJSON *shopping = cJSON_GetObjectItemCaseSensitive(response, "shoppingItems");
    const cJSON *lists = cJSON_GetObjectItemCaseSensitive(response, "shoppingLists");
    bool changed = cJSON_GetArraySize(pantry) || cJSON_GetArraySize(shopping) || cJSON_GetArraySize(lists);

    // Applied or refused, either way these are settled: the rows below are the result.
    for (int i = 0; i < store.pantry_count; i++) changed |= store.pantry[i].sent != 0;
    for (int i = 0; i < store.shopping_count; i++) changed |= store.shopping[i].sent >= 0 || store.shopping[i].more_sent;
    forget_sent();

    cJSON_ArrayForEach(row, lists) apply_list(row);
    cJSON_ArrayForEach(row, pantry) apply_pantry(row);
    cJSON_ArrayForEach(row, shopping) apply_shopping(row);
    drop_refused();

    // The full lists of what may be seen: everything else is no longer ours.
    for (int i = store.list_count - 1; i >= 0; i--)
        if (!contains(list_ids, store.lists[i].id)) { remove_list(i); changed = true; }
    for (int i = store.shopping_count - 1; i >= 0; i--)
        if (!contains(list_ids, store.shopping[i].list)) { remove_shopping(i); changed = true; }
    for (int i = store.pantry_count - 1; i >= 0; i--)
        if (!contains(households, store.pantry[i].household)) { remove_pantry(i); changed = true; }

    const char *restock = text(cJSON_GetArrayItem(households, 0), "restockListId");
    snprintf(store.restock_list, sizeof store.restock_list, "%s", restock ? restock : "");

    if (store.pantry_count) qsort(store.pantry, store.pantry_count, sizeof *store.pantry, by_name);
    if (store.shopping_count) qsort(store.shopping, store.shopping_count, sizeof *store.shopping, by_category);
    if (store.list_count) qsort(store.lists, store.list_count, sizeof *store.lists, by_list_name);

    const cJSON *next = cJSON_GetObjectItemCaseSensitive(response, "cursor");
    if (cJSON_IsNumber(next)) cursor = next->valuedouble;
    return changed;
}
