# Túnel del salvapantallas con projectM (libprojectM 4.1.8, LGPL-2.1, fuentes en projectm/).
# Se compila projectM como biblioteca estática y se une a una sola .so chica con el puente JNI.
cmake_minimum_required(VERSION 3.22)
project(miradio_tunel LANGUAGES C CXX)

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(ENABLE_PLAYLIST OFF CACHE BOOL "" FORCE)
set(ENABLE_SDL_UI OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_DOCS OFF CACHE BOOL "" FORCE)
set(ENABLE_SYSTEM_GLM OFF CACHE BOOL "" FORCE)
set(ENABLE_SYSTEM_PROJECTM_EVAL OFF CACHE BOOL "" FORCE)
set(ENABLE_INSTALL OFF CACHE BOOL "" FORCE)
set(ENABLE_PROJECTM_EVAL_INSTALL OFF CACHE BOOL "" FORCE)
set(ENABLE_DEBUG_POSTFIX OFF CACHE BOOL "" FORCE)

# Que todo salga optimizado y sin símbolos de más, aunque Gradle compile "debug"
if(NOT CMAKE_BUILD_TYPE OR CMAKE_BUILD_TYPE STREQUAL "Debug")
    set(CMAKE_BUILD_TYPE RelWithDebInfo)
endif()

add_subdirectory(projectm EXCLUDE_FROM_ALL)

add_library(miradio_tunel SHARED tunel_jni.cpp)
target_link_libraries(miradio_tunel PRIVATE libprojectM::projectM GLESv3 EGL log android)
target_compile_features(miradio_tunel PRIVATE cxx_std_17)
# Solo se exportan las funciones JNI; el resto se puede descartar
set_target_properties(miradio_tunel PROPERTIES CXX_VISIBILITY_PRESET hidden C_VISIBILITY_PRESET hidden)
target_link_options(miradio_tunel PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
