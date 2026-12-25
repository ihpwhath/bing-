package com.example.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.example.diagnostics.PerfTracer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext

@Immutable
data class AppInfo(
    val name: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val isUpdatedSystemApp: Boolean,
    val sourceDirs: List<String>,
    val splitNames: List<String>,
    val isSplit: Boolean,
    val totalSizeBytes: Long,
    val lastUpdateTime: Long,
    val minSdk: Int,
    val targetSdk: Int,
)

data class AppScanBatch(
    val apps: List<AppInfo>,
    val isComplete: Boolean,
    val totalPackageCount: Int,
)

enum class InstalledAppsPermissionState {
    NOT_REQUIRED,
    GRANTED,
    SHOULD_REQUEST,
}

object AppRepository {

    const val PERMISSION_GET_INSTALLED_APPS = "com.android.permission.GET_INSTALLED_APPS"
    private const val MIUI_SECURITY_PACKAGE = "com.lbe.security.miui"

    private const val METADATA_CACHE_FILE = "app_metadata_cache_v5.bin"
    private const val CACHE_MAGIC = 0x48594135 // "HYA5"
    private const val CACHE_SCHEMA = 1

    // Bounded 4-way worker dispatcher for parallel loadLabel() + stat() without starving UI
    private val scanDispatcher = Dispatchers.IO.limitedParallelism(4)

    private data class CachedAppMeta(
        val packageName: String,
        val lastUpdateTime: Long,
        val versionCode: Long,
        val sourceDirsKey: String,
        val label: String,
        val totalSizeBytes: Long,
    )

    private data class MetadataSnapshot(
        val localeTag: String,
        val changedSeq: Int,
        val entries: Map<String, CachedAppMeta>,
    )

    private val memorySnapshot = AtomicReference<MetadataSnapshot?>(null)

    /**
     * Implements Xiaomi HyperOS / MIUI & China TAF official detection for
     * com.android.permission.GET_INSTALLED_APPS runtime permission.
     */
    fun checkInstalledAppsPermissionState(context: Context): InstalledAppsPermissionState {
        val pm = context.applicationContext.packageManager
        val permInfo = runCatching {
            pm.getPermissionInfo(PERMISSION_GET_INSTALLED_APPS, 0)
        }.getOrNull() ?: return InstalledAppsPermissionState.NOT_REQUIRED

        val isDynamicRomPermission = permInfo.packageName == MIUI_SECURITY_PACKAGE ||
            ((permInfo.protectionLevel and 0x0000000f /* PROTECTION_MASK_BASE */) == PermissionInfo.PROTECTION_DANGEROUS)
        if (!isDynamicRomPermission) {
            return InstalledAppsPermissionState.NOT_REQUIRED
        }

        val granted = ContextCompat.checkSelfPermission(
            context.applicationContext,
            PERMISSION_GET_INSTALLED_APPS,
        ) == PackageManager.PERMISSION_GRANTED

        return if (granted) {
            InstalledAppsPermissionState.GRANTED
        } else {
            InstalledAppsPermissionState.SHOULD_REQUEST
        }
    }

    /**
     * Progressive 2-phase app scanner (ROI #5):
     * - Phase 1 resolves user & updated-system apps FIRST in parallel (4 workers) so default
     *   AppFilter.USER renders immediately without waiting for 300+ hidden system packages.
     * - Phase 2 resolves remaining pure system packages and persists an incremental metadata
     *   snapshot keyed by (packageName, lastUpdateTime, versionCode, sourceDirs, locale) so
     *   subsequent openings skip unchanged loadLabel() APK parses and stat() syscalls.
     */
    fun scanInstalledAppsProgressive(context: Context): Flow<AppScanBatch> = flow {
        val totalStartMs = PerfTracer.nowMs()
        val appContext = context.applicationContext
        val pm = appContext.packageManager

        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0)
        }

        val currentLocale = Locale.getDefault().toLanguageTag()
        val prevSnapshot = loadMetadataSnapshot(appContext)
        val changedSet = HashSet<String>()
        var nextChangedSeq = prevSnapshot?.changedSeq ?: 0

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && prevSnapshot != null && prevSnapshot.localeTag == currentLocale) {
            runCatching { pm.getChangedPackages(prevSnapshot.changedSeq) }.getOrNull()?.let { changed ->
                nextChangedSeq = changed.sequenceNumber
                changedSet.addAll(changed.packageNames)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { pm.getChangedPackages(0) }.getOrNull()?.let { changed ->
                nextChangedSeq = changed.sequenceNumber
            }
        }

        val validCache: Map<String, CachedAppMeta> =
            if (prevSnapshot != null && prevSnapshot.localeTag == currentLocale) {
                prevSnapshot.entries
            } else {
                emptyMap()
            }

        val priorityPackages = ArrayList<PackageInfo>(packages.size / 3)
        val systemOnlyPackages = ArrayList<PackageInfo>(packages.size)

        for (pkg in packages) {
            val ai = pkg.applicationInfo ?: continue
            val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (!isSystem || isUpdatedSystem) {
                priorityPackages.add(pkg)
            } else {
                systemOnlyPackages.add(pkg)
            }
        }

        val cacheHits = AtomicInteger(0)
        val cacheMisses = AtomicInteger(0)

        // Phase 1: user & updated-system apps
        val phase1Resolved = resolvePackagesParallel(
            pm = pm,
            packages = priorityPackages,
            cache = validCache,
            changedPackages = changedSet,
            cacheHits = cacheHits,
            cacheMisses = cacheMisses,
        )

        PerfTracer.record("extractor_scan_phase1", totalStartMs) {
            "count=${phase1Resolved.size} hits=${cacheHits.get()} misses=${cacheMisses.get()}"
        }

        if (systemOnlyPackages.isEmpty()) {
            emit(
                AppScanBatch(
                    apps = phase1Resolved,
                    isComplete = true,
                    totalPackageCount = phase1Resolved.size,
                )
            )
            persistMetadataSnapshot(appContext, currentLocale, nextChangedSeq, phase1Resolved)
            return@flow
        }

        emit(
            AppScanBatch(
                apps = phase1Resolved,
                isComplete = false,
                totalPackageCount = packages.size,
            )
        )

        // Phase 2: remaining pure system apps
        val phase2Resolved = resolvePackagesParallel(
            pm = pm,
            packages = systemOnlyPackages,
            cache = validCache,
            changedPackages = changedSet,
            cacheHits = cacheHits,
            cacheMisses = cacheMisses,
        )

        val allResolved = ArrayList<AppInfo>(phase1Resolved.size + phase2Resolved.size).apply {
            addAll(phase1Resolved)
            addAll(phase2Resolved)
        }

        PerfTracer.record("extractor_scan_complete", totalStartMs) {
            "total=${allResolved.size} hits=${cacheHits.get()} misses=${cacheMisses.get()}"
        }

        emit(
            AppScanBatch(
                apps = allResolved,
                isComplete = true,
                totalPackageCount = allResolved.size,
            )
        )

        persistMetadataSnapshot(appContext, currentLocale, nextChangedSeq, allResolved)
    }.flowOn(Dispatchers.IO)

    private suspend fun resolvePackagesParallel(
        pm: PackageManager,
        packages: List<PackageInfo>,
        cache: Map<String, CachedAppMeta>,
        changedPackages: Set<String>,
        cacheHits: AtomicInteger,
        cacheMisses: AtomicInteger,
    ): List<AppInfo> = coroutineScope {
        if (packages.isEmpty()) return@coroutineScope emptyList()
        val bucketCount = 4.coerceAtMost(packages.size)
        val chunkSize = (packages.size + bucketCount - 1) / bucketCount

        packages.chunked(chunkSize).map { chunk ->
            async(scanDispatcher) {
                buildList<AppInfo>(chunk.size) {
                    for (pkgInfo in chunk) {
                        coroutineContext.ensureActive()
                        resolveSinglePackage(
                            pm = pm,
                            pkgInfo = pkgInfo,
                            cache = cache,
                            changedPackages = changedPackages,
                            cacheHits = cacheHits,
                            cacheMisses = cacheMisses,
                        )?.let { add(it) }
                    }
                }
            }
        }.awaitAll().flatten()
    }

    private fun resolveSinglePackage(
        pm: PackageManager,
        pkgInfo: PackageInfo,
        cache: Map<String, CachedAppMeta>,
        changedPackages: Set<String>,
        cacheHits: AtomicInteger,
        cacheMisses: AtomicInteger,
    ): AppInfo? {
        val appInfo = pkgInfo.applicationInfo ?: return null
        val rawDirs = ArrayList<String>(4)
        appInfo.sourceDir?.let { rawDirs.add(it) }
        appInfo.splitSourceDirs?.let { rawDirs.addAll(it) }
        val distinctPaths = rawDirs.distinct()
        if (distinctPaths.isEmpty()) return null

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        val sourceDirsKey = distinctPaths.joinToString("|")
        val cached = if (pkgInfo.packageName !in changedPackages) cache[pkgInfo.packageName] else null

        val isCacheHit = cached != null &&
            cached.lastUpdateTime == pkgInfo.lastUpdateTime &&
            cached.versionCode == versionCode &&
            cached.sourceDirsKey == sourceDirsKey

        val label: String
        val totalSize: Long
        val validSourcePaths: List<String>

        if (isCacheHit && cached != null) {
            cacheHits.incrementAndGet()
            label = cached.label
            totalSize = cached.totalSizeBytes
            validSourcePaths = distinctPaths
        } else {
            cacheMisses.incrementAndGet()
            val existingFiles = distinctPaths.map { File(it) }.filter { it.exists() }
            if (existingFiles.isEmpty()) return null
            label = appInfo.loadLabel(pm)?.toString()?.ifBlank { pkgInfo.packageName } ?: pkgInfo.packageName
            totalSize = existingFiles.sumOf { it.length() }
            validSourcePaths = existingFiles.map { it.absolutePath }
        }

        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val splitNames = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appInfo.splitNames?.toList() ?: emptyList()
        } else {
            emptyList()
        }

        return AppInfo(
            name = label,
            packageName = pkgInfo.packageName,
            versionName = pkgInfo.versionName ?: "unknown",
            versionCode = versionCode,
            isSystemApp = isSystem,
            isUpdatedSystemApp = isUpdatedSystem,
            sourceDirs = validSourcePaths,
            splitNames = splitNames,
            isSplit = validSourcePaths.size > 1,
            totalSizeBytes = totalSize,
            lastUpdateTime = pkgInfo.lastUpdateTime,
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
        )
    }

    private fun loadMetadataSnapshot(context: Context): MetadataSnapshot? {
        memorySnapshot.get()?.let { return it }
        val file = File(context.cacheDir, METADATA_CACHE_FILE)
        if (!file.exists() || file.length() < 16L) return null

        val loaded = runCatching {
            DataInputStream(BufferedInputStream(FileInputStream(file), 32 * 1024)).use { dis ->
                if (dis.readInt() != CACHE_MAGIC) return@use null
                if (dis.readInt() != CACHE_SCHEMA) return@use null
                val localeTag = dis.readUTF()
                val changedSeq = dis.readInt()
                val count = dis.readInt().coerceIn(0, 10_000)
                val map = HashMap<String, CachedAppMeta>(count * 4 / 3 + 16)
                repeat(count) {
                    val pkg = dis.readUTF()
                    val lastUpdate = dis.readLong()
                    val verCode = dis.readLong()
                    val dirsKey = dis.readUTF()
                    val label = dis.readUTF()
                    val totalBytes = dis.readLong()
                    map[pkg] = CachedAppMeta(pkg, lastUpdate, verCode, dirsKey, label, totalBytes)
                }
                MetadataSnapshot(localeTag, changedSeq, map)
            }
        }.getOrNull()

        if (loaded != null) {
            memorySnapshot.compareAndSet(null, loaded)
        }
        return loaded
    }

    private fun persistMetadataSnapshot(
        context: Context,
        localeTag: String,
        changedSeq: Int,
        apps: List<AppInfo>,
    ) {
        val map = HashMap<String, CachedAppMeta>(apps.size * 4 / 3 + 16)
        for (app in apps) {
            map[app.packageName] = CachedAppMeta(
                packageName = app.packageName,
                lastUpdateTime = app.lastUpdateTime,
                versionCode = app.versionCode,
                sourceDirsKey = app.sourceDirs.joinToString("|"),
                label = app.name,
                totalSizeBytes = app.totalSizeBytes,
            )
        }
        val snapshot = MetadataSnapshot(localeTag, changedSeq, map)
        memorySnapshot.set(snapshot)

        val target = File(context.cacheDir, METADATA_CACHE_FILE)
        val temp = File(context.cacheDir, "$METADATA_CACHE_FILE.tmp")
        runCatching {
            DataOutputStream(BufferedOutputStream(FileOutputStream(temp), 32 * 1024)).use { dos ->
                dos.writeInt(CACHE_MAGIC)
                dos.writeInt(CACHE_SCHEMA)
                dos.writeUTF(localeTag)
                dos.writeInt(changedSeq)
                dos.writeInt(map.size)
                for (entry in map.values) {
                    dos.writeUTF(entry.packageName)
                    dos.writeLong(entry.lastUpdateTime)
                    dos.writeLong(entry.versionCode)
                    dos.writeUTF(entry.sourceDirsKey)
                    dos.writeUTF(entry.label)
                    dos.writeLong(entry.totalSizeBytes)
                }
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }.onFailure {
            temp.delete()
        }
    }

    suspend fun loadSigningCertSha256(context: Context, packageName: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val pm = context.applicationContext.packageManager
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                val signingInfo = pkgInfo.signingInfo ?: return@runCatching null
                val signers = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                signers?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val pkgInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            }

            if (certBytes == null) return@runCatching null
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.joinToString(":") { byte -> "%02X".format(byte) }
        }.getOrNull()
    }
}
