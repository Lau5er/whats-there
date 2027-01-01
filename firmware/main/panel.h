#pragma once
#include <stdbool.h>
#include <stddef.h>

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

typedef enum { API_OK, API_REJECTED, API_UNREACHABLE } api_result_t;

// main.c: checks the values and hands them to the main task; false if something is missing or too long.
bool setup_submit(const char *ssid, const char *wifi_password, const char *server, const char *invite);
void setup_request_scan(void); // the main task answers with ui_networks
void panel_reset(void);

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

// ui.c
void ui_init(void);
void ui_setup(const char *code, const char *error);
void ui_networks(const char *names);
void ui_status(const char *title, const char *detail);
