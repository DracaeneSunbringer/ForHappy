package com.jinhuan.forhappy

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import com.jinhuan.forhappy.core.update.ApkArchiveInspector
import com.jinhuan.forhappy.core.update.ApkSignatureMetadata
import com.jinhuan.forhappy.core.update.AppUpdateManager
import com.jinhuan.forhappy.core.update.GitHubMirrorNode
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class AppUpdateManagerTest {
    @Test
    fun parseReleaseJson_extractsApkAssetAndMetadata() {
        val sampleJson =
            """
            {
              "tag_name": "v0.2.0",
              "name": "ForHappy v0.2.0",
              "body": "1. 优化自动更新镜像回退\n2. 修复群聊渲染细节",
              "html_url": "https://github.com/DracaeneSunbringer/ForHappy/releases/tag/v0.2.0",
              "assets": [
                {
                  "name": "checksums.txt",
                  "content_type": "text/plain",
                  "size": 128,
                  "browser_download_url": "https://github.com/DracaeneSunbringer/ForHappy/releases/download/v0.2.0/checksums.txt"
                },
                {
                  "name": "ForHappy-v0.2.0.apk",
                  "content_type": "application/vnd.android.package-archive",
                  "size": 24576000,
                  "browser_download_url": "https://github.com/DracaeneSunbringer/ForHappy/releases/download/v0.2.0/ForHappy-v0.2.0.apk"
                }
              ]
            }
            """.trimIndent()

        val info = AppUpdateManager.parseReleaseJson(sampleJson)
        assertEquals("v0.2.0", info.tagName)
        assertEquals("0.2.0", info.versionName)
        assertEquals("ForHappy v0.2.0", info.releaseTitle)
        assertEquals("ForHappy-v0.2.0.apk", info.apkAssetName)
        assertEquals(24576000L, info.apkSizeBytes)
        assertEquals(
            "https://github.com/DracaeneSunbringer/ForHappy/releases/download/v0.2.0/ForHappy-v0.2.0.apk",
            info.apkDownloadUrl,
        )
        assertEquals(
            "https://github.com/DracaeneSunbringer/ForHappy/releases/tag/v0.2.0",
            info.htmlUrl,
        )
        assertTrue(info.releaseNotes.contains("优化自动更新镜像回退"))
    }

    @Test
    fun isNewerVersion_handlesSemverAndPrefixes() {
        assertTrue(AppUpdateManager.isNewerVersion("v0.2.0", "0.1.0"))
        assertTrue(AppUpdateManager.isNewerVersion("0.1.2", "0.1.1"))
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0-rc1", "0.9.9"))
        assertFalse(AppUpdateManager.isNewerVersion("v0.1.2", "0.1.2"))
        assertFalse(AppUpdateManager.isNewerVersion("0.0.9", "0.1.0"))
        assertFalse(AppUpdateManager.isNewerVersion("", "0.1.0"))
    }

    @Test
    fun parseXiu2UserscriptMirrors_extractsActiveAndPrunesCommentedDeadMirrors() {
        val sampleScript =
            """
            const download_url_us = [
                ['https://gh.h233.eu.org/https://github.com', '美国', '[美国 Cloudflare CDN] - @XIU2'],
                //['https://hub.glowp.xyz/https://github.com', '香港', '[中国香港] - dead'],
                ['https://edgeone.gh-proxy.org/https://github.com', '其他', '[edgeone] - gh-proxy.com'],
                ['https://cors.isteed.cc/github.com', '美国', '[美国 Cloudflare CDN] - @Lufs'],
                ['https://xget.xi-xu.me/gh', '美国', '[美国 Cloudflare CDN] - Xget'],
                ['https://ghproxy.net/https://github.com', '其他', '[法国] - ghproxy.net'],
            ], clone_url = [
                ['https://gitclone.com', '国内', 'clone']
            ];
            """.trimIndent()

        val snapshot = AppUpdateManager.parseXiu2UserscriptMirrors(sampleScript)
        val activePrefixes = snapshot.active.map { it.prefix }
        assertTrue(activePrefixes.contains("https://gh.h233.eu.org/https://github.com"))
        assertTrue(activePrefixes.contains("https://edgeone.gh-proxy.org/https://github.com"))
        assertTrue(activePrefixes.contains("https://cors.isteed.cc/github.com"))
        assertTrue(activePrefixes.contains("https://xget.xi-xu.me/gh"))
        assertTrue(snapshot.disabledPrefixes.contains("https://hub.glowp.xyz/https://github.com"))
        assertFalse(activePrefixes.contains("https://hub.glowp.xyz/https://github.com"))

        assertEquals("apac_multi", snapshot.active.first { it.prefix.contains("edgeone") }.group)
        assertEquals("independent", snapshot.active.first { it.prefix.contains("ghproxy.net") }.group)
        assertEquals("cf_pool", snapshot.active.first { it.prefix.contains("gh.h233") }.group)

        val merged = AppUpdateManager.mergeMirrorPool(snapshot)
        assertFalse(merged.any { it.prefix == "https://hub.glowp.xyz/https://github.com" })
    }

    @Test
    fun applyMirrorPrefix_rewritesAllXiu2AndCustomUrlFormats() {
        val raw = "https://github.com/DracaeneSunbringer/ForHappy/releases/download/v0.1.2/ForHappy-v0.1.2.apk"
        val suffix = "/DracaeneSunbringer/ForHappy/releases/download/v0.1.2/ForHappy-v0.1.2.apk"

        assertEquals(
            "https://edgeone.gh-proxy.org/https://github.com$suffix",
            AppUpdateManager.applyMirrorPrefix("https://edgeone.gh-proxy.org/https://github.com/", raw),
        )
        assertEquals(
            "https://cors.isteed.cc/github.com$suffix",
            AppUpdateManager.applyMirrorPrefix("https://cors.isteed.cc/github.com", raw),
        )
        assertEquals(
            "https://down.npee.cn/?https://github.com$suffix",
            AppUpdateManager.applyMirrorPrefix("https://down.npee.cn/?https://github.com", raw),
        )
        assertEquals(
            "https://xget.xi-xu.me/gh$suffix",
            AppUpdateManager.applyMirrorPrefix("https://xget.xi-xu.me/gh", raw),
        )
        assertEquals(
            "https://my-worker.example.com/https://github.com$suffix",
            AppUpdateManager.applyMirrorPrefix("https://my-worker.example.com/", raw),
        )
        assertEquals(raw, AppUpdateManager.applyMirrorPrefix("https://github.com", raw))
    }

    @Test
    fun buildOrderedCandidateUrls_placesCustomFirstInterleavesGroupsAndDirectLast() {
        val raw = "https://github.com/DracaeneSunbringer/ForHappy/releases/download/v0.1.2/ForHappy-v0.1.2.apk"
        val mirrors =
            listOf(
                GitHubMirrorNode("https://apac-1.test/https://github.com", group = "apac_multi"),
                GitHubMirrorNode("https://apac-2.test/https://github.com", group = "apac_multi"),
                GitHubMirrorNode("https://ind-1.test/https://github.com", group = "independent"),
                GitHubMirrorNode("https://cf-1.test/https://github.com", group = "cf_pool"),
            )
        val candidates =
            AppUpdateManager.buildOrderedCandidateUrls(
                rawUrl = raw,
                mirrors = mirrors,
                customPrefix = "https://my-custom.test/https://github.com",
                random = Random(42),
            )

        assertTrue(candidates.first().startsWith("https://my-custom.test/"))
        assertEquals(raw, candidates.last())
        assertEquals(6, candidates.size)

        // Default list preserves raw last and ignores non-github URLs cleanly
        val defaultList = AppUpdateManager.buildCandidateDownloadUrls(raw)
        assertEquals(raw, defaultList.last())
        assertTrue(defaultList.size > 10)
        assertEquals(listOf("https://cdn.example.com/app.apk"), AppUpdateManager.buildCandidateDownloadUrls("https://cdn.example.com/app.apk"))
        assertTrue(AppUpdateManager.buildCandidateDownloadUrls("   ").isEmpty())
    }

    @Test
    fun downloadFromCandidates_racesConcurrentlyRejectsHtmlAndSelectsFastValidZip() =
        runBlocking {
            val validPayload =
                ByteArray(2048) { idx -> (idx % 251).toByte() }.apply {
                    this[0] = 0x50
                    this[1] = 0x4B
                    this[2] = 0x03
                    this[3] = 0x04
                }

            val badHtmlServer = MockWebServer()
            val slowServer = MockWebServer()
            val fastZipServer = MockWebServer()
            val tempDir = Files.createTempDirectory("forhappy_upd_race").toFile()
            val tempFile = File(tempDir, "test.apk.part")

            try {
                badHtmlServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("<html><body>Mirror blocked</body></html>"),
                )
                slowServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeadersDelay(1500, TimeUnit.MILLISECONDS)
                        .setBody(Buffer().write(validPayload)),
                )
                fastZipServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(Buffer().write(validPayload)),
                )

                badHtmlServer.start()
                slowServer.start()
                fastZipServer.start()

                val hostsSeen = mutableListOf<String>()
                AppUpdateManager.downloadFromCandidates(
                    candidateUrls =
                        listOf(
                            badHtmlServer.url("/bad.apk").toString(),
                            slowServer.url("/slow.apk").toString(),
                            fastZipServer.url("/good.apk").toString(),
                        ),
                    expectedSizeBytes = validPayload.size.toLong(),
                    tempFile = tempFile,
                    onProgress = { _, host, _ -> if (host.isNotBlank()) hostsSeen += host },
                )

                assertTrue(AppUpdateManager.isValidDownloadedApk(tempFile, validPayload.size.toLong()))
                assertTrue(tempFile.readBytes().contentEquals(validPayload))
                assertTrue(hostsSeen.any { it == fastZipServer.hostName })
            } finally {
                runCatching { badHtmlServer.shutdown() }
                runCatching { slowServer.shutdown() }
                runCatching { fastZipServer.shutdown() }
                tempFile.delete()
                tempDir.delete()
            }
        }

    @Test
    fun downloadFromCandidates_failsOverOnSlowSpeedAndResumesWithRange206() =
        runBlocking {
            val totalSize = 4096
            val fullPayload =
                ByteArray(totalSize) { idx -> ((idx * 7) % 253).toByte() }.apply {
                    this[0] = 0x50
                    this[1] = 0x4B
                    this[2] = 0x03
                    this[3] = 0x04
                }
            val firstChunkSize = 512

            val throttledServer = MockWebServer()
            val fastResumeServer = MockWebServer()
            val tempDir = Files.createTempDirectory("forhappy_upd_resume").toFile()
            val tempFile = File(tempDir, "resume.apk.part")

            try {
                // Send first 512 bytes cleanly, then throttle remaining bytes below minSpeedBytesPerSec
                throttledServer.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Length", totalSize.toString())
                        .setBody(Buffer().write(fullPayload))
                        .throttleBody(firstChunkSize.toLong(), 350, TimeUnit.MILLISECONDS),
                )

                fastResumeServer.dispatcher =
                    object : Dispatcher() {
                        override fun dispatch(request: RecordedRequest): MockResponse {
                            val range = request.getHeader("Range") ?: ""
                            val offset = range.removePrefix("bytes=").substringBefore('-').toIntOrNull() ?: 0
                            return if (range.startsWith("bytes=") && offset in 1 until totalSize) {
                                val rem = fullPayload.copyOfRange(offset, totalSize)
                                MockResponse()
                                    .setResponseCode(206)
                                    .setHeader("Content-Range", "bytes $offset-${totalSize - 1}/$totalSize")
                                    .setHeader("Content-Length", rem.size.toString())
                                    .setBody(Buffer().write(rem))
                            } else {
                                MockResponse()
                                    .setResponseCode(200)
                                    .setHeader("Content-Length", totalSize.toString())
                                    .setBody(Buffer().write(fullPayload))
                            }
                        }
                    }

                throttledServer.start()
                fastResumeServer.start()

                // Wave 1 (candidates 1..4): only throttledServer is in wave 1, triggers slow watchdog -> wave 2 uses fastResumeServer
                val candidates =
                    listOf(
                        throttledServer.url("/apk").toString(),
                        "http://127.0.0.1:1/dead1",
                        "http://127.0.0.1:1/dead2",
                        "http://127.0.0.1:1/dead3",
                        fastResumeServer.url("/apk").toString(),
                    )

                AppUpdateManager.downloadFromCandidates(
                    candidateUrls = candidates,
                    expectedSizeBytes = totalSize.toLong(),
                    tempFile = tempFile,
                    minSpeedBytesPerSec = 50_000L, // > 512B / 350ms (~1.4 KB/s)
                    speedWindowMs = 150L,
                    speedGraceMs = 100L,
                    onProgress = { _, _, _ -> },
                )

                assertTrue(AppUpdateManager.isValidDownloadedApk(tempFile, totalSize.toLong()))
                assertTrue(tempFile.readBytes().contentEquals(fullPayload))
                val resumeReq = fastResumeServer.takeRequest(1, TimeUnit.SECONDS)
                val rangeHdr = resumeReq?.getHeader("Range") ?: ""
                assertTrue("Expected Range header on wave 2 resume, got '$rangeHdr'", rangeHdr.startsWith("bytes="))
            } finally {
                runCatching { throttledServer.shutdown() }
                runCatching { fastResumeServer.shutdown() }
                tempFile.delete()
                tempDir.delete()
            }
        }

    @Test
    fun parseReleaseJson_extractsSha256DigestFromAssetMetadata() {
        val digestHex = "a".repeat(64)
        val sampleJson =
            """
            {
              "tag_name": "v0.3.0",
              "name": "ForHappy v0.3.0",
              "body": "release notes",
              "html_url": "https://github.com/DracaeneSunbringer/ForHappy/releases/tag/v0.3.0",
              "assets": [
                {
                  "name": "ForHappy-v0.3.0.apk",
                  "content_type": "application/vnd.android.package-archive",
                  "size": 123456,
                  "digest": "sha256:$digestHex",
                  "browser_download_url": "https://github.com/DracaeneSunbringer/ForHappy/releases/download/v0.3.0/ForHappy-v0.3.0.apk"
                }
              ]
            }
            """.trimIndent()

        val info = AppUpdateManager.parseReleaseJson(sampleJson)
        assertEquals(digestHex, info.apkSha256)
        assertNull(AppUpdateManager.normalizeSha256Digest("sha256:not-a-valid-hex"))
    }

    @Test
    fun parseReleaseJson_rejectsNonObjectAndInvalidJson() {
        for (invalid in listOf("[1, 2, 3]", "\"plain-string\"", "{invalid")) {
            var threw = false
            try {
                AppUpdateManager.parseReleaseJson(invalid)
            } catch (_: Throwable) {
                threw = true
            }
            assertTrue("Expected parseReleaseJson to throw for: $invalid", threw)
        }
    }

    @Test
    fun verifyFileSha256_returnsFalseForMissingFile() {
        val missing = File("/nonexistent/path/forhappy_missing.apk")
        assertFalse(AppUpdateManager.verifyFileSha256(missing, "a".repeat(64)))
    }

    @Test
    fun applyMirrorPrefix_rejectsNonHttpsPrefixes() {
        val raw = "https://github.com/DracaeneSunbringer/ForHappy/releases/download/v0.2.0/ForHappy-v0.2.0.apk"
        assertFalse(AppUpdateManager.isValidMirrorPrefix("http://evil.example.com/https://github.com"))
        assertFalse(AppUpdateManager.isValidMirrorPrefix("javascript:alert(1)"))
        assertFalse(AppUpdateManager.isValidMirrorPrefix("evil.example.com"))
        assertEquals("", AppUpdateManager.applyMirrorPrefix("http://evil.example.com/https://github.com", raw))
        assertEquals("", AppUpdateManager.applyMirrorPrefix("ftp://evil.example.com", raw))

        val candidates =
            AppUpdateManager.buildOrderedCandidateUrls(
                rawUrl = raw,
                mirrors =
                    listOf(
                        GitHubMirrorNode("http://insecure.mirror.test/https://github.com", group = "cf_pool"),
                        GitHubMirrorNode("https://safe.mirror.test/https://github.com", group = "cf_pool"),
                    ),
                customPrefix = "http://insecure-custom.test/https://github.com",
                random = Random(1),
            )
        assertTrue(candidates.all { it.startsWith("https://") })
        assertFalse(candidates.any { it.contains("insecure") })
    }

    private fun createDummyZipApk(
        dir: File,
        name: String = "update.apk",
    ): File {
        val file = File(dir, name)
        val payload =
            ByteArray(2048) { idx -> (idx % 251).toByte() }.apply {
                this[0] = 0x50
                this[1] = 0x4B
                this[2] = 0x03
                this[3] = 0x04
            }
        file.writeBytes(payload)
        return file
    }

    private class FakeApkInspector(
        private val installed: ApkSignatureMetadata?,
        private val archive: ApkSignatureMetadata?,
    ) : ApkArchiveInspector {
        override fun inspectInstalledApp(context: Context): ApkSignatureMetadata? = installed

        override fun inspectArchive(
            context: Context,
            apkFile: File,
        ): ApkSignatureMetadata? = archive
    }

    private class NoLaunchContext : ContextWrapper(null) {
        var startActivityCalled = false

        override fun startActivity(intent: Intent?) {
            startActivityCalled = true
            fail("startActivity should not be called for rejected APK")
        }
    }

    @Test
    fun verifyDownloadedApk_rejectsMismatchedPackageNameAndDeletesFile() {
        val tempDir = Files.createTempDirectory("forhappy_apk_pkg").toFile()
        val apkFile = createDummyZipApk(tempDir)
        try {
            val certDigest = "1".repeat(64)
            val inspector =
                FakeApkInspector(
                    installed = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(certDigest)),
                    archive = ApkSignatureMetadata("com.attacker.spoof", setOf(certDigest)),
                )
            val ctx = NoLaunchContext()
            val result =
                AppUpdateManager.verifyDownloadedApk(
                    context = ctx,
                    apkFile = apkFile,
                    expectedSizeBytes = apkFile.length(),
                    inspector = inspector,
                    isReleaseBuild = true,
                )
            assertTrue(result.isFailure)
            assertFalse("Rejected APK must be deleted", apkFile.exists())
        } finally {
            apkFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun verifyDownloadedApk_rejectsMismatchedSignatureAndDebugCertInRelease() {
        val tempDir = Files.createTempDirectory("forhappy_apk_sig").toFile()
        val apkFile1 = createDummyZipApk(tempDir, "bad_sig.apk")
        val apkFile2 = createDummyZipApk(tempDir, "debug_sig.apk")
        try {
            val installedDigest = "a".repeat(64)
            val attackerDigest = "b".repeat(64)
            val ctx = NoLaunchContext()

            val badSigResult =
                AppUpdateManager.verifyDownloadedApk(
                    context = ctx,
                    apkFile = apkFile1,
                    expectedSizeBytes = apkFile1.length(),
                    inspector =
                        FakeApkInspector(
                            installed = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(installedDigest)),
                            archive = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(attackerDigest)),
                        ),
                    isReleaseBuild = true,
                )
            assertTrue(badSigResult.isFailure)
            assertFalse(apkFile1.exists())

            val debugCertResult =
                AppUpdateManager.verifyDownloadedApk(
                    context = ctx,
                    apkFile = apkFile2,
                    expectedSizeBytes = apkFile2.length(),
                    inspector =
                        FakeApkInspector(
                            installed = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(installedDigest)),
                            archive = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(installedDigest), isDebugSigned = true),
                        ),
                    isReleaseBuild = true,
                )
            assertTrue(debugCertResult.isFailure)
            assertFalse(apkFile2.exists())
        } finally {
            apkFile1.delete()
            apkFile2.delete()
            tempDir.delete()
        }
    }

    @Test
    fun installDownloadedApk_rejectsWrongSha256AndDeletesFileWithoutStartingIntent() {
        val tempDir = Files.createTempDirectory("forhappy_apk_sha").toFile()
        val apkFile = createDummyZipApk(tempDir)
        try {
            val certDigest = "c".repeat(64)
            val wrongSha = "0".repeat(64)
            val ctx = NoLaunchContext()
            val result =
                AppUpdateManager.installDownloadedApk(
                    context = ctx,
                    apkFile = apkFile,
                    expectedSha256 = wrongSha,
                    inspector =
                        FakeApkInspector(
                            installed = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(certDigest)),
                            archive = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(certDigest)),
                        ),
                    isReleaseBuild = true,
                )
            assertTrue(result.isFailure)
            assertFalse("Rejected APK must be deleted before install", apkFile.exists())
            assertFalse(ctx.startActivityCalled)
        } finally {
            apkFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun verifyDownloadedApk_acceptsValidPackageCertAndSha256() {
        val tempDir = Files.createTempDirectory("forhappy_apk_ok").toFile()
        val apkFile = createDummyZipApk(tempDir)
        try {
            val certDigest = "d".repeat(64)
            val actualSha = AppUpdateManager.computeFileSha256(apkFile)
            val ctx = NoLaunchContext()
            val result =
                AppUpdateManager.verifyDownloadedApk(
                    context = ctx,
                    apkFile = apkFile,
                    expectedSizeBytes = apkFile.length(),
                    expectedSha256 = "sha256:$actualSha",
                    inspector =
                        FakeApkInspector(
                            installed = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(certDigest)),
                            archive = ApkSignatureMetadata("com.jinhuan.forhappy", setOf(certDigest), isDebugSigned = false),
                        ),
                    isReleaseBuild = true,
                )
            assertTrue(result.isSuccess)
            assertTrue(apkFile.exists())
        } finally {
            apkFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun downloadFromCandidates_rejectsWrongSha256AndDeletesTempFile() =
        runBlocking {
            val validPayload =
                ByteArray(2048) { idx -> (idx % 251).toByte() }.apply {
                    this[0] = 0x50
                    this[1] = 0x4B
                    this[2] = 0x03
                    this[3] = 0x04
                }
            val server = MockWebServer()
            val tempDir = Files.createTempDirectory("forhappy_upd_sha_fail").toFile()
            val tempFile = File(tempDir, "bad_hash.apk.part")
            try {
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody(Buffer().write(validPayload)),
                )
                server.start()

                var failed = false
                try {
                    AppUpdateManager.downloadFromCandidates(
                        candidateUrls = listOf(server.url("/app.apk").toString()),
                        expectedSizeBytes = validPayload.size.toLong(),
                        tempFile = tempFile,
                        expectedSha256 = "f".repeat(64),
                        onProgress = { _, _, _ -> },
                    )
                } catch (_: Throwable) {
                    failed = true
                }
                assertTrue("Download with mismatched SHA-256 must fail", failed)
                assertFalse("Temp file must be deleted on SHA-256 mismatch", tempFile.exists())
            } finally {
                runCatching { server.shutdown() }
                tempFile.delete()
                tempDir.delete()
            }
        }
}
