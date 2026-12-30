package com.fishbot.record

/**
 * A cache that remembers what it could not load as well as what it could.
 *
 * `MutableMap.getOrPut` cannot tell "no entry" from "an entry whose value is null": it is
 * `get(key) ?: defaultValue().also { put(key, it) }`, so a stored null reads as a miss and the loader
 * runs again on every look. For a step picture that means one file read and one full decode per frame,
 * on the thread that produces the frames, for the rest of the run - and the stale-frame gate then
 * refuses the press that decode delayed, so a single unreadable picture stops a run that was fine.
 *
 * A failed path is kept in a set of its own and answered from it until [clear]. It is a cache of a
 * decision about a file on disk, so it lasts exactly as long as the loaded pictures do: whoever lets go
 * of the bitmaps lets go of the failures too, because a file can be repaired between one run and the
 * next.
 *
 * Generic and Context-free so the rule can be tested with a counter instead of a Bitmap.
 */
class MemoCache<T : Any>(private val load: (String) -> T?) {

    private val loaded = HashMap<String, T>()
    private val failed = HashSet<String>()

    fun get(path: String): T? = synchronized(loaded) {
        loaded[path]?.let { return it }
        if (path in failed) return null
        val value = load(path)
        if (value == null) failed += path else loaded[path] = value
        value
    }

    /** Drops the loaded values and the failures: the next look tries the file again. */
    fun clear() {
        synchronized(loaded) {
            loaded.clear()
            failed.clear()
        }
    }

    /** How many paths are remembered as unloadable. For the test and for nothing else. */
    fun failedCount(): Int = synchronized(loaded) { failed.size }
}
