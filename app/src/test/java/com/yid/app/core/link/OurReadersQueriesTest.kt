package com.yid.app.core.link

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/**
 * The manifests' queries name every other reader of OurReaders' table (Android 11's package visibility hides a package
 * the app does not declare, so the link sheet would never offer it), each debug build in the debug manifest, Store in
 * both, and nothing else. The source manifests are read from disk as OurReadersTest reads the app's assets; the list
 * follows https://github.com/213YaZ786/Frontr/blob/main/app/src/main/AndroidManifest.xml#queries and the queries are
 * read as AutoJs6's build reads its own (manifestDocument.getElementsByTagName("queries")).
 */
class OurReadersQueriesTest {

    private fun manifest(sourceSet: String): File =
        listOf("src/$sourceSet/AndroidManifest.xml", "app/src/$sourceSet/AndroidManifest.xml").map(::File).first { it.exists() }

    private fun queriedPackages(sourceSet: String): Set<String> {
        val manifestDocument = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(manifest(sourceSet))
        val queryNodes = manifestDocument.getElementsByTagName("queries")
        return buildSet {
            for (q in 0 until queryNodes.length) {
                val packages = (queryNodes.item(q) as Element).getElementsByTagName("package")
                for (p in 0 until packages.length) add((packages.item(p) as Element).getAttributeNS(ANDROID, "name"))
            }
        }
    }

    // Translate, in a post's long press (point 70).
    private val language = ProcessTextIntentActionsHandler.language.packageName

    private val others = OurReaders.readers.map { it.packageName }.filter { it != "com.yid.app" }

    @Test
    fun `the release manifest sees Store, Language and the three other readers`() {
        assertEquals(setOf("com.mtga.app", "com.linkedout.app", "com.frontr.app"), others.toSet())
        assertEquals((others + "com.yaz.store" + language).toSet(), queriedPackages("main"))
    }

    @Test
    fun `the debug manifest sees their debug builds`() {
        assertEquals((others.map { "$it.debug" } + "com.yaz.store.debug" + "$language.debug").toSet(), queriedPackages("debug"))
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
