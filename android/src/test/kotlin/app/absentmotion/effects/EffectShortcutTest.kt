package app.absentmotion.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EffectShortcutTest {
    private val pack = File("../shared/assets/effects")
    private fun catalog(language: String = "en") = EffectCatalog.parse(language) { File(pack, it).inputStream() }

    @Test fun threeDTextIsATileInTheTextCategory() {
        val catalog = catalog()
        val tile = catalog.listed("text").single { it.id == "absent.rasterextrude" }
        assertEquals("3D Text", tile.name)
        assertEquals("text", tile.category)
        assertEquals(null, tile.shortcut)
        assertEquals("absent.rasterextrude", tile.instance()["id"])
        assertEquals("thumb/rasterextrude.webp", tile.thumbnail)
        assertTrue(File(pack, tile.thumbnail).isFile)
        assertEquals(1, catalog.definitions.count { it.id == "absent.rasterextrude" })
        assertTrue(catalog.listed("3d").none { it.id == "absent.rasterextrude" })
        assertEquals(listOf("3D Fracture", "Page Curl"), catalog.listed("3d").map { it.name }.sorted())
        assertEquals(157, catalog.definitions.size)
        assertEquals(157, catalog.listed().size)
        assertTrue(catalog.search("3D text").first().id == "absent.rasterextrude")
        assertTrue(catalog.search("Raster Extrude").any { it.id == "absent.rasterextrude" })
    }

    @Test fun threeDTextIsTranslated() {
        assertEquals("Texte 3D", catalog("fr").listed("text").single { it.id == "absent.rasterextrude" }.name)
    }
}
