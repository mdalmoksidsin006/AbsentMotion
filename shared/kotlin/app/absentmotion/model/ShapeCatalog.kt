package app.absentmotion.model

import androidx.annotation.StringRes
import app.absentmotion.R
import app.absentmotion.engine.NativeEngine
import app.absentmotion.platform.Context
import app.absentmotion.model.ShapeParam.Kind.Number
import app.absentmotion.model.ShapeParam.Kind.Point
import app.absentmotion.model.ShapeParam.Kind.Size
import app.absentmotion.model.ShapeParam.Kind.Toggle

data class ShapeDef(
    val id: String,
    val name: String,
    val fillType: String,
    val children: List<XmlNode>,
    val params: List<ShapeParam>,
    @StringRes val title: Int,
    val outline: String = "",
)

data class ShapeParam(
    @StringRes val label: Int, val prop: String, val kind: Kind, val default: String, val decimals: Int = 0,
    val min: Float? = null, val max: Float? = null, val advanced: Boolean = false,
) {
    enum class Kind(val type: String) {
        Size("vec2"),
        Point("vec2"),
        Number("float"),
        Angle("float"),
        Count("float"),
        Percent("float"),
        Toggle("bool"),
    }

    fun bounded(value: Float): Float {
        val kept = value.coerceIn(min ?: -Float.MAX_VALUE, max ?: Float.MAX_VALUE)
        return if (kind == Kind.Count) Math.round(kept).toFloat() else kept
    }
}

val Layer.outlineShape: String? get() = node["outlineShape"]

val Layer.isShapeTemplate: Boolean get() = kind == "shape" && shape.isEmpty() && ShapeCatalog.isTemplate(outlineShape) && outlineIntact

private val Layer.outlineIntact: Boolean get() = node.child("path")?.let { path -> path["d"]?.let(::outlineMark) == node["outlineMark"] } ?: true

internal fun outlineMark(d: String): String {
    var h = 0x811c9dc5.toInt()
    for (b in d.toByteArray()) h = (h xor (b.toInt() and 0xff)) * 0x01000193
    return Integer.toHexString(h).padStart(8, '0')
}

object ShapeOutlines {
    var native: (scene: String, t: Float, rounded: Boolean) -> String? = { scene, t, rounded -> NativeEngine.shapeOutline(scene, t, rounded) }

    fun svg(layer: Layer, rounded: Boolean): String? {
        val inputs = XmlNode("shape", layer.node.attrs.filterKeys { it in INPUTS }, layer.node.children.filter { it.name == "property" })
        return native(XmlNode("scene", mapOf("width" to "1", "height" to "1"), listOf(inputs)).toXml(), layer.t, rounded)
    }

    private val INPUTS = setOf("id", "s", "outlineShape", "startTime", "endTime")
}

fun Layer.withFinishedOutline(): Layer {
    if (!isShapeTemplate) return this
    val svg = ShapeOutlines.svg(Layer(node), rounded = true) ?: return this
    return copy(node = node.with("outlineMark", outlineMark(svg)).withChild("path", XmlNode("path", linkedMapOf("d" to svg, "fillRule" to "evenodd"))))
}

fun Scene.withOutlinesFollowing(before: Scene): Scene {
    val earlier = before.node.children.associateBy { it["id"] }
    var changed = false
    val children = node.children.map { child ->
        val old = earlier[child["id"]]
        if (old === child) return@map child
        val next = when {
            child.name == "embedScene" -> child.child("scene")?.let { inner ->
                val followed = Scene(inner).withOutlinesFollowing(Scene(old?.child("scene") ?: XmlNode("scene")))
                if (followed.node === inner) child else child.withChild("scene", followed.node)
            } ?: child
            child.name == "shape" && child["outlineShape"] != null && (old == null || old.outlineInputs() != child.outlineInputs()) ->
                Layer(child).withFinishedOutline().node
            else -> child
        }
        if (next !== child) changed = true
        next
    }
    return if (changed) Scene(node.copy(children = children)) else this
}

private fun XmlNode.outlineInputs() = Triple(this["outlineShape"], children.filter { it.name == "property" }, child("path") == null)

val Layer.pointsLoseAnimation: Boolean
    get() = kind == "shape" && (shape.isNotEmpty() || outlineShape != null) &&
        node.children.any { it.name == "property" && (it["name"] != "roundCorners" || !isShapeTemplate && shape.isEmpty()) && it.isKeyframed }

fun Layer.asPoints(): Layer? {
    if (kind != "shape" || shape.isEmpty() && outlineShape == null) return null
    val live = shape.isNotEmpty() || isShapeTemplate
    val outline = if (live) parseSvgPath(ShapeOutlines.svg(this, rounded = false) ?: return null).withHoles(evenOdd = true) else contours ?: return null
    if (outline.none { it.knots.size > 1 }) return null
    val kept = node.children.filter { it.name != "path" && (it.name != "property" || live && it["name"] == "roundCorners") }
    return copy(node = node.copy(attrs = node.attrs - setOf("s", "outlineShape", "outlineMark"), children = kept)).withContours(outline)
}

object ShapeCatalog {
    var all: List<ShapeDef> = emptyList()
        private set

    fun load(context: Context) {
        if (all.isNotEmpty()) return
        val root = XmlNode.parse(context.assets.open("shapes.xml").bufferedReader().use { it.readText() })
        all = root.children.map { shape ->
            val id = shape["s"] ?: ""
            val outline = shape["outlineShape"] ?: ""
            val params = if (id.isNotEmpty()) parametric(id) else OUTLINES[outline].orEmpty()
            ShapeDef(id, shape["name"] ?: "Shape", shape["fillType"] ?: "color", shape.children, params, TITLES[shape["name"]] ?: R.string.shape_name_shape, outline)
        }
    }

    fun byId(id: String): ShapeDef? = all.firstOrNull { it.id == id && id.isNotEmpty() }

    fun isTemplate(outline: String?): Boolean = outline != null && outline in OUTLINES

    val templates: Set<String> get() = OUTLINES.keys

    fun paramsFor(layer: Layer): List<ShapeParam> = when {
        layer.kind != "shape" -> emptyList()
        layer.shape.isNotEmpty() -> parametric(layer.shape)
        layer.outlineShape != null -> if (layer.isShapeTemplate) OUTLINES[layer.outlineShape].orEmpty() else emptyList()
        layer.node.child("path") != null -> listOf(rounding(0))
        else -> emptyList()
    }

    private fun parametric(id: String): List<ShapeParam> {
        val params = PARAMS[id] ?: return emptyList()
        return if (id == ".circle") params else listOf(rounding(0)) + params
    }

    private val TITLES: Map<String, Int> = mapOf(
        "Circle" to R.string.shape_name_circle,
        "Rectangle" to R.string.shape_name_rectangle,
        "Triangle" to R.string.shape_name_triangle,
        "Quadrilateral" to R.string.shape_name_quad,
    )

    private val size = ShapeParam(R.string.shape_param_size, "size", Size, "100,100")
    private val PARAMS: Map<String, List<ShapeParam>> = mapOf(
        ".circle" to listOf(size),
        ".rect" to listOf(size),
        ".triangle" to listOf(
            ShapeParam(R.string.shape_param_point_1, "p1", Point, "-100,100"), ShapeParam(R.string.shape_param_point_2, "p2", Point, "0,-100"),
            ShapeParam(R.string.shape_param_point_3, "p3", Point, "100,100"), ShapeParam(R.string.shape_param_closed, "closed", Toggle, "true"),
        ),
        ".quad" to listOf(
            ShapeParam(R.string.shape_param_point_1, "p1", Point, "-100,-100"), ShapeParam(R.string.shape_param_point_2, "p2", Point, "50,-100"),
            ShapeParam(R.string.shape_param_point_3, "p3", Point, "100,100"), ShapeParam(R.string.shape_param_point_4, "p4", Point, "-100,100"),
            ShapeParam(R.string.shape_param_closed, "closed", Toggle, "true"),
        ),
    )

    private fun rounding(default: Int) = ShapeParam(R.string.shape_param_round_corners, "roundCorners", Number, "$default", min = 0f)

    // No outline-template shapes are offered any more; layers from older projects keep their baked path.
    private val OUTLINES: Map<String, List<ShapeParam>> = emptyMap()
}
