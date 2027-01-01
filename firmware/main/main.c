#include <stdio.h>
#include <string.h>

#include "bootloader_random.h"
#include "esp_log.h"
#include "esp_random.h"
#include "esp_system.h"
#include "freertos/FreeRTOS.h"
#include "freertos/queue.h"
#include "nvs_flash.h"
#include "panel.h"

static const char *TAG = "panel";
static QueueHandle_t setups;

// 32 characters that are hard to mix up, so every random byte maps to one without bias.
static void random_code(char *out, size_t length)
{
    static const char alphabet[] = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    _Static_assert(sizeof(alphabet) == 33, "alphabet must have 32 characters");
    esp_fill_random(out, length);
    for (size_t i = 0; i < length; i++) out[i] = alphabet[(uint8_t)out[i] % 32];
    out[length] = 0;
}

static bool copy(char *to, size_t size, const char *from)
{
    return from && strlcpy(to, from, size) < size;
}

bool setup_submit(const char *ssid, const char *wifi_password, const char *server, const char *invite)
{
    setup_t s = {0};
    bool valid = copy(s.ssid, sizeof s.ssid, ssid) && s.ssid[0]
        && copy(s.wifi_password, sizeof s.wifi_password, wifi_password)
        && (!s.wifi_password[0] || strlen(s.wifi_password) >= 8)
        && copy(s.server, sizeof s.server, server)
        && (!strncmp(s.server, "https://", 8) || !strncmp(s.server, "http://", 7))
        && copy(s.invite, sizeof s.invite, invite) && s.invite[0];
    if (!valid) return false;
    for (size_t n = strlen(s.server); n && s.server[n - 1] == '/'; n--) s.server[n - 1] = 0;
    return xQueueSend(setups, &s, 0) == pdTRUE;
}

// An empty setup cannot come from setup_submit, so it stands for "scan".
void setup_request_scan(void)
{
    setup_t none = {0};
    xQueueSend(setups, &none, 0);
}

void panel_reset(void)
{
    ESP_ERROR_CHECK(nvs_flash_erase());
    esp_restart();
}

static bool load(setup_t *setup, account_t *account)
{
    nvs_handle_t nvs;
    if (nvs_open("panel", NVS_READONLY, &nvs) != ESP_OK) return false;
    size_t setup_size = sizeof *setup, account_size = sizeof *account;
    bool ok = nvs_get_blob(nvs, "account", account, &account_size) == ESP_OK && account_size == sizeof *account
        && nvs_get_blob(nvs, "setup", setup, &setup_size) == ESP_OK && setup_size == sizeof *setup;
    nvs_close(nvs);
    return ok;
}

static void save(setup_t *setup, const account_t *account)
{
    memset(setup->invite, 0, sizeof setup->invite); // used up
    nvs_handle_t nvs;
    ESP_ERROR_CHECK(nvs_open("panel", NVS_READWRITE, &nvs));
    ESP_ERROR_CHECK(nvs_set_blob(nvs, "setup", setup, sizeof *setup));
    ESP_ERROR_CHECK(nvs_set_blob(nvs, "account", account, sizeof *account));
    ESP_ERROR_CHECK(nvs_commit(nvs));
    nvs_close(nvs);
}

static void run_setup(setup_t *setup, account_t *account, const char *code)
{
    const char *error = "";
    char unreachable[256];
    while (true) {
        ui_setup(code, error);
        xQueueReset(setups);
        net_setup_start(code);
        while (xQueueReceive(setups, setup, portMAX_DELAY), !setup->ssid[0]) {
            static char names[1024];
            net_scan(names, sizeof names);
            ui_networks(names);
        }
        ui_status("Verbinde ...", setup->ssid);
        vTaskDelay(pdMS_TO_TICKS(500)); // let the answer reach the app before its network goes away
        net_setup_stop();

        if (!net_connect(setup, 30000)) {
            error = "Keine Verbindung zum WLAN. Name und Passwort richtig? Nur 2,4 GHz geht.";
        } else {
            switch (api_register(setup, account)) {
                case API_OK: save(setup, account); return;
                case API_REJECTED: error = "Der Server lehnt den Einladungscode ab. Bitte mit einem neuen versuchen."; break;
                case API_UNREACHABLE:
                    snprintf(unreachable, sizeof unreachable, "WLAN ist verbunden, aber der Server ist nicht erreichbar:\n%s\n(%s)",
                             setup->server, api_problem());
                    error = unreachable;
                    break;
            }
        }
        net_disconnect();
    }
}

void app_main(void)
{
    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        err = nvs_flash_init();
    }
    ESP_ERROR_CHECK(err);

    // The P4 has no radio of its own to feed the random generator, so all secrets are made here at once.
    char code[11];
    account_t account = {.username = "Panel-"};
    bootloader_random_enable();
    random_code(code, 10);
    random_code(account.username + 6, 6);
    random_code(account.password, 32);
    random_code(account.device_key, 40);
    bootloader_random_disable();

    setups = xQueueCreate(1, sizeof(setup_t));
    ui_init();
    ui_status("Starte ...", "");
    net_init();

    static setup_t setup;
    account_t saved;
    if (load(&setup, &saved)) {
        account = saved;
        ui_status("Verbinde ...", setup.ssid);
        net_connect(&setup, 30000);
        api_result_t result;
        while ((result = api_login(&setup, &account)) != API_OK) {
            ui_status("Keine Verbindung", result == API_REJECTED
                ? "Der Server lehnt das Konto des Panels ab. Neuer Versuch in 1 Minute."
                : "WLAN oder Server antwortet nicht. Neuer Versuch in 1 Minute.");
            vTaskDelay(pdMS_TO_TICKS(60000));
        }
    } else {
        run_setup(&setup, &account, code);
    }
    ESP_LOGI(TAG, "signed in as %s", account.username);
    ui_status("Verbunden", account.username);
}
