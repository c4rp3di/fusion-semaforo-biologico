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
# Requisitos de cross-compile (docs/android.md de llama.cpp)
set(GGML_NATIVE          OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE       OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL        OFF CACHE BOOL "" FORCE)

# SPIRV-Headers: bajo el toolchain del NDK la busqueda de paquetes CONFIG
# se re-rootiza al sysroot y no ve la del sistema (run #24). La via de
# instalar en un prefijo local tambien resulta fragil (run #25). Solucion
# definitiva: FetchContent define el target INTERFACE con sus include dirs
# de forma INCONDICIONAL, asi que solo hace falta un fichero de config
# stub para que el find_package de ggml-vulkan encuentre el paquete sin
# buscar en el sistema.
FetchContent_Declare(SPIRV-Headers
    GIT_REPOSITORY https://github.com/KhronosGroup/SPIRV-Headers
    GIT_TAG        vulkan-sdk-1.4.313.0
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(SPIRV-Headers)
file(MAKE_DIRECTORY "${CMAKE_BINARY_DIR}/_spirv-stub")
file(WRITE "${CMAKE_BINARY_DIR}/_spirv-stub/SPIRV-HeadersConfig.cmake"
     "# stub: los targets SPIRV-Headers ya los define FetchContent arriba\n")
file(WRITE "${CMAKE_BINARY_DIR}/_spirv-stub/SPIRV-HeadersConfigVersion.cmake"
     "set(PACKAGE_VERSION 1.5.5)\nset(PACKAGE_VERSION_COMPATIBLE TRUE)\n")
set(SPIRV-Headers_DIR "${CMAKE_BINARY_DIR}/_spirv-stub" CACHE PATH "" FORCE)

# Cabeceras Vulkan completas (run #27): el sysroot del NDK solo trae las
# cabeceras C, sin vulkan/vulkan.hpp (bindings C++) que ggml-vulkan exige.
# Se proveen por FetchContent y se fuerza Vulkan_INCLUDE_DIR hacia ellas;
# el loader libvulkan del target sigue resolviendose desde el sysroot.
FetchContent_Declare(Vulkan-Headers
    GIT_REPOSITORY https://github.com/KhronosGroup/Vulkan-Headers
    GIT_TAG        v1.4.313
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(Vulkan-Headers)
set(Vulkan_INCLUDE_DIR "${vulkan-headers_SOURCE_DIR}/include" CACHE PATH "" FORCE)

FetchContent_Declare(llama
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp
    GIT_TAG        v1.1.1
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(llama)

add_library(engine_jni SHARED engine_jni.cpp percepcion.cpp audio_clinico.cpp)

target_link_libraries(engine_jni PRIVATE
    android
    log
    llama
)

# Enlazado estatico de la libreria C++ (el APK no debe depender de STL externa)
target_compile_options(engine_jni PRIVATE -static-libstdc++)
if(GGML_VULKAN)
    target_compile_definitions(engine_jni PRIVATE SEMAFORO_VULKAN_COMPILED=1)
endif()
