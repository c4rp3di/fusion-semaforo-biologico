cmake_minimum_required(VERSION 3.24)
project(engine_jni CXX C)

include(FetchContent)

# Motor de inferencia local. Todo el codigo de llama.cpp se compila desde un
# tag fijado y se enlaza ESTATICO dentro de engine_jni. En tiempo de
# ejecucion no existe ninguna via de salida de datos: sin CURL (eliminado
# de la serie v1.x de llama.cpp), sin canales externos, Vulkan no tiene red.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN          ON  CACHE BOOL "" FORCE)
set(GGML_OPENMP          OFF CACHE BOOL "" FORCE)

FetchContent_Declare(llama
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp
    GIT_TAG        v1.1.1
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(llama)

add_library(engine_jni SHARED engine_jni.cpp)

target_link_libraries(engine_jni PRIVATE
    android
    log
    llama
)

# Enlazado estatico de la libreria C++ (el APK no debe depender de STL externa)
target_compile_options(engine_jni PRIVATE -static-libstdc++)
