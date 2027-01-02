#pragma once
#include <stdbool.h>
#include <stddef.h>

#include "cJSON.h"

// What the app (or a person at the touchscreen) tells the panel.
typedef struct {
    char ssid[33];
    char wifi_password[64];
    char server[129];
    char invite[33];
} setup_t;

// The panel's own user on the server, created with the invite code.
typedef struct {
    char username[16];
    char password[33];
    char device_key[41];
} account_t;

// API_REMOVED: the panel's user no longer exists, or not with this password.
typedef enum { API_OK, API_REJECTED, API_REMOVED, API_UNREACHABLE } api_result_t;

// main.c: checks the values and hands them to the main task; false if something is missing or too long.
bool setup_submit(const char *ssid, const char *wifi_password, const char *server, const char *invite);
void setup_request_scan(void); // the main task answers with ui_networks
void panel_reset(void);
void panel_update(void); // look for a new firmware now
void panel_sync_soon(void); // something was changed, or someone is looking

// net.c
void net_init(void);
void net_setup_start(const char *code); // access point for the app
void net_setup_stop(void);
void net_scan(char *names, size_t size); // names nearby, strongest first, one per line; takes a few seconds
bool net_connect(const setup_t *setup, int timeout_ms); // keeps reconnecting afterwards
void net_disconnect(void);
api_result_t api_register(const setup_t *setup, const account_t *account);
const char *api_problem(void); // why the last call was API_UNREACHABLE, for the screen
api_result_t api_login(const setup_t *setup, const account_t *account);
// On API_OK the caller deletes the answer. API_REJECTED: the server will never accept this body.
api_result_t api_sync(const setup_t *setup, const account_t *account, const char *body, cJSON **answer);
struct esp_http_client;
int net_authorize(struct esp_http_client *client); // adds the access token; for requests to our server only
// Returns the HTTP status (0: not reached); the caller frees the data.
int net_picture(const char *server, const char *address, char **data, size_t *length);

// ui.c
void ui_lock(void); // for store.h and everything on screen
void ui_unlock(void);
bool ui_is_asleep(void);
void ui_wake(void); // holding the lock
void ui_init(void);
void ui_setup(const char *code, const char *error);
void ui_networks(const char *names);
void ui_status(const char *title, const char *detail);
// A page over everything else, with a bar if percent is not -1; text NULL closes it.
void ui_update(const char *text, int percent);
void ui_removed(bool removed); // the same for a panel that no longer has access; holding the lock
bool ui_is_blocked(void); // one of these pages is open: nothing can be booked now

// ui_home.c
void ui_home(const char *account, const char *server);
void ui_home_sleep(void);              // back to the first page, before the display goes dark
void ui_home_update(bool data_changed, const char *offline_reason); // reason NULL = connected; holding the lock

// ui_scan.c
void ui_scan(const char *barcode); // books it and shows what happened
