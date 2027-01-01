#pragma once
#include <stdbool.h>

#include "lvgl.h"

// Small pictures of the items, loaded one by one and kept in memory. All but pictures_load need the display lock.

#define PICTURE_SIZE 64

// The picture at this address; NULL while it is not there yet (it is loaded soon) or cannot be shown.
const lv_image_dsc_t *picture(const char *url);
bool picture_loading(const char *url); // not there yet, but still to come

// Loads the next one that was asked for; false if there is none. [shown]: there is something new to draw.
bool pictures_load(const char *server, bool *shown);
