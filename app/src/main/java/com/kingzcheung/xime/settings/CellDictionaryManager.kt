package com.kingzcheung.xime.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.kingzcheung.xime.BuildConfig
import com.kingzcheung.xime.rime.RimeEngine
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

object CellDictionaryManager {
    /**
     * 联网被拒（离线包或没有网络权限）：OkHttp 的拦截器只能抛 IOException，先当这个类型带出去，
     * 到 [downloadBytes] 的回调里换成 [CellDictionaryFailure]；提示文案在 UI 层取。
     */
    class NetworkDenied internal constructor(cause: Throwable? = null) : IOException(cause)

    fun canDownload(context: Context): Boolean =
        BuildConfig.BUILD_TYPE != "offline" &&
            context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED

    // OkHttp executes asynchronous calls on its own dispatcher thread.
    internal val permissionGuard = Interceptor { chain ->
        try {
            chain.proceed(chain.request())
        } catch (denied: SecurityException) {
            throw NetworkDenied(denied)
        }
    }

    private val client by lazy {
        OkHttpClient.Builder().addInterceptor(permissionGuard)
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS).followSslRedirects(false).build()
    }

    fun store(context: Context) = CellDictionaryStore(File(context.filesDir, "cell-dictionaries"))

    suspend fun download(context: Context, offer: CellDictionaryOffer): ByteArray {
        if (!canDownload(context)) throw CellDictionaryFailure(CellDictionaryFailure.Reason.NETWORK_UNAVAILABLE)
        return downloadBytes(Request.Builder().url(offer.downloadUrl).header("Referer", offer.sourceUrl).build(),
            ScelDictionary.MAX_BYTES, offer.downloadUrl)
    }

    private suspend fun downloadBytes(request: Request, limit: Int, detail: String?): ByteArray = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                val failure = if (e is NetworkDenied) CellDictionaryFailure(
                    CellDictionaryFailure.Reason.NETWORK_UNAVAILABLE, detail, e)
                else CellDictionaryFailure(CellDictionaryFailure.Reason.DOWNLOAD_FAILED, detail, e)
                if (continuation.isActive) continuation.resumeWithException(failure)
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val bytes = response.use {
                        if (!it.isSuccessful || !it.request.url.isHttps) throw CellDictionaryFailure(
                            CellDictionaryFailure.Reason.DOWNLOAD_FAILED, "$detail (HTTP ${it.code})")
                        if (it.body.contentLength() == 0L) throw CellDictionaryFailure(
                            CellDictionaryFailure.Reason.EMPTY_FILE, detail)
                        if (it.body.contentLength() > limit) throw CellDictionaryFailure(
                            CellDictionaryFailure.Reason.FILE_TOO_LARGE, detail)
                        it.body.byteStream().use { input -> ScelDictionary.readBounded(input, limit) }
                    }
                    if (continuation.isActive) continuation.resumeWith(Result.success(bytes))
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
            }
        })
    }

    private fun bundledUpdates(context: Context): CellWordUpdates = context.assets.open(CellWordUpdates.ASSET).use {
        CellWordUpdates.parse(ScelDictionary.readBounded(it, CellWordUpdates.MAX_BYTES))
    }

    /** Runs only when requested in settings. A failed check leaves the active dictionary alone. */
    suspend fun checkWordUpdates(context: Context): Boolean {
        if (!canDownload(context)) throw CellDictionaryFailure(CellDictionaryFailure.Reason.NETWORK_UNAVAILABLE)
        val bundled = bundledUpdates(context)
        var lastError: CellDictionaryFailure? = null
        for (base in CYIME_STORE_BASE_URLS) {
            val url = base.removeSuffix("store/") + "app/src/main/assets/" + CellWordUpdates.ASSET
            try {
                val bytes = downloadBytes(Request.Builder().url(url).build(), CellWordUpdates.MAX_BYTES, url)
                return store(context).stageWordUpdates(bytes, bundled)
            } catch (e: CancellationException) { throw e }
            catch (e: CellDictionaryFailure) {
                if (e.reason == CellDictionaryFailure.Reason.NETWORK_UNAVAILABLE) throw e
                lastError = e
            } catch (e: IOException) {
                lastError = CellDictionaryFailure(CellDictionaryFailure.Reason.DOWNLOAD_FAILED, url, e)
            }
        }
        throw lastError ?: CellDictionaryFailure(CellDictionaryFailure.Reason.DOWNLOAD_FAILED)
    }

    /** Copy bundled dictionaries into the store before the applied set is prepared for Rime. */
    fun syncBuiltins(context: Context) {
        val store = store(context)
        CellDictionaryCatalog.builtins.forEach { builtin ->
            // The packager can leave a built-in dictionary out of an APK; skip it instead of failing deployment.
            val stream = try { context.assets.open(builtin.asset) } catch (_: java.io.FileNotFoundException) { return@forEach }
            val text = stream.bufferedReader().use { it.readText() }
            val english = try {
                context.assets.open(builtin.englishAsset).bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }
            } catch (_: java.io.FileNotFoundException) { emptyList() }
            store.installBuiltin(builtin, text, english)
        }
    }

    fun prepare(context: Context, ids: Set<String> = store(context).read().applied,
        english: Boolean = store(context).read().appliedEnglish, wordRevision: Int? = null): List<CellDictionaryRime.Binding> {
        val store = store(context)
        val bundled = runCatching { bundledUpdates(context) }.getOrDefault(CellWordUpdates.empty)
        // Main dictionary words apply with or without cell dictionaries (CellWordUpdates.main).
        val updates = if (wordRevision != null) store.wordUpdates(wordRevision, bundled)
        else runCatching { store.wordUpdates(store.read().appliedWordRevision, bundled) }.getOrDefault(bundled)
        return CellDictionaryRime.prepare(SchemaManager.getRimeDir(context), store,
            SchemaManager.discoverSchemas(context), ids, english, updates)
    }

    /** Native deployment can report success even when an optional pack failed to compile. */
    fun verify(context: Context, bindings: List<CellDictionaryRime.Binding>): Boolean {
        val enabled = SchemaManager.getEnabledSchemas(context).toSet()
        val engine = RimeEngine.getInstance()
        return bindings.filter { it.schemaId in enabled }.all {
            val table = File(SchemaManager.getRimeDir(context), "build/${it.pack}.table.bin")
            val source = File(SchemaManager.getRimeDir(context), "${it.pack}.dict.yaml")
            it.pack in engine.getSchemaPacks(it.schemaId) && table.isFile && table.length() > 64 &&
                table.lastModified() >= source.lastModified() &&
                table.inputStream().use { input ->
                    val head = ByteArray(12)
                    input.read(head) == head.size && head.toString(Charsets.US_ASCII).startsWith("Rime::Table/")
                }
        }
    }
}
