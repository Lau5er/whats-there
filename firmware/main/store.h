#pragma once
#include <stdbool.h>

#include "cJSON.h"

// What the panel knows of the household, and the changes made on it that the server does not have yet
// (docs/SYNC.md). Kept in memory only. Not thread-safe: use it while holding the display lock.

#define ID_SIZE 37

typedef struct {
    char id[ID_SIZE];
    char household[ID_SIZE];
    char *name;
    char *group;       // alternatives to each other (other brands) have the same one; NULL = none
    char *barcode;     // NULL = none
    char *picture;     // address, or NULL
    char location[12]; // fridge, freezer, cupboard or empty
    int quantity;      // as the server last said
    int target;        // -1 = none
    int sent, pending; // changes in the request under way, and made since
} pantry_item_t;

typedef struct {
    char id[ID_SIZE];
    char list[ID_SIZE];
    char restock_for[ID_SIZE]; // pantry item, or empty
    char *name;
    char *barcode;
    char *note;
    char *picture;
    int category; // index into store_categories
    int quantity;
    int more_sent, more_pending; // added to the quantity here
    bool bought;
    signed char sent, pending; // new value of bought, -1 = unchanged
    enum { ON_SERVER, NEW, NEW_SENT } state;
} shopping_item_t;

typedef struct {
    char id[ID_SIZE];
    char *name;
} shopping_list_t;

typedef struct {
    pantry_item_t *pantry; // by name; those of a group next to each other, in the place of the group's name
    int pantry_count;
    shopping_item_t *shopping; // by category, then name
    int shopping_count;
    shopping_list_t *lists; // shared with the household, by name
    int list_count;
    char restock_list[ID_SIZE];
} store_t;

extern store_t store;

int pantry_quantity(const pantry_item_t *item);
// These are about the item together with its alternatives, if it has any.
bool pantry_together(const pantry_item_t *a, const pantry_item_t *b); // the same item, or alternatives
bool pantry_grouped(const pantry_item_t *item);                       // it has alternatives
const char *pantry_title(const pantry_item_t *item);                  // the group's name
int pantry_total(const pantry_item_t *item);
int pantry_target(const pantry_item_t *item);  // -1 = none
int pantry_on_list(const pantry_item_t *item); // how many are still to buy, on all lists
pantry_item_t *pantry_only_one_left(const pantry_item_t *item); // the only one of them in stock; NULL if several or none

pantry_item_t *pantry_find(const char *id);
// What a search for [typed] finds: by name, and by group or note. A single letter finds words starting with it.
bool pantry_matches(const pantry_item_t *item, const char *typed);
bool shopping_matches(const shopping_item_t *item, const char *typed);
// Several items can have the same barcode: if one is to be taken out, one of which there is some.
pantry_item_t *pantry_find_barcode(const char *barcode, bool take);
void pantry_change(const char *id, int delta); // never below 0

int shopping_quantity(const shopping_item_t *item);
bool shopping_bought(const shopping_item_t *item);
shopping_item_t *shopping_find(const char *id);
const char *shopping_picture(const shopping_item_t *item); // NULL = none
void shopping_set_bought(const char *id, bool bought);
// Puts a pantry item (or its group) on a list; if it is on it already (not ticked off), its quantity goes up, as in the app.
void shopping_add(const char *list, const char *pantry_id, int quantity);

// The body of the next sync (free with cJSON_free). Send exactly this until the server has answered:
// its op ids keep a repeated request from being applied twice.
char *store_request(void);
bool store_apply(const cJSON *response); // the answer to store_request; false if nothing visible changed
void store_rejected(void);               // the server refused the request as a whole

void new_uuid(char out[ID_SIZE]); // provided by main.c and the test
