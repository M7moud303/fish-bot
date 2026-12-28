import com.fishbot.store.EventRows
import com.fishbot.store.RowPictures
import org.json.JSONArray
import org.json.JSONObject

/**
 * A re-teach replaces a side, and what it replaced is kept.
 *
 * The side a row is taught on is written whole: teach an event again with fewer steps and the old
 * tail is gone from the document, and the pictures those steps were taught on become files nothing
 * names - which is what RowPictures counts, and what it would delete once its switch is turned on.
 * The previous slot is the account of what the row used to do, one generation deep.
 *
 * Both halves are asserted here: the slot is written, and the pictures in it are still named by the
 * row, so the sweep cannot reach them. Neither needs a phone - the rule is two JSON documents.
 */

var bad = 0

fun ck(name: String, ok: Boolean, detail: String = "") {
    if (ok) println("PASS  $name") else { bad++; println("FAIL  $name  $detail") }
}

/** One step of a side, with the picture it was taught on. */
fun step(id: String, image: String, mask: String = "") = JSONObject()
    .put("id", id)
    .put("image", image)
    .put("mask", mask)
    .put("action", "tap")

fun side(vararg steps: JSONObject) = JSONArray().apply { steps.forEach { put(it) } }

/** A row document as it is on disk: the two sides, and whatever else it carries. */
fun doc(path: JSONArray, play: JSONArray = JSONArray()) = JSONObject()
    .put("id", "arena")
    .put("name", "الحلبة")
    .put("autoPlay", true)
    .put("path", path)
    .put("play", play)

fun named(document: JSONObject): Set<String> {
    val out = HashSet<String>()
    RowPictures.pictures(document, out)
    return out
}

fun main() {
    val images = "/data/user/0/com.fishbot/files/images/"

    // 1. The slots exist, one per side.
    ck("path has its own previous slot", EventRows.previousSlot(EventRows.KIND_PATH) == "previousPath")
    ck("play has its own previous slot", EventRows.previousSlot(EventRows.KIND_PLAY) == "previousPlay")
    ck("the two slots are different keys", EventRows.PREVIOUS_PATH != EventRows.PREVIOUS_PLAY)

    // 2. A re-teach with fewer steps keeps the whole side it replaced.
    val before = doc(side(step("path-0", images + "row-arena-path-0.png"), step("path-1", images + "row-arena-path-1.png"), step("path-2", images + "row-arena-path-2.png")))
    val after = JSONObject()
        .put("id", "arena")
        .put("path", side(step("path-0", images + "row-arena-path-0.png")))
    val kept = EventRows.keepPrevious(after, before, EventRows.KIND_PATH)
    ck("a replaced side is kept", kept)
    val previous = after.optJSONArray("previousPath")
    ck("and it is the side that was there, whole", previous?.length() == 3, "length=${previous?.length()}")
    ck(
        "the new side is what he just taught",
        after.optJSONArray("path")?.length() == 1,
        "length=${after.optJSONArray("path")?.length()}"
    )

    // 3. The pictures of the replaced steps are still named by the row - which is the whole reason
    //    the slot exists: an unnamed picture is what the sweep counts.
    val names = named(after)
    for (i in 0..2) {
        val picture = images + "row-arena-path-$i.png"
        ck("the row still names $picture", picture in names, "names=$names")
    }

    // 4. A first teach writes nothing: there is no previous side, and an empty one is not history.
    val fresh = JSONObject().put("id", "arena").put("path", side(step("path-0", images + "row-arena-path-0.png")))
    ck("a row that was never taught has no previous slot", !EventRows.keepPrevious(fresh, null, EventRows.KIND_PATH))
    ck("and the document has no such key", !fresh.has("previousPath"))
    val empty = doc(JSONArray())
    ck("an empty side is not kept as history", !EventRows.keepPrevious(fresh, empty, EventRows.KIND_PATH))
    ck("and still no key", !fresh.has("previousPath"))

    // 5. One generation, not a stack: the second re-teach replaces the slot.
    val first = doc(side(step("path-0", images + "old-0.png"), step("path-1", images + "old-1.png")))
    val second = JSONObject().put("id", "arena").put("path", side(step("path-0", images + "mid-0.png")))
    EventRows.keepPrevious(second, first, EventRows.KIND_PATH)
    val third = JSONObject().put("id", "arena").put("path", side(step("path-0", images + "new-0.png")))
    EventRows.keepPrevious(third, second, EventRows.KIND_PATH)
    val thirdPrevious = third.optJSONArray("previousPath")
    ck("the slot holds one generation", thirdPrevious?.length() == 1, "length=${thirdPrevious?.length()}")
    ck(
        "and it is the side that was current, not the oldest one",
        thirdPrevious?.optJSONObject(0)?.optString("image") == images + "mid-0.png",
        "image=${thirdPrevious?.optJSONObject(0)?.optString("image")}"
    )
    ck("the document gains no second previous key", !third.has("previousPath2"))

    // 6. Clearing a side keeps it too: the same call, on the document itself.
    val clearing = doc(side(step("play-0", images + "row-arena-play-0.png")))
    EventRows.keepPrevious(clearing, clearing, EventRows.KIND_PATH)
    clearing.put("path", JSONArray())
    ck("a cleared side is kept", clearing.optJSONArray("previousPath")?.length() == 1)
    ck("and the side itself is empty", clearing.optJSONArray("path")?.length() == 0)
    ck(
        "and its picture is still named",
        (images + "row-arena-play-0.png") in named(clearing),
        "names=${named(clearing)}"
    )

    // 7. The other side is untouched by any of this.
    val both = doc(
        side(step("path-0", images + "row-arena-path-0.png")),
        side(step("play-0", images + "row-arena-play-0.png"))
    )
    // write() keeps every key the call does not name, so the document after a teach is the old one
    // with the taught side replaced - which is what this models.
    val retaught = JSONObject(both.toString())
        .put("path", side(step("path-0", images + "row-arena-path-0.png")))
    EventRows.keepPrevious(retaught, both, EventRows.KIND_PATH)
    val bothNames = named(retaught)
    ck(
        "teaching one side keeps the other side's pictures named",
        (images + "row-arena-play-0.png") in bothNames,
        "names=$bothNames"
    )

    // 8. A mask kept in the previous slot is named too: it is a file the step needs to match.
    val masked = doc(side(step("path-0", images + "row-arena-path-0.png", images + "row-arena-path-0-mask.png")))
    val noMask = JSONObject().put("id", "arena").put("path", side(step("path-0", images + "row-arena-path-0.png")))
    EventRows.keepPrevious(noMask, masked, EventRows.KIND_PATH)
    ck(
        "a replaced step's mask stays named",
        (images + "row-arena-path-0-mask.png") in named(noMask),
        "names=${named(noMask)}"
    )

    println(if (bad == 0) "ALL PASS" else "$bad FAILED")
}
