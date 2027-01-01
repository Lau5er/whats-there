#include "pictures.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "driver/jpeg_decode.h"
#include "esp_log.h"
#include "panel.h"

#define MAX_PICTURES 1000 // about 8 MB
#define MAX_PIXELS (12 * 1000 * 1000)
#define MAX_TRIES 3

static const char *TAG = "pictures";

typedef struct picture_entry {
    struct picture_entry *next;
    char *url;
    int tries;
    lv_image_dsc_t image; // data is NULL until it is loaded
} picture_entry_t;

static picture_entry_t *entries;
static int entry_count;

static picture_entry_t *find(const char *url)
{
    picture_entry_t *e = entries;
    while (e && (!url || strcmp(e->url, url))) e = e->next;
    return e;
}

bool picture_loading(const char *url)
{
    const picture_entry_t *known = find(url);
    return known && !known->image.data && known->tries < MAX_TRIES;
}

const lv_image_dsc_t *picture(const char *url)
{
    if (!url || !url[0]) return NULL;
    const picture_entry_t *known = find(url);
    if (known) return known->image.data ? &known->image : NULL;
    if (entry_count >= MAX_PICTURES) return NULL;
    picture_entry_t *e = calloc(1, sizeof *e);
    if (!e) return NULL;
    e->url = strdup(url);
    if (!e->url) {
        free(e);
        return NULL;
    }
    picture_entry_t **end = &entries; // the first asked for is loaded first
    while (*end) end = &(*end)->next;
    *end = e;
    entry_count++;
    return NULL;
}

// Cuts the middle square out of the picture and shrinks it, averaging up to 4x4 points per pixel.
static uint16_t *shrink(const uint16_t *from, uint32_t stride, uint32_t width, uint32_t height)
{
    uint16_t *to = malloc(PICTURE_SIZE * PICTURE_SIZE * sizeof *to);
    if (!to) return NULL;
    uint32_t side = width < height ? width : height, left = (width - side) / 2, top = (height - side) / 2;
    for (uint32_t i = 0; i < PICTURE_SIZE * PICTURE_SIZE; i++) {
        uint32_t x = i % PICTURE_SIZE, y = i / PICTURE_SIZE, r = 0, g = 0, b = 0;
        for (uint32_t s = 0; s < 16; s++) {
            uint32_t sx = left + (x * 4 + s % 4) * side / (PICTURE_SIZE * 4), sy = top + (y * 4 + s / 4) * side / (PICTURE_SIZE * 4);
            uint16_t c = from[sy * stride + sx];
            r += c >> 11;
            g += (c >> 5) & 63;
            b += c & 31;
        }
        to[i] = (r / 16) << 11 | (g / 16) << 5 | b / 16;
    }
    return to;
}

// Baseline JPEG, by the P4's decoder. Anything else (PNG, WebP, progressive) gives NULL.
static uint16_t *decode(const uint8_t *data, size_t length)
{
    static jpeg_decoder_handle_t decoder;
    const jpeg_decode_engine_cfg_t engine = {.timeout_ms = 500};
    if (!decoder && jpeg_new_decoder_engine(&engine, &decoder) != ESP_OK) return NULL;

    jpeg_decode_picture_info_t info;
    if (length < 4 || data[0] != 0xFF || data[1] != 0xD8 || jpeg_decoder_get_info(data, length, &info) != ESP_OK) return NULL;
    if (!info.width || !info.height || (uint64_t)info.width * info.height > MAX_PIXELS) return NULL;
    // The decoder writes whole blocks.
    uint32_t stride = (info.width + 15) & ~15u, rows = (info.height + 15) & ~15u;
    if (info.sample_method == JPEG_DOWN_SAMPLING_YUV444 || info.sample_method == JPEG_DOWN_SAMPLING_GRAY) stride = (info.width + 7) & ~7u;

    size_t in_size, out_size;
    const jpeg_decode_memory_alloc_cfg_t in_cfg = {.buffer_direction = JPEG_DEC_ALLOC_INPUT_BUFFER};
    const jpeg_decode_memory_alloc_cfg_t out_cfg = {.buffer_direction = JPEG_DEC_ALLOC_OUTPUT_BUFFER};
    uint8_t *in = jpeg_alloc_decoder_mem(length, &in_cfg, &in_size);
    uint8_t *out = jpeg_alloc_decoder_mem(stride * rows * 2, &out_cfg, &out_size);
    uint16_t *small = NULL;
    if (in && out) {
        memcpy(in, data, length);
        const jpeg_decode_cfg_t cfg = {
            .output_format = JPEG_DECODE_OUT_FORMAT_RGB565,
            .rgb_order = JPEG_DEC_RGB_ELEMENT_ORDER_BGR, // what LVGL calls RGB565
            .conv_std = JPEG_YUV_RGB_CONV_STD_BT601,
        };
        uint32_t written;
        if (jpeg_decoder_process(decoder, &cfg, in, length, out, out_size, &written) == ESP_OK)
            small = shrink((const uint16_t *)out, stride, info.width, info.height);
    }
    free(in);
    free(out);
    return small;
}

bool pictures_load(const char *server, bool *shown)
{
    ui_lock();
    picture_entry_t *e = entries;
    while (e && (e->image.data || e->tries >= MAX_TRIES)) e = e->next;
    ui_unlock();
    if (!e) return false;

    // Entries are never removed, and only this task changes them: no lock while loading.
    e->tries++;
    char *data = NULL;
    size_t length = 0;
    int status = net_picture(server, e->url, &data, &length);
    uint16_t *small = status == 200 ? decode((uint8_t *)data, length) : NULL;
    free(data);
    if (!small) {
        ESP_LOGW(TAG, "HTTP %d, %u bytes, not shown", status, (unsigned)length);
        if (status && status != 401) e->tries = MAX_TRIES; // asking again would not help
        *shown = e->tries >= MAX_TRIES; // no longer loading
        return true;
    }
    ui_lock();
    e->image = (lv_image_dsc_t){
        .header = {.magic = LV_IMAGE_HEADER_MAGIC, .cf = LV_COLOR_FORMAT_RGB565, .w = PICTURE_SIZE, .h = PICTURE_SIZE, .stride = PICTURE_SIZE * 2},
        .data_size = PICTURE_SIZE * PICTURE_SIZE * 2,
        .data = (const uint8_t *)small,
    };
    ui_unlock();
    *shown = true;
    return true;
}
