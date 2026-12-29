package com.example.apkmarketuploader

import com.example.apkmarketuploader.presentation.PackageInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

/** APK and AAB have different manifest encodings; neither needs Android SDK. */
object PackageInspector {
    fun inspect(path: Path): PackageInfo {
        val name = path.fileName.toString()
        val info = PackageInfo(path.toString(), name, Files.size(path))
        return try {
            ZipFile(path.toFile()).use { zip ->
                val aab = name.endsWith(".aab", true)
                val entry = zip.getEntry(if (aab) "base/manifest/AndroidManifest.xml" else "AndroidManifest.xml")
                    ?: error("Missing manifest")
                require(entry.size in 1..(16L * 1024 * 1024))
                val bytes = zip.getInputStream(entry).use { it.readNBytes(16 * 1024 * 1024 + 1) }
                require(bytes.size <= 16 * 1024 * 1024)
                val attrs = if (aab) protoManifest(bytes) else axmlManifest(bytes)
                info.copy(packageName = attrs["package"], versionCode = attrs["versionCode"],
                    versionName = attrs["versionName"], iconBytes = (if (!aab) referencedApkIcon(zip, attrs) else referencedAabIcon(zip)) ?: fallbackIcon(zip, aab), parseFailed = attrs["package"].isNullOrEmpty())
            }
        } catch (_: Exception) { info.copy(parseFailed = true) }
    }

    private fun compositeIcon(foreground: ByteArray, background: Int?, backgroundImage: ByteArray? = null): ByteArray? = runCatching {
        org.jetbrains.skia.Surface.makeRasterN32Premul(192, 192).use { surface ->
            surface.canvas.clear(background ?: 0x00000000)
            val destination = org.jetbrains.skia.Rect.makeWH(192f, 192f)
            backgroundImage?.let { bytes -> org.jetbrains.skia.Image.makeFromEncoded(bytes).use {
                surface.canvas.drawImageRect(it, destination)
            } }
            org.jetbrains.skia.Image.makeFromEncoded(foreground).use {
                surface.canvas.drawImageRect(it, destination)
            }
            surface.makeImageSnapshot().use { it.encodeToData()?.use { data -> data.bytes } }
        }
    }.getOrNull()

    private fun referencedApkIcon(zip: ZipFile, attrs: Map<String, String>): ByteArray? = runCatching {
        val icon = attrs["application:icon"] ?: return null
        fun read(path: String, limit: Int): ByteArray? {
            val entry = zip.getEntry(path) ?: return null
            if (entry.size !in 1..limit.toLong()) return null
            return zip.getInputStream(entry).use { it.readNBytes(limit + 1) }.takeIf { it.size <= limit }
        }
        val table by lazy { read("resources.arsc", 64 * 1024 * 1024)?.let(::ApkResourceTable) }
        fun paths(value: String) = if (value.startsWith("@"))
            table?.paths(value.drop(1).toLong(16).toInt())?.map { it.path }.orEmpty() else listOf(value)
        fun bitmap(value: String): ByteArray? = paths(value).firstNotNullOfOrNull { path ->
            if (path.endsWith(".xml")) null else read(path, 4 * 1024 * 1024)?.takeIf { decodePackageIcon(it) != null }
        }
        paths(icon).firstNotNullOfOrNull { path ->
            if (!path.endsWith(".xml")) return@firstNotNullOfOrNull bitmap(path)
            val xml = read(path, 4 * 1024 * 1024)?.let { axmlManifest(it, requireManifest = false) }
                ?: return@firstNotNullOfOrNull null
            val foreground = xml["foreground:drawable"]?.let(::bitmap) ?: return@firstNotNullOfOrNull null
            val background = xml["background:drawable"]
            val color = background?.let { value ->
                when {
                    value.startsWith("@") -> table?.color(value.drop(1).toLong(16).toInt())
                    value.startsWith("#") -> value.drop(1).toLong(16).toInt()
                    else -> null
                }
            }
            compositeIcon(foreground, color, background?.let(::bitmap))
        }
    }.getOrNull()

    private fun referencedAabIcon(zip: ZipFile): ByteArray? = runCatching {
        fun read(path: String): ByteArray {
            val entry = zip.getEntry(path) ?: error("Missing resource")
            require(entry.size in 1..(64L * 1024 * 1024))
            val bytes = zip.getInputStream(entry).use { it.readNBytes(64 * 1024 * 1024 + 1) }
            require(bytes.size <= 64 * 1024 * 1024)
            return bytes
        }
        fun List<Field>.message(number: Int) = firstOrNull { it.number == number }?.bytes?.let(::fields).orEmpty()
        fun List<Field>.text(number: Int) = firstOrNull { it.number == number }?.bytes?.toString(Charsets.UTF_8).orEmpty()
        fun List<Field>.number(number: Int) = firstOrNull { it.number == number }?.integer?.toInt() ?: 0
        fun List<Field>.messages(number: Int) = filter { it.number == number }.mapNotNull { it.bytes?.let(::fields) }
        val manifest = fields(read("base/manifest/AndroidManifest.xml")).message(1)
        val application = manifest.messages(5).map { it.message(1) }.firstOrNull { it.text(3) == "application" } ?: return null
        val attr = application.messages(4).firstOrNull { it.text(2) == "icon" } ?: return null
        val ref = attr.message(6).message(1)
        val initialId = ref.number(2)
        val initialName = ref.text(3).removePrefix("@")
        data class Entry(val id: Int, val name: String, val items: List<Pair<Int, List<Field>>>)
        val entries = mutableListOf<Entry>()
        fields(read("base/resources.pb")).messages(2).forEach { pkg ->
            pkg.messages(3).forEach { type -> type.messages(3).forEach { entry ->
                entries += Entry((pkg.message(1).number(1) shl 24) or (type.message(1).number(1) shl 16) or entry.message(1).number(1),
                    "${pkg.text(2)}:${type.text(2)}/${entry.text(2)}",
                    entry.messages(6).map { config -> config.message(1).number(18) to config.message(2).message(4) })
            } }
        }
        fun resolve(id: Int, name: String, seen: Set<Int>): List<Pair<Int, String>> {
            if (seen.size >= 8) return emptyList()
            val entry = entries.firstOrNull { (id != 0 && it.id == id) || (name.isNotEmpty() &&
                (it.name == name || it.name.substringAfter(':') == name)) } ?: return emptyList()
            if (entry.id in seen) return emptyList()
            return entry.items.flatMap { (density, item) ->
                val file = item.message(5).text(1)
                if (file.isNotEmpty()) listOf(density to file) else {
                    val alias = item.message(1)
                    resolve(alias.number(2), alias.text(3), seen + entry.id)
                }
            }
        }
        fun itemPaths(item: List<Field>): List<Pair<Int, String>> {
            val file = item.message(5).text(1)
            val reference = item.message(1)
            return if (file.isNotEmpty()) listOf(0 to file) else resolve(reference.number(2), reference.text(3), emptySet())
        }
        fun bitmap(item: List<Field>): ByteArray? = itemPaths(item).sortedByDescending { it.first }.firstNotNullOfOrNull { (_, path) ->
            if (path.endsWith(".xml")) return@firstNotNullOfOrNull null
            val entry = zip.getEntry("base/$path") ?: return@firstNotNullOfOrNull null
            if (entry.size !in 1..(4L * 1024 * 1024)) return@firstNotNullOfOrNull null
            read("base/$path").takeIf { it.size <= 4 * 1024 * 1024 && decodePackageIcon(it) != null }
        }
        fun color(item: List<Field>, seen: Set<Int> = emptySet()): Int? {
            val primitive = item.message(7)
            primitive.firstOrNull { it.number in 9..12 }?.let { field ->
                val value = field.integer?.toInt() ?: return null
                return when (field.number) {
                    9 -> value
                    10 -> value or 0xff000000.toInt()
                    else -> {
                        val alpha = if (field.number == 12) 255 else ((value ushr 12) and 15) * 17
                        (alpha shl 24) or (((value ushr 8) and 15) * 17 shl 16) or
                            (((value ushr 4) and 15) * 17 shl 8) or ((value and 15) * 17)
                    }
                }
            }
            val reference = item.message(1)
            val id = reference.number(2); val name = reference.text(3)
            val entry = entries.firstOrNull { (id != 0 && it.id == id) || (name.isNotEmpty() &&
                (it.name == name || it.name.substringAfter(':') == name)) } ?: return null
            if (entry.id in seen || seen.size >= 8) return null
            return entry.items.firstNotNullOfOrNull { color(it.second, seen + entry.id) }
        }
        resolve(initialId, initialName, emptySet()).sortedByDescending { it.first }.firstNotNullOfOrNull { (_, path) ->
            if (!path.endsWith(".xml")) {
                val entry = zip.getEntry("base/$path") ?: return@firstNotNullOfOrNull null
                if (entry.size !in 1..(4L * 1024 * 1024)) return@firstNotNullOfOrNull null
                return@firstNotNullOfOrNull read("base/$path").takeIf { it.size <= 4 * 1024 * 1024 && decodePackageIcon(it) != null }
            }
            val xml = fields(read("base/$path")).message(1)
            if (xml.text(3) != "adaptive-icon") return@firstNotNullOfOrNull null
            val children = xml.messages(5).map { it.message(1) }
            fun drawable(tag: String) = children.firstOrNull { it.text(3) == tag }
                ?.messages(4)?.firstOrNull { it.text(2) == "drawable" }?.message(6).orEmpty()
            val foreground = bitmap(drawable("foreground")) ?: return@firstNotNullOfOrNull null
            val background = drawable("background")
            compositeIcon(foreground, color(background), bitmap(background))
        }
    }.getOrNull()

    private fun fallbackIcon(zip: ZipFile, aab: Boolean): ByteArray? = runCatching {
        val prefix = if (aab) "base/res/" else "res/"
        val candidates = zip.entries().asSequence().filter { entry ->
            val name = entry.name.lowercase()
            name.startsWith(prefix) && (name.endsWith(".png") || name.endsWith(".webp") || name.endsWith(".jpg")) &&
                (name.substringAfterLast('/').startsWith("ic_launcher") || name.substringAfterLast('/').startsWith("app_icon")) &&
                entry.size in 1..(4L * 1024 * 1024)
        }.sortedByDescending { entry ->
            when {
                "xxxhdpi" in entry.name -> 640
                "xxhdpi" in entry.name -> 480
                "xhdpi" in entry.name -> 320
                "hdpi" in entry.name -> 240
                else -> 160
            }
        }.toList()
        candidates.firstNotNullOfOrNull { entry ->
            val bytes = zip.getInputStream(entry).use { it.readNBytes(4 * 1024 * 1024 + 1) }
            bytes.takeIf { it.size <= 4 * 1024 * 1024 && decodePackageIcon(it) != null }
        }
    }.getOrNull()

    private fun axmlManifest(bytes: ByteArray, requireManifest: Boolean = true): Map<String, String> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun u16(i: Int) = b.getShort(i).toInt() and 65535
        fun i32(i: Int) = b.getInt(i)
        require(u16(0) == 3)
        var pos = u16(2)
        var strings = emptyList<String>()
        val attributes = mutableMapOf<String, String>()
        while (pos + 8 <= bytes.size) {
            val size = i32(pos + 4)
            require(size >= 8 && size <= bytes.size - pos)
            if (u16(pos) == 1) {
                val count = i32(pos + 8)
                require(count in 0..(size / 4))
                val utf8 = i32(pos + 16) and 256 != 0
                val start = pos + i32(pos + 20)
                strings = List(count) { index ->
                    var cursor = start + i32(pos + u16(pos + 2) + index * 4)
                    fun length8(): Int {
                        val first = bytes[cursor++].toInt() and 255
                        return if (first and 128 == 0) first else ((first and 127) shl 8) or (bytes[cursor++].toInt() and 255)
                    }
                    if (utf8) {
                        length8(); val length = length8()
                        String(bytes, cursor, length, Charsets.UTF_8)
                    } else {
                        val first = u16(cursor); cursor += 2
                        val length = if (first and 32768 == 0) first else {
                            val second = u16(cursor); cursor += 2; ((first and 32767) shl 16) or second
                        }
                        require(length >= 0 && length <= (bytes.size - cursor) / 2)
                        String(bytes, cursor, length * 2, Charsets.UTF_16LE)
                    }
                }
            }
            if (u16(pos) == 0x102) {
                val ext = pos + u16(pos + 2)
                val tag = strings.getOrNull(i32(ext + 4))
                if (tag == "manifest" || tag == "application" || tag == "foreground" || tag == "background") {
                    val stride = u16(ext + 10)
                    require(stride >= 20)
                    attributes.putAll(buildMap {
                        repeat(u16(ext + 12)) { index ->
                            val at = ext + u16(ext + 8) + index * stride
                            require(at + 20 <= pos + size)
                            val key = strings.getOrNull(i32(at + 4)) ?: return@repeat
                            val raw = strings.getOrNull(i32(at + 8))
                            val type = bytes[at + 15].toInt() and 255
                            val value = raw ?: if (type == 3) strings.getOrNull(i32(at + 16))
                                else if (type == 1) "@" + i32(at + 16).toUInt().toString(16)
                                else if (type in 0x1c..0x1f) "#" + i32(at + 16).toUInt().toString(16)
                                else if (type == 0x10 || type == 0x11) i32(at + 16).toUInt().toString() else null
                            if (value != null) put(if (tag == "manifest") key else "application:$key", value)
                        }
                    })
                }
            }
            pos += size
        }
        require(!requireManifest || attributes.containsKey("package")) { "Missing manifest" }
        return attributes
    }

    private data class Field(val number: Int, val bytes: ByteArray? = null, val integer: Long? = null)
    private fun fields(bytes: ByteArray): List<Field> {
        var cursor = 0
        fun varint(): Long {
            var value = 0L
            for (shift in 0..63 step 7) {
                require(cursor < bytes.size)
                val next = bytes[cursor++].toInt() and 255
                value = value or ((next and 127).toLong() shl shift)
                if (next and 128 == 0) return value
            }
            error("Invalid varint")
        }
        return buildList {
            while (cursor < bytes.size) {
                val tag = varint().toInt(); require(tag ushr 3 > 0)
                when (tag and 7) {
                    0 -> add(Field(tag ushr 3, integer = varint()))
                    2 -> {
                        val length = varint(); require(length in 0..(bytes.size - cursor).toLong())
                        add(Field(tag ushr 3, bytes.copyOfRange(cursor, cursor + length.toInt())))
                        cursor += length.toInt()
                    }
                    1 -> { require(bytes.size - cursor >= 8); cursor += 8 }
                    5 -> { require(bytes.size - cursor >= 4); cursor += 4 }
                    else -> error("Unsupported protobuf wire type")
                }
            }
        }
    }
    private fun protoManifest(bytes: ByteArray): Map<String, String> {
        val element = fields(bytes).firstOrNull { it.number == 1 }?.bytes ?: error("Missing XML element")
        val root = fields(element)
        require(root.firstOrNull { it.number == 3 }?.bytes?.toString(Charsets.UTF_8) == "manifest")
        return buildMap {
            root.filter { it.number == 4 }.forEach { attr ->
                val values = fields(attr.bytes ?: error("Invalid attribute"))
                val name = values.firstOrNull { it.number == 2 }?.bytes?.toString(Charsets.UTF_8) ?: return@forEach
                var value = values.firstOrNull { it.number == 3 }?.bytes?.toString(Charsets.UTF_8)
                if (value.isNullOrEmpty()) {
                    val item = values.firstOrNull { it.number == 6 }?.bytes?.let(::fields).orEmpty()
                    value = item.firstOrNull { it.number == 2 }?.bytes?.let(::fields)
                        ?.firstOrNull { it.number == 1 }?.bytes?.toString(Charsets.UTF_8)
                    if (value == null) value = item.firstOrNull { it.number == 7 }?.bytes?.let(::fields)
                        ?.firstOrNull { it.number == 6 || it.number == 7 }?.integer?.toString()
                }
                if (value != null) put(name, value)
            }
        }
    }
}
