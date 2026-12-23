@file:JsModule("three")
@file:JsNonModule

package id.jaklingko.sim3d

import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement

external val DoubleSide: Int
external val RepeatWrapping: Int

external class Color(hex: Int = definedExternally) {
    fun setHex(hex: Int): Color
    fun setRGB(r: Double, g: Double, b: Double): Color
}

external class Vector3(
    x: Double = definedExternally,
    y: Double = definedExternally,
    z: Double = definedExternally
) {
    var x: Double
    var y: Double
    var z: Double
    fun set(x: Double, y: Double, z: Double): Vector3
}

external class Euler {
    var x: Double
    var y: Double
    var z: Double
}

external open class Object3D {
    val position: Vector3
    val rotation: Euler
    var visible: Boolean
    var castShadow: Boolean
    var receiveShadow: Boolean
    var userData: dynamic
    fun add(vararg objects: Object3D): Object3D
    fun lookAt(x: Double, y: Double, z: Double)
}

external class Group : Object3D()

external class Scene : Object3D() {
    var background: Color?
    var fog: FogExp2?
}

external class FogExp2(color: Int, density: Double = definedExternally) {
    val color: Color
    var density: Double
}

external class PerspectiveCamera(
    fov: Double = definedExternally,
    aspect: Double = definedExternally,
    near: Double = definedExternally,
    far: Double = definedExternally
) : Object3D() {
    var aspect: Double
    fun updateProjectionMatrix()
}

external class WebGLRenderer(parameters: dynamic = definedExternally) {
    val domElement: HTMLElement
    val shadowMap: dynamic
    fun setSize(width: Double, height: Double, updateStyle: Boolean = definedExternally)
    fun setPixelRatio(value: Double)
    fun render(scene: Scene, camera: PerspectiveCamera)
}

external open class BufferGeometry {
    val attributes: dynamic
    fun setAttribute(name: String, attribute: BufferAttribute): BufferGeometry
}

external class BufferAttribute(array: dynamic, itemSize: Int) {
    var needsUpdate: Boolean
}

external class BoxGeometry(width: Double, height: Double, depth: Double) : BufferGeometry()
external class CylinderGeometry(
    radiusTop: Double,
    radiusBottom: Double,
    height: Double,
    radialSegments: Int = definedExternally
) : BufferGeometry()

external class SphereGeometry(
    radius: Double,
    widthSegments: Int = definedExternally,
    heightSegments: Int = definedExternally
) : BufferGeometry()

external class PlaneGeometry(width: Double, height: Double) : BufferGeometry()

external open class Material

external class MeshStandardMaterial(parameters: dynamic = definedExternally) : Material() {
    val color: Color
    var emissiveIntensity: Double
}

external class MeshBasicMaterial(parameters: dynamic = definedExternally) : Material()
external class PointsMaterial(parameters: dynamic = definedExternally) : Material()

external class Mesh(geometry: BufferGeometry, material: Material) : Object3D() {
    val material: dynamic
}

external class Points(geometry: BufferGeometry, material: Material) : Object3D() {
    val geometry: BufferGeometry
}

external class HemisphereLight(
    skyColor: Int,
    groundColor: Int,
    intensity: Double = definedExternally
) : Object3D() {
    var intensity: Double
}

external class DirectionalLight(
    color: Int,
    intensity: Double = definedExternally
) : Object3D() {
    var intensity: Double
    val shadow: dynamic
}

external class SpotLight(
    color: Int,
    intensity: Double = definedExternally,
    distance: Double = definedExternally,
    angle: Double = definedExternally,
    penumbra: Double = definedExternally
) : Object3D() {
    var intensity: Double
    var target: Object3D
}

external class CanvasTexture(canvas: HTMLCanvasElement) {
    var wrapS: Int
    var wrapT: Int
    val repeat: dynamic
}
