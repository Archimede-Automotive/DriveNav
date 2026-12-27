package com.archimede.drivenav.localroad

import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** Offline, single-owner store in app-private storage. Immutable content-addressed
 * files; atomic activation and rollback via one pointer. No automatic deletion:
 * hosts must close readers before separately managing unused versions.
 * Requires filesystem atomic rename support (Android API 26+ NIO).
 * Not a guarantee of durability across sudden power loss. */
class VerifiedDatasetStore(private val root: Path) {
    private val hashPattern = Regex("[0-9a-f]{64}")
    init { Files.createDirectories(root) }
    private fun file(hash: String): Path {
        require(hashPattern.matches(hash))
        return root.resolve("$hash.sqlite")
    }
    private fun sync(path: Path) {
        FileChannel.open(path, StandardOpenOption.WRITE).use { it.force(true) }
    }
    /** Caller owns input. Expected digest and size must come from trusted metadata.
     * Validator must open read-only, check schema/provenance and close all handles. */
    @Synchronized fun install(input: InputStream, hash: String, bytes: Long,
                              validate: (Path) -> Unit): Path {
        val target = file(hash)
        require(bytes in 1..8_000_000_000L)
        val temp = Files.createTempFile(root, ".import-", ".tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            Files.newOutputStream(temp).use { out ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(n > 0 && n.toLong() <= bytes - total)
                    out.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    total += n
                }
            }
            require(total == bytes && digest.digest().joinToString("") {
                "%02x".format(it.toInt() and 255)
            } == hash) { "dataset integrity mismatch" }
            sync(temp)
            validate(temp)
            require(Files.size(temp) == bytes && Files.newInputStream(temp).use {
                Integrity.verify(it, hash, bytes)
            }) { "validator changed dataset" }
            if (Files.exists(target)) {
                require(Files.size(target) == bytes && Files.newInputStream(target).use {
                    Integrity.verify(it, hash, bytes)
                })
            } else {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
            }
            return target
        } finally { Files.deleteIfExists(temp) }
    }
    /** Verify the exact compressed payload before expanding it. Both digests
     * and sizes must be independently trusted. Caller owns the compressed input.
     * Disk peak includes the staged compressed file, staged expanded file and
     * previously installed versions. No active pointer is changed by install. */
    @Synchronized fun installGzip(input: InputStream, gzipHash: String, gzipBytes: Long,
                                  hash: String, bytes: Long, validate: (Path) -> Unit): Path {
        require(hashPattern.matches(gzipHash) && hashPattern.matches(hash))
        require(gzipBytes in 1..8_000_000_000L && bytes in 1..8_000_000_000L)
        val packed = Files.createTempFile(root, ".gzip-", ".tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            Files.newOutputStream(packed).use { out ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(n > 0 && n.toLong() <= gzipBytes - total) { "compressed size exceeded" }
                    out.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    total += n
                }
            }
            require(total == gzipBytes && digest.digest().joinToString("") {
                "%02x".format(it.toInt() and 255)
            } == gzipHash) { "compressed integrity mismatch" }
            // install consumes to EOF, validating the gzip trailer, exact
            // expanded size and digest before validating or publishing the file.
            return Files.newInputStream(packed).use { raw ->
                GZIPInputStream(raw, 65536).use { expanded ->
                    install(expanded, hash, bytes, validate)
                }
            }
        } finally { Files.deleteIfExists(packed) }
    }
    /** Verify before switching. Failed validation or atomic move leaves old pointer. */
    @Synchronized fun activate(hash: String, bytes: Long, validate: (Path) -> Unit) {
        val target = file(hash)
        require(bytes in 1..8_000_000_000L && Files.size(target) == bytes)
        require(Files.newInputStream(target).use { Integrity.verify(it, hash, bytes) })
        validate(target)
        require(Files.size(target) == bytes && Files.newInputStream(target).use {
            Integrity.verify(it, hash, bytes)
        })
        val temp = Files.createTempFile(root, ".active-", ".tmp")
        try {
            Files.write(temp, hash.toByteArray(Charsets.US_ASCII))
            sync(temp)
            Files.move(temp, root.resolve("active"), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temp) }
    }
    /** Resolve only against caller's trusted expected digest, never trust pointer alone.
     * Call activate with the previous trusted digest to roll back. */
    @Synchronized fun active(expectedHash: String, bytes: Long): Path? {
        val target = file(expectedHash)
        require(bytes in 1..8_000_000_000L)
        val pointer = root.resolve("active")
        if (!Files.exists(pointer)) return null
        require(Files.size(pointer) == 64L)
        require(String(Files.readAllBytes(pointer), Charsets.US_ASCII) == expectedHash)
        require(Files.size(target) == bytes && Files.newInputStream(target).use {
            Integrity.verify(it, expectedHash, bytes)
        })
        return target
    }
}
