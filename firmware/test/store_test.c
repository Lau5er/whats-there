// Runs on the PC: firmware/test/run.sh
#undef NDEBUG
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "store.h"

static int ids;
void new_uuid(char out[ID_SIZE]) { snprintf(out, ID_SIZE, "op-%d", ++ids); }

static bool apply(const char *json)
{
    cJSON *response = cJSON_Parse(json);
    assert(response);
    bool changed = store_apply(response);
    cJSON_Delete(response);
    return changed;
}

// store_request, checked for a piece of text; the caller frees it.
static char *request_with(const char *expected)
{
    char *body = store_request();
    if (!strstr(body, expected)) printf("missing %s\nin %s\n", expected, body);
    assert(strstr(body, expected));
    return body;
}

#define HOME "\"households\":[{\"id\":\"h\",\"restockListId\":\"l\"}],"
#define LISTS "\"shoppingListIds\":[\"l\"],"

int main(void)
{
    free(request_with("\"cursor\":0"));
    assert(apply("{\"cursor\":5," HOME LISTS
        "\"shoppingLists\":[{\"id\":\"l\",\"name\":\"Einkauf\",\"isDeleted\":false}],"
        "\"pantryItems\":["
        "{\"id\":\"z\",\"householdId\":\"h\",\"name\":\"Zucker\",\"quantity\":1,\"isDeleted\":false},"
        "{\"id\":\"o\",\"householdId\":\"h\",\"name\":\"\xC3\x96l\",\"quantity\":2,\"targetQuantity\":4,\"barcode\":\"123\",\"imageUrl\":\"/api/v1/photos/1\",\"location\":\"cupboard\",\"isDeleted\":false},"
        "{\"id\":\"n\",\"householdId\":\"h\",\"name\":\"Nudeln\",\"quantity\":5,\"barcode\":null,\"isDeleted\":false}],"
        "\"shoppingItems\":["
        "{\"id\":\"s1\",\"listId\":\"l\",\"name\":\"Oliven\xC3\xB6l\",\"quantity\":2,\"isBought\":false,\"isDeleted\":false,\"restockForPantryItemId\":\"o\"},"
        "{\"id\":\"s2\",\"listId\":\"l\",\"name\":\"nudeln\",\"quantity\":3,\"isBought\":false,\"isDeleted\":false,\"category\":\"staples\",\"imageUrl\":\"https://x/n.jpg\"},"
        "{\"id\":\"s3\",\"listId\":\"l\",\"name\":\"Nudeln\",\"quantity\":9,\"isBought\":true,\"isDeleted\":false}]}"));

    // German order; aisles before items without one.
    assert(!strcmp(store.pantry[0].id, "n") && !strcmp(store.pantry[1].id, "o") && !strcmp(store.pantry[2].id, "z"));
    assert(!strcmp(store.shopping[0].id, "s2"));
    assert(pantry_find("o")->target == 4 && pantry_find("n")->target == -1);
    assert(pantry_find_barcode("123", true) == pantry_find("o") && !pantry_find_barcode("9", true));
    assert(pantry_find_barcode("0123", true) == pantry_find("o") && !pantry_find_barcode("1230", false));
    assert(!strcmp(store.restock_list, "l"));

    // On the list: linked by the server, or the same name; what is ticked off does not count.
    assert(pantry_on_list(pantry_find("o")) == 2);
    assert(pantry_on_list(pantry_find("n")) == 3);
    assert(pantry_on_list(pantry_find("z")) == 0);

    // Searching: any case, with or without umlauts, any part of the name.
    assert(pantry_matches(pantry_find("o"), "\xC3\xB6") && pantry_matches(pantry_find("o"), "OL") && !pantry_matches(pantry_find("o"), "olx"));
    assert(pantry_matches(pantry_find("n"), "del") && pantry_matches(pantry_find("n"), ""));

    // The household's own photo wins over the product picture.
    assert(!strcmp(shopping_picture(shopping_find("s1")), "/api/v1/photos/1"));
    assert(!strcmp(shopping_picture(shopping_find("s2")), "https://x/n.jpg") && !shopping_picture(shopping_find("s3")));

    // Never below zero.
    pantry_change("z", -1);
    pantry_change("z", -1);
    assert(pantry_quantity(pantry_find("z")) == 0);

    // Taps are collected into one op, and shown at once.
    pantry_change("n", 1);
    pantry_change("n", 1);
    shopping_set_bought("s2", true);
    assert(pantry_quantity(pantry_find("n")) == 7 && pantry_on_list(pantry_find("n")) == 0);
    char *first = request_with("\"cursor\":5");
    assert(strstr(first, "\"id\":\"n\",\"quantityDelta\":2") && strstr(first, "\"id\":\"z\",\"quantityDelta\":-1"));
    assert(strstr(first, "\"id\":\"s2\",\"fields\":[\"isBought\"],\"isBought\":true"));
    free(first);

    // A tap while the request is under way survives the answer and goes out with the next one only.
    pantry_change("n", -1);
    shopping_set_bought("s2", false);
    assert(pantry_quantity(pantry_find("n")) == 6);
    assert(apply("{\"cursor\":9," HOME LISTS
        "\"pantryItems\":[{\"id\":\"n\",\"householdId\":\"h\",\"name\":\"Nudeln\",\"quantity\":7,\"isDeleted\":false},"
        "{\"id\":\"z\",\"householdId\":\"h\",\"name\":\"Zucker\",\"quantity\":0,\"isDeleted\":false}],"
        "\"shoppingItems\":[{\"id\":\"s2\",\"listId\":\"l\",\"name\":\"nudeln\",\"quantity\":3,\"isBought\":true,\"isDeleted\":false}]}"));
    assert(pantry_quantity(pantry_find("n")) == 6 && !shopping_bought(shopping_find("s2")));
    char *second = request_with("\"quantityDelta\":-1");
    assert(strstr(second, "\"isBought\":false") && !strstr(second, "\"id\":\"z\""));
    free(second);

    // Refused as a whole: back to what the server has.
    store_rejected();
    assert(pantry_quantity(pantry_find("n")) == 7 && shopping_bought(shopping_find("s2")));

    // Nothing new: nothing to redraw.
    free(store_request());
    assert(!apply("{\"cursor\":9," HOME LISTS "\"pantryItems\":[]}"));

    // Onto the list: one that is there gets more, another becomes a new item, both at once.
    shopping_add("l", "o", 1); // linked with s1, which has 2
    assert(store.shopping_count == 3 && pantry_on_list(pantry_find("o")) == 3);
    shopping_add("l", "z", 2);
    shopping_add("l", "z", 1);
    assert(store.shopping_count == 4 && pantry_on_list(pantry_find("z")) == 3);
    const char *added = NULL;
    for (int i = 0; i < store.shopping_count; i++) if (!strcmp(store.shopping[i].name, "Zucker")) added = store.shopping[i].id;
    char id[ID_SIZE], row[400];
    strcpy(id, added);
    char *more = request_with("\"fields\":[\"listId\",\"name\"],\"listId\":\"l\",\"name\":\"Zucker\",\"quantityDelta\":3");
    assert(strstr(more, "\"id\":\"s1\",\"fields\":[],\"quantityDelta\":1"));
    free(more);
    // One more while that is under way: no second "new", just one more.
    shopping_add("l", "z", 1);
    assert(pantry_on_list(pantry_find("z")) == 4);
    snprintf(row, sizeof row, "{\"cursor\":9," HOME LISTS "\"shoppingItems\":["
        "{\"id\":\"s1\",\"listId\":\"l\",\"name\":\"Oel\",\"quantity\":3,\"isBought\":false,\"isDeleted\":false,\"restockForPantryItemId\":\"o\"},"
        "{\"id\":\"%s\",\"listId\":\"l\",\"name\":\"Zucker\",\"quantity\":3,\"isBought\":false,\"isDeleted\":false}]}", id);
    assert(apply(row));
    assert(pantry_on_list(pantry_find("o")) == 3 && pantry_on_list(pantry_find("z")) == 4);
    more = request_with("\"fields\":[],\"quantityDelta\":1");
    assert(!strstr(more, "listId"));
    free(more);
    // The server takes nothing of it: a new item it refused goes away again.
    shopping_add("l", "n", 1); // ticked off on the list, so a new one
    assert(store.shopping_count == 5);
    assert(apply("{\"cursor\":9," HOME LISTS "\"pantryItems\":[]}"));
    assert(store.shopping_count == 5 && pantry_on_list(pantry_find("n")) == 1); // not sent yet
    free(request_with("\"name\":\"Nudeln\""));
    assert(apply("{\"cursor\":9," HOME LISTS "\"pantryItems\":[]}"));
    assert(store.shopping_count == 4 && pantry_on_list(pantry_find("n")) == 0);

    // Deleted items go, also with a change of ours still waiting.
    pantry_change("z", 1);
    assert(apply("{\"cursor\":10," HOME LISTS "\"pantryItems\":[{\"id\":\"z\",\"householdId\":\"h\",\"name\":\"Zucker\",\"quantity\":0,\"isDeleted\":true}]}"));
    assert(!pantry_find("z") && store.pantry_count == 2);
    char *third = store_request();
    assert(!strstr(third, "quantityDelta"));
    free(third);

    // A list no longer shared takes its items along; leaving the household empties the pantry.
    assert(apply("{\"cursor\":11," HOME "\"shoppingListIds\":[]}"));
    assert(!store.shopping_count && !store.list_count && store.pantry_count == 2);
    assert(apply("{\"cursor\":12,\"households\":[],\"shoppingListIds\":[]}"));
    assert(!store.pantry_count);
    // Two items with one barcode: taken from the one there is some of.
    assert(apply("{\"cursor\":13," HOME "\"pantryItems\":["
        "{\"id\":\"a\",\"householdId\":\"h\",\"name\":\"A\",\"quantity\":0,\"barcode\":\"77\",\"isDeleted\":false},"
        "{\"id\":\"b\",\"householdId\":\"h\",\"name\":\"B\",\"quantity\":1,\"barcode\":\"077\",\"isDeleted\":false}]}"));
    assert(pantry_find_barcode("77", true) == pantry_find("b") && pantry_find_barcode("77", false) == pantry_find("a"));
    pantry_change("b", -1);
    assert(pantry_find_barcode("77", true) == pantry_find("a"));
    // Alternatives: next to each other under the group's name, and counted together.
    assert(apply("{\"cursor\":14," HOME "\"shoppingListIds\":[\"l\"],\"shoppingLists\":[{\"id\":\"l\",\"householdId\":\"h\",\"name\":\"L\",\"isDeleted\":false}],\"pantryItems\":["
        "{\"id\":\"a\",\"isDeleted\":true,\"name\":\"A\"},{\"id\":\"b\",\"isDeleted\":true,\"name\":\"B\"},"
        "{\"id\":\"z1\",\"householdId\":\"h\",\"name\":\"Zoro\",\"groupName\":\"Tomaten\",\"quantity\":3,\"targetQuantity\":4,\"barcode\":\"1\",\"isDeleted\":false},"
        "{\"id\":\"t\",\"householdId\":\"h\",\"name\":\"Tomaten\",\"quantity\":9,\"isDeleted\":false},"
        "{\"id\":\"b1\",\"householdId\":\"h\",\"name\":\"Baresa\",\"groupName\":\"Tomaten\",\"quantity\":0,\"targetQuantity\":4,\"barcode\":\"2\",\"isDeleted\":false},"
        "{\"id\":\"s\",\"householdId\":\"h\",\"name\":\"Salz\",\"groupName\":\"Salze\",\"quantity\":1,\"isDeleted\":false}]}"));
    assert(store.pantry_count == 4 && !strcmp(store.pantry[0].id, "s") && !strcmp(store.pantry[1].id, "b1") && !strcmp(store.pantry[2].id, "z1"));
    pantry_item_t *b1 = pantry_find("b1"), *z1 = pantry_find("z1"), *salt = pantry_find("s");
    assert(pantry_grouped(b1) && pantry_together(b1, z1) && !pantry_grouped(pantry_find("t")));
    assert(!pantry_grouped(salt) && !strcmp(pantry_title(salt), "Salz")); // a group of one is just the item
    assert(pantry_total(b1) == 3 && pantry_target(b1) == 4 && !strcmp(pantry_title(b1), "Tomaten"));
    assert(pantry_only_one_left(b1) == z1);
    pantry_change("b1", 1);
    assert(pantry_total(z1) == 4 && !pantry_only_one_left(b1));
    assert(pantry_matches(b1, "tomat") && pantry_matches(b1, "bare") && !pantry_matches(b1, "salz"));
    assert(pantry_matches(b1, "b") && pantry_matches(b1, "t") && !pantry_matches(b1, "a")); // one letter: the start
    shopping_add("l", "b1", 2);
    assert(shopping_matches(&store.shopping[0], "T") && shopping_matches(&store.shopping[0], "maten") && !shopping_matches(&store.shopping[0], "m"));
    shopping_add("l", "z1", 1); // the same entry
    assert(store.shopping_count == 1 && !strcmp(store.shopping[0].name, "Tomaten") && !store.shopping[0].barcode);
    assert(pantry_on_list(b1) == 3 && pantry_on_list(z1) == 3);
    puts("store_test: ok");
}
