#pragma once
#include "lvgl.h"

// Test page: shows the camera and what barcodes it can read. Nothing is changed, stored or sent.
// Call all of these in LVGL's task.
void scan_page(lv_obj_t *parent); // creates the contents once
void scan_start(void);
void scan_stop(void);
