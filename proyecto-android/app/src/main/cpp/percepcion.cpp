// BUNKER - Bloque 3: percepcion. DSP de audio y vision pasiva.
// Cero-red por construccion: solo matematicas sobre buffers en RAM.
// Los frames de camara y el audio viven en memoria y se destruyen al salir.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <cmath>
#include <cstdio>
#include <cstdlib>

// ------------------------------------------------------------------
// MOTOR A: DSP de audio (PCM 16-bit mono 16 kHz)
// Contrato: analizarAudio(ShortArray) -> JSON estricto
// {"jitter": f, "shimmer": f, "hnr": f, "rms": f}
// ------------------------------------------------------------------
extern "C" JNIEXPORT jstring JNICALL
Java_com_tuu_semaforo_NativeIA_analizarAudio(JNIEnv * env, jobject, jshortArray jbuf) {
    const jsize n = env->GetArrayLength(jbuf);
    if (n <= 0) {
        return env->NewStringUTF("{\"error\":\"audio_vacio\"}");
    }
    std::vector<short> pcm((size_t) n);
    env->GetShortArrayRegion(jbuf, 0, n, pcm.data());

    const float sr = 16000.0f;

    // 1) RMS normalizado a [0,1]
    double sum2 = 0.0;
    for (int i = 0; i < n; ++i) {
        sum2 += double(pcm[i]) * double(pcm[i]);
    }
    const float rms = (float) std::sqrt(sum2 / double(n)) / 32768.0f;

    // 2) F0 por autocorrelacion normalizada, frames de 40 ms hop 20 ms.
    //    Rango 70-400 Hz -> lags de 40 a 228 muestras.
    const int frameLen = 640;
    const int hop = 320;
    const int lagMin = 40;
    const int lagMax = 228;
    std::vector<float> periods;
    std::vector<float> amps;
    double hnrSum = 0.0;
    int hnrCount = 0;

    for (int start = 0; start + frameLen <= n; start += hop) {
        const short * f = pcm.data() + start;
        double e = 0.0;
        for (int i = 0; i < frameLen; ++i) {
            e += double(f[i]) * double(f[i]);
        }
        if (e < 1e8) {
            continue;  // silencio
        }
        int bestLag = 0;
        double bestR = 0.0;
        for (int lag = lagMin; lag <= lagMax; ++lag) {
            double num = 0.0, d1 = 0.0, d2 = 0.0;
            for (int i = 0; i + lag < frameLen; ++i) {
                num += double(f[i]) * double(f[i + lag]);
                d1 += double(f[i]) * double(f[i]);
                d2 += double(f[i + lag]) * double(f[i + lag]);
            }
            const double r = num / (std::sqrt(d1 * d2) + 1e-12);
            if (r > bestR) {
                bestR = r;
                bestLag = lag;
            }
        }
        if (bestLag == 0 || bestR < 0.5) {
            continue;  // frame no sonoro
        }
        periods.push_back(float(bestLag) / sr);
        float amp = 0.0f;
        for (int i = 0; i < frameLen; ++i) {
            const float a = std::fabs(float(f[i])) / 32768.0f;
            if (a > amp) {
                amp = a;
            }
        }
        amps.push_back(amp);
        if (bestR < 0.999999) {
            hnrSum += 10.0 * std::log10(bestR / (1.0 - bestR));
            ++hnrCount;
        }
    }

    // Sin al menos dos ciclos sonoros no hay una estimación fiable de jitter/shimmer.
    if (periods.size() < 2 || amps.size() < 2) {
        return env->NewStringUTF("{\"error\":\"voz_insuficiente\"}");
    }

    // 3) Jitter: desviacion media relativa del periodo entre ciclos sonoros.
    // 4) Shimmer: desviacion media relativa de la amplitud de pico.
    double meanPeriod = 0.0, meanAmp = 0.0;
    for (float v : periods) meanPeriod += v;
    for (float v : amps) meanAmp += v;
    if (!periods.empty()) { meanPeriod /= periods.size(); meanAmp /= amps.size(); }
    double jit = 0.0, shim = 0.0;
    for (size_t i = 1; i < periods.size(); ++i) {
        jit += std::fabs(double(periods[i]) - double(periods[i - 1]));
        shim += std::fabs(double(amps[i]) - double(amps[i - 1]));
    }
    const double denP = periods.size() > 1 ? double(periods.size() - 1) * std::max(meanPeriod, 1e-6) : 1.0;
    const double denA = amps.size()    > 1 ? double(amps.size() - 1)    * std::max(meanAmp, 1e-6)    : 1.0;
    const float jitter = (float) (jit / denP);
    const float shimmer = (float) (shim / denA);
    const float hnr = hnrCount > 0 ? (float) (hnrSum / hnrCount) : 0.0f;

    char out[160];
    std::snprintf(out, sizeof(out),
        "{\"jitter\":%.4f,\"shimmer\":%.4f,\"hnr\":%.2f,\"rms\":%.4f}",
        jitter, shimmer, hnr, rms);
    return env->NewStringUTF(out);
}

// ------------------------------------------------------------------
// MOTOR B: vision pasiva (senales por frame desde CameraX)
// Contrato: analizarVision(meanGreen[], darkRatio[], timestamps[], n)
//   -> JSON {"perclos": f, "tension": f, "vfc": f}
// v0: PERCLOS y tension son proxies de ROI sin malla facial
//     (MediaPipe queda como refinamiento posterior).
// ------------------------------------------------------------------
extern "C" JNIEXPORT jstring JNICALL
Java_com_tuu_semaforo_NativeIA_analizarVision(JNIEnv * env, jobject,
        jfloatArray jgreen, jfloatArray jdark, jfloatArray jts, jint n) {
    if (n < 8) {
        return env->NewStringUTF("{\"error\":\"captura_insuficiente\"}");
    }
    std::vector<float> g((size_t) n), d((size_t) n), t((size_t) n);
    env->GetFloatArrayRegion(jgreen, 0, n, g.data());
    env->GetFloatArrayRegion(jdark, 0, n, d.data());
    env->GetFloatArrayRegion(jts, 0, n, t.data());

    // PERCLOS: fraccion de tiempo con el ROI de ojos oscuro (ojo cerrado)
    int closed = 0;
    double dMean = 0.0;
    for (int i = 0; i < n; ++i) {
        if (d[i] > 0.55f) ++closed;
        dMean += d[i];
    }
    dMean /= n;
    const float perclos = float(closed) / float(n);

    // Tension: variabilidad del ROI (gesto fruncido/mandibula)
    double dVar = 0.0;
    for (int i = 0; i < n; ++i) {
        dVar += (double(d[i]) - dMean) * (double(d[i]) - dMean);
    }
    const float tension = (float) std::min(1.0, std::sqrt(dVar / n) * 4.0);

    // rPPG: pulso en la luminancia media (proxy canal verde)
    // 1) detrend con media movil ~0.5 s; 2) picos -> intervalos -> VFC (SDNN ms)
    const int win = std::min(n / 2, 15);
    std::vector<float> s((size_t) n);
    for (int i = 0; i < n; ++i) {
        int a = std::max(0, i - win / 2);
        int b = std::min(n - 1, i + win / 2);
        double m = 0.0;
        for (int k = a; k <= b; ++k) m += g[k];
        s[i] = g[i] - float(m / double(b - a + 1));
    }
    double sMean = 0.0;
    for (int i = 0; i < n; ++i) sMean += s[i];
    sMean /= n;
    std::vector<float> ivals;
    int lastPeak = -1;
    for (int i = 1; i < n - 1; ++i) {
        if (s[i] > sMean && s[i] >= s[i - 1] && s[i] >= s[i + 1] && s[i] > s[i - 1]) {
            if (lastPeak >= 0) {
                const float dt = t[i] - t[lastPeak];
                if (dt > 0.35f && dt < 2.5f) {
                    ivals.push_back(dt);
                }
            }
            lastPeak = i;
        }
    }
    float vfc = 0.0f;
    if (ivals.size() >= 2) {
        double m = 0.0;
        for (float v : ivals) m += v;
        m /= ivals.size();
        double var = 0.0;
        for (float v : ivals) var += (double(v) - m) * (double(v) - m);
        vfc = (float) (std::sqrt(var / ivals.size()) * 1000.0);  // ms
    }

    char out[128];
    std::snprintf(out, sizeof(out),
        "{\"perclos\":%.3f,\"tension\":%.3f,\"vfc\":%.1f}",
        perclos, tension, vfc);
    return env->NewStringUTF(out);
}
