package com.tuu.semaforo

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/** Captura PCM 16-bit mono 16 kHz. El buffer solo vive en RAM del llamador. */
object AudioCapturer {
    private const val SR = 16000
    private const val CANAL = AudioFormat.CHANNEL_IN_MONO
    private const val FORMATO = AudioFormat.ENCODING_PCM_16BIT

    fun permisoConcedido(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun grabar(context: Context, milis: Int, sesion: CaptureSession? = null): ShortArray? {
        if (!permisoConcedido(context) || milis <= 0 || sesion?.cancelada == true) return null
        val minBuf = AudioRecord.getMinBufferSize(SR, CANAL, FORMATO)
        if (minBuf <= 0) return null
        val record = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, SR, CANAL, FORMATO, maxOf(minBuf, SR))
        } catch (_: SecurityException) { return null }
          catch (_: IllegalArgumentException) { return null }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return null
        }
        val cancelacion = sesion?.alCancelar {
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            }
        }
        val total = SR * milis / 1000
        val out = ShortArray(total)
        var leidos = 0
        try {
            if (sesion?.cancelada == true) return null
            record.startRecording()
            while (leidos < total && sesion?.cancelada != true) {
                val n = record.read(out, leidos, total - leidos)
                if (n <= 0) break
                leidos += n
            }
            return if (sesion?.cancelada != true && leidos == total) out else {
                out.fill(0)
                null
            }
        } catch (_: IllegalStateException) {
            out.fill(0)
            return null
        } finally {
            cancelacion?.close()
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            }
            record.release()
        }
    }

    /** RMS normalizado para el detector acústico nocturno básico. */
    fun rms(buf: ShortArray): Float {
        if (buf.isEmpty()) return 0f
        var sum2 = 0.0
        for (s in buf) sum2 += s.toDouble() * s.toDouble()
        return (Math.sqrt(sum2 / buf.size) / 32768.0).toFloat()
    }
}
