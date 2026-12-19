package com.radba.remoto.adb

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class ApkParserDiagnosticTest {
    @Test
    fun diagnosticAgainstOwnApk() {
        val candidates = listOf(
            "build/outputs/apk/debug/app-debug.apk",
            "app/build/outputs/apk/debug/app-debug.apk",
        )
        val apk = candidates.map { File(it) }.firstOrNull { it.exists() }
        assumeTrue("apk not built", apk != null)
        ZipFile(apk).use { zip ->
            val manifest = zip.getEntry("AndroidManifest.xml")!!.let { e ->
                zip.getInputStream(e).readBytes()
            }
            val axml = ApkMetaParser.parseAppMeta(manifest)
            println("AXML iconRes=${axml.iconRes} labelRes=${axml.labelRes} label=${axml.label}")

            val arsc = zip.getEntry("resources.arsc")!!.let { e ->
                zip.getInputStream(e).readBytes()
            }
            val targets = buildSet {
                axml.iconRes?.let { add(it) }
                axml.labelRes?.let { add(it) }
            }
            val resolved = ApkMetaParser.parseArsc(arsc, targets)
            println("ARSC resolved=$resolved")

            val iconPaths = axml.iconRes?.let { resolved[it].orEmpty() }.orEmpty()
            val images = iconPaths.filterNot { it.endsWith(".xml", true) }
            println("iconPaths=$iconPaths images=$images")
            for (p in images) {
                val entry = zip.getEntry(p)
                println("entry $p exists=${entry != null} size=${entry?.size}")
            }
            for (p in iconPaths.filter { it.endsWith(".xml", true) }) {
                val entry = zip.getEntry(p) ?: continue
                val xml = zip.getInputStream(entry).readBytes()
                val adaptive = ApkMetaParser.parseAdaptive(xml)
                println("adaptive $p -> $adaptive")
                val fgPaths = adaptive.foreground?.let {
                    ApkMetaParser.parseArsc(arsc, setOf(it))[it]
                }
                val bgPaths = adaptive.background?.let {
                    ApkMetaParser.parseArsc(arsc, setOf(it))[it]
                }
                println(" fgPaths=$fgPaths bgPaths=$bgPaths")
                adaptive.background?.let { bgId ->
                    val colors = ApkMetaParser.parseArscColors(arsc, setOf(bgId))
                    println(" bgColors=$colors")
                    check(colors.containsKey(bgId)) { "background color not resolved" }
                }
            }
            check(axml.iconRes != null) { "iconRes null" }
            check(iconPaths.isNotEmpty()) { "no icon paths resolved" }
        }
    }
}
