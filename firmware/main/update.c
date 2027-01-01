#include "update.h"

#include <stdio.h>
#include <string.h>

#include "esp_app_desc.h"
#include "esp_crt_bundle.h"
#include "esp_https_ota.h"
#include "esp_log.h"
#include "esp_ota_ops.h"
#include "esp_timer.h"
#include "panel.h"

#define PROVE_WITHIN_US (30 * 60 * 1000000LL)

static const char *TAG = "update";

const char *update_version(void)
{
    return esp_app_get_description()->version;
}

// Is this the version the panel has already returned from?
static bool failed_before(const char *version)
{
    const esp_partition_t *invalid = esp_ota_get_last_invalid_partition();
    esp_app_desc_t desc;
    return invalid && esp_ota_get_partition_description(invalid, &desc) == ESP_OK && !strncmp(desc.version, version, sizeof desc.version);
}

static bool wanted(const esp_app_desc_t *offered, bool asked)
{
    const esp_app_desc_t *running = esp_app_get_description();
    if (strncmp(offered->project_name, running->project_name, sizeof offered->project_name)) return false;
    if (!strncmp(offered->version, running->version, sizeof offered->version)) return false;
    return asked || !failed_before(offered->version);
}

update_result_t update_install(const char *server, bool asked, void (*progress)(const char *version, int percent))
{
    if (!asked && !strcmp(update_version(), "dev")) return UPDATE_NONE;
    char url[192];
    snprintf(url, sizeof url, "%s/api/v1/panel/firmware", server);
    const esp_http_client_config_t http = {
        .url = url, .crt_bundle_attach = esp_crt_bundle_attach, .timeout_ms = 15000, .keep_alive_enable = true, .disable_auto_redirect = true,
        .buffer_size_tx = 2048}; // the access token is a long header
    const esp_https_ota_config_t cfg = {.http_config = &http, .http_client_init_cb = net_authorize};
    esp_https_ota_handle_t ota = NULL;
    esp_err_t err = esp_https_ota_begin(&cfg, &ota);
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "begin: %s", esp_err_to_name(err));
        return UPDATE_FAILED;
    }
    // Only the start of the file so far. A server without a firmware answers 404 (an older one too).
    esp_app_desc_t offered;
    err = esp_https_ota_get_img_desc(ota, &offered);
    if (err != ESP_OK || !wanted(&offered, asked)) {
        int status = esp_https_ota_get_status_code(ota);
        ESP_LOGI(TAG, "nothing to install (HTTP %d, %s)", status, err == ESP_OK ? offered.version : esp_err_to_name(err));
        esp_https_ota_abort(ota);
        return err == ESP_OK || status == 404 ? UPDATE_NONE : UPDATE_FAILED;
    }
    ESP_LOGI(TAG, "%s -> %s", update_version(), offered.version);
    int size = esp_https_ota_get_image_size(ota), shown = -1;
    progress(offered.version, size > 0 ? 0 : -1);
    while ((err = esp_https_ota_perform(ota)) == ESP_ERR_HTTPS_OTA_IN_PROGRESS) {
        int percent = size > 0 ? (int)(100LL * esp_https_ota_get_image_len_read(ota) / size) : -1;
        if (percent != shown) progress(offered.version, percent);
        shown = percent;
    }
    if (err != ESP_OK || !esp_https_ota_is_complete_data_received(ota)) {
        ESP_LOGW(TAG, "download: %s", esp_err_to_name(err));
        esp_https_ota_abort(ota);
        return UPDATE_FAILED;
    }
    err = esp_https_ota_finish(ota); // checks the image's checksum
    ESP_LOGI(TAG, "finish: %s", esp_err_to_name(err));
    return err == ESP_OK ? UPDATE_READY : UPDATE_FAILED;
}

void update_confirm(bool works)
{
    static bool settled;
    if (settled) return;
    esp_ota_img_states_t state;
    if (esp_ota_get_state_partition(esp_ota_get_running_partition(), &state) != ESP_OK || state != ESP_OTA_IMG_PENDING_VERIFY) {
        settled = true;
    } else if (works) {
        ESP_LOGI(TAG, "%s works, keeping it", update_version());
        settled = esp_ota_mark_app_valid_cancel_rollback() == ESP_OK;
    } else if (esp_timer_get_time() > PROVE_WITHIN_US) {
        ESP_LOGE(TAG, "%s cannot reach the server, going back", update_version());
        esp_ota_mark_app_invalid_rollback_and_reboot();
    }
}
