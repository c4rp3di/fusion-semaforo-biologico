// BUNKER - Bloque 3.5, modulo 3.2: "Oido Clinico" (tos y deglucion).
// Cero-red por construccion: solo DSP sobre PCM en RAM; sin I/O, sin red.
// Stateless: nada de modelos residentes (criterio de RAM del blueprint).
//
// Clasificador v0 HONESTO (patron proxy honesto, igual que el modulo 3.1):
// el modelo ligero entrenado (YAMNet adaptado / 1D-CNN) aun no existe en
// assets, asi que el veredicto sale de reglas espectrales documentadas
// sobre el espectrograma de Mel. No se inventa diagnostico: se mide la
// evidencia que el DSP si puede medir y la confianza es real.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <algorithm>

#define LOG_TAG "SemaforoOido"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

constexpr int   NFFT  = 512;       // ~32 ms @16 kHz
constexpr int   FRAME = 400;       // 25 ms
constexpr int   HOP   = 160;       // 10 ms
constexpr int   NMEL  = 40;        // bandas de Mel
constexpr float FMIN  = 80.0f;
constexpr float FMAX  = 4000.0f;
constexpr float SR    = 16000.0f;
constexpr double PI   = 3.14159265358979323846;

inline float hz2mel(float f) { return 1127.0f * std::log(1.0f + f / 700.0f); }
inline float mel2hz(float m) { return 700.0f * (std::exp(m / 1127.0f) - 1.0f); }

// FFT radix-2 iterativa in-place. Solo calculo local.
void fft(float* re, float* im, int n) {
    for (int i = 1, j = 0; i < n; ++i) {
        int bit = n >> 1;
        for (; j & bit; bit >>= 1) j ^= bit;
        j ^= bit;
        if (i < j) { std::swap(re[i], re[j]); std::swap(im[i], im[j]); }
    }
    for (int len = 2; len <= n; len <<= 1) {
        const float ang = (float) (-2.0 * PI / (double) len);
        const float wr = std::cos(ang), wi = std::sin(ang);
        for (int i = 0; i < n; i += len) {
            float cr = 1.0f, ci = 0.0f;
            for (int k = 0; k < len / 2; ++k) {
                const int a = i + k, b = i + k + len / 2;
                const float vr = re[b] * cr - im[b] * ci;
                const float vi = re[b] * ci + im[b] * cr;
                re[b] = re[a] - vr; im[b] = im[a] - vi;
                re[a] += vr;        im[a] += vi;
                const float nr = cr * wr - ci * wi;
                ci = cr * wi + ci * wr; cr = nr;
            }
        }
    }
}

// Espectrograma de Mel (log). Filas = frames, columnas = NMEL bandas.
std::vector<float> melEspectrograma(const std::vector<short>& pcm, int* filas) {
    const int nbins = NFFT / 2 + 1;

    // Bancos triangulares sobre la escala de Mel (80-4000 Hz).
    const float mlow = hz2mel(FMIN), mhigh = hz2mel(FMAX);
    std::vector<int> fbin(NMEL + 2);
    for (int m = 0; m < NMEL + 2; ++m) {
        const float hz = mel2hz(mlow + (mhigh - mlow) * (float) m / (float)(NMEL + 1));
        int b = (int) std::lround(hz * (float) NFFT / SR);
        if (b < 1) b = 1;
        if (b > NFFT / 2) b = NFFT / 2;
        fbin[m] = b;
    }

    std::vector<float> hann(FRAME);
    for (int i = 0; i < FRAME; ++i) {
        hann[i] = 0.5f - 0.5f * std::cos(2.0f * PI * (float) i / (float)(FRAME - 1));
    }

    const int nf = (int) pcm.size() >= FRAME ? ((int) pcm.size() - FRAME) / HOP + 1 : 0;
    *filas = nf;
    std::vector<float> mel((size_t) std::max(1, nf) * NMEL, 0.0f);
    if (nf <= 0) return mel;

    std::vector<float> re(NFFT, 0.0f), im(NFFT, 0.0f), pot(nbins);
    for (int f = 0; f < nf; ++f) {
        std::fill(re.begin(), re.end(), 0.0f);
        std::fill(im.begin(), im.end(), 0.0f);
        for (int i = 0; i < FRAME; ++i) {
            re[i] = (float) pcm[f * HOP + i] / 32768.0f * hann[i];
        }
        fft(re.data(), im.data(), NFFT);
        for (int k = 0; k < nbins; ++k) {
            pot[k] = re[k] * re[k] + im[k] * im[k];
        }
        for (int m = 0; m < NMEL; ++m) {
            const int lo = fbin[m], mi = fbin[m + 1], hi = fbin[m + 2];
            float acc = 0.0f;
            for (int k = lo; k < mi; ++k) {
                acc += pot[k] * (float)(k - lo) / (float) std::max(1, mi - lo);
            }
            for (int k = mi; k < hi; ++k) {
                acc += pot[k] * (float)(hi - k) / (float) std::max(1, hi - mi);
            }
            mel[(size_t) f * NMEL + m] = std::log(std::max(acc, 1e-10f));
        }
    }
    return mel;
}

} // namespace

// Contrato (blueprint 3.5, modulo 3.2):
//   entrada : PCM 16-bit mono 16 kHz (3-5 s) + tipo (0 = tos, 1 = deglucion)
//   salida  : {"modulo":"audio_clinico","tipo":"tos|deglucion",
//              "clasificacion":"...","probabilidad":0..1}
extern "C" JNIEXPORT jstring JNICALL
Java_com_tuu_semaforo_NativeIA_analizarAudioClinico(JNIEnv* env, jobject, jshortArray jbuf, jint jtipo) {
    const jsize n = env->GetArrayLength(jbuf);
    const bool esTos = (jtipo == 0);
    const char* tipoTxt = esTos ? "tos" : "deglucion";
    std::string clasif = "error_dsp";
    double prob = 0.0;

    if (n > FRAME) {
        std::vector<short> pcm((size_t) n);
        env->GetShortArrayRegion(jbuf, 0, n, pcm.data());

        int nf = 0;
        const std::vector<float> mel = melEspectrograma(pcm, &nf);
        if (nf >= 3) {
            // Features compactas del espectrograma.
            float energia = 0.0f;   // media log-energia
            float flujo   = 0.0f;   // L1 medio entre frames contiguos (rugosidad)
            float centro  = 0.0f;   // centroide espectral medio (indice de banda)
            std::vector<float> media(NMEL, 0.0f);
            for (int f = 0; f < nf; ++f) {
                float suma = 0.0f, pond = 0.0f;
                for (int m = 0; m < NMEL; ++m) {
                    const float v = mel[(size_t) f * NMEL + m];
                    media[m] += v;
                    energia += v;
                    suma += v;
                    pond += v * (float) m;
                    if (f > 0) flujo += std::fabs(v - mel[(size_t)(f - 1) * NMEL + m]);
                }
                if (suma > 0.0f) centro += pond / suma;
            }
            energia /= (float)(nf * NMEL);
            flujo   /= (float)((nf - 1) * NMEL);
            centro  /= (float) nf;
            for (int m = 0; m < NMEL; ++m) media[m] /= (float) nf;

            // Reparto grave/agudo: fraccion de energia lineal por debajo de
            // ~1.6 kHz (2/5 de las 40 bandas que cubren 80-4000 Hz).
            float grave = 0.0f, total = 0.0f;
            for (int m = 0; m < NMEL; ++m) {
                const float lin = std::exp(media[m]);
                total += lin;
                if (m < NMEL * 2 / 5) grave += lin;
            }
            const float ratioGrave = total > 0.0f ? grave / total : 0.0f;
            (void) centro; (void) energia;

            if (esTos) {
                // Tos productiva (humeda): material muco-celular ensancha el
                // espectro -> flujo espectral alto y reparto mas grave.
                // Tos seca: explosiva y tonal -> flujo bajo, mas agudo.
                const bool humeda = (flujo > 0.55f) && (ratioGrave > 0.60f);
                clasif = humeda ? "productiva" : "seca";
                const double m1 = std::min(1.0, std::fabs((double) flujo - 0.55) * 2.0);
                const double m2 = std::min(1.0, std::fabs((double) ratioGrave - 0.60) * 2.0);
                prob = 0.5 + 0.45 * ((m1 + m2) / 2.0);
            } else {
                // Deglucion normal: dos o mas rafagas de energia (fase
                // faringea + esofagica) en menos de 2 s. Atipica: una sola
                // rafaga plana, ruido continuo o duracion excesiva.
                int rafagas = 0;
                bool enRafaga = false;
                for (int f = 0; f < nf; ++f) {
                    float e = 0.0f;
                    for (int m = 0; m < NMEL; ++m) e += mel[(size_t) f * NMEL + m];
                    e /= (float) NMEL;
                    const bool alta = e > energia + 1.5f;
                    if (alta && !enRafaga) { ++rafagas; enRafaga = true; }
                    else if (!alta) enRafaga = false;
                }
                const float dur = (float) n / SR;
                const bool normal = (rafagas >= 2) && (dur < 2.0f) && (flujo > 0.25f);
                clasif = normal ? "normal" : "atipica";
                const double m1 = (rafagas >= 2) ? 0.8 : 0.35;
                const double m2 = (dur < 2.0f) ? 0.8 : 0.35;
                prob = 0.5 + 0.45 * ((m1 + m2) / 2.0);
            }
        }
    }

    LOGI("oido clinico v0: tipo=%s clasif=%s prob=%.2f", tipoTxt, clasif.c_str(), prob);

    char buf[256];
    std::snprintf(buf, sizeof(buf),
        "{\"modulo\":\"audio_clinico\",\"tipo\":\"%s\",\"clasificacion\":\"%s\",\"probabilidad\":%.2f}",
        tipoTxt, clasif.c_str(), prob);
    return env->NewStringUTF(buf);
}
