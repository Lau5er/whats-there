#pragma once
#include <stdbool.h>

// The server carries the firmware that belongs to it and gives it to signed-in panels (PanelController.cs).

typedef enum { UPDATE_NONE, UPDATE_READY, UPDATE_FAILED } update_result_t;

const char *update_version(void); // of the running firmware

// Installs the server's firmware if it is another version than this one; UPDATE_READY: restart to run it.
// [asked]: someone pressed the button; then also for a dev build, and for a version that failed before.
update_result_t update_install(const char *server, bool asked);

// A new firmware has to prove itself: call with true once it has talked to the server. If that does not
// happen for half an hour, or it restarts before, the panel returns to the version before it.
void update_confirm(bool works);
