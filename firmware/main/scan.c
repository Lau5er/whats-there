#include "scan.h"

#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <unistd.h>

#include "bsp/esp-bsp.h"
#include "driver/ppa.h"
#include "esp_heap_caps.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "esp_video_device.h"
#include "esp_vision_libs/task/barcode.h"
#include "freertos/FreeRTOS.h"
#include "freertos/idf_additions.h"
#include "freertos/semphr.h"
#include "freertos/task.h"
#include "linux/videodev2.h"
#include "panel.h"
#include "store.h"
#include "ui.h"

#define BUFFERS 3
#define PREVIEW_WIDTH 560

static const char *TAG = "scan";

static lv_obj_t *preview, *number, *details, *hint;
static lv_image_dsc_t frame_image;
static volatile bool wanted;  // the page is open
static volatile bool running; // the task is alive

typedef struct {
    int fd;
    uint32_t width, height;
    uint8_t *buffers[BUFFERS];
    size_t length;
} camera_t;

// ---------- camera ----------

static bool camera_open(camera_t *c)
{
    static bool ready; // the driver stays once it has found the camera
    if (!ready && bsp_camera_start(NULL) != ESP_OK) return false;
    ready = true;
    c->fd = open(BSP_CAMERA_DEVICE, O_RDONLY);
    if (c->fd < 0) return false;

    struct v4l2_format format = {.type = V4L2_BUF_TYPE_VIDEO_CAPTURE};
    if (ioctl(c->fd, VIDIOC_G_FMT, &format)) return false;
    format.fmt.pix.pixelformat = V4L2_PIX_FMT_RGB565;
    if (ioctl(c->fd, VIDIOC_S_FMT, &format)) return false;
    c->width = format.fmt.pix.width;
    c->height = format.fmt.pix.height;
    ESP_LOGI(TAG, "camera: %ux%u", (unsigned)c->width, (unsigned)c->height);

    struct v4l2_requestbuffers request = {.count = BUFFERS, .type = V4L2_BUF_TYPE_VIDEO_CAPTURE, .memory = V4L2_MEMORY_MMAP};
    if (ioctl(c->fd, VIDIOC_REQBUFS, &request)) return false;
    for (int i = 0; i < BUFFERS; i++) {
        struct v4l2_buffer buffer = {.index = i, .type = V4L2_BUF_TYPE_VIDEO_CAPTURE, .memory = V4L2_MEMORY_MMAP};
        if (ioctl(c->fd, VIDIOC_QUERYBUF, &buffer)) return false;
        c->length = buffer.length;
        c->buffers[i] = mmap(NULL, buffer.length, PROT_READ | PROT_WRITE, MAP_SHARED, c->fd, buffer.m.offset);
        if (!c->buffers[i] || ioctl(c->fd, VIDIOC_QBUF, &buffer)) return false;
    }
    int type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    return !ioctl(c->fd, VIDIOC_STREAMON, &type);
}

static void camera_close(camera_t *c)
{
    if (c->fd < 0) return;
    int type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    ioctl(c->fd, VIDIOC_STREAMOFF, &type);
    close(c->fd);
}

// ---------- reading ----------

static esp_vision_libs_status_t allocate(void *user, size_t items_bytes, size_t alignment, size_t payload_bytes,
                                         esp_vision_libs_result_storage_t *storage)
{
    storage->items = malloc(items_bytes);
    storage->items_capacity_bytes = items_bytes;
    if (payload_bytes) storage->payload = malloc(payload_bytes);
    storage->payload_capacity_bytes = payload_bytes;
    return storage->items && (storage->payload || !payload_bytes) ? ESP_VISION_LIBS_OK : ESP_VISION_LIBS_NO_MEMORY;
}

// The first barcode in a grey picture.
static bool read_barcode(esp_vision_libs_context_t context, const uint8_t *gray, uint32_t width, uint32_t height, char *text, size_t size)
{
    const esp_vision_libs_image_view_t image = {
        .data = gray, .size_bytes = width * height, .width = width, .height = height, .stride_bytes = width, .format = ESP_VISION_LIBS_GRAY8};
    const esp_vision_libs_codes_config_t limits = {.max_results = 8, .max_payload_bytes = 512};
    const esp_vision_libs_result_allocator_t allocator = {.allocate = allocate};
    esp_vision_libs_barcode_buffer_t found = {0};
    esp_vision_libs_bytes_buffer_t payload = {0};
    bool ok = esp_vision_libs_find_barcodes_with_allocator(context, &image, NULL, &limits, &allocator, &found, &payload) == ESP_VISION_LIBS_OK
        && found.count;
    if (ok) {
        const esp_vision_libs_bytes_ref_t code = found.items[0].payload;
        snprintf(text, size, "%.*s", (int)code.length, (const char *)payload.data + code.offset);
    }
    free(found.items);
    free(payload.data);
    return ok;
}

// Reads in a task of its own, always the newest frame: it takes longer than the camera needs for one.
typedef struct {
    esp_vision_libs_context_t context;
    uint8_t *gray;
    uint32_t width, height;
    SemaphoreHandle_t job, idle; // job: gray is filled (or stop is set); idle: gray may be filled
    volatile bool stop;
    // The result; changed while holding the display lock.
    char code[64];
    int64_t read_at;
    int took_ms;
} reader_t;

static void read_task(void *arg)
{
    reader_t *r = arg;
    while (xSemaphoreTake(r->job, portMAX_DELAY), !r->stop) {
        char code[sizeof r->code];
        int64_t start = esp_timer_get_time();
        bool found = read_barcode(r->context, r->gray, r->width, r->height, code, sizeof code);
        int took = (esp_timer_get_time() - start) / 1000;
        ui_lock();
        r->took_ms = took;
        if (found) {
            if (strcmp(code, r->code)) ESP_LOGI(TAG, "read %s in %d ms", code, took);
            strcpy(r->code, code);
            r->read_at = esp_timer_get_time();
        }
        ui_unlock();
        xSemaphoreGive(r->idle);
    }
    xSemaphoreGive(r->idle);
    vTaskDeleteWithCaps(NULL);
}

// Grey values of the frame, and how sharp its middle is: the mean difference between neighbours.
static int to_gray(const uint16_t *pixels, uint8_t *gray, uint32_t width, uint32_t height)
{
    // Green is most of the brightness, and has the finest steps in RGB565.
    for (uint32_t i = 0; i < width * height; i++) gray[i] = (pixels[i] >> 3) & 0xFC;
    uint32_t sum = 0, count = 0;
    for (uint32_t y = height / 3; y < height * 2 / 3; y += 4)
        for (uint32_t x = width / 3; x < width * 2 / 3; x++, count++) sum += abs(gray[y * width + x] - gray[y * width + x + 2]);
    return sum * 10 / count;
}

static void show(const reader_t *r, int sharpness, int per_second)
{
    lv_obj_invalidate(preview);
    lv_label_set_text_fmt(details, "Schärfe in der Mitte: %d\n%d Bilder/s, Suche %d ms", sharpness, per_second, r->took_ms);
    if (!r->code[0]) return;
    const pantry_item_t *item = pantry_find_barcode(r->code);
    lv_label_set_text_fmt(number, "%s\n%s\nvor %d s gelesen", r->code, item ? item->name : "Nicht im Vorrat",
                          (int)((esp_timer_get_time() - r->read_at) / 1000000));
}

// Shows the camera until the page is left; false if something failed.
static bool scan(camera_t *camera, reader_t *r)
{
    // The scaler works in steps of 1/16.
    int steps = PREVIEW_WIDTH * 16 / camera->width;
    uint32_t width = camera->width * steps / 16, height = camera->height * steps / 16;
    size_t size = (width * height * 2 + 127) & ~127u;
    uint8_t *small = heap_caps_aligned_calloc(128, 1, size, MALLOC_CAP_SPIRAM);
    ppa_client_handle_t scaler = NULL;
    const ppa_client_config_t scaler_cfg = {.oper_type = PPA_OPERATION_SRM};
    bool ok = steps && small && ppa_register_client(&scaler_cfg, &scaler) == ESP_OK;
    if (ok) {
        ui_lock();
        frame_image = (lv_image_dsc_t){
            .header = {.magic = LV_IMAGE_HEADER_MAGIC, .cf = LV_COLOR_FORMAT_RGB565, .w = width, .h = height, .stride = width * 2},
            .data_size = width * height * 2,
            .data = small,
        };
        lv_image_set_src(preview, &frame_image);
        ui_unlock();
    }
    int64_t second = esp_timer_get_time();
    int frames = 0, per_second = 0, sharpness = 0;
    while (ok && wanted) {
        struct v4l2_buffer buffer = {.type = V4L2_BUF_TYPE_VIDEO_CAPTURE, .memory = V4L2_MEMORY_MMAP};
        if (ioctl(camera->fd, VIDIOC_DQBUF, &buffer)) {
            ok = false;
            break;
        }
        const uint16_t *pixels = (const uint16_t *)camera->buffers[buffer.index];
        const ppa_srm_oper_config_t shrink = {
            .in = {.buffer = pixels, .pic_w = camera->width, .pic_h = camera->height, .block_w = camera->width, .block_h = camera->height,
                   .srm_cm = PPA_SRM_COLOR_MODE_RGB565},
            .out = {.buffer = small, .buffer_size = size, .pic_w = width, .pic_h = height, .srm_cm = PPA_SRM_COLOR_MODE_RGB565},
            .scale_x = steps / 16.0f, .scale_y = steps / 16.0f, .mode = PPA_TRANS_MODE_BLOCKING};
        ppa_do_scale_rotate_mirror(scaler, &shrink);
        if (xSemaphoreTake(r->idle, 0)) {
            sharpness = to_gray(pixels, r->gray, camera->width, camera->height);
            xSemaphoreGive(r->job);
        }
        ioctl(camera->fd, VIDIOC_QBUF, &buffer);
        frames++;
        int64_t now = esp_timer_get_time();
        if (now - second >= 1000000) {
            per_second = frames;
            frames = 0;
            second = now;
        }
        ui_lock();
        show(r, sharpness, per_second);
        ui_unlock();
        vTaskDelay(1); // lets the other tasks of this core run
    }
    ui_lock();
    lv_image_set_src(preview, NULL);
    ui_unlock();
    if (scaler) ppa_unregister_client(scaler);
    free(small);
    return ok;
}

static void scan_task(void *arg)
{
    camera_t camera = {.fd = -1};
    static reader_t r;
    r = (reader_t){.job = xSemaphoreCreateBinary(), .idle = xSemaphoreCreateBinary()};
    // ZXing takes its memory itself; this is for the library's own bookkeeping.
    const esp_vision_libs_context_config_t budget = {
        .persistent_internal_limit = 64 * 1024, .persistent_psram_limit = 1024 * 1024,
        .total_peak_internal_limit = 64 * 1024, .total_peak_psram_limit = 4 * 1024 * 1024};
    bool ok = r.job && r.idle && camera_open(&camera);
    if (ok) {
        r.width = camera.width;
        r.height = camera.height;
        r.gray = heap_caps_malloc(r.width * r.height, MALLOC_CAP_SPIRAM);
        // ZXing needs a deep stack; internal memory is scarce.
        ok = r.gray && esp_vision_libs_context_create(&budget, &r.context) == ESP_VISION_LIBS_OK
            && xTaskCreatePinnedToCoreWithCaps(read_task, "read", 32 * 1024, &r, 1, NULL, 1, MALLOC_CAP_SPIRAM) == pdPASS;
        if (ok) {
            xSemaphoreGive(r.idle);
            ok = scan(&camera, &r);
            xSemaphoreTake(r.idle, portMAX_DELAY); // the last frame has been read
            r.stop = true;
            xSemaphoreGive(r.job);
            xSemaphoreTake(r.idle, portMAX_DELAY); // and the task is done with r
        }
    }
    if (!ok) {
        ui_lock();
        lv_label_set_text(hint, "Keine Kamera gefunden. Ist das Flachbandkabel richtig eingesteckt? Nur ohne Strom umstecken.");
        ui_unlock();
    }
    camera_close(&camera);
    if (r.context) esp_vision_libs_context_destroy(&r.context);
    free(r.gray);
    if (r.job) vSemaphoreDelete(r.job);
    if (r.idle) vSemaphoreDelete(r.idle);
    ESP_LOGI(TAG, "stopped");
    running = false;
    vTaskDeleteWithCaps(NULL);
}

// ---------- page ----------

void scan_page(lv_obj_t *parent)
{
    hint = ui_text(parent, "", &font_20);
    lv_obj_set_style_text_color(hint, TEXT_MEDIUM, 0);
    preview = lv_image_create(parent);
    number = ui_text(parent, "", &font_28);
    lv_obj_set_style_text_color(number, TURQUOISE, 0);
    details = ui_text(parent, "", &font_20);
}

void scan_start(void)
{
    wanted = true;
    lv_label_set_text(hint, "Nur ein Test: Halte einen Barcode vor die Kamera, mal näher, mal weiter weg. Am Vorrat ändert sich nichts.");
    lv_label_set_text(number, "");
    lv_label_set_text(details, "");
    if (running) return; // still closing from the last time; it sees that it is wanted again or the next tap starts it
    running = true;
    // Core 0: the camera shares an interrupt with the display, which was started there.
    if (xTaskCreatePinnedToCoreWithCaps(scan_task, "scan", 12 * 1024, NULL, 2, NULL, 0, MALLOC_CAP_SPIRAM) != pdPASS) running = false;
}

void scan_stop(void)
{
    wanted = false;
}
