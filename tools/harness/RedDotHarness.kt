import com.fishbot.capture.RedDot

var failures = 0
fun check(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

/** The dot as measured off his frames: mean RGB (225, 52, 45). */
const val DOT = 0xFFE12D2D.toInt()
/** The parchment the column is drawn on. */
const val PARCHMENT = 0xFFF2E6D0.toInt()
/** An orange badge: bright, and not a dot. */
const val ORANGE = 0xFFE68C28.toInt()

fun box(side: Int, red: Int): IntArray = IntArray(side * side) { if (it < red) DOT else PARCHMENT }

fun main() {
    // ---- the measured numbers, at the width they were measured at -----------------------------
    check("the box is 35 at his own capture width", RedDot.boxSide(1080) == 35, RedDot.boxSide(1080).toString())
    check("471 red pixels in that box is a dot", RedDot.countRange(1080).contains(471),
        RedDot.countRange(1080).toString())
    check("no red pixels is not a dot", !RedDot.countRange(1080).contains(RedDot.dotsIn(box(35, 0))))

    // a handful of red pixels is art, not a dot
    check("20 red pixels is below the floor", RedDot.dotsIn(box(35, 20)) == 20 &&
        !RedDot.countRange(1080).contains(20), RedDot.dotsIn(box(35, 20)).toString())
    // and a box that is nearly all red is something else
    check("1000 red pixels is above the ceiling", RedDot.dotsIn(box(35, 1000)) == 1000 &&
        !RedDot.countRange(1080).contains(1000), RedDot.dotsIn(box(35, 1000)).toString())

    // ---- what a pixel has to be ----------------------------------------------------------------
    check("the measured dot colour is a dot", RedDot.isDot(DOT))
    check("parchment is not a dot", !RedDot.isDot(PARCHMENT))
    check("an orange badge is not a dot", !RedDot.isDot(ORANGE))
    check("a dark red is not a dot", !RedDot.isDot(0xFF781010.toInt()))
    check("a white pixel is not a dot", !RedDot.isDot(0xFFFFFFFF.toInt()))

    // ---- it scales with the frame --------------------------------------------------------------
    val wide = 2400
    check("the box grows with the frame", RedDot.boxSide(wide) == 77, RedDot.boxSide(wide).toString())
    val range = RedDot.countRange(wide)
    val scale = wide.toDouble() / 1080.0
    check("and so does the count", range.contains((471 * scale * scale).toInt()),
        range.toString() + " vs " + (471 * scale * scale).toInt())
    check("a smaller capture still gets a usable box", RedDot.boxSide(540) >= 4, RedDot.boxSide(540).toString())
    check("a nonsense width does not crash the geometry", RedDot.boxSide(0) >= 4 && RedDot.countRange(0).first >= 1)

    // ---- his own crops, as raw bytes: 35 by 35, three bytes a pixel, no header ------------------
    // Two files instead of a PNG decoder in the tree: an image format is a thing to own for ever, and
    // a raw crop reads the same in Robolectric as it does here.
    fun crop(path: String): IntArray {
        val bytes = java.io.File(path).readBytes()
        require(bytes.size == 35 * 35 * 3) { "$path is ${bytes.size} bytes, not 35x35x3" }
        return IntArray(35 * 35) { i ->
            val r = bytes[i * 3].toInt() and 0xFF
            val g = bytes[i * 3 + 1].toInt() and 0xFF
            val b = bytes[i * 3 + 2].toInt() and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    val present = RedDot.dotsIn(crop("tools/harness/fixtures/dot-present.rgb"))
    val absent = RedDot.dotsIn(crop("tools/harness/fixtures/dot-absent.rgb"))
    println("his crops: present=$present absent=$absent")
    check("the dotted row's own crop holds 491 red pixels", present == 491, present.toString())
    check("and it is a dot", RedDot.countRange(1080).contains(present), present.toString())
    check("the plain row's own crop holds none", absent == 0, absent.toString())
    check("and it is not a dot", !RedDot.countRange(1080).contains(absent))

    println(if (failures == 0) "ALL PASS" else "$failures FAILED")
    if (failures != 0) System.exit(1)
}
