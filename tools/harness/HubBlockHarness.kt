import com.fishbot.store.EventRows
import org.json.JSONObject

var failures = 0
fun check(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { failures++; println("FAIL  $name  $detail") }
}

fun rect(l: Int, t: Int, r: Int, b: Int) = JSONObject().put("left", l).put("top", t).put("right", r).put("bottom", b)

fun stored(): JSONObject = JSONObject()
    .put("title", "كنوز")
    .put("tab", "التعدين")
    .put("entry", "التعدين عن الكنوز")
    .put("column", rect(475, 180, 861, 1010))
    .put("rect", rect(475, 401, 861, 455))
    .put("dot", true)
    .put("width", 2400)
    .put("taughtAt", 1766000000000L)

fun main() {
    // ---- a stored block reads back with every field ------------------------------------------
    val block = EventRows.hub(stored())
    check("a stored block reads back", block != null)
    if (block != null) {
        check("the title", block.title == "كنوز", block.title)
        check("the tab", block.tab == "التعدين", block.tab)
        check("the entry", block.entry == "التعدين عن الكنوز", block.entry)
        check("the column rect", block.column.left == 475 && block.column.top == 180 &&
            block.column.right == 861 && block.column.bottom == 1010, block.column.toString())
        check("the entry's own rect", block.rect.left == 475 && block.rect.top == 401 &&
            block.rect.right == 861 && block.rect.bottom == 455, block.rect.toString())
        check("the dot", block.dot)
        check("the width", block.width == 2400, block.width.toString())
        check("the day it was taught", block.taughtAt == 1766000000000L, block.taughtAt.toString())
        check("the rect knows its own size", block.rect.width == 386 && block.rect.height == 54,
            block.rect.width.toString() + "x" + block.rect.height)
    }

    // ---- a row without one reads null, and so does anything unusable --------------------------
    check("a row with no block reads null", EventRows.hub(null) == null)
    check("a block with no width is not usable", EventRows.hub(stored().apply { remove("width") }) == null)
    check("a block with no column is not usable", EventRows.hub(stored().apply { remove("column") }) == null)
    check("a block with no entry rect is not usable", EventRows.hub(stored().apply { remove("rect") }) == null)
    check("a rect missing a number is not a rect",
        EventRows.rect(JSONObject().put("left", 1).put("top", 2).put("right", 3)) == null)
    check("an empty rect is not usable",
        EventRows.hub(stored().put("rect", rect(475, 401, 475, 455))) == null)

    // a block without a dot is still a block: "no dot" is a fact, not a missing one
    val noDot = EventRows.hub(stored().put("dot", false))
    check("a block with no dot reads as a block without a dot", noDot != null && !noDot.dot)

    println(if (failures == 0) "ALL PASS" else "$failures FAILED")
    if (failures != 0) System.exit(1)
}
