package id.jaklingko.sim3d

inline fun jsObj(block: dynamic.() -> Unit): dynamic {
    val obj = js("({})")
    block(obj)
    return obj
}
