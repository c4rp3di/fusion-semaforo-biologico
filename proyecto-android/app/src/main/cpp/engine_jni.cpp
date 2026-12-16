// BUNKER - puente JNI del motor de inferencia local.
// Cero-red por construccion: este binario no enlaza nada que abra un canal
// de datos. El unico I/O es el mmap del modelo en el almacen del equipo.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <thread>
#include <cstring>

#include "llama.h"

#define LOG_TAG "SemaforoJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static llama_model   * g_model = nullptr;
static llama_context * g_ctx   = nullptr;
static llama_sampler * g_smp   = nullptr;

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tuu_semaforo_NativeIA_initEngine(JNIEnv * env, jobject, jstring model_path) {
    if (g_ctx != nullptr) {
        return JNI_TRUE;  // ya inicializado
    }

    const char * path = env->GetStringUTFChars(model_path, nullptr);
    if (path == nullptr) {
        return JNI_FALSE;
    }

    llama_backend_init();

    // Modelo: 100% de capas a la GPU (Vulkan). Carga perezosa por mmap
    // (el SO pagina desde el almacen) y SIN mlock (no provocar OOM killer).
    // API v1.1.1: use_mmap/use_mlock ya no existen, hoy es load_mode.
    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 99;
    mparams.load_mode    = LLAMA_LOAD_MODE_MMAP;

    LOGI("Cargando modelo: %s", path);
    g_model = llama_model_load_from_file(path, mparams);
    env->ReleaseStringUTFChars(model_path, path);
    if (g_model == nullptr) {
        LOGE("Fallo al cargar el modelo");
        llama_backend_free();
        return JNI_FALSE;
    }

    // Contexto: ventana de 2048 tokens y lotes de 512 (shape cerrada).
    // Hilos estilo big.LITTLE: los nucleos pequenos quedan para el sistema
    // y el trabajo pesado se limita a 4 hilos.
    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx    = 2048;
    cparams.n_batch  = 512;
    cparams.n_ubatch = 512;
    const int hw = static_cast<int>(std::thread::hardware_concurrency());
    cparams.n_threads       = hw > 4 ? 4 : (hw > 0 ? hw : 2);
    cparams.n_threads_batch = cparams.n_threads;

    g_ctx = llama_init_from_model(g_model, cparams);
    if (g_ctx == nullptr) {
        LOGE("Fallo al crear el contexto");
        llama_model_free(g_model); g_model = nullptr;
        llama_backend_free();
        return JNI_FALSE;
    }

    // Muestreo determinista (greedy): mismo prompt, misma salida.
    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    g_smp = llama_sampler_chain_init(sparams);
    llama_sampler_chain_add(g_smp, llama_sampler_init_greedy());

    LOGI("Motor listo (Vulkan, ctx=2048, hilos=%d)", cparams.n_threads);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_tuu_semaforo_NativeIA_generate(JNIEnv * env, jobject, jstring prompt, jint max_tokens) {
    if (g_ctx == nullptr || g_model == nullptr || g_smp == nullptr) {
        return env->NewStringUTF("");
    }

    const char * text = env->GetStringUTFChars(prompt, nullptr);
    if (text == nullptr) {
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
    if (n_prompt <= 0) {
        LOGE("generate: tokenizacion vacia");
        return env->NewStringUTF("");
    }
    tokens.resize(static_cast<size_t>(n_prompt));
    LOGI("generate: ultimo token del prompt=%d", tokens[static_cast<size_t>(n_prompt) - 1]);

    // Guard: prompt + generacion no puede pasarse de n_ctx
    const int n_ctx = static_cast<int>(llama_n_ctx(g_ctx));
    if (n_prompt >= n_ctx - 1) {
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
    char piece[256];
    llama_token tok = 0;

    for (int i = 0; i < max_tokens; ++i) {
        const bool first = (i == 0);
        const int rc = first
            ? llama_decode(g_ctx, llama_batch_get_one(tokens.data(), n_prompt))
            : llama_decode(g_ctx, llama_batch_get_one(&tok, 1));
        if (rc != 0) {
            LOGE("llama_decode devolvio %d en el paso %d", rc, i);
            break;
        }
        tok = llama_sampler_sample(g_smp, g_ctx, -1);
        if (i < 4 || llama_vocab_is_eog(vocab, tok)) {
            LOGI("generate: paso=%d tok=%d eog=%d", i, tok,
                 llama_vocab_is_eog(vocab, tok) ? 1 : 0);
        }
        if (llama_vocab_is_eog(vocab, tok)) {
            LOGI("generate: EOG en el paso %d, out_len=%zu", i, out.size());
            break;
        }
        const int n = llama_token_to_piece(vocab, tok, piece,
                                           static_cast<int32_t>(sizeof(piece)),
                                           0, true);
        if (n <= 0) {
            LOGE("generate: token_to_piece=0 en el paso %d (tok=%d)", i, tok);
            break;
        }
        out.append(piece, static_cast<size_t>(n));
    }
    LOGI("generate: fin out_len=%zu", out.size());
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_tuu_semaforo_NativeIA_freeEngine(JNIEnv *, jobject) {
    if (g_smp)   { llama_sampler_free(g_smp); g_smp = nullptr; }
    if (g_ctx)   { llama_free(g_ctx);         g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    llama_backend_free();
}
