#pragma once
#include <stdbool.h>

// The GM67 barcode scanner on the pin header: 5V to pin 4, GND to pin 6, its TX to pin 11 (GPIO21) and its RX to
// pin 12 (GPIO22). Out of the box it talks USB: scan the code "TTL 232 Interface" in its manual once.

void scanner_start(void);        // finds the scanner whenever it is plugged in; reports codes to ui_scan
bool scanner_present(void);
void scanner_sleep(bool dark);   // the display goes dark or comes back

// Settings, remembered in flash.
int scanner_beep(void);          // 0 = off, 1 = low ... 3 = high
void scanner_set_beep(int volume);
bool scanner_rests(void);        // does not scan while the display is dark
void scanner_set_rests(bool rests);
