// Keeps the picture steady while the flash is written (updates): the display needs an interrupt after every
// frame, which ESP-IDF holds back during flash writes unless CONFIG_LCD_DSI_ISR_CACHE_SAFE is set. With that, the
// driver only takes callbacks in internal memory, and esp_lvgl_port's are not. So they are registered through this
// wrapper (see CMakeLists.txt). Calling on into flash is fine: this callback comes from the copy to the display
// (DMA2D), whose own interrupt still waits for the flash.
#include "esp_attr.h"
#include "esp_lcd_mipi_dsi.h"

static esp_lcd_dpi_panel_color_trans_done_cb_t original;
static void *original_ctx;

static IRAM_ATTR bool on_copied(esp_lcd_panel_handle_t panel, esp_lcd_dpi_panel_event_data_t *data, void *ctx)
{
    return original(panel, data, original_ctx);
}

esp_err_t __real_esp_lcd_dpi_panel_register_event_callbacks(esp_lcd_panel_handle_t, const esp_lcd_dpi_panel_event_callbacks_t *, void *);

esp_err_t __wrap_esp_lcd_dpi_panel_register_event_callbacks(esp_lcd_panel_handle_t panel, const esp_lcd_dpi_panel_event_callbacks_t *cbs, void *ctx)
{
    original = cbs->on_color_trans_done;
    original_ctx = ctx;
    const esp_lcd_dpi_panel_event_callbacks_t ours = {.on_color_trans_done = original ? on_copied : NULL};
    return __real_esp_lcd_dpi_panel_register_event_callbacks(panel, &ours, NULL);
}
