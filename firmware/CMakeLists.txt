cmake_minimum_required(VERSION 3.16)
include($ENV{IDF_PATH}/tools/cmake/project.cmake)
# Releases pass the tag's version. A "dev" build does not replace itself with the server's firmware.
set(PROJECT_VER "dev")
if(DEFINED ENV{PANEL_VERSION})
    set(PROJECT_VER "$ENV{PANEL_VERSION}")
endif()
project(whatsthere_panel)
