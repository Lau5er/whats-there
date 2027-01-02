#include <stdio.h>
#include <stdlib.h>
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
#define MAX_ANSWER (4 * 1024 * 1024)

static const char *TAG = "net";
static EventGroupHandle_t events;
static httpd_handle_t server;
static char problem[64];
static char access_token[1024];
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

typedef struct {
    char *data;
    size_t length;
} answer_t;

static esp_err_t on_http(esp_http_client_event_t *event)
{
    answer_t *answer = event->user_data;
    if (event->event_id != HTTP_EVENT_ON_DATA) return ESP_OK;
    if (answer->length + event->data_len > MAX_ANSWER) return ESP_FAIL;
    char *more = realloc(answer->data, answer->length + event->data_len + 1);
    if (!more) return ESP_ERR_NO_MEM;
    memcpy(more + answer->length, event->data, event->data_len);
    answer->data = more;
    answer->length += event->data_len;
    answer->data[answer->length] = 0;
    return ESP_OK;
}

static void set_token(esp_http_client_handle_t client)
{
    static char header[sizeof access_token + 8];
    snprintf(header, sizeof header, "Bearer %s", access_token);
    esp_http_client_set_header(client, "Authorization", header);
}

esp_err_t net_authorize(esp_http_client_handle_t client)
{
    set_token(client);
    return ESP_OK;
}

// Sends JSON and returns the HTTP status, 0 if the server was not reached. The connection stays open for the
// next call. [answer] (may be NULL) gets the parsed body of a 200; the caller deletes it.
static int post(const setup_t *setup, const char *path, const char *json, cJSON **answer)
{
    static esp_http_client_handle_t client;
    static answer_t received;
    char url[192];
    snprintf(url, sizeof url, "%s%s", setup->server, path);
    if (!client) {
        esp_http_client_config_t cfg = {
            .url = url,
            .crt_bundle_attach = esp_crt_bundle_attach,
            .timeout_ms = 15000,
            .buffer_size_tx = 2048, // the access token is a long header
            .keep_alive_enable = true,
            .disable_auto_redirect = true, // never hand credentials to another address
            .event_handler = on_http,
            .user_data = &received,
        };
        client = esp_http_client_init(&cfg);
        if (!client) return 0;
    }
    esp_http_client_set_url(client, url);
    esp_http_client_set_method(client, HTTP_METHOD_POST);
    esp_http_client_set_header(client, "Content-Type", "application/json");
    esp_http_client_set_post_field(client, json, strlen(json));
    if (access_token[0]) set_token(client);
    else esp_http_client_delete_header(client, "Authorization");

    received.length = 0;
    esp_err_t err = esp_http_client_perform(client);
    int status = err == ESP_OK ? esp_http_client_get_status_code(client) : 0;
    // "Cannot connect" hides the reason: unknown host name, refused, or a certificate that is not trusted.
    esp_err_t cause = esp_http_client_get_and_clear_last_tls_error(client, NULL, NULL);
    if (status) snprintf(problem, sizeof problem, "HTTP %d", status);
    else snprintf(problem, sizeof problem, "%s", esp_err_to_name(cause != ESP_OK ? cause : err));
    if (status != 200) ESP_LOGW(TAG, "%s: %s", path, problem);
    if (err != ESP_OK) esp_http_client_close(client);

    if (status == 200 && answer) {
        *answer = cJSON_ParseWithLength(received.data, received.length);
        if (!*answer) {
            snprintf(problem, sizeof problem, "unreadable answer");
            status = 0;
        }
    }
    free(received.data);
    received = (answer_t){0};
    return status;
}

// A picture: one of the household's photos (a path on our server, only for its members) or a product picture on
// the web. The access token goes to our server only.
int net_picture(const char *server, const char *address, char **data, size_t *length)
{
    static esp_http_client_handle_t clients[2]; // one per server: switching between them would reconnect each time
    static answer_t received;
    bool ours = !strncmp(address, "/api/v1/photos/", 15);
    if (!ours && strncmp(address, "https://", 8)) return 400;
    char url[512];
    if (snprintf(url, sizeof url, "%s%s", ours ? server : "", address) >= (int)sizeof url) return 400;
    // Open Food Facts has each picture in several sizes.
    char *size = strstr(url, ".400.jpg");
    if (size && strstr(url, "//images.openfoodfacts.org/")) memcpy(size, ".200", 4);

    esp_http_client_handle_t client = clients[ours];
    if (!client) {
        esp_http_client_config_t cfg = {
            .url = url,
            .crt_bundle_attach = esp_crt_bundle_attach,
            .timeout_ms = 10000,
            .buffer_size_tx = 2048,
            .keep_alive_enable = true,
            .disable_auto_redirect = true,
            .event_handler = on_http,
            .user_data = &received,
        };
        client = clients[ours] = esp_http_client_init(&cfg);
        if (!client) return 0;
    }
    esp_http_client_set_url(client, url);
    if (ours) set_token(client);
    else esp_http_client_delete_header(client, "Authorization");
    received.length = 0;
    esp_err_t err = esp_http_client_perform(client);
    int status = err == ESP_OK ? esp_http_client_get_status_code(client) : 0;
    if (err != ESP_OK) esp_http_client_close(client);
    *data = received.data;
    *length = received.length;
    received = (answer_t){0};
    return status;
}

static api_result_t result_of(int status)
{
    if (status == 200) return API_OK;
    return status == 400 || status == 401 || status == 409 ? API_REJECTED : API_UNREACHABLE;
}

// Signing in and registering both answer with tokens. The refresh token is not needed: the panel has its password.
static api_result_t sign_in(const setup_t *setup, const char *path, cJSON *body, api_result_t unauthorized)
{
    char *json = cJSON_PrintUnformatted(body);
    cJSON_Delete(body);
    if (!json) return API_UNREACHABLE;
    cJSON *answer = NULL;
    access_token[0] = 0;
    int status = post(setup, path, json, &answer);
    cJSON_free(json);
    const char *token = cJSON_GetStringValue(cJSON_GetObjectItem(answer, "accessToken"));
    if (token) strlcpy(access_token, token, sizeof access_token);
    cJSON_Delete(answer);
    return status == 401 ? unauthorized : result_of(status);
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
    return sign_in(setup, "/api/v1/auth/register", body, API_REJECTED);
}

const char *api_problem(void)
{
    return problem;
}

api_result_t api_login(const setup_t *setup, const account_t *account)
{
    return sign_in(setup, "/api/v1/auth/login", credentials(account), API_REMOVED);
}

api_result_t api_sync(const setup_t *setup, const account_t *account, const char *body, cJSON **answer)
{
    int status = access_token[0] ? post(setup, "/api/v1/sync", body, answer) : 401;
    if (status == 401) { // the token lasts half an hour
        api_result_t signed_in = api_login(setup, account);
        if (signed_in == API_REMOVED) return API_REMOVED;
        if (signed_in != API_OK) return API_UNREACHABLE; // the changes must not be dropped for that
        status = post(setup, "/api/v1/sync", body, answer);
    }
    // The server may have closed the idle connection: a new one, with the same body (its op ids make that safe).
    if (!status) status = post(setup, "/api/v1/sync", body, answer);
    return status == 400 ? API_REJECTED : status == 200 ? API_OK : API_UNREACHABLE;
}
