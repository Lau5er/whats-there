#pragma once
#include <stdbool.h>

// The server carries the firmware that belongs to it and gives it to signed-in panels (PanelController.cs).

typedef enum { UPDATE_NONE, UPDATE_READY, UPDATE_FAILED } update_result_t;

const char *update_version(void); // of the running firmware

// Installs the server's firmware if it is another version than this one; UPDATE_READY: restart to run it.
// [asked]: someone pressed the button; then also for a dev build, and for a version that failed before.
// [progress] is called with the new version and the part of it that has arrived in percent, -1 if unknown.
update_result_t update_install(const char *server, bool asked, void (*progress)(const char *version, int percent));

// A new firmware has to prove itself: call with true once it has talked to the server. If that does not
// happen for half an hour, or it restarts before, the panel returns to the version before it.
void update_confirm(bool works);
