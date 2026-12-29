cmake_minimum_required(VERSION 3.22)
project(whisper_jni CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED WHISPER_SRC)
    message(FATAL_ERROR "WHISPER_SRC must point at the pinned whisper.cpp source tree")
endif()

# Standalone-only targets would drag in examples/tests; keep the build minimal.
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(WHISPER_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

add_subdirectory(${WHISPER_SRC} ${CMAKE_CURRENT_BINARY_DIR}/whisper)

add_library(whisper_jni SHARED whisper_jni.cpp)
target_include_directories(whisper_jni PRIVATE ${WHISPER_SRC}/include)
target_link_libraries(whisper_jni PRIVATE whisper log)
# 16 KB page alignment (Android 15+ requirement; NDK r28 default, pinned explicitly).
target_link_options(whisper_jni PRIVATE "-Wl,-z,max-page-size=16384")
