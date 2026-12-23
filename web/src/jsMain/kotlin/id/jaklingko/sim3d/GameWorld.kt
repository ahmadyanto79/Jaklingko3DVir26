package id.jaklingko.sim3d

import kotlinx.browser.document
import org.khronos.webgl.Float32Array
import org.khronos.webgl.get
import org.khronos.webgl.set
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import kotlin.math.*
import kotlin.random.Random

enum class WeatherType(val label: String) {
    CERAH("Cerah"),
    MENDUNG("Mendung"),
    HUJAN_RINGAN("Hujan Ringan"),
    HUJAN_DERAS("Hujan Deras")
}

enum class LightState { GREEN, YELLOW, RED }

data class JakartaStop(
    val id: Int,
    val name: String,
    val corridor: String,
    val x: Double,
    val z: Double,
    val waitingMeshes: MutableList<Group> = mutableListOf(),
    var waitingCount: Int = 6
)

data class TrafficLightNode(
    val x: Double,
    val z: Double,
    val redMesh: Mesh,
    val yellowMesh: Mesh,
    val greenMesh: Mesh,
    var state: LightState = LightState.GREEN,
    var timer: Double = 0.0,
    var finedRecently: Boolean = false
)

class GameWorld(val scene: Scene, private val audio: AudioEngine) {
    val stops = mutableListOf<JakartaStop>()
    val trafficLights = mutableListOf<TrafficLightNode>()
    val aiCars = mutableListOf<Group>()
    private val nightLights = mutableListOf<MeshStandardMaterial>()
    private val buildingWindowMats = mutableListOf<MeshStandardMaterial>()

    lateinit var sunLight: DirectionalLight
    lateinit var hemiLight: HemisphereLight
    lateinit var angkotGroup: Group
    lateinit var angkotBodyMat: MeshStandardMaterial
    lateinit var angkotHeadlights: SpotLight
    lateinit var rainSystem: Points
    private lateinit var rainPositions: Float32Array
    private val rainCount = 900

    var gameTimeHours = 7.5
    var weather = WeatherType.CERAH
    private var weatherTimer = 42.0
    private var lightningTimer = 6.0
    private var lightningFlash = 0.0

    val roadHalf = 220.0

    fun build() {
        scene.background = Color(0x87ceeb)
        scene.fog = FogExp2(0x87ceeb, 0.0022)

        hemiLight = HemisphereLight(0xdbeafe, 0x334155, 0.75)
        scene.add(hemiLight)

        sunLight = DirectionalLight(0xfffbeb, 1.3)
        sunLight.position.set(120.0, 180.0, 90.0)
        sunLight.castShadow = true
        sunLight.shadow.mapSize.width = 1024
        sunLight.shadow.mapSize.height = 1024
        sunLight.shadow.camera.near = 20
        sunLight.shadow.camera.far = 550
        val d = 160
        sunLight.shadow.camera.left = -d
        sunLight.shadow.camera.right = d
        sunLight.shadow.camera.top = d
        sunLight.shadow.camera.bottom = -d
        scene.add(sunLight)

        buildGroundAndAsphalt()
        buildJakartaBuildingsAndHousing()
        buildStopsWithQueues()
        buildTrafficLights()
        buildAngkot()
        buildAiTraffic()
        buildRainParticles()
    }

    private fun createAsphaltTexture(): CanvasTexture {
        val canvas = document.createElement("canvas") as HTMLCanvasElement
        canvas.width = 256
        canvas.height = 256
        val ctx = canvas.getContext("2d") as CanvasRenderingContext2D
        ctx.fillStyle = "#262b33"
        ctx.fillRect(0.0, 0.0, 256.0, 256.0)
        for (i in 0 until 1200) {
            val shade = Random.nextInt(30, 58)
            ctx.fillStyle = "rgb($shade,$shade,${shade + 5})"
            ctx.fillRect(Random.nextDouble() * 256.0, Random.nextDouble() * 256.0, 2.0, 2.0)
        }
        ctx.fillStyle = "#facc15"
        ctx.fillRect(8.0, 0.0, 6.0, 256.0)
        ctx.fillRect(242.0, 0.0, 6.0, 256.0)
        ctx.fillStyle = "#f8fafc"
        ctx.fillRect(124.0, 20.0, 8.0, 95.0)
        ctx.fillRect(124.0, 150.0, 8.0, 95.0)

        val tex = CanvasTexture(canvas)
        tex.wrapS = RepeatWrapping
        tex.wrapT = RepeatWrapping
        tex.repeat.set(1, 24)
        return tex
    }

    private fun buildGroundAndAsphalt() {
        val ground = Mesh(
            PlaneGeometry(900.0, 900.0),
            MeshStandardMaterial(jsObj { this.color = 0x2f5233; this.roughness = 0.95 })
        )
        ground.rotation.x = -PI / 2.0
        ground.position.y = -0.05
        ground.receiveShadow = true
        scene.add(ground)

        val asphaltTex = createAsphaltTexture()
        val roadMat = MeshStandardMaterial(jsObj {
            this.map = asphaltTex
            this.roughness = 0.78
            this.metalness = 0.08
        })

        val segments = listOf(
            Triple(0.0, -roadHalf, Pair(roadHalf * 2 + 22.0, 22.0)),
            Triple(0.0, roadHalf, Pair(roadHalf * 2 + 22.0, 22.0)),
            Triple(-roadHalf, 0.0, Pair(22.0, roadHalf * 2 + 22.0)),
            Triple(roadHalf, 0.0, Pair(22.0, roadHalf * 2 + 22.0)),
            Triple(0.0, 0.0, Pair(20.0, roadHalf * 2)),
            Triple(0.0, 0.0, Pair(roadHalf * 2, 20.0))
        )
        segments.forEach { (cx, cz, size) ->
            val mesh = Mesh(BoxGeometry(size.first, 0.14, size.second), roadMat)
            mesh.position.set(cx, 0.02, cz)
            mesh.receiveShadow = true
            scene.add(mesh)
        }
    }

    private fun buildJakartaBuildingsAndHousing() {
        // Landmark Monas di pusat kota
        val monasGroup = Group()
        val base = Mesh(BoxGeometry(16.0, 5.0, 16.0), MeshStandardMaterial(jsObj { this.color = 0xe2e8f0 }))
        base.position.y = 2.5
        val tower = Mesh(CylinderGeometry(1.8, 3.6, 46.0, 8), MeshStandardMaterial(jsObj { this.color = 0xf8fafc }))
        tower.position.y = 27.0
        val flame = Mesh(
            SphereGeometry(2.4, 10, 8),
            MeshStandardMaterial(jsObj { this.color = 0xfacc15; this.emissive = 0xca8a04; this.emissiveIntensity = 0.6 })
        )
        flame.position.y = 51.5
        monasGroup.add(base, tower, flame)
        monasGroup.position.set(34.0, 0.0, -34.0)
        scene.add(monasGroup)

        val winMat = MeshStandardMaterial(jsObj {
            this.color = 0x93c5fd
            this.emissive = 0xfef08a
            this.emissiveIntensity = 0.1
        })
        buildingWindowMats.add(winMat)

        val towerColors = listOf(0x334155, 0x475569, 0x1e293b, 0x64748b, 0x3b4d63)
        val houseColors = listOf(0xfef3c7, 0xfde68a, 0xe0f2fe, 0xfecdd3, 0xdcfce7)
        val roofMat = MeshStandardMaterial(jsObj { this.color = 0x9a3412; this.roughness = 0.85 })
        val trunkMat = MeshStandardMaterial(jsObj { this.color = 0x5c3a21 })
        val leafMat = MeshStandardMaterial(jsObj { this.color = 0x166534 })

        val blocks = listOf(-160, -100, -55, 55, 100, 160)
        for (bx in blocks) {
            for (bz in blocks) {
                if (abs(bx) < 35 && abs(bz) < 35) continue
                val distCenter = hypot(bx.toDouble(), bz.toDouble())

                if (distCenter < 145.0) {
                    val h = Random.nextDouble(22.0, 58.0)
                    val w = Random.nextDouble(14.0, 22.0)
                    val d = Random.nextDouble(14.0, 22.0)
                    val bMat = MeshStandardMaterial(jsObj {
                        this.color = towerColors.random()
                        this.roughness = 0.45
                    })
                    val bMesh = Mesh(BoxGeometry(w, h, d), bMat)
                    bMesh.position.set(bx.toDouble(), h / 2.0, bz.toDouble())
                    bMesh.castShadow = true
                    bMesh.receiveShadow = true
                    scene.add(bMesh)

                    val strip = Mesh(BoxGeometry(w + 0.3, h * 0.72, d + 0.3), winMat)
                    strip.position.set(bx.toDouble(), h * 0.52, bz.toDouble())
                    scene.add(strip)
                } else {
                    for (sub in listOf(-10.0, 10.0)) {
                        val hx = bx + sub
                        val hz = bz + (if (sub > 0) -6.0 else 6.0)
                        val wall = Mesh(
                            BoxGeometry(9.5, 5.2, 8.0),
                            MeshStandardMaterial(jsObj { this.color = houseColors.random(); this.roughness = 0.85 })
                        )
                        wall.position.set(hx, 2.6, hz)
                        wall.castShadow = true
                        scene.add(wall)

                        val roof = Mesh(CylinderGeometry(0.4, 7.2, 3.2, 4), roofMat)
                        roof.position.set(hx, 6.8, hz)
                        roof.rotation.y = PI / 4.0
                        scene.add(roof)
                    }
                    val trunk = Mesh(CylinderGeometry(0.35, 0.5, 3.8, 6), trunkMat)
                    trunk.position.set(bx.toDouble(), 1.9, bz.toDouble())
                    val crown = Mesh(SphereGeometry(2.4, 7, 6), leafMat)
                    crown.position.set(bx.toDouble(), 4.6, bz.toDouble())
                    scene.add(trunk, crown)
                }
            }
        }

        val poleMat = MeshStandardMaterial(jsObj { this.color = 0x475569 })
        val bulbMat = MeshStandardMaterial(jsObj {
            this.color = 0xfef08a
            this.emissive = 0xfef08a
            this.emissiveIntensity = 0.2
        })
        for (coord in -200..200 step 65) {
            listOf(
                Pair(coord.toDouble(), -roadHalf + 13.0),
                Pair(coord.toDouble(), roadHalf - 13.0)
            ).forEach { (lx, lz) ->
                val pole = Mesh(CylinderGeometry(0.18, 0.24, 9.0, 6), poleMat)
                pole.position.set(lx, 4.5, lz)
                val bulb = Mesh(BoxGeometry(0.9, 0.35, 0.9), bulbMat)
                bulb.position.set(lx, 9.0, lz)
                scene.add(pole, bulb)
            }
        }
        nightLights.add(bulbMat)
    }

    private fun buildStopsWithQueues() {
        val routeDefs = listOf(
            Triple("Halte Kota Tua (Jakbar)", "JAK-10 Tanah Abang - Kota", Pair(-120.0, -roadHalf)),
            Triple("Halte Tanjung Priok (Jakut)", "JAK-01 Priok - Plumpang", Pair(120.0, -roadHalf)),
            Triple("Halte Kemayoran (Jakut)", "JAK-60 Kelapa Gading - Kemayoran", Pair(roadHalf, -95.0)),
            Triple("Halte Cililitan / PGC (Jaktim)", "JAK-75 Cililitan - Kampung Pulo", Pair(roadHalf, 110.0)),
            Triple("Halte Manggarai (Jaksel)", "JAK-48 St. Tebet - Manggarai", Pair(95.0, roadHalf)),
            Triple("Halte Blok M (Jaksel)", "JAK-31 Blok M - Pondok Labu", Pair(-110.0, roadHalf)),
            Triple("Halte Sudirman / HI (Jakpus)", "JAK-10B Bundaran HI - Gondangdia", Pair(-roadHalf, 95.0)),
            Triple("Halte Tanah Abang (Jakpus)", "JAK-08 Roxy - Tanah Abang", Pair(-roadHalf, -95.0))
        )

        val shirtColors = listOf(0x0ea5e9, 0xef4444, 0x22c55e, 0xf59e0b, 0xa855f7, 0xf8fafc, 0xec4899)
        val skinMat = MeshStandardMaterial(jsObj { this.color = 0xd69e72 })
        val pantsMat = MeshStandardMaterial(jsObj { this.color = 0x1e293b })
        val shelterMat = MeshStandardMaterial(jsObj { this.color = 0x0284c7 })
        val signMat = MeshStandardMaterial(jsObj {
            this.color = 0xf97316
            this.emissive = 0xf97316
            this.emissiveIntensity = 0.25
        })
        val poleWhiteMat = MeshStandardMaterial(jsObj { this.color = 0xe2e8f0 })

        routeDefs.forEachIndexed { idx, (name, corridor, pos) ->
            val offsetX = if (abs(pos.first) == roadHalf) (if (pos.first > 0) 13.5 else -13.5) else 0.0
            val offsetZ = if (abs(pos.second) == roadHalf) (if (pos.second > 0) 13.5 else -13.5) else 0.0
            val hx = pos.first + offsetX
            val hz = pos.second + offsetZ

            val canopy = Mesh(BoxGeometry(8.0, 0.35, 3.5), shelterMat)
            canopy.position.set(hx, 3.6, hz)
            val signPole = Mesh(CylinderGeometry(0.15, 0.15, 4.2, 6), poleWhiteMat)
            signPole.position.set(hx + 3.2, 2.1, hz)
            val signBoard = Mesh(BoxGeometry(1.4, 1.0, 0.25), signMat)
            signBoard.position.set(hx + 3.2, 3.7, hz)

            val zone = Mesh(
                PlaneGeometry(12.0, 7.0),
                MeshBasicMaterial(jsObj {
                    this.color = 0x38bdf8
                    this.transparent = true
                    this.opacity = 0.34
                    this.side = DoubleSide
                })
            )
            zone.rotation.x = -PI / 2.0
            zone.position.set(pos.first, 0.12, pos.second)
            scene.add(canopy, signPole, signBoard, zone)

            val stop = JakartaStop(idx, name, corridor, pos.first, pos.second, waitingCount = Random.nextInt(5, 10))
            for (p in 0 until 9) {
                val person = Group()
                val torso = Mesh(BoxGeometry(0.55, 0.85, 0.35), MeshStandardMaterial(jsObj { this.color = shirtColors.random() }))
                torso.position.y = 1.25
                val head = Mesh(SphereGeometry(0.24, 7, 6), skinMat)
                head.position.y = 1.9
                val legs = Mesh(BoxGeometry(0.45, 0.8, 0.3), pantsMat)
                legs.position.y = 0.42
                person.add(torso, head, legs)

                val spread = (p - 4) * 0.95
                val px = hx + if (abs(pos.second) == roadHalf) spread else (if (pos.first > 0) -1.2 else 1.2)
                val pz = hz + if (abs(pos.first) == roadHalf) spread else (if (pos.second > 0) -1.2 else 1.2)
                person.position.set(px, 0.0, pz)
                person.visible = p < stop.waitingCount
                scene.add(person)
                stop.waitingMeshes.add(person)
            }
            stops.add(stop)
        }
    }

    private fun buildTrafficLights() {
        val corners = listOf(
            Pair(0.0, -roadHalf),
            Pair(0.0, roadHalf),
            Pair(-roadHalf, 0.0),
            Pair(roadHalf, 0.0),
            Pair(0.0, 0.0)
        )
        val poleMat = MeshStandardMaterial(jsObj { this.color = 0x1e293b })
        corners.forEachIndexed { idx, (tx, tz) ->
            val group = Group()
            val pole = Mesh(CylinderGeometry(0.22, 0.26, 7.5, 6), poleMat)
            pole.position.y = 3.75
            val box = Mesh(BoxGeometry(1.1, 3.0, 0.9), poleMat)
            box.position.y = 6.2

            val redMat = MeshStandardMaterial(jsObj { this.color = 0xef4444; this.emissive = 0xef4444; this.emissiveIntensity = 0.05 })
            val yelMat = MeshStandardMaterial(jsObj { this.color = 0xfacc15; this.emissive = 0xfacc15; this.emissiveIntensity = 0.05 })
            val grnMat = MeshStandardMaterial(jsObj { this.color = 0x22c55e; this.emissive = 0x22c55e; this.emissiveIntensity = 1.2 })

            val redM = Mesh(SphereGeometry(0.32, 8, 6), redMat).apply { position.set(0.0, 7.1, 0.45) }
            val yelM = Mesh(SphereGeometry(0.32, 8, 6), yelMat).apply { position.set(0.0, 6.2, 0.45) }
            val grnM = Mesh(SphereGeometry(0.32, 8, 6), grnMat).apply { position.set(0.0, 5.3, 0.45) }

            group.add(pole, box, redM, yelM, grnM)
            group.position.set(tx + 12.0, 0.0, tz + 12.0)
            scene.add(group)

            trafficLights.add(
                TrafficLightNode(
                    x = tx,
                    z = tz,
                    redMesh = redM,
                    yellowMesh = yelM,
                    greenMesh = grnM,
                    state = if (idx % 2 == 0) LightState.GREEN else LightState.RED,
                    timer = (idx * 3.5) % 10.0
                )
            )
        }
    }

    private fun buildAngkot() {
        angkotGroup = Group()

        angkotBodyMat = MeshStandardMaterial(jsObj {
            this.color = 0xf8fafc
            this.roughness = 0.35
            this.metalness = 0.2
        })
        val body = Mesh(BoxGeometry(2.25, 1.85, 4.9), angkotBodyMat)
        body.position.y = 1.35
        body.castShadow = true

        val stripeBlue = Mesh(BoxGeometry(2.3, 0.38, 4.94), MeshStandardMaterial(jsObj { this.color = 0x0284c7 }))
        stripeBlue.position.y = 1.05

        val stripeOrange = Mesh(BoxGeometry(2.32, 0.14, 4.96), MeshStandardMaterial(jsObj { this.color = 0xf97316 }))
        stripeOrange.position.y = 0.78

        val glassMat = MeshStandardMaterial(jsObj { this.color = 0x0f172a; this.roughness = 0.15; this.metalness = 0.6 })
        val windshield = Mesh(BoxGeometry(2.05, 0.75, 0.12), glassMat)
        windshield.position.set(0.0, 1.72, 2.43)
        val sideGlass = Mesh(BoxGeometry(2.28, 0.65, 3.2), glassMat)
        sideGlass.position.set(0.0, 1.72, -0.1)

        val routeBoard = Mesh(
            BoxGeometry(1.3, 0.28, 0.25),
            MeshStandardMaterial(jsObj { this.color = 0x0ea5e9; this.emissive = 0x38bdf8; this.emissiveIntensity = 0.7 })
        )
        routeBoard.position.set(0.0, 2.38, 1.9)

        val headMat = MeshStandardMaterial(jsObj { this.color = 0xfef9c3; this.emissive = 0xfef08a; this.emissiveIntensity = 1.0 })
        val hlLeft = Mesh(BoxGeometry(0.4, 0.25, 0.1), headMat).apply { position.set(-0.75, 0.95, 2.46) }
        val hlRight = Mesh(BoxGeometry(0.4, 0.25, 0.1), headMat).apply { position.set(0.75, 0.95, 2.46) }

        val tailMat = MeshStandardMaterial(jsObj { this.color = 0xef4444; this.emissive = 0xdc2626; this.emissiveIntensity = 0.8 })
        val tlLeft = Mesh(BoxGeometry(0.42, 0.26, 0.1), tailMat).apply { position.set(-0.75, 0.95, -2.46) }
        val tlRight = Mesh(BoxGeometry(0.42, 0.26, 0.1), tailMat).apply { position.set(0.75, 0.95, -2.46) }

        angkotHeadlights = SpotLight(0xfffbeb, 0.0, 48.0, 0.55, 0.4)
        angkotHeadlights.position.set(0.0, 1.3, 2.4)
        val lightTarget = Group()
        lightTarget.position.set(0.0, 0.2, 20.0)
        angkotGroup.add(lightTarget)
        angkotHeadlights.target = lightTarget

        val wheelMat = MeshStandardMaterial(jsObj { this.color = 0x111827; this.roughness = 0.9 })
        val wheelCoords = listOf(Pair(-1.12, 1.55), Pair(1.12, 1.55), Pair(-1.12, -1.55), Pair(1.12, -1.55))
        wheelCoords.forEach { (wx, wz) ->
            val wheel = Mesh(CylinderGeometry(0.44, 0.44, 0.34, 12), wheelMat)
            wheel.rotation.z = PI / 2.0
            wheel.position.set(wx, 0.44, wz)
            angkotGroup.add(wheel)
        }

        angkotGroup.add(
            body, stripeBlue, stripeOrange, windshield, sideGlass,
            routeBoard, hlLeft, hlRight, tlLeft, tlRight, angkotHeadlights
        )
        angkotGroup.position.set(-160.0, 0.0, -roadHalf + 4.5)
        angkotGroup.rotation.y = PI / 2.0
        scene.add(angkotGroup)
    }

    private fun buildAiTraffic() {
        val carColors = listOf(0xdc2626, 0x2563eb, 0x16a34a, 0xeab308, 0x94a3b8, 0x111827)
        val cabinMat = MeshStandardMaterial(jsObj { this.color = 0x1e293b })
        for (i in 0 until 8) {
            val car = Group()
            val body = Mesh(BoxGeometry(2.0, 1.3, 4.2), MeshStandardMaterial(jsObj { this.color = carColors[i % carColors.size] }))
            body.position.y = 0.85
            val cabin = Mesh(BoxGeometry(1.8, 0.75, 2.1), cabinMat)
            cabin.position.set(0.0, 1.75, -0.2)
            car.add(body, cabin)
            car.userData = jsObj {
                this.progress = i * 0.125
                this.speed = 0.011 + Random.nextDouble() * 0.006
            }
            scene.add(car)
            aiCars.add(car)
        }
    }

    private fun buildRainParticles() {
        val positions = Float32Array(rainCount * 3)
        for (i in 0 until rainCount) {
            positions[i * 3] = ((Random.nextDouble() - 0.5) * 90.0).toFloat()
            positions[i * 3 + 1] = (Random.nextDouble() * 35.0).toFloat()
            positions[i * 3 + 2] = ((Random.nextDouble() - 0.5) * 90.0).toFloat()
        }
        val geo = BufferGeometry()
        geo.setAttribute("position", BufferAttribute(positions, 3))
        val mat = PointsMaterial(jsObj {
            this.color = 0xcbd5e1
            this.size = 0.38
            this.transparent = true
            this.opacity = 0.75
        })
        rainSystem = Points(geo, mat)
        rainSystem.visible = false
        rainPositions = positions
        scene.add(rainSystem)
    }

    fun updateEnvironment(dt: Double, playerX: Double, playerZ: Double, onWeatherChange: (WeatherType) -> Unit) {
        gameTimeHours = (gameTimeHours + dt * 0.1) % 24.0
        val sunAngle = ((gameTimeHours - 6.0) / 24.0) * PI * 2.0
        val sunElevation = sin(sunAngle)
        val dayFactor = ((sunElevation + 0.15) / 1.15).coerceIn(0.0, 1.0)

        sunLight.position.set(cos(sunAngle) * 200.0, max(15.0, sunElevation * 220.0), 80.0)

        weatherTimer -= dt
        if (weatherTimer <= 0.0) {
            val allWeather = WeatherType.entries
            weather = allWeather[(weather.ordinal + 1) % allWeather.size]
            weatherTimer = if (weather == WeatherType.HUJAN_DERAS) 38.0 else 45.0
            onWeatherChange(weather)
        }

        val rainDim = when (weather) {
            WeatherType.CERAH -> 1.0
            WeatherType.MENDUNG -> 0.68
            WeatherType.HUJAN_RINGAN -> 0.52
            WeatherType.HUJAN_DERAS -> 0.34
        }

        if (weather == WeatherType.HUJAN_DERAS) {
            lightningTimer -= dt
            if (lightningTimer <= 0.0) {
                lightningFlash = 1.0
                lightningTimer = Random.nextDouble(6.0, 14.0)
                audio.playThunder()
            }
        }
        if (lightningFlash > 0.0) lightningFlash = max(0.0, lightningFlash - dt * 3.2)

        val effectiveDay = (dayFactor * rainDim + lightningFlash * 0.65).coerceIn(0.05, 1.0)
        sunLight.intensity = 0.2 + effectiveDay * 1.25
        hemiLight.intensity = 0.25 + effectiveDay * 0.65

        val skyR = (0.04 + effectiveDay * 0.44).coerceIn(0.0, 1.0)
        val skyG = (0.07 + effectiveDay * 0.62).coerceIn(0.0, 1.0)
        val skyB = (0.14 + effectiveDay * 0.78).coerceIn(0.0, 1.0)
        scene.background?.setRGB(skyR, skyG, skyB)
        scene.fog?.color?.setRGB(skyR, skyG, skyB)
        scene.fog?.density = when (weather) {
            WeatherType.HUJAN_DERAS -> 0.0085
            WeatherType.HUJAN_RINGAN -> 0.0052
            WeatherType.MENDUNG -> 0.0036
            WeatherType.CERAH -> 0.0020
        }

        val isNightOrStorm = dayFactor < 0.32 || weather == WeatherType.HUJAN_DERAS
        angkotHeadlights.intensity = if (isNightOrStorm) 3.2 else 0.0
        nightLights.forEach { it.emissiveIntensity = if (isNightOrStorm) 1.4 else 0.1 }
        buildingWindowMats.forEach { it.emissiveIntensity = if (dayFactor < 0.35) 0.95 else 0.08 }

        val isRaining = weather == WeatherType.HUJAN_RINGAN || weather == WeatherType.HUJAN_DERAS
        rainSystem.visible = isRaining
        audio.setRainVolume(
            when (weather) {
                WeatherType.HUJAN_DERAS -> 0.22
                WeatherType.HUJAN_RINGAN -> 0.10
                else -> 0.0
            }
        )
        if (isRaining) {
            rainSystem.position.set(playerX, 0.0, playerZ)
            val fallSpeed = if (weather == WeatherType.HUJAN_DERAS) 42.0 else 22.0
            for (i in 0 until rainCount) {
                var y = rainPositions[i * 3 + 1].toDouble() - fallSpeed * dt
                if (y < 0.0) y = 34.0
                rainPositions[i * 3 + 1] = y.toFloat()
            }
            rainSystem.geometry.attributes.position.needsUpdate = true
        }

        trafficLights.forEach { tl ->
            tl.timer += dt
            val duration = when (tl.state) {
                LightState.GREEN -> 10.0
                LightState.YELLOW -> 2.5
                LightState.RED -> 9.0
            }
            if (tl.timer >= duration) {
                tl.timer = 0.0
                tl.finedRecently = false
                tl.state = when (tl.state) {
                    LightState.GREEN -> LightState.YELLOW
                    LightState.YELLOW -> LightState.RED
                    LightState.RED -> LightState.GREEN
                }
            }
            tl.redMesh.material.emissiveIntensity = if (tl.state == LightState.RED) 1.8 else 0.05
            tl.yellowMesh.material.emissiveIntensity = if (tl.state == LightState.YELLOW) 1.8 else 0.05
            tl.greenMesh.material.emissiveIntensity = if (tl.state == LightState.GREEN) 1.8 else 0.05
        }

        val wave = sin(gameTimeHours * 60.0) * 0.06
        stops.forEach { stop ->
            stop.waitingMeshes.forEachIndexed { idx, mesh ->
                mesh.visible = idx < stop.waitingCount
                if (mesh.visible) {
                    mesh.position.y = abs(sin((gameTimeHours * 55.0) + idx)) * 0.12 + wave * 0.2
                }
            }
            if (stop.waitingCount < 8 && Random.nextDouble() < dt * 0.14) {
                stop.waitingCount++
            }
        }

        updateAiTraffic(dt)
    }

    private fun updateAiTraffic(dt: Double) {
        val edge = roadHalf - 5.2
        aiCars.forEach { car ->
            val p = ((car.userData.progress as Double) + (car.userData.speed as Double) * dt) % 1.0
            car.userData.progress = p
            val seg = p * 4.0
            when {
                seg < 1.0 -> {
                    car.position.set(-edge + seg * edge * 2.0, 0.0, -edge)
                    car.rotation.y = PI / 2.0
                }
                seg < 2.0 -> {
                    car.position.set(edge, 0.0, -edge + (seg - 1.0) * edge * 2.0)
                    car.rotation.y = 0.0
                }
                seg < 3.0 -> {
                    car.position.set(edge - (seg - 2.0) * edge * 2.0, 0.0, edge)
                    car.rotation.y = -PI / 2.0
                }
                else -> {
                    car.position.set(-edge, 0.0, edge - (seg - 3.0) * edge * 2.0)
                    car.rotation.y = PI
                }
            }
        }
    }
}
