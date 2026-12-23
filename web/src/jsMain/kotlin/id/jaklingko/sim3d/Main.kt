package id.jaklingko.sim3d

import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent
import kotlin.math.*

data class PlayerSave(
    var money: Int = 50000,
    var engineLv: Int = 1,
    var brakeLv: Int = 1,
    var comfortLv: Int = 1,
    var liveryHex: Int = 0xf8fafc
)

data class OnboardPassenger(val targetStopId: Int, val fare: Int)

enum class QualityMode(val label: String, val maxDpr: Double, val shadows: Boolean) {
    RINGAN("Ringan", 1.0, false),
    SEIMBANG("Seimbang", 1.25, true),
    HD("HD", 1.6, true)
}

fun main() {
    window.onload = { JaklingkoGame().start() }
}

class JaklingkoGame {
    private val wrapper = document.getElementById("game-wrapper") as HTMLElement
    private val canvasContainer = document.getElementById("canvas-container") as HTMLElement
    private val wheelEl = document.getElementById("steering-wheel") as HTMLElement
    private val toastEl = document.getElementById("hud-toast") as HTMLElement
    private val minimapCanvas = document.getElementById("minimap-canvas") as HTMLCanvasElement
    private val minimapCtx = minimapCanvas.getContext("2d") as CanvasRenderingContext2D

    private val audio = AudioEngine()
    private val save = loadSave()
    private val onboard = mutableListOf<OnboardPassenger>()

    private lateinit var scene: Scene
    private lateinit var camera: PerspectiveCamera
    private lateinit var renderer: WebGLRenderer
    private lateinit var world: GameWorld

    private var speed = 0.0
    private var steerInput = 0.0
    private var gasPressed = false
    private var brakePressed = false
    private var camMode = 0
    private var quality = QualityMode.SEIMBANG
    private var nextStopIdx = 0
    private var isCssRotated = false
    private var lastFrameMs = 0.0
    private var toastTimeout = 0

    private var wheelPointerId: Int? = null
    private var wheelStartCoord = 0.0

    fun start() {
        applyAutoLandscape()
        window.addEventListener("resize", { applyAutoLandscape() })
        window.addEventListener("orientationchange", { applyAutoLandscape() })

        scene = Scene()
        val (w, h) = viewportSize()
        camera = PerspectiveCamera(62.0, w / h, 0.3, 420.0)
        renderer = WebGLRenderer(jsObj {
            this.antialias = true
            this.powerPreference = "high-performance"
        })
        renderer.setSize(w, h, false)
        canvasContainer.appendChild(renderer.domElement)

        world = GameWorld(scene, audio)
        world.build()
        world.angkotBodyMat.color.setHex(save.liveryHex)
        applyQuality(QualityMode.SEIMBANG)

        bindControls()
        bindGarage()
        refreshGarageUI()
        showToast("Ikuti rute Jakarta & angkut penumpang yang antre di halte!")

        lastFrameMs = window.performance.now()
        window.requestAnimationFrame(::loop)
    }

    private fun applyAutoLandscape() {
        val portrait = window.innerHeight > window.innerWidth
        isCssRotated = portrait
        if (portrait) {
            wrapper.classList.add("auto-landscape")
        } else {
            wrapper.classList.remove("auto-landscape")
        }
        if (this::renderer.isInitialized) {
            val (w, h) = viewportSize()
            camera.aspect = w / h
            camera.updateProjectionMatrix()
            renderer.setSize(w, h, false)
        }
    }

    private fun tryLockNativeLandscape() {
        try {
            val docEl = document.documentElement.asDynamic()
            if (document.asDynamic().fullscreenElement == null && docEl != null && docEl.requestFullscreen != null) {
                val p = docEl.requestFullscreen()
                if (p != null && p.catch != null) p.catch {}
            }
            val scr = window.asDynamic().screen
            if (scr != null && scr.orientation != null && scr.orientation.lock != null) {
                val p2 = scr.orientation.lock("landscape")
                if (p2 != null && p2.catch != null) p2.catch {}
            }
        } catch (_: Throwable) {
            // Fallback CSS auto-landscape tetap berjalan mulus
        }
    }

    private fun viewportSize(): Pair<Double, Double> {
        return if (isCssRotated) {
            Pair(window.innerHeight.toDouble(), window.innerWidth.toDouble())
        } else {
            Pair(window.innerWidth.toDouble(), window.innerHeight.toDouble())
        }
    }

    private fun applyQuality(mode: QualityMode) {
        quality = mode
        val dpr = min(window.devicePixelRatio, mode.maxDpr)
        renderer.setPixelRatio(dpr)
        renderer.shadowMap.enabled = mode.shadows
        (document.getElementById("btn-quality") as HTMLElement).textContent = "Grafis: ${mode.label}"
    }

    private fun bindControls() {
        val unlockOnce: (Event) -> Unit = {
            audio.unlock()
            tryLockNativeLandscape()
        }
        wrapper.addEventListener("pointerdown", unlockOnce, jsObj { this.once = true })

        wheelEl.addEventListener("pointerdown", { e ->
            val pe = e.asDynamic()
            audio.unlock()
            val pid = (pe.pointerId as Number).toInt()
            wheelPointerId = pid
            if (wheelEl.asDynamic().setPointerCapture != null) {
                wheelEl.asDynamic().setPointerCapture(pid)
            }
            wheelStartCoord = if (isCssRotated) (pe.clientY as Number).toDouble() else (pe.clientX as Number).toDouble()
        })
        wheelEl.addEventListener("pointermove", { e ->
            val pe = e.asDynamic()
            val pid = (pe.pointerId as Number).toInt()
            if (wheelPointerId == pid) {
                val current = if (isCssRotated) (pe.clientY as Number).toDouble() else (pe.clientX as Number).toDouble()
                val delta = current - wheelStartCoord
                steerInput = (delta / 56.0).coerceIn(-1.0, 1.0)
            }
        })
        val releaseWheel: (Event) -> Unit = { e ->
            val pe = e.asDynamic()
            val pid = (pe.pointerId as Number).toInt()
            if (wheelPointerId == pid) {
                wheelPointerId = null
                steerInput = 0.0
            }
        }
        wheelEl.addEventListener("pointerup", releaseWheel)
        wheelEl.addEventListener("pointercancel", releaseWheel)

        bindHoldButton("btn-gas", { gasPressed = true }, { gasPressed = false })
        bindHoldButton("btn-brake", { brakePressed = true }, { brakePressed = false })

        document.getElementById("btn-horn")?.addEventListener("pointerdown", { audio.playHorn() })
        document.getElementById("btn-door")?.addEventListener("pointerdown", { handleBoardingAndDropOff() })

        document.getElementById("btn-cam")?.addEventListener("click", {
            camMode = (camMode + 1) % 2
            showToast(if (camMode == 0) "Kamera: Belakang 3D" else "Kamera: Kokpit Supir")
        })

        document.getElementById("btn-quality")?.addEventListener("click", {
            val modes = QualityMode.entries
            applyQuality(modes[(quality.ordinal + 1) % modes.size])
        })

        window.addEventListener("keydown", { e ->
            val ke = e as KeyboardEvent
            audio.unlock()
            when (ke.key.lowercase()) {
                "w", "arrowup" -> gasPressed = true
                "s", "arrowdown" -> brakePressed = true
                "a", "arrowleft" -> steerInput = -1.0
                "d", "arrowright" -> steerInput = 1.0
                "h" -> audio.playHorn()
                "e", " " -> handleBoardingAndDropOff()
            }
        })
        window.addEventListener("keyup", { e ->
            val ke = e as KeyboardEvent
            when (ke.key.lowercase()) {
                "w", "arrowup" -> gasPressed = false
                "s", "arrowdown" -> brakePressed = false
                "a", "arrowleft", "d", "arrowright" -> steerInput = 0.0
            }
        })
    }

    private fun bindHoldButton(id: String, onDown: () -> Unit, onUp: () -> Unit) {
        val el = document.getElementById(id) ?: return
        el.addEventListener("pointerdown", {
            audio.unlock()
            el.classList.add("active")
            onDown()
        })
        val release: (Event) -> Unit = {
            el.classList.remove("active")
            onUp()
        }
        el.addEventListener("pointerup", release)
        el.addEventListener("pointercancel", release)
        el.addEventListener("pointerleave", release)
    }

    private fun bindGarage() {
        val modal = document.getElementById("garage-modal") as HTMLElement
        document.getElementById("btn-garage")?.addEventListener("click", {
            refreshGarageUI()
            modal.classList.add("open")
        })
        document.getElementById("garage-close")?.addEventListener("click", {
            modal.classList.remove("open")
        })

        document.getElementById("btn-upg-engine")?.addEventListener("click", {
            val cost = 35000 * save.engineLv
            if (save.engineLv < 5 && save.money >= cost) {
                save.money -= cost
                save.engineLv++
                persistSave()
                refreshGarageUI()
                audio.playCoinChime()
                showToast("Mesin di-upgrade ke Lv.${save.engineLv}!")
            } else {
                showToast("Saldo belum cukup atau level maksimal!", danger = true)
            }
        })

        document.getElementById("btn-upg-brake")?.addEventListener("click", {
            val cost = 30000 * save.brakeLv
            if (save.brakeLv < 5 && save.money >= cost) {
                save.money -= cost
                save.brakeLv++
                persistSave()
                refreshGarageUI()
                audio.playCoinChime()
                showToast("Rem & ban basah di-upgrade ke Lv.${save.brakeLv}!")
            } else {
                showToast("Saldo belum cukup atau level maksimal!", danger = true)
            }
        })

        document.getElementById("btn-upg-comfort")?.addEventListener("click", {
            val cost = 40000 * save.comfortLv
            if (save.comfortLv < 5 && save.money >= cost) {
                save.money -= cost
                save.comfortLv++
                persistSave()
                refreshGarageUI()
                audio.playCoinChime()
                showToast("AC & Kabin di-upgrade ke Lv.${save.comfortLv}!")
            } else {
                showToast("Saldo belum cukup atau level maksimal!", danger = true)
            }
        })

        val buttons = document.querySelectorAll(".livery-btn")
        for (i in 0 until buttons.length) {
            val btn = buttons.item(i) as HTMLElement
            btn.addEventListener("click", {
                val hexStr = btn.getAttribute("data-color") ?: "0xf8fafc"
                val hex = hexStr.removePrefix("0x").toInt(16)
                save.liveryHex = hex
                world.angkotBodyMat.color.setHex(hex)
                persistSave()
                showToast("Warna JakLingko diperbarui!")
            })
        }
    }

    private fun maxCapacity(): Int = 10 + save.comfortLv

    private fun handleBoardingAndDropOff() {
        val px = world.angkotGroup.position.x
        val pz = world.angkotGroup.position.z
        val speedKmh = abs(speed) * 3.6
        if (speedKmh > 6.0) {
            showToast("Berhenti dulu (< 6 km/j) untuk naik/turun penumpang!", danger = true)
            return
        }

        val nearest = world.stops.minByOrNull { hypot(it.x - px, it.z - pz) } ?: return
        val dist = hypot(nearest.x - px, nearest.z - pz)
        if (dist > 18.0) {
            showToast("Merapat ke zona biru Halte JakLingko terlebih dahulu!", danger = true)
            return
        }

        val arriving = onboard.filter { it.targetStopId == nearest.id }
        var earned = 0
        if (arriving.isNotEmpty()) {
            onboard.removeAll { it.targetStopId == nearest.id }
            earned = arriving.sumOf { it.fare }
            save.money += earned
            persistSave()
            audio.playCoinChime()
        }

        val freeSeats = maxCapacity() - onboard.size
        val boardCount = min(freeSeats, nearest.waitingCount)
        if (boardCount > 0) {
            nearest.waitingCount -= boardCount
            for (i in 0 until boardCount) {
                val dest = (nearest.id + 1 + (i % 3)) % world.stops.size
                val baseFare = 5000 + (save.comfortLv * 1200)
                onboard.add(OnboardPassenger(dest, baseFare))
            }
            audio.playCoinChime()
        }

        if (nearest.id == nextStopIdx) {
            nextStopIdx = (nextStopIdx + 1) % world.stops.size
        }

        val msg = buildString {
            if (arriving.isNotEmpty()) append("${arriving.size} turun (+Rp ${formatRp(earned)}). ")
            if (boardCount > 0) append("$boardCount penumpang naik di ${nearest.name}!")
            if (arriving.isEmpty() && boardCount == 0) append("Tidak ada penumpang naik/turun di halte ini.")
        }
        showToast(msg)
    }

    private fun loop(nowMs: Double) {
        val dt = ((nowMs - lastFrameMs) / 1000.0).coerceIn(0.001, 0.05)
        lastFrameMs = nowMs

        updateVehiclePhysics(dt)
        checkTrafficViolations()
        updateCamera()

        val px = world.angkotGroup.position.x
        val pz = world.angkotGroup.position.z
        world.updateEnvironment(dt, px, pz) { newWeather ->
            showToast("Cuaca berubah menjadi: ${newWeather.label}")
        }

        updateHUD(px, pz)
        drawMinimap(px, pz)
        renderer.render(scene, camera)
        window.requestAnimationFrame(::loop)
    }

    private fun updateVehiclePhysics(dt: Double) {
        val maxSpeed = 16.0 + save.engineLv * 2.8
        val accel = 7.5 + save.engineLv * 1.4
        val wetGrip = if (world.weather == WeatherType.HUJAN_DERAS) 0.72 else 1.0
        val brakePower = (14.0 + save.brakeLv * 2.2) * wetGrip

        when {
            gasPressed -> speed = min(maxSpeed, speed + accel * dt)
            brakePressed -> {
                if (speed > 0.2) speed = max(0.0, speed - brakePower * dt)
                else speed = max(-6.5, speed - 5.5 * dt)
            }
            else -> {
                val drag = 3.2 * dt
                speed = when {
                    speed > drag -> speed - drag
                    speed < -drag -> speed + drag
                    else -> 0.0
                }
            }
        }

        wheelEl.style.transform = "rotate(${steerInput * 115.0}deg)"
        if (abs(speed) > 0.15) {
            val turnRate = (1.85 + save.brakeLv * 0.12) * wetGrip
            val dirSign = if (speed >= 0) 1.0 else -1.0
            world.angkotGroup.rotation.y -= steerInput * turnRate * dt * dirSign
        }

        val heading = world.angkotGroup.rotation.y
        var nx = world.angkotGroup.position.x + sin(heading) * speed * dt
        var nz = world.angkotGroup.position.z + cos(heading) * speed * dt

        val bound = world.roadHalf + 18.0
        nx = nx.coerceIn(-bound, bound)
        nz = nz.coerceIn(-bound, bound)
        world.angkotGroup.position.set(nx, 0.0, nz)

        audio.updateEngine(speed * 3.6, gasPressed)
    }

    private fun checkTrafficViolations() {
        val px = world.angkotGroup.position.x
        val pz = world.angkotGroup.position.z
        if (abs(speed) * 3.6 < 12.0) return

        world.trafficLights.forEach { tl ->
            val dist = hypot(tl.x - px, tl.z - pz)
            if (dist < 10.0 && tl.state == LightState.RED && !tl.finedRecently) {
                tl.finedRecently = true
                save.money = max(0, save.money - 15000)
                persistSave()
                showToast("Menerobos Lampu Merah! Denda tilang -Rp 15.000", danger = true)
            }
        }
    }

    private fun updateCamera() {
        val px = world.angkotGroup.position.x
        val pz = world.angkotGroup.position.z
        val heading = world.angkotGroup.rotation.y

        if (camMode == 0) {
            val targetX = px - sin(heading) * 11.5
            val targetZ = pz - cos(heading) * 11.5
            camera.position.x += (targetX - camera.position.x) * 0.14
            camera.position.y += (5.2 - camera.position.y) * 0.14
            camera.position.z += (targetZ - camera.position.z) * 0.14
            camera.lookAt(px + sin(heading) * 6.0, 1.8, pz + cos(heading) * 6.0)
        } else {
            camera.position.set(px + sin(heading) * 1.35, 1.95, pz + cos(heading) * 1.35)
            camera.lookAt(px + sin(heading) * 28.0, 1.65, pz + cos(heading) * 28.0)
        }
    }

    private fun drawMinimap(px: Double, pz: Double) {
        val size = 96.0
        val scale = size / 520.0
        val half = size / 2.0

        minimapCtx.fillStyle = "#0b1324"
        minimapCtx.fillRect(0.0, 0.0, size, size)

        // Gambar jaringan jalan Jakarta
        minimapCtx.strokeStyle = "#475569"
        minimapCtx.lineWidth = 4.0
        val r = world.roadHalf * scale
        minimapCtx.strokeRect(half - r, half - r, r * 2.0, r * 2.0)
        minimapCtx.beginPath()
        minimapCtx.moveTo(half, half - r)
        minimapCtx.lineTo(half, half + r)
        minimapCtx.moveTo(half - r, half)
        minimapCtx.lineTo(half + r, half)
        minimapCtx.stroke()

        // Titik Halte JakLingko
        world.stops.forEachIndexed { idx, s ->
            minimapCtx.fillStyle = if (idx == nextStopIdx) "#facc15" else "#38bdf8"
            minimapCtx.beginPath()
            minimapCtx.arc(half + s.x * scale, half + s.z * scale, if (idx == nextStopIdx) 3.5 else 2.2, 0.0, PI * 2.0)
            minimapCtx.fill()
        }

        // Posisi Angkot Pemain
        minimapCtx.fillStyle = "#22c55e"
        minimapCtx.beginPath()
        minimapCtx.arc(half + px * scale, half + pz * scale, 3.8, 0.0, PI * 2.0)
        minimapCtx.fill()
    }

    private fun updateHUD(px: Double, pz: Double) {
        (document.getElementById("hud-money") as HTMLElement).textContent = "Rp ${formatRp(save.money)}"
        (document.getElementById("hud-passengers") as HTMLElement).textContent =
            "Penumpang: ${onboard.size} / ${maxCapacity()}"
        (document.getElementById("hud-speed") as HTMLElement).textContent =
            abs(speed * 3.6).roundToInt().toString()

        val hrs = world.gameTimeHours.toInt().toString().padStart(2, '0')
        val mins = ((world.gameTimeHours % 1.0) * 60).toInt().toString().padStart(2, '0')
        (document.getElementById("hud-time") as HTMLElement).textContent =
            "$hrs:$mins WIB | ${world.weather.label}"

        val targetStop = world.stops[nextStopIdx]
        val dist = hypot(targetStop.x - px, targetStop.z - pz).roundToInt()
        (document.getElementById("hud-route") as HTMLElement).textContent = targetStop.corridor
        (document.getElementById("hud-next-stop") as HTMLElement).textContent =
            "Tujuan: ${targetStop.name} (${dist}m | Antre: ${targetStop.waitingCount})"
    }

    private fun refreshGarageUI() {
        (document.getElementById("garage-money") as HTMLElement).textContent = "Rp ${formatRp(save.money)}"
        (document.getElementById("lbl-engine") as HTMLElement).textContent =
            "Lv.${save.engineLv}/5 - Top Speed & Akselerasi"
        (document.getElementById("btn-upg-engine") as HTMLElement).textContent =
            if (save.engineLv < 5) "Upgrade (Rp ${formatRp(35000 * save.engineLv)})" else "MAKSIMAL"

        (document.getElementById("lbl-brake") as HTMLElement).textContent =
            "Lv.${save.brakeLv}/5 - Cengkeraman Saat Hujan"
        (document.getElementById("btn-upg-brake") as HTMLElement).textContent =
            if (save.brakeLv < 5) "Upgrade (Rp ${formatRp(30000 * save.brakeLv)})" else "MAKSIMAL"

        (document.getElementById("lbl-comfort") as HTMLElement).textContent =
            "Lv.${save.comfortLv}/5 - Kapasitas ${maxCapacity()} & Bonus Tarif"
        (document.getElementById("btn-upg-comfort") as HTMLElement).textContent =
            if (save.comfortLv < 5) "Upgrade (Rp ${formatRp(40000 * save.comfortLv)})" else "MAKSIMAL"
    }

    private fun showToast(msg: String, danger: Boolean = false) {
        toastEl.textContent = msg
        toastEl.classList.toggle("danger", danger)
        toastEl.classList.add("show")
        window.clearTimeout(toastTimeout)
        toastTimeout = window.setTimeout({ toastEl.classList.remove("show") }, 2800)
    }

    private fun formatRp(amount: Int): String =
        amount.toString().reversed().chunked(3).joinToString(".").reversed()

    private fun loadSave(): PlayerSave {
        val raw = localStorage.getItem("jaklingko3d_save") ?: return PlayerSave()
        return try {
            val d = JSON.parse<dynamic>(raw)
            PlayerSave(
                money = (d.money as? Number)?.toInt() ?: 50000,
                engineLv = (d.engineLv as? Number)?.toInt() ?: 1,
                brakeLv = (d.brakeLv as? Number)?.toInt() ?: 1,
                comfortLv = (d.comfortLv as? Number)?.toInt() ?: 1,
                liveryHex = (d.liveryHex as? Number)?.toInt() ?: 0xf8fafc
            )
        } catch (_: Throwable) {
            PlayerSave()
        }
    }

    private fun persistSave() {
        localStorage.setItem(
            "jaklingko3d_save",
            JSON.stringify(jsObj {
                this.money = save.money
                this.engineLv = save.engineLv
                this.brakeLv = save.brakeLv
                this.comfortLv = save.comfortLv
                this.liveryHex = save.liveryHex
            })
        )
    }
}
