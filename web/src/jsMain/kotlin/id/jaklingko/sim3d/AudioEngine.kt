package id.jaklingko.sim3d

import kotlin.math.abs
import kotlin.random.Random

class AudioEngine {
    private var ctx: dynamic = null
    private var engineOsc1: dynamic = null
    private var engineOsc2: dynamic = null
    private var engineGain: dynamic = null
    private var engineFilter: dynamic = null
    private var rainGain: dynamic = null
    private var started = false

    fun unlock() {
        if (started) {
            if (ctx != null && ctx.state == "suspended") {
                ctx.resume()
            }
            return
        }
        try {
            ctx = js("new (window.AudioContext || window.webkitAudioContext)()")
            setupEngineSound()
            setupRainNoise()
            started = true
        } catch (_: Throwable) {
            // Audio tidak tersedia
        }
    }

    private fun setupEngineSound() {
        engineOsc1 = ctx.createOscillator()
        engineOsc2 = ctx.createOscillator()
        engineFilter = ctx.createBiquadFilter()
        engineGain = ctx.createGain()

        engineOsc1.type = "sawtooth"
        engineOsc2.type = "triangle"
        engineOsc1.frequency.value = 52.0
        engineOsc2.frequency.value = 26.0

        engineFilter.type = "lowpass"
        engineFilter.frequency.value = 220.0
        engineGain.gain.value = 0.08

        engineOsc1.connect(engineFilter)
        engineOsc2.connect(engineFilter)
        engineFilter.connect(engineGain)
        engineGain.connect(ctx.destination)

        engineOsc1.start()
        engineOsc2.start()
    }

    private fun setupRainNoise() {
        val sampleRate = (ctx.sampleRate as Number).toInt()
        val bufferSize = sampleRate * 2
        val buffer = ctx.createBuffer(1, bufferSize, sampleRate)
        val data = buffer.getChannelData(0)
        for (i in 0 until bufferSize) {
            data[i] = Random.nextDouble() * 2.0 - 1.0
        }
        val noise = ctx.createBufferSource()
        noise.buffer = buffer
        noise.loop = true

        val filter = ctx.createBiquadFilter()
        filter.type = "bandpass"
        filter.frequency.value = 1100.0
        filter.Q.value = 0.6

        rainGain = ctx.createGain()
        rainGain.gain.value = 0.0

        noise.connect(filter)
        filter.connect(rainGain)
        rainGain.connect(ctx.destination)
        noise.start()
    }

    fun updateEngine(speedKmh: Double, throttle: Boolean) {
        if (!started || ctx == null) return
        val now = ctx.currentTime
        val gearMod = (abs(speedKmh) % 22.0) / 22.0
        val baseFreq = 48.0 + abs(speedKmh) * 1.45 + gearMod * 26.0 + if (throttle) 18.0 else 0.0
        engineOsc1.frequency.setTargetAtTime(baseFreq, now, 0.08)
        engineOsc2.frequency.setTargetAtTime(baseFreq * 0.5, now, 0.08)
        engineFilter.frequency.setTargetAtTime(200.0 + abs(speedKmh) * 8.5, now, 0.1)
        val targetVol = if (throttle) 0.13 else 0.065
        engineGain.gain.setTargetAtTime(targetVol, now, 0.12)
    }

    fun setRainVolume(level: Double) {
        if (!started || rainGain == null) return
        rainGain.gain.setTargetAtTime(level.coerceIn(0.0, 0.25), ctx.currentTime, 0.5)
    }

    fun playHorn() {
        unlock()
        if (ctx == null) return
        val now = (ctx.currentTime as Number).toDouble()
        listOf(415.0, 520.0).forEach { freq ->
            val osc = ctx.createOscillator()
            val gain = ctx.createGain()
            osc.type = "sawtooth"
            osc.frequency.value = freq
            gain.gain.setValueAtTime(0.11, now)
            gain.gain.exponentialRampToValueAtTime(0.001, now + 0.38)
            osc.connect(gain)
            gain.connect(ctx.destination)
            osc.start(now)
            osc.stop(now + 0.4)
        }
    }

    fun playCoinChime() {
        if (!started || ctx == null) return
        val now = (ctx.currentTime as Number).toDouble()
        listOf(880.0, 1174.66).forEachIndexed { idx, freq ->
            val osc = ctx.createOscillator()
            val gain = ctx.createGain()
            osc.type = "sine"
            osc.frequency.value = freq
            val t = now + idx * 0.08
            gain.gain.setValueAtTime(0.12, t)
            gain.gain.exponentialRampToValueAtTime(0.001, t + 0.22)
            osc.connect(gain)
            gain.connect(ctx.destination)
            osc.start(t)
            osc.stop(t + 0.24)
        }
    }

    fun playThunder() {
        if (!started || ctx == null) return
        val now = (ctx.currentTime as Number).toDouble()
        val osc = ctx.createOscillator()
        val gain = ctx.createGain()
        osc.type = "sawtooth"
        osc.frequency.setValueAtTime(75.0, now)
        osc.frequency.exponentialRampToValueAtTime(24.0, now + 1.6)
        gain.gain.setValueAtTime(0.22, now)
        gain.gain.exponentialRampToValueAtTime(0.001, now + 1.8)
        osc.connect(gain)
        gain.connect(ctx.destination)
        osc.start(now)
        osc.stop(now + 1.85)
    }
}
