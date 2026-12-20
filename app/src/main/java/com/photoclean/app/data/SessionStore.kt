package com.photoclean.app.data

import android.content.Context
import com.photoclean.app.model.AnalysisResult
import com.photoclean.app.model.AnalysisSummary
import com.photoclean.app.model.CleanCategory
import com.photoclean.app.model.Decision
import com.photoclean.app.model.GroupRole
import com.photoclean.app.model.MediaCandidate
import com.photoclean.app.model.MediaGroup
import com.photoclean.app.model.MediaItem
import com.photoclean.app.model.Stage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 항목별 결정(보관/휴지통 담기)을 SharedPreferences 에 "즉시" 저장한다.
 * 앱을 닫거나 화면을 나갔다 돌아와도 그 자리에서 이어서 정리할 수 있다.
 *
 * - 결정: prefs "dec_<itemId>" = keep | trash
 * - 진행: queueIds, queueIndex, filter, stage, done, emptied, startedAt
 * - 스캔 결과 스냅샷: filesDir/scan_cache.json (앱 내부 저장소에만 존재, 서버 전송 없음)
 * - Pro 구매 여부: prefs "is_pro" (Google Play 구매 내역으로도 복원)
 */
class SessionStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cacheFile = File(context.applicationContext.filesDir, CACHE_FILE_NAME)

    // -------------------------------------------------------------------------
    // 항목별 결정
    // -------------------------------------------------------------------------
    fun saveDecision(id: String, decision: Decision) {
        prefs.edit().putString(KEY_DECISION_PREFIX + id, decision.key).apply()
    }

    fun removeDecision(id: String) {
        prefs.edit().remove(KEY_DECISION_PREFIX + id).apply()
    }

    fun loadDecisions(): Map<String, Decision> {
        val out = HashMap<String, Decision>()
        for ((k, v) in prefs.all) {
            if (!k.startsWith(KEY_DECISION_PREFIX)) continue
            val decision = Decision.fromKey(v as? String) ?: continue
            out[k.removePrefix(KEY_DECISION_PREFIX)] = decision
        }
        return out
    }

    // -------------------------------------------------------------------------
    // 진행 상태
    // -------------------------------------------------------------------------
    var stage: Stage
        get() = Stage.entries.firstOrNull { it.name == prefs.getString(KEY_STAGE, null) } ?: Stage.SCAN
        set(value) {
            prefs.edit().putString(KEY_STAGE, value.name).apply()
        }

    var filterCategory: CleanCategory?
        get() = CleanCategory.fromKey(prefs.getString(KEY_FILTER, null))
        set(value) {
            prefs.edit().putString(KEY_FILTER, value?.key ?: "").apply()
        }

    var queueIndex: Int
        get() = prefs.getInt(KEY_QUEUE_INDEX, 0)
        set(value) {
            prefs.edit().putInt(KEY_QUEUE_INDEX, value).apply()
        }

    var done: Boolean
        get() = prefs.getBoolean(KEY_DONE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_DONE, value).apply()
        }

    var emptied: Boolean
        get() = prefs.getBoolean(KEY_EMPTIED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_EMPTIED, value).apply()
        }

    var startedAtMillis: Long
        get() = prefs.getLong(KEY_STARTED_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_STARTED_AT, value).apply()
        }

    var isPro: Boolean
        get() = prefs.getBoolean(KEY_PRO, false)
        set(value) {
            prefs.edit().putBoolean(KEY_PRO, value).apply()
        }

    fun saveHistory(ids: List<String>) {
        prefs.edit().putString(KEY_HISTORY, ids.joinToString("\n")).apply()
    }

    fun loadHistory(): List<String> =
        prefs.getString(KEY_HISTORY, "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    fun saveQueueIds(ids: List<String>) {
        prefs.edit().putString(KEY_QUEUE_IDS, ids.joinToString("\n")).apply()
    }

    fun loadQueueIds(): List<String> =
        prefs.getString(KEY_QUEUE_IDS, "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    // -------------------------------------------------------------------------
    // 스캔 결과 스냅샷 (앱 내부 저장소 전용)
    // -------------------------------------------------------------------------
    fun saveScanSnapshot(result: AnalysisResult) {
        try {
            val candidateById = result.candidates.associateBy { it.item.id }
            val root = JSONObject()
            root.put("version", SNAPSHOT_VERSION)
            root.put("savedAt", System.currentTimeMillis())

            val itemsArray = JSONArray()
            for (item in result.items) {
                val o = JSONObject()
                o.put("id", item.id)
                o.put("uri", item.uriString)
                o.put("name", item.displayName)
                o.put("size", item.sizeBytes)
                o.put("w", item.width)
                o.put("h", item.height)
                o.put("date", item.dateTakenMillis)
                o.put("bucket", item.bucketName)
                o.put("path", item.relativePath)
                o.put("mime", item.mimeType)
                o.put("video", item.isVideo)
                o.put("dur", item.durationMillis)
                o.put("msId", item.mediaStoreId)
                val c = candidateById[item.id]
                if (c != null) {
                    o.put("cat", c.category.key)
                    o.put("why", c.why)
                    c.groupId?.let { o.put("gid", it) }
                    c.groupRole?.let { o.put("role", it.name) }
                    c.sharpness?.let { o.put("sharp", it) }
                    c.sharpnessPercentile?.let { o.put("pct", it) }
                }
                itemsArray.put(o)
            }
            root.put("items", itemsArray)

            val groupsArray = JSONArray()
            for (group in result.groups.values) {
                val g = JSONObject()
                g.put("id", group.id)
                g.put("keeper", group.keeperId)
                g.put("exact", group.exactDuplicate)
                val ids = JSONArray()
                group.items.forEach { ids.put(it.id) }
                g.put("items", ids)
                groupsArray.put(g)
            }
            root.put("groups", groupsArray)

            val tmp = File(cacheFile.parentFile, "$CACHE_FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeText(root.toString())
                tmp.delete()
            }
        } catch (_: Exception) {
            // 캐시 저장 실패는 세션 진행을 막지 않는다. 다음 스캔에서 다시 만들어진다.
        }
    }

    fun loadScanSnapshot(): AnalysisResult? {
        try {
            if (!cacheFile.exists()) return null
            val root = JSONObject(cacheFile.readText())
            if (root.optInt("version", 0) != SNAPSHOT_VERSION) return null
            val itemsArray = root.optJSONArray("items") ?: return null

            val items = ArrayList<MediaItem>(itemsArray.length())
            val candidates = ArrayList<MediaCandidate>()
            for (i in 0 until itemsArray.length()) {
                val o = itemsArray.getJSONObject(i)
                val item = MediaItem(
                    id = o.getString("id"),
                    uriString = o.getString("uri"),
                    displayName = o.optString("name"),
                    sizeBytes = o.optLong("size"),
                    width = o.optInt("w"),
                    height = o.optInt("h"),
                    dateTakenMillis = o.optLong("date"),
                    bucketName = o.optString("bucket"),
                    relativePath = o.optString("path"),
                    mimeType = o.optString("mime"),
                    isVideo = o.optBoolean("video"),
                    durationMillis = o.optLong("dur"),
                    mediaStoreId = o.optLong("msId", -1L)
                )
                items.add(item)

                val category = CleanCategory.fromKey(o.optString("cat", ""))
                if (category != null) {
                    val role = GroupRole.entries.firstOrNull { it.name == o.optString("role", "") }
                    candidates.add(
                        MediaCandidate(
                            item = item,
                            category = category,
                            why = o.optString("why"),
                            groupId = if (o.has("gid")) o.optString("gid") else null,
                            groupRole = role,
                            sharpness = if (o.has("sharp")) o.optDouble("sharp") else null,
                            sharpnessPercentile = if (o.has("pct")) o.optDouble("pct") else null
                        )
                    )
                }
            }

            val itemById = items.associateBy { it.id }
            val groups = LinkedHashMap<String, MediaGroup>()
            val groupsArray = root.optJSONArray("groups")
            if (groupsArray != null) {
                for (i in 0 until groupsArray.length()) {
                    val g = groupsArray.getJSONObject(i)
                    val id = g.getString("id")
                    val keeperId = g.getString("keeper")
                    val ids = g.optJSONArray("items") ?: JSONArray()
                    val members = ArrayList<MediaItem>()
                    for (j in 0 until ids.length()) {
                        itemById[ids.getString(j)]?.let { members.add(it) }
                    }
                    if (members.isNotEmpty()) {
                        groups[id] = MediaGroup(
                            id = id,
                            keeperId = keeperId,
                            items = members,
                            exactDuplicate = g.optBoolean("exact")
                        )
                    }
                }
            }
            return AnalysisSummary.summarize(items, candidates, groups)
        } catch (_: Exception) {
            return null
        }
    }

    // -------------------------------------------------------------------------
    // 세션 초기화 (Pro 구매 여부는 유지)
    // -------------------------------------------------------------------------
    fun clearSession() {
        val pro = isPro
        prefs.edit().clear().apply()
        if (pro) prefs.edit().putBoolean(KEY_PRO, true).apply()
        cacheFile.delete()
    }

    companion object {
        private const val PREFS_NAME = "photoclean_session"
        private const val CACHE_FILE_NAME = "scan_cache.json"
        private const val SNAPSHOT_VERSION = 1

        private const val KEY_DECISION_PREFIX = "dec_"
        private const val KEY_STAGE = "stage"
        private const val KEY_FILTER = "filter"
        private const val KEY_QUEUE_INDEX = "queue_index"
        private const val KEY_QUEUE_IDS = "queue_ids"
        private const val KEY_HISTORY = "history"
        private const val KEY_DONE = "done"
        private const val KEY_EMPTIED = "emptied"
        private const val KEY_STARTED_AT = "started_at"
        private const val KEY_PRO = "is_pro"
    }
}
