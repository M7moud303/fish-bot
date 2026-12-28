package com.fishbot.store

/**
 * The config file after the values shipped in the APK are merged into the one on the phone.
 *
 * The file is a snapshot: the first time he changed any setting, the app wrote the asset's whole
 * config into his folder and from then on read only that. Every number changed in a later build, and
 * every key added to it, stopped at his first edit - so a value the app shipped was never seen again
 * on a phone that had been touched once.
 *
 * The rule, in three parts:
 *
 *  - a key in the shipped file that his file does not have is added;
 *  - a key he never edited takes the shipped value, so a corrected default reaches him;
 *  - a key he edited keeps his value, for ever, whatever the build says.
 *
 * Nothing is ever deleted: a key his file has and the shipped one does not is his, or a key this build
 * stopped shipping, and either way it is not this function's to drop. Keys starting with `_` are the
 * app's own bookkeeping and are never taken from the shipped file.
 */
object ConfigMerge {

    /**
     * [asset] is what this build ships, [file] is what is on the phone, and [edited] are the keys he
     * changed himself.
     */
    fun merge(
        asset: Map<String, Any?>,
        file: Map<String, Any?>,
        edited: Set<String>
    ): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>(file)
        for ((key, value) in asset) {
            if (key.startsWith("_")) continue
            if (key in edited) continue
            out[key] = value
        }
        return out
    }

    /** The keys his file marks as his own, from its `_userEdited` block. */
    fun editedKeys(file: Map<String, Any?>): Set<String> {
        val block = file["_userEdited"] as? Map<*, *> ?: return emptySet()
        return block.entries
            .filter { (it.value as? Boolean) == true }
            .map { it.key.toString() }
            .toSet()
    }
}
