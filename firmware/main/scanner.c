#include "scanner.h"

#include <string.h>

#include "driver/uart.h"
#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "nvs.h"
#include "panel.h"

#define PORT UART_NUM_1
#define TO_SCANNER 22
#define FROM_SCANNER 21

static const char *TAG = "scanner";
static uint8_t beep = 2, rests; // as in flash
static volatile bool present, dark, changed = true;

// Commands are in the manual's appendix 6: length, command, and a checksum over both.
static void send(const uint8_t *command, size_t length)
{
    uint8_t frame[16] = {length + 1};
    memcpy(frame + 1, command, length);
    uint16_t sum = 0;
    for (size_t i = 0; i <= length; i++) sum -= frame[i];
    frame[length + 1] = sum >> 8;
    frame[length + 2] = sum;
    uart_write_bytes(PORT, "", 1); // a zero wakes it up
    vTaskDelay(pdMS_TO_TICKS(50));
    uart_write_bytes(PORT, frame, length + 3);
    vTaskDelay(pdMS_TO_TICKS(100));
}
#define SEND(...) send((const uint8_t[]){__VA_ARGS__}, sizeof((const uint8_t[]){__VA_ARGS__}))

static void configure(void)
{
    SEND(0xC6, 0x04, 0x08, 0x00, 0x8A, 0x09); // starts by itself when something is held in front of it
    SEND(0xC6, 0x04, 0x08, 0x00, 0x38, beep > 0);
    if (beep) SEND(0xC6, 0x04, 0x08, 0x00, 0x8C, 3 - beep);
}

static void received(char *data, int length)
{
    if (memchr(data, 0xD0, length)) { // "understood"
        if (!present) ESP_LOGI(TAG, "found");
        present = true;
        return;
    }
    while (length && (data[length - 1] == '\r' || data[length - 1] == '\n')) length--;
    data[length] = 0;
    // Products only, in the lengths the server knows; not the text of some QR code.
    if (length < 8 || length > 14 || strspn(data, "0123456789") != length) return;
    present = true;
    ui_scan(data);
}

static void run(void *arg)
{
    TickType_t tried = 0;
    bool configured = false, resting = false;
    while (true) {
        char data[65];
        int length = uart_read_bytes(PORT, data, 1, pdMS_TO_TICKS(100));
        // The rest of it: a code takes 15 ms.
        if (length == 1) length += uart_read_bytes(PORT, data + 1, sizeof data - 2, pdMS_TO_TICKS(50));
        if (length > 0) received(data, length);

        // It may be plugged in later, or still be starting.
        bool look = !present && (!tried || xTaskGetTickCount() - tried > pdMS_TO_TICKS(10000));
        if (look || changed) {
            changed = false;
            tried = xTaskGetTickCount();
            configure();
            configured = false;
        }
        bool rest = dark && rests;
        if (!configured || rest != resting) {
            if (rest) SEND(0xEA, 0x04, 0x00);
            else SEND(0xE9, 0x04, 0x00);
            resting = rest;
            configured = true;
        }
    }
}

void scanner_start(void)
{
    nvs_handle_t nvs;
    if (nvs_open("panel", NVS_READONLY, &nvs) == ESP_OK) {
        nvs_get_u8(nvs, "beep", &beep);
        nvs_get_u8(nvs, "scan_rests", &rests);
        nvs_close(nvs);
    }
    if (beep > 3) beep = 2;
    const uart_config_t cfg = {.baud_rate = 9600, .data_bits = UART_DATA_8_BITS, .parity = UART_PARITY_DISABLE,
                               .stop_bits = UART_STOP_BITS_1, .source_clk = UART_SCLK_DEFAULT};
    ESP_ERROR_CHECK(uart_driver_install(PORT, 256, 0, 0, NULL, 0));
    ESP_ERROR_CHECK(uart_param_config(PORT, &cfg));
    ESP_ERROR_CHECK(uart_set_pin(PORT, TO_SCANNER, FROM_SCANNER, UART_PIN_NO_CHANGE, UART_PIN_NO_CHANGE));
    xTaskCreate(run, "scanner", 8192, NULL, 4, NULL);
}

static void save(const char *key, uint8_t value)
{
    nvs_handle_t nvs;
    if (nvs_open("panel", NVS_READWRITE, &nvs) != ESP_OK) return;
    nvs_set_u8(nvs, key, value);
    nvs_commit(nvs);
    nvs_close(nvs);
}

bool scanner_present(void) { return present; }
void scanner_sleep(bool is_dark) { dark = is_dark; }
int scanner_beep(void) { return beep; }
bool scanner_rests(void) { return rests; }

void scanner_set_beep(int volume)
{
    beep = volume;
    changed = true;
    save("beep", beep);
}

void scanner_set_rests(bool value)
{
    rests = value;
    save("scan_rests", rests);
}
