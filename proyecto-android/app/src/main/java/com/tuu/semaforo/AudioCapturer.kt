package com.tuu.semaforo

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Motor A, captura: AudioRecord PCM 16-bit mono 16 kHz.
 * El buffer vive solo en RAM del llamador; aqui no se persiste nada.
 */
object AudioCapturer {
    private const val SR = 16000
    private const val CANAL = AudioFormat.CHANNEL_IN_MONO
    private const val FORMATO = AudioFormat.ENCODING_PCM_16BIT

    fun permisoConcedido(context: Context): Boolean {
        return context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun grabar(context: Context, milis: Int): ShortArray? {
        if (!permisoConcedido(context)) {
            return null
        }
        val minBuf = AudioRecord.getMinBufferSize(SR, CANAL, FORMATO)
        if (minBuf <= 0) {
            return null
        }
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC, SR, CANAL, FORMATO,
            maxOf(minBuf, SR)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }
        val total = SR * milis / 1000
        val out = ShortArray(total)
        record.startRecording()
        var leidos = 0
        try {
            while (leidos < total) {
                val k = record.read(out, leidos, total - leidos)
                if (k <= 0) {
                    break
                }
                leidos += k
            }
        } finally {
            record.stop()
            record.release()
        }
        return if (leidos == total) out else out.copyOf(leidos)
    }

    /** RMS en Kotlin para el VAD del Motor C (umbral barato, sin JNI). */
    fun rms(buf: ShortArray): Float {
        if (buf.isEmpty()) {
            return 0f
        }
        var sum2 = 0.0
        for (s in buf) {
            sum2 += s.toDouble() * s.toDouble()
        }
        return (Math.sqrt(sum2 / buf.size) / 32768.0).toFloat()
    }
}
