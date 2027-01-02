idf_component_register(SRCS "main.c" "net.c" "store.c" "ui.c" "ui_home.c" "ui_scan.c" "scanner.c" "font_20.c" "font_24.c" "font_28.c" "pictures.c" "update.c" "display_refresh.c"
    EMBED_FILES "logo.png" "logo_small.png")
target_link_libraries(${COMPONENT_LIB} INTERFACE "-Wl,--wrap=esp_lcd_dpi_panel_register_event_callbacks"
    "-u __wrap_esp_lcd_dpi_panel_register_event_callbacks")
