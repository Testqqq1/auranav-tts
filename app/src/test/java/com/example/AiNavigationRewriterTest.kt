package com.example

import com.example.ai.AiNavigationRewriter
import com.example.data.cache.PhraseCacheDao
import com.example.data.cache.PhraseCacheEntity
import com.example.model.AiRewriteMode
import com.example.model.RewriteRoutePath
import com.example.model.TtsUserSettings
import com.example.util.NetworkChecker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiNavigationRewriterTest {

    private class FakePhraseCacheDao : PhraseCacheDao {
        val store = LinkedHashMap<String, PhraseCacheEntity>()
        var hitCountCalls = 0

        override suspend fun getByKey(cacheKey: String): PhraseCacheEntity? = store[cacheKey]

        override suspend fun upsert(entry: PhraseCacheEntity) {
            store[entry.cacheKey] = entry
        }

        override suspend fun recordHit(cacheKey: String, timestamp: Long) {
            hitCountCalls++
            store[cacheKey]?.let {
                store[cacheKey] = it.copy(hitCount = it.hitCount + 1, lastUsedAt = timestamp)
            }
        }

        override fun observeCount(): Flow<Int> = MutableStateFlow(store.size)
        override fun observeRecent(): Flow<List<PhraseCacheEntity>> = MutableStateFlow(store.values.toList())
        override suspend fun clearAll() = store.clear()
        override suspend fun evictOldest(deleteCount: Int) {
            store.keys.take(deleteCount).forEach { store.remove(it) }
        }
        override suspend fun getCount(): Int = store.size
    }

    private fun network(online: Boolean) = object : NetworkChecker {
        override fun isOnline(): Boolean = online
    }

    @Test
    fun urgentManeuverUsesFastPathWithoutCallingAi() = runBlocking {
        var aiCalls = 0
        val rewriter = AiNavigationRewriter(
            phraseCacheDao = FakePhraseCacheDao(),
            networkChecker = network(online = true),
            aiRewriteOverride = { _, _ ->
                aiCalls++
                "should not be called"
            }
        )

        val result = rewriter.rewriteForNavigation(
            rawText = "อีก 80 เมตร เลี้ยวซ้าย",
            settings = TtsUserSettings(aiMode = AiRewriteMode.COPILOT),
            isPreviewMode = true
        )

        assertEquals(RewriteRoutePath.FAST_PATH_URGENT, result.routePath)
        assertEquals(0, aiCalls)
    }

    @Test
    fun offlineFastFailSkipsAiAndUsesRuleFallback() = runBlocking {
        var aiCalls = 0
        val rewriter = AiNavigationRewriter(
            phraseCacheDao = FakePhraseCacheDao(),
            networkChecker = network(online = false),
            aiRewriteOverride = { _, _ ->
                aiCalls++
                "should not be called"
            }
        )

        val result = rewriter.rewriteForNavigation(
            rawText = "ในอีก 800 เมตร เลี้ยวขวาเข้าสู่ ถนนสุขุมวิท",
            settings = TtsUserSettings(aiMode = AiRewriteMode.COPILOT),
            isPreviewMode = true
        )

        assertEquals(RewriteRoutePath.RULE_FALLBACK, result.routePath)
        assertEquals(0, aiCalls)
        assertTrue(result.spokenText.contains("800"))
        assertTrue(result.spokenText.contains("ขวา"))
    }

    @Test
    fun cacheHitAvoidsSecondAiCall() = runBlocking {
        val dao = FakePhraseCacheDao()
        var aiCalls = 0
        val rewriter = AiNavigationRewriter(
            phraseCacheDao = dao,
            networkChecker = network(online = true),
            aiRewriteOverride = { _, _ ->
                aiCalls++
                "อีกประมาณ 800 เมตร เตรียมตัวเลี้ยวขวาเข้าถนนสุขุมวิท"
            }
        )

        val settings = TtsUserSettings(aiMode = AiRewriteMode.COPILOT)
        val first = rewriter.rewriteForNavigation(
            rawText = "ในอีก 800 เมตร เลี้ยวขวาเข้าสู่ ถนนสุขุมวิท",
            settings = settings,
            isPreviewMode = true
        )
        assertEquals(RewriteRoutePath.GEMINI_LIVE, first.routePath)
        assertEquals(1, aiCalls)

        val second = rewriter.rewriteForNavigation(
            rawText = "ในอีก 800 เมตร เลี้ยวขวาเข้าสู่ ถนนสุขุมวิท",
            settings = settings,
            isPreviewMode = true
        )
        assertEquals(RewriteRoutePath.AI_CACHE_HIT, second.routePath)
        assertEquals(1, aiCalls)
        assertEquals(1, dao.hitCountCalls)
    }

    @Test
    fun unsafeAiOutputFallsBackToRuleBasedText() = runBlocking {
        val rewriter = AiNavigationRewriter(
            phraseCacheDao = FakePhraseCacheDao(),
            networkChecker = network(online = true),
            aiRewriteOverride = { _, _ ->
                // Hallucinated wrong distance (500 instead of 800) & wrong direction (ซ้าย instead of ขวา)
                "อีกประมาณ 500 เมตร เลี้ยวซ้ายเข้าถนนสุขุมวิท"
            }
        )

        val result = rewriter.rewriteForNavigation(
            rawText = "ในอีก 800 เมตร เลี้ยวขวาเข้าสู่ ถนนสุขุมวิท",
            settings = TtsUserSettings(aiMode = AiRewriteMode.COPILOT),
            isPreviewMode = true
        )

        assertEquals(RewriteRoutePath.RULE_FALLBACK, result.routePath)
        assertTrue(result.spokenText.contains("800"))
        assertTrue(result.spokenText.contains("ขวา"))
    }
}
