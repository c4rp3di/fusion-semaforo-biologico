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
# se re-rootiza al sysroot y no ve la del sistema. Ademas, como subproyecto
# SPIRV_HEADERS_ENABLE_INSTALL vale OFF (PROJECT_IS_TOP_LEVEL=FALSE) y el
# fichero SPIRV-HeadersConfig.cmake solo se genera al instalar (run #24).
# Solucion: forzar la instalacion, instalar en un prefijo local del build
# y fijar SPIRV-Headers_DIR a esa ruta (patron del proyecto OGAM).
set(SPIRV_HEADERS_ENABLE_INSTALL ON CACHE BOOL "" FORCE)
FetchContent_Declare(SPIRV-Headers
    GIT_REPOSITORY https://github.com/KhronosGroup/SPIRV-Headers
    GIT_TAG        vulkan-sdk-1.4.313.0
    GIT_SHALLOW    TRUE
)
FetchContent_MakeAvailable(SPIRV-Headers)
execute_process(
    COMMAND "${CMAKE_COMMAND}" --install "${spirv-headers_BINARY_DIR}"
            --prefix "${CMAKE_BINARY_DIR}/_spirv-prefix"
    RESULT_VARIABLE _spirv_install_rc
)
if(NOT _spirv_install_rc EQUAL 0)
    message(FATAL_ERROR "No se pudo instalar SPIRV-Headers en el prefijo local")
endif()
set(SPIRV-Headers_DIR "${CMAKE_BINARY_DIR}/_spirv-prefix/share/cmake/SPIRV-Headers" CACHE PATH "" FORCE)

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
