#include <string.h>

#include "cJSON.h"
#include "esp_crt_bundle.h"
#include "esp_event.h"
#include "esp_http_client.h"
#include "esp_http_server.h"
#include "esp_log.h"
#include "esp_netif.h"
#include "esp_wifi.h"
#include "freertos/FreeRTOS.h"
#include "freertos/event_groups.h"
#include "panel.h"

#define CONNECTED BIT0

static const char *TAG = "net";
static EventGroupHandle_t events;
static httpd_handle_t server;
static char problem[64];
static volatile bool wanted; // stay connected to the home network

static void on_event(void *arg, esp_event_base_t base, int32_t id, void *data)
{
    if (base == IP_EVENT && id == IP_EVENT_STA_GOT_IP) {
        xEventGroupSetBits(events, CONNECTED);
    } else if (base == WIFI_EVENT && id == WIFI_EVENT_STA_DISCONNECTED) {
        xEventGroupClearBits(events, CONNECTED);
        ESP_LOGW(TAG, "disconnected, reason %d", ((wifi_event_sta_disconnected_t *)data)->reason);
        if (wanted) esp_wifi_connect();
    }
}

void net_init(void)
{
    events = xEventGroupCreate();
    ESP_ERROR_CHECK(esp_netif_init());
    ESP_ERROR_CHECK(esp_event_loop_create_default());
    esp_netif_create_default_wifi_sta();
    esp_netif_create_default_wifi_ap();
    wifi_init_config_t cfg = WIFI_INIT_CONFIG_DEFAULT();
    ESP_ERROR_CHECK(esp_wifi_init(&cfg));
    ESP_ERROR_CHECK(esp_wifi_set_storage(WIFI_STORAGE_RAM));
    ESP_ERROR_CHECK(esp_event_handler_register(WIFI_EVENT, WIFI_EVENT_STA_DISCONNECTED, on_event, NULL));
    ESP_ERROR_CHECK(esp_event_handler_register(IP_EVENT, IP_EVENT_STA_GOT_IP, on_event, NULL));
}

static esp_err_t on_setup(httpd_req_t *req)
{
    char body[1024];
    size_t got = 0;
    if (req->content_len >= sizeof body) return httpd_resp_send_err(req, HTTPD_413_CONTENT_TOO_LARGE, NULL);
    while (got < req->content_len) {
        int n = httpd_req_recv(req, body + got, req->content_len - got);
        if (n <= 0) return ESP_FAIL;
        got += n;
    }
    cJSON *json = cJSON_ParseWithLength(body, got);
    // cJSON_GetStringValue is NULL for anything that is not a string; setup_submit rejects that.
    bool ok = setup_submit(
        cJSON_GetStringValue(cJSON_GetObjectItem(json, "ssid")), cJSON_GetStringValue(cJSON_GetObjectItem(json, "password")),
        cJSON_GetStringValue(cJSON_GetObjectItem(json, "serverUrl")), cJSON_GetStringValue(cJSON_GetObjectItem(json, "inviteCode")));
    cJSON_Delete(json);
    if (!ok) return httpd_resp_send_err(req, HTTPD_400_BAD_REQUEST, NULL);
    httpd_resp_set_status(req, "204 No Content");
    return httpd_resp_send(req, NULL, 0);
}

// Runs only while the panel is in no other network: nobody but the holder of the code can reach it.
void net_setup_start(const char *code)
{
    wifi_config_t ap = {.ap = {.max_connection = 1, .authmode = WIFI_AUTH_WPA2_PSK}};
    snprintf((char *)ap.ap.ssid, sizeof ap.ap.ssid, "WhatsThere-Panel");
    snprintf((char *)ap.ap.password, sizeof ap.ap.password, "%s", code);
    ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_APSTA));
    ESP_ERROR_CHECK(esp_wifi_set_config(WIFI_IF_AP, &ap));
    ESP_ERROR_CHECK(esp_wifi_start());

    httpd_config_t cfg = HTTPD_DEFAULT_CONFIG();
    cfg.stack_size = 8192;
    ESP_ERROR_CHECK(httpd_start(&server, &cfg));
    httpd_uri_t route = {.uri = "/setup", .method = HTTP_POST, .handler = on_setup};
    ESP_ERROR_CHECK(httpd_register_uri_handler(server, &route));
    ESP_LOGI(TAG, "setup network is up");
}

void net_scan(char *names, size_t size)
{
    names[0] = 0;
    esp_err_t err = esp_wifi_scan_start(NULL, true);
    static wifi_ap_record_t found[20];
    uint16_t count = sizeof found / sizeof *found;
    if (err == ESP_OK) err = esp_wifi_scan_get_ap_records(&count, found);
    if (err != ESP_OK) {
        ESP_LOGW(TAG, "scan failed: %s", esp_err_to_name(err));
        return;
    }
    for (int i = 0; i < count; i++) {
        const char *name = (const char *)found[i].ssid;
        bool skip = !name[0] || strchr(name, '\n'); // hidden, or would break the list
        for (int j = 0; j < i && !skip; j++) skip = !strcmp(name, (const char *)found[j].ssid); // another access point of it
        size_t used = strlen(names);
        if (!skip && used + strlen(name) + 2 <= size) snprintf(names + used, size - used, "%s%s", used ? "\n" : "", name);
    }
    ESP_LOGI(TAG, "scan: %d access points", count);
}

void net_setup_stop(void)
{
    httpd_stop(server);
    ESP_ERROR_CHECK(esp_wifi_stop());
}

bool net_connect(const setup_t *setup, int timeout_ms)
{
    wifi_config_t sta = {0};
    // Both fields may be full without a terminating zero.
    memcpy(sta.sta.ssid, setup->ssid, strlen(setup->ssid));
    memcpy(sta.sta.password, setup->wifi_password, strlen(setup->wifi_password));
    ESP_ERROR_CHECK(esp_wifi_set_mode(WIFI_MODE_STA));
    ESP_ERROR_CHECK(esp_wifi_set_config(WIFI_IF_STA, &sta));
    ESP_ERROR_CHECK(esp_wifi_start());
    wanted = true;
    esp_wifi_connect();
    return xEventGroupWaitBits(events, CONNECTED, false, true, pdMS_TO_TICKS(timeout_ms)) & CONNECTED;
}

void net_disconnect(void)
{
    wanted = false;
    ESP_ERROR_CHECK(esp_wifi_stop());
    xEventGroupClearBits(events, CONNECTED);
}

// The answer holds tokens; they are not needed until the panel reads the pantry.
static api_result_t post(const setup_t *setup, const char *path, cJSON *body)
{
    char url[192];
    snprintf(url, sizeof url, "%s%s", setup->server, path);
    char *json = cJSON_PrintUnformatted(body);
    cJSON_Delete(body);
    esp_http_client_config_t cfg = {
        .url = url,
        .method = HTTP_METHOD_POST,
        .crt_bundle_attach = esp_crt_bundle_attach,
        .timeout_ms = 15000,
        .disable_auto_redirect = true, // never hand credentials to another address
    };
    esp_http_client_handle_t client = esp_http_client_init(&cfg);
    if (!json || !client) {
        cJSON_free(json);
        esp_http_client_cleanup(client);
        return API_UNREACHABLE;
    }
    esp_http_client_set_header(client, "Content-Type", "application/json");
    esp_http_client_set_post_field(client, json, strlen(json));
    esp_err_t err = esp_http_client_perform(client);
    int status = err == ESP_OK ? esp_http_client_get_status_code(client) : 0;
    // "Cannot connect" hides the reason: unknown host name, refused, or a certificate that is not trusted.
    esp_err_t cause = esp_http_client_get_and_clear_last_tls_error(client, NULL, NULL);
    if (status) snprintf(problem, sizeof problem, "HTTP %d", status);
    else snprintf(problem, sizeof problem, "%s", esp_err_to_name(cause != ESP_OK ? cause : err));
    esp_http_client_cleanup(client);
    cJSON_free(json);
    ESP_LOGI(TAG, "%s: %s, %s", path, esp_err_to_name(err), problem);
    if (status == 200) return API_OK;
    return status == 400 || status == 401 || status == 409 ? API_REJECTED : API_UNREACHABLE;
}

static cJSON *credentials(const account_t *account)
{
    cJSON *body = cJSON_CreateObject();
    cJSON_AddStringToObject(body, "username", account->username);
    cJSON_AddStringToObject(body, "password", account->password);
    cJSON_AddStringToObject(body, "deviceKey", account->device_key);
    return body;
}

api_result_t api_register(const setup_t *setup, const account_t *account)
{
    cJSON *body = credentials(account);
    cJSON_AddStringToObject(body, "inviteCode", setup->invite);
    cJSON_AddBoolToObject(body, "isPanel", true); // the server never makes it an admin
    return post(setup, "/api/v1/auth/register", body);
}

const char *api_problem(void)
{
    return problem;
}

api_result_t api_login(const setup_t *setup, const account_t *account)
{
    return post(setup, "/api/v1/auth/login", credentials(account));
}
