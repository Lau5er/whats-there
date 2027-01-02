#include <stdio.h>
#include <string.h>

#include "bootloader_random.h"
#include "esp_log.h"
#include "esp_random.h"
#include "esp_system.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/queue.h"
#include "freertos/task.h"
#include "nvs_flash.h"
#include "panel.h"
#include "pictures.h"
#include "scanner.h"
#include "soc/cache_struct.h"
#include "store.h"
#include "update.h"

#define REMOVED_RETRY_MS (5 * 60 * 1000) // perhaps the access comes back

static const char *TAG = "panel";
static QueueHandle_t setups;
static TaskHandle_t sync_task;
static volatile bool update_asked;

// The P4's data cache can lock up when both cores use it, which shows as an access fault at a valid address.
// 0 is the setting Espressif recommends (github.com/espressif/esp-idf/issues/19369); ESP-IDF 6.1 sets 2.
// Remove this once an ESP-IDF release does it. Runs before the second core starts its work.
static void __attribute__((constructor(101))) avoid_cache_lockup(void)
{
    CACHE.l1_dcache_ctrl.l1_dcache_undef_op = 0;
}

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
            error = "Keine Verbindung zum WLAN. Stimmen Name und Passwort? Es geht nur 2,4 GHz.";
        } else {
            switch (api_register(setup, account)) {
                case API_OK: save(setup, account); return;
                case API_REMOVED:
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

void new_uuid(char out[ID_SIZE])
{
    uint8_t b[16];
    esp_fill_random(b, sizeof b);
    b[6] = (b[6] & 0x0F) | 0x40;
    b[8] = (b[8] & 0x3F) | 0x80;
    snprintf(out, ID_SIZE, "%02x%02x%02x%02x-%02x%02x-%02x%02x-%02x%02x-%02x%02x%02x%02x%02x%02x", b[0], b[1], b[2], b[3],
             b[4], b[5], b[6], b[7], b[8], b[9], b[10], b[11], b[12], b[13], b[14], b[15]);
}

void panel_sync_soon(void)
{
    if (sync_task) xTaskNotifyGive(sync_task);
}

void panel_update(void)
{
    update_asked = true;
    panel_sync_soon();
}

static void show_progress(const char *version, int percent)
{
    char text[96];
    snprintf(text, sizeof text, "Version %s wird installiert.\nBitte nicht ausstecken.", version);
    ui_update(text, percent);
}

// Once an hour while the display is dark, or when someone asks for it. Everything has been sent by then.
static void update_if_due(const char *server)
{
    static int64_t last;
    int64_t now = esp_timer_get_time();
    bool asked = update_asked;
    if (!asked && (!ui_is_asleep() || (last && now - last < 3600 * 1000000LL))) return;
    last = now;
    update_asked = false;
    if (asked) ui_update("Suche nach einer neuen Version ...", -1);
    update_result_t result = update_install(server, asked, show_progress);
    if (result == UPDATE_READY) {
        ui_update("Fertig. Das Panel startet neu.", 100);
        vTaskDelay(pdMS_TO_TICKS(asked ? 2000 : 0));
        esp_restart();
    }
    if (asked) {
        char text[96];
        if (result == UPDATE_NONE) snprintf(text, sizeof text, "Version %s ist die neueste.", update_version());
        else snprintf(text, sizeof text, "Das hat nicht geklappt.\nDas Panel läuft mit Version %s weiter.", update_version());
        ui_update(text, -1);
        vTaskDelay(pdMS_TO_TICKS(4000));
    }
    ui_update(NULL, -1);
}

static void sync_forever(const setup_t *setup, const account_t *account)
{
    sync_task = xTaskGetCurrentTaskHandle();
    char *body = NULL; // kept until the server has answered it
    while (true) {
        if (!body) {
            ui_lock();
            body = store_request();
            ui_unlock();
        }
        cJSON *answer = NULL;
        api_result_t result = api_sync(setup, account, body, &answer);
        ui_lock();
        bool changed = true;
        // Gone from the server, or a member of no household any more.
        bool removed = result == API_REMOVED || (result == API_OK && !cJSON_GetArraySize(cJSON_GetObjectItem(answer, "households")));
        if (result != API_UNREACHABLE) ui_removed(removed);
        if (result == API_OK) changed = store_apply(answer);
        else if (result == API_REJECTED) store_rejected();
        else changed = false;
        ui_home_update(changed, result == API_UNREACHABLE ? api_problem() : NULL);
        ui_unlock();
        cJSON_Delete(answer);
        if (result == API_OK || result == API_REJECTED) {
            cJSON_free(body);
            body = NULL;
        }
        if (changed) ESP_LOGI(TAG, "pantry %d, shopping %d, heap %u, internal %u", store.pantry_count, store.shopping_count,
                              (unsigned)esp_get_free_heap_size(), (unsigned)esp_get_free_internal_heap_size());

        update_confirm(result == API_OK);
        if (result == API_OK) update_if_due(setup->server);

        // Pictures in the time between, one at a time: a tap does not wait for all of them.
        bool shown = false;
        while (result == API_OK && !ulTaskNotifyValueClear(NULL, 0) && pictures_load(setup->server, &shown)) {
            if (!shown) continue;
            ui_lock();
            ui_home_update(true, NULL);
            ui_unlock();
            shown = false;
        }

        uint32_t wait = ui_is_blocked() ? REMOVED_RETRY_MS : ui_is_asleep() ? 5 * 60 * 1000 : 15 * 1000;
        if (ulTaskNotifyTake(pdTRUE, pdMS_TO_TICKS(wait)))
            // Several taps in a row become one change; but not forever, others want to see it too.
            for (int i = 0; i < 5 && ulTaskNotifyTake(pdTRUE, pdMS_TO_TICKS(1000)); i++) {}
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
            update_confirm(false);
            if (result == API_REMOVED) ui_status("Dieses Panel wurde entfernt", "Es hat keinen Zugriff mehr. Zum Weiterbenutzen neu einrichten.");
            else ui_status("Keine Verbindung", "WLAN oder Server antwortet nicht. Neuer Versuch in 15 Sekunden.");
            vTaskDelay(pdMS_TO_TICKS(result == API_REMOVED ? REMOVED_RETRY_MS : 15000));
        }
    } else {
        run_setup(&setup, &account, code);
    }
    ESP_LOGI(TAG, "version %s, signed in as %s", update_version(), account.username);
    ui_home(account.username, setup.server);
    scanner_start();
    sync_forever(&setup, &account);
}
