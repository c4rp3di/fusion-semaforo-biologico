// BUNKER - puente JNI del motor de inferencia local.
// Cero-red por construccion: este binario no enlaza nada que abra un canal
// de datos. El unico I/O es el mmap del modelo en el almacen del equipo.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <thread>
#include <cstring>
#include <mutex>
#include <atomic>
#include <chrono>
#include <sstream>
#include <algorithm>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include "ggml-backend.h"

#include "llama.h"

#define LOG_TAG "SemaforoJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static llama_model   * g_model = nullptr;
static llama_context * g_ctx   = nullptr;
static llama_sampler * g_smp   = nullptr;
static std::mutex g_mutex;
static std::atomic<bool> g_cancel_generation{false};
static std::mutex g_diag_mutex;
static bool g_llama_logger_installed = false;
static int g_last_gpu_layers_offloaded = -1;
static int g_last_gpu_layers_total_reported = -1;
static bool g_last_vulkan_model_buffer_seen = false;
static bool g_last_generation_backend_initialized = false;
static bool g_last_chat_template_applied = false;
static bool g_last_no_think_prefix_added = false;
static bool g_backend_initialized = false;
static bool g_last_load_succeeded = false;
static int g_last_model_layers = 0;
static int g_last_context_size = 0;
static int g_gpu_layers_requested = 99;
static int g_bench_gpu_layers = 99;
static int g_bench_threads = 0;
static int g_bench_context = 2048;
static bool g_bench_disable_f16 = false;
static int g_last_effective_threads = 0;
static int g_active_gpu_layers = -1;
static int g_active_threads = 0;
static int g_active_context = 0;
static bool g_active_f16_disabled = false;
static double g_last_prompt_eval_ms = 0.0;
static double g_last_generation_compute_ms = 0.0;
static double g_last_sampling_ms = 0.0;
static int g_last_prompt_tokens = 0;
static int g_last_generated_tokens = 0;
static int g_last_max_tokens = 0;
static int g_last_context_tokens = 0;
static double g_last_generation_ms = 0.0;
static double g_last_tokens_per_second = 0.0;
static std::string g_last_finish_reason = "NOT_RUN";
static std::string g_last_error = "NONE";
// Captura únicamente métricas de carga del modelo. No conserva prompts,
// contenido generado ni rutas. El log de llama.cpp es global; se instala una vez.
static void capture_llama_diagnostics(enum ggml_log_level, const char * text, void *) {
    if (text == nullptr) return;
    std::lock_guard<std::mutex> guard(g_diag_mutex);
    const char * offload = std::strstr(text, "offloaded ");
    if (offload != nullptr) {
        int loaded = -1;
        int total = -1;
        if (std::sscanf(offload, "offloaded %d/%d layers to GPU", &loaded, &total) == 2) {
            g_last_gpu_layers_offloaded = loaded;
            g_last_gpu_layers_total_reported = total;
        }
    }
    if (std::strstr(text, "Vulkan") != nullptr &&
        std::strstr(text, "model buffer size") != nullptr) {
        g_last_vulkan_model_buffer_seen = true;
    }
}

static std::string json_escape(const std::string & value) {
    std::string out;
    for (char c : value) {
        if (c == '"' || c == '\\') { out.push_back('\\'); out.push_back(c); }
        else if (c == '\n') out += "\\n";
        else if (c == '\r') out += "\\r";
        else if (c == '\t') out += "\\t";
        else if (static_cast<unsigned char>(c) >= 0x20) out.push_back(c);
    }
    return out;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tuu_semaforo_NativeIA_configureBenchmark(JNIEnv *, jobject, jint gpu_layers, jint threads, jint context_size, jboolean disable_f16) {
    std::lock_guard<std::mutex> guard(g_mutex);
    g_bench_gpu_layers = std::max(0, std::min(99, static_cast<int>(gpu_layers)));
    g_bench_threads = std::max(0, std::min(8, static_cast<int>(threads)));
    g_bench_context = std::max(512, std::min(4096, static_cast<int>(context_size)));
    g_bench_disable_f16 = disable_f16 == JNI_TRUE;
    if (g_bench_disable_f16 && g_bench_gpu_layers > 0) setenv("GGML_VK_DISABLE_F16", "1", 1);
    else unsetenv("GGML_VK_DISABLE_F16");
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tuu_semaforo_NativeIA_initEngine(JNIEnv * env, jobject, jstring model_path) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_ctx != nullptr) {
        const int hw = static_cast<int>(std::thread::hardware_concurrency());
        const int requested_threads = g_bench_threads > 0 ? g_bench_threads : (hw > 0 ? std::min(8, hw) : 8);
        if (g_active_gpu_layers == g_bench_gpu_layers &&
            g_active_threads == requested_threads &&
            g_active_context == g_bench_context &&
            g_active_f16_disabled == g_bench_disable_f16) {
            return JNI_TRUE;
        }
        g_last_error = "ENGINE_CONFIG_MISMATCH";
        LOGE("Motor ya activo con una configuracion distinta; se rechaza reutilizarlo");
        return JNI_FALSE;
    }
    g_last_effective_threads = 0;
    g_last_load_succeeded = false;
    g_last_finish_reason = "NOT_RUN";
    g_last_error = "NONE";

    const char * path = env->GetStringUTFChars(model_path, nullptr);
    if (path == nullptr) {
        return JNI_FALSE;
    }

    if (!g_llama_logger_installed) {
        llama_log_set(capture_llama_diagnostics, nullptr);
        g_llama_logger_installed = true;
    }
    {
        std::lock_guard<std::mutex> diag_guard(g_diag_mutex);
        g_last_gpu_layers_offloaded = -1;
        g_last_gpu_layers_total_reported = -1;
        g_last_vulkan_model_buffer_seen = false;
        g_last_generation_backend_initialized = false;
        g_last_chat_template_applied = false;
        g_last_no_think_prefix_added = false;
    }

    g_gpu_layers_requested = g_bench_gpu_layers;
    if (g_bench_disable_f16 && g_bench_gpu_layers > 0) setenv("GGML_VK_DISABLE_F16", "1", 1);
    else unsetenv("GGML_VK_DISABLE_F16");
    llama_backend_init();
    g_backend_initialized = true;
    g_last_error = "NONE";
    g_last_load_succeeded = false;

    // Modelo: 100% de capas a la GPU (Vulkan). Carga perezosa por mmap
    // (el SO pagina desde el almacen) y SIN mlock (no provocar OOM killer).
    // API v1.1.1: use_mmap/use_mlock ya no existen, hoy es load_mode.
    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = g_bench_gpu_layers;
    mparams.load_mode    = LLAMA_LOAD_MODE_MMAP;

    LOGI("Cargando modelo: %s", path);
    g_model = llama_model_load_from_file(path, mparams);
    env->ReleaseStringUTFChars(model_path, path);
    if (g_model == nullptr) {
        LOGE("Fallo al cargar el modelo");
        g_last_error = "MODEL_LOAD_FAILED";
        g_backend_initialized = false;
        llama_backend_free();
        return JNI_FALSE;
    }

    // Contexto: ventana de 2048 tokens y lotes de 512 (shape cerrada).
    // Perfil predeterminado MedPsy: hasta 8 hilos (8 en el Xiaomi de referencia).
    // Los perfiles de benchmark pueden solicitar explícitamente otro valor.
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx    = static_cast<uint32_t>(g_bench_context);
    cparams.n_batch  = 512;
    cparams.n_ubatch = 512;
    const int hw = static_cast<int>(std::thread::hardware_concurrency());
    cparams.n_threads       = g_bench_threads > 0 ? g_bench_threads : (hw > 0 ? std::min(8, hw) : 8);
    cparams.n_threads_batch = cparams.n_threads;
    g_last_effective_threads = cparams.n_threads;

    g_ctx = llama_init_from_model(g_model, cparams);
    if (g_ctx == nullptr) {
        LOGE("Fallo al crear el contexto");
        g_last_error = "CONTEXT_INIT_FAILED";
        llama_model_free(g_model); g_model = nullptr;
        g_backend_initialized = false;
        llama_backend_free();
        return JNI_FALSE;
    }

    g_active_gpu_layers = g_bench_gpu_layers;
    g_active_threads = cparams.n_threads;
    g_active_context = g_bench_context;
    g_active_f16_disabled = g_bench_disable_f16;

    // Muestreo determinista (greedy): mismo prompt, misma salida.
    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    g_smp = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(g_smp, llama_sampler_init_greedy());

    g_last_load_succeeded = true;
    g_last_model_layers = llama_model_n_layer(g_model);
    g_last_context_size = static_cast<int>(llama_n_ctx(g_ctx));
    g_last_error = "NONE";
    LOGI("Motor listo (Vulkan solicitado, ctx=2048, hilos=%d)", cparams.n_threads);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tuu_semaforo_NativeIA_formatQwen3NoThinkingPrompt(
        JNIEnv * env, jobject, jstring system_prompt, jstring user_message) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_model == nullptr || g_ctx == nullptr) {
        g_last_error = "ENGINE_NOT_INITIALIZED";
        return env->NewStringUTF("");
    }

    const char * system_text = env->GetStringUTFChars(system_prompt, nullptr);
    if (system_text == nullptr) {
        g_last_error = "SYSTEM_PROMPT_ACCESS_FAILED";
        return env->NewStringUTF("");
    }
    const char * user_text = env->GetStringUTFChars(user_message, nullptr);
    if (user_text == nullptr) {
        env->ReleaseStringUTFChars(system_prompt, system_text);
        g_last_error = "USER_MESSAGE_ACCESS_FAILED";
        return env->NewStringUTF("");
    }

    const char * chat_template = llama_model_chat_template(g_model, nullptr);
    if (chat_template == nullptr || *chat_template == '\0') {
        env->ReleaseStringUTFChars(system_prompt, system_text);
        env->ReleaseStringUTFChars(user_message, user_text);
        g_last_error = "CHAT_TEMPLATE_MISSING";
        return env->NewStringUTF("");
    }

    llama_chat_message messages[] = {
        { "system", system_text },
        { "user", user_text }
    };
    const size_t initial_size =
        (std::strlen(system_text) + std::strlen(user_text) + 256) * 2;
    std::vector<char> formatted(std::max<size_t>(initial_size, 512), '\0');
    int32_t formatted_size = llama_chat_apply_template(
        chat_template, messages, 2, true, formatted.data(),
        static_cast<int32_t>(formatted.size()));

    if (formatted_size >= 0 &&
        static_cast<size_t>(formatted_size) >= formatted.size()) {
        formatted.resize(static_cast<size_t>(formatted_size) + 1, '\0');
        formatted_size = llama_chat_apply_template(
            chat_template, messages, 2, true, formatted.data(),
            static_cast<int32_t>(formatted.size()));
    }

    env->ReleaseStringUTFChars(system_prompt, system_text);
    env->ReleaseStringUTFChars(user_message, user_text);

    if (formatted_size < 0 ||
        static_cast<size_t>(formatted_size) >= formatted.size()) {
        g_last_error = "CHAT_TEMPLATE_APPLY_FAILED";
        return env->NewStringUTF("");
    }

    std::string prompt(formatted.data(), static_cast<size_t>(formatted_size));
    const std::string assistant_prefix = "<|im_start|>assistant\n";
    if (prompt.size() < assistant_prefix.size() ||
        prompt.compare(prompt.size() - assistant_prefix.size(),
                       assistant_prefix.size(), assistant_prefix) != 0) {
        g_last_error = "CHAT_TEMPLATE_ASSISTANT_PREFIX_INVALID";
        return env->NewStringUTF("");
    }

    // Equivalente exacto de enable_thinking=false en la plantilla oficial
    // Qwen3: se prellena un bloque de pensamiento vacío y cerrado.
    prompt += "<think>\n\n</think>\n\n";
    {
        std::lock_guard<std::mutex> diag_guard(g_diag_mutex);
        g_last_chat_template_applied = true;
        g_last_no_think_prefix_added = true;
    }
    g_last_error = "NONE";
    return env->NewStringUTF(prompt.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_tuu_semaforo_NativeIA_cancelGeneration(JNIEnv *, jobject) {
    g_cancel_generation.store(true, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tuu_semaforo_NativeIA_resetGenerationCancellation(JNIEnv *, jobject) {
    g_cancel_generation.store(false, std::memory_order_relaxed);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tuu_semaforo_NativeIA_generate(JNIEnv * env, jobject, jstring prompt, jint max_tokens) {
    std::lock_guard<std::mutex> guard(g_mutex);
    const auto generation_start = std::chrono::steady_clock::now();
    g_last_prompt_tokens = 0; g_last_generated_tokens = 0; g_last_max_tokens = max_tokens;
    g_last_context_tokens = g_ctx ? static_cast<int>(llama_n_ctx(g_ctx)) : g_last_context_size;
    g_last_generation_ms = 0.0; g_last_tokens_per_second = 0.0;
    g_last_prompt_eval_ms = 0.0; g_last_generation_compute_ms = 0.0; g_last_sampling_ms = 0.0;
    g_last_finish_reason = "NOT_RUN";
    if (g_ctx == nullptr || g_model == nullptr || g_smp == nullptr) {
        g_last_finish_reason = "ENGINE_NOT_INITIALIZED";
        g_last_error = "ENGINE_NOT_INITIALIZED";
        return env->NewStringUTF("");
    }
    {
        std::lock_guard<std::mutex> diag_guard(g_diag_mutex);
        g_last_generation_backend_initialized = g_backend_initialized;
    }

    const char * text = env->GetStringUTFChars(prompt, nullptr);
    if (text == nullptr) {
        g_last_finish_reason = "PROMPT_ACCESS_FAILED";
        g_last_error = "PROMPT_ACCESS_FAILED";
        return env->NewStringUTF("");
    }

    const llama_vocab * vocab = llama_model_get_vocab(g_model);

    // Tokenizacion con buffer dinamico: llama_tokenize devuelve el negativo
    // de los tokens necesarios si no caben (el prompt de MedPsy pasa de 256).
    const int32_t len_texto = static_cast<int32_t>(strlen(text));
    std::vector<llama_token> tokens(512);
    int n_prompt = llama_tokenize(vocab, text, len_texto,
                                  tokens.data(),
                                  static_cast<int32_t>(tokens.size()),
                                  true, true);
    if (n_prompt < 0) {
        tokens.resize(static_cast<size_t>(-n_prompt));
        n_prompt = llama_tokenize(vocab, text, len_texto,
                                  tokens.data(),
                                  static_cast<int32_t>(tokens.size()),
                                  true, true);
    }
    // text se libera AL FINAL: la segunda tokenizacion lo necesita
    env->ReleaseStringUTFChars(prompt, text);
    LOGI("generate: n_prompt=%d max_tokens=%d", n_prompt, max_tokens);
    g_last_prompt_tokens = n_prompt; g_last_max_tokens = max_tokens;
    if (n_prompt <= 0) {
        g_last_finish_reason = "TOKENIZATION_ERROR";
        g_last_error = "TOKENIZATION_ERROR";
        LOGE("generate: tokenizacion vacia");
        return env->NewStringUTF("");
    }
    tokens.resize(static_cast<size_t>(n_prompt));
    LOGI("generate: ultimo token del prompt=%d", tokens[static_cast<size_t>(n_prompt) - 1]);

    // Guard: prompt + generacion no puede pasarse de n_ctx
    const int n_ctx = static_cast<int>(llama_n_ctx(g_ctx));
    if (n_prompt >= n_ctx - 1) {
        g_last_finish_reason = "CONTEXT_LIMIT";
        g_last_error = "CONTEXT_LIMIT";
        LOGE("generate: prompt %d no cabe en n_ctx %d", n_prompt, n_ctx);
        return env->NewStringUTF("");
    }
    if (n_prompt + max_tokens > n_ctx - 1) {
        max_tokens = n_ctx - 1 - n_prompt;
        LOGI("generate: max_tokens recortado a %d por n_ctx", max_tokens);
    }

    // Estado limpio en cada peticion (un solo turno).
    llama_memory_clear(llama_get_memory(g_ctx), true);

    std::string out;
    out.reserve(1024);
    g_last_context_tokens = n_ctx;
    g_last_error = "NONE";
    bool ended_by_eog = false, decode_failed = false, piece_failed = false, cancelled = false;
    char piece[256];
    llama_token tok = 0;

    for (int i = 0; i < max_tokens; ++i) {
        if (g_cancel_generation.load(std::memory_order_relaxed)) { cancelled = true; g_last_error = "CANCELLED"; break; }
        const bool first = (i == 0);
        const auto decode_start = std::chrono::steady_clock::now();
        const int rc = first
            ? llama_decode(g_ctx, llama_batch_get_one(tokens.data(), n_prompt))
            : llama_decode(g_ctx, llama_batch_get_one(&tok, 1));
        const auto decode_end = std::chrono::steady_clock::now();
        const double decode_ms = std::chrono::duration<double, std::milli>(decode_end - decode_start).count();
        if (first) g_last_prompt_eval_ms += decode_ms;
        else g_last_generation_compute_ms += decode_ms;
        if (rc != 0) {
            LOGE("llama_decode devolvio %d en el paso %d", rc, i);
            decode_failed = true; g_last_error = "DECODE_FAILED";
            break;
        }
        const auto sample_start = std::chrono::steady_clock::now();
        tok = llama_sampler_sample(g_smp, g_ctx, -1);
        const auto sample_end = std::chrono::steady_clock::now();
        g_last_sampling_ms += std::chrono::duration<double, std::milli>(sample_end - sample_start).count();
        if (i < 4 || llama_vocab_is_eog(vocab, tok)) {
            LOGI("generate: paso=%d tok=%d eog=%d", i, tok,
                 llama_vocab_is_eog(vocab, tok) ? 1 : 0);
        }
        if (llama_vocab_is_eog(vocab, tok)) {
            LOGI("generate: EOG en el paso %d, out_len=%zu", i, out.size());
            ended_by_eog = true;
            break;
        }
        const int n = llama_token_to_piece(vocab, tok, piece,
                                           static_cast<int32_t>(sizeof(piece)),
                                           0, true);
        if (n <= 0) {
            LOGE("generate: token_to_piece=0 en el paso %d (tok=%d)", i, tok);
            piece_failed = true; g_last_error = "TOKEN_TO_PIECE_FAILED";
            break;
        }
        out.append(piece, static_cast<size_t>(n));
        g_last_generated_tokens++;
    }
    const auto generation_end = std::chrono::steady_clock::now();
    g_last_generation_ms = std::chrono::duration<double, std::milli>(generation_end - generation_start).count();
    g_last_tokens_per_second = g_last_generation_ms > 0.0 ? (1000.0 * g_last_generated_tokens / g_last_generation_ms) : 0.0;
    g_last_finish_reason = cancelled ? "CANCELLED" : (decode_failed ? "DECODE_ERROR" : (piece_failed ? "TOKEN_TO_PIECE_ERROR" : (ended_by_eog ? "EOG" : "MAX_TOKENS")));
    LOGI("generate: fin reason=%s tokens=%d ms=%.1f tps=%.2f out_len=%zu",
         g_last_finish_reason.c_str(), g_last_generated_tokens, g_last_generation_ms,
         g_last_tokens_per_second, out.size());
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_tuu_semaforo_NativeIA_freeEngine(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> guard(g_mutex);
    if (g_smp)   { llama_sampler_free(g_smp); g_smp = nullptr; }
    if (g_ctx)   { llama_free(g_ctx);         g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    llama_backend_free();
    g_backend_initialized = false;
    g_active_gpu_layers = -1;
    g_active_threads = 0;
    g_active_context = 0;
    g_active_f16_disabled = false;
}


extern "C" JNIEXPORT jstring JNICALL
Java_com_tuu_semaforo_NativeIA_nativeDiagnostics(JNIEnv * env, jobject) {
    std::lock_guard<std::mutex> guard(g_mutex);
    bool vulkan_available = false;
    std::vector<std::string> devices;
    const size_t count = ggml_backend_dev_count();
    for (size_t i = 0; i < count; ++i) {
        ggml_backend_dev_t dev = ggml_backend_dev_get(i);
        if (!dev) continue;
        const char * name = ggml_backend_dev_name(dev);
        const char * desc = ggml_backend_dev_description(dev);
        std::string item = name ? name : "unknown";
        if (desc && *desc) item += ": " + std::string(desc);
        devices.push_back(item);
        std::string lower = item;
        std::transform(lower.begin(), lower.end(), lower.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
        if (lower.find("vulkan") != std::string::npos) vulkan_available = true;
    }
    for (size_t i = 0; i < ggml_backend_reg_count(); ++i) {
        ggml_backend_reg_t reg = ggml_backend_reg_get(i);
        const char * name = reg ? ggml_backend_reg_name(reg) : nullptr;
        if (!name) continue;
        std::string lower(name);
        std::transform(lower.begin(), lower.end(), lower.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
        if (lower.find("vulkan") != std::string::npos) vulkan_available = true;
    }
    int gpu_layers_offloaded = -1;
    int gpu_layers_total_reported = -1;
    bool vulkan_model_buffer_seen = false;
    bool last_generation_backend_initialized = false;
    bool chat_template_applied = false;
    bool no_think_prefix_added = false;
    {
        std::lock_guard<std::mutex> diag_guard(g_diag_mutex);
        gpu_layers_offloaded = g_last_gpu_layers_offloaded;
        gpu_layers_total_reported = g_last_gpu_layers_total_reported;
        vulkan_model_buffer_seen = g_last_vulkan_model_buffer_seen;
        last_generation_backend_initialized = g_last_generation_backend_initialized;
        chat_template_applied = g_last_chat_template_applied;
        no_think_prefix_added = g_last_no_think_prefix_added;
    }
    std::ostringstream device_json;
    device_json << "[";
    for (size_t i = 0; i < devices.size(); ++i) {
        if (i) device_json << ",";
        device_json << "\"" << json_escape(devices[i]) << "\"";
    }
    device_json << "]";
    const int layers = g_model ? llama_model_n_layer(g_model) : g_last_model_layers;
    const int context = g_ctx ? static_cast<int>(llama_n_ctx(g_ctx)) : g_last_context_size;
    std::ostringstream out;
    out << "{"
        << "\"available\":true,"
        << "\"engine_initialized\":" << (g_ctx && g_model && g_smp ? "true" : "false") << ","
        << "\"last_model_load_succeeded\":" << (g_last_load_succeeded ? "true" : "false") << ","
        << "\"backend_initialized\":" << (g_backend_initialized ? "true" : "false") << ","
        << "\"backend_requested\":\"" << (g_gpu_layers_requested > 0 ? "Vulkan" : "CPU") << "\","
#ifdef SEMAFORO_VULKAN_COMPILED
        << "\"vulkan_compiled\":true,"
#else
        << "\"vulkan_compiled\":false,"
#endif
        << "\"vulkan_available\":" << (vulkan_available ? "true" : "false") << ","
        << "\"vulkan_check_status\":\"" << (g_backend_initialized ? (vulkan_available ? "CHECKED_AVAILABLE" : "CHECKED_NOT_DETECTED") : "NOT_CHECKED_BACKEND_IDLE") << "\","
        << "\"backend_devices\":" << device_json.str() << ","
        << "\"gpu_layers_requested\":" << g_gpu_layers_requested << ","
        << "\"model_layers_total\":" << layers << ","
        << "\"gpu_layers_confirmed\":\"" << (gpu_layers_offloaded >= 0 ? "LLAMA_LOAD_LOG_CONFIRMED" : "NOT_OBSERVED") << "\","
        << "\"gpu_layers_offloaded\":" << gpu_layers_offloaded << ","
        << "\"gpu_layers_total_reported\":" << gpu_layers_total_reported << ","
        << "\"vulkan_model_buffer_seen\":" << (vulkan_model_buffer_seen ? "true" : "false") << ","
        << "\"last_generation_backend_initialized\":" << (last_generation_backend_initialized ? "true" : "false") << ","
        << "\"chat_template_applied\":" << (chat_template_applied ? "true" : "false") << ","
        << "\"no_think_prefix_added\":" << (no_think_prefix_added ? "true" : "false") << ","
        << "\"context_size\":" << context << ","
        << "\"active_threads\":" << g_active_threads << ","
        << "\"last_generation\":{"
            << "\"finish_reason\":\"" << json_escape(g_last_finish_reason) << "\","
            << "\"last_error\":\"" << json_escape(g_last_error) << "\","
            << "\"prompt_tokens\":" << g_last_prompt_tokens << ","
            << "\"generated_tokens\":" << g_last_generated_tokens << ","
            << "\"max_tokens\":" << g_last_max_tokens << ","
            << "\"context_tokens\":" << g_last_context_tokens << ","
            << "\"generation_ms\":" << g_last_generation_ms << ","
            << "\"prompt_eval_ms\":" << g_last_prompt_eval_ms << ","
            << "\"generation_compute_ms\":" << g_last_generation_compute_ms << ","
            << "\"sampling_ms\":" << g_last_sampling_ms << ","
            << "\"effective_threads\":" << g_last_effective_threads << ","
            << "\"threads_requested\":" << g_bench_threads << ","
            << "\"gpu_layers_requested\":" << g_gpu_layers_requested << ","
            << "\"f16_disabled\":" << (g_bench_disable_f16 ? "true" : "false") << ","
            << "\"tokens_per_second\":" << g_last_tokens_per_second
        << "}"
    << "}";
    return env->NewStringUTF(out.str().c_str());
}
