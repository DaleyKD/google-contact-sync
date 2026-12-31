package com.delyk.contactcopy.contacts

import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONObject

/**
 * A remembered pair. Source IDs are the account's own, which survive a re-sync; raw contact IDs cover
 * contacts that haven't synced yet.
 */
data class StoredPair(
    val sourceId: String?,
    val sourceRawId: Long,
    val targetId: String?,
    val targetRawId: Long,
    val base: List<Field>,
    val declined: List<Field> = emptyList(),
    val photoFrom: String? = null,
    val photoAs: String? = null,
)

/** The pairs, kept in a file in the app's private storage. */
class MatchStore(private val file: File) {
    /** Throws if the file is damaged: forgetting pairs silently would lose deletions and choices. */
    fun load(source: AccountRef, target: AccountRef): List<StoredPair> {
        if (!file.exists()) return emptyList()
        val saved = JSONObject(file.readText()).optJSONArray(key(source, target)) ?: return emptyList()
        return saved.objects().map { pair ->
            StoredPair(
                sourceId = pair.optString("sourceId").ifEmpty { null },
                sourceRawId = pair.getLong("sourceRawId"),
                targetId = pair.optString("targetId").ifEmpty { null },
                targetRawId = pair.getLong("targetRawId"),
                base = fields(pair.getJSONArray("base")),
                declined = fields(pair.getJSONArray("declined")),
                photoFrom = pair.optString("photoFrom").ifEmpty { null },
                photoAs = pair.optString("photoAs").ifEmpty { null },
            )
        }
    }

    fun save(source: AccountRef, target: AccountRef, pairs: List<StoredPair>) {
        val all = if (file.exists()) JSONObject(file.readText()) else JSONObject()
        all.put(
            key(source, target),
            JSONArray(
                pairs.map { pair ->
                    JSONObject()
                        .putOpt("sourceId", pair.sourceId)
                        .put("sourceRawId", pair.sourceRawId)
                        .putOpt("targetId", pair.targetId)
                        .put("targetRawId", pair.targetRawId)
                        .put("base", json(pair.base))
                        .put("declined", json(pair.declined))
                        .putOpt("photoFrom", pair.photoFrom)
                        .putOpt("photoAs", pair.photoAs)
                },
            ),
        )
        // Write beside the file, then swap, so that an interrupted save leaves the old list whole.
        val next = File(file.path + ".new")
        next.writeText(all.toString())
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun key(source: AccountRef, target: AccountRef) =
        JSONArray(listOf(source.type, source.name, target.type, target.name)).toString()

    private fun json(fields: List<Field>) = JSONArray(
        fields.map { JSONObject().put("kind", it.kind.name).put("value", it.value).put("label", it.label) },
    )

    private fun fields(array: JSONArray) =
        array.objects().map { Field(Kind.valueOf(it.getString("kind")), it.getString("value"), it.getString("label")) }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
}
