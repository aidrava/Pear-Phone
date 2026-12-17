package xyz.pearos.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UScriptTest {
    private fun script(meta: String, on: Boolean = true) =
        UScript("1", "// ==UserScript==\n$meta\n// ==/UserScript==", on, "test")

    @Test
    fun metadataDefaultsAndNeeds() {
        val empty = UScript("0", "console.log(1)", true, "test")
        assertFalse(empty.valid)
        assertEquals("", empty.name)
        assertEquals("document-idle", empty.runAt)

        val s = script(
            "// @name Demo\n// @require https://cdn.test/a.js\n// @resource css https://cdn.test/a.css"
        )
        assertTrue(s.valid)
        assertEquals("Demo", s.name)
        assertEquals("document-idle", s.runAt)
        assertEquals(listOf("https://cdn.test/a.js", "https://cdn.test/a.css"), s.needs)
    }

    @Test
    fun matchWildcardSubdomainAndEvilQuery() {
        val s = script("// @name Sub\n// @match *://*.example.com/*")
        assertTrue(s.runs("https://example.com/"))
        assertTrue(s.runs("http://a.example.com/path"))
        assertFalse(s.runs("https://notexample.com/"))
        assertFalse(s.runs("https://evil.com/?x=https://example.com/"))
    }

    @Test
    fun matchHttpsOnlyAndAllUrls() {
        val httpsOnly = script("// @name Https\n// @match https://example.com/*")
        assertTrue(httpsOnly.runs("https://example.com/app"))
        assertFalse(httpsOnly.runs("http://example.com/app"))
        assertFalse(httpsOnly.runs("https://evil.com/?x=https://example.com/"))

        val all = script("// @name All\n// @match <all_urls>")
        assertTrue(all.runs("https://example.com/"))
        assertTrue(all.runs("http://other.org/a"))
        assertFalse(all.runs("file:///etc/hosts"))
    }

    @Test
    fun includeGlobAndRegex() {
        val glob = script("// @name Glob\n// @include https://example.com/docs/*")
        assertTrue(glob.runs("https://example.com/docs/intro"))
        assertFalse(glob.runs("https://example.com/blog/1"))
        assertFalse(glob.runs("https://evil.com/?x=https://example.com/docs/"))

        val regex = script("// @name Rx\n// @include /^https:\\/\\/example\\.com\\/item\\/\\d+$/")
        assertTrue(regex.runs("https://example.com/item/42"))
        assertFalse(regex.runs("https://example.com/item/abc"))
    }

    @Test
    fun excludeFragmentAndDisabled() {
        val s = script(
            "// @name Exc\n// @match *://*.example.com/*\n// @exclude-match https://admin.example.com/*\n// @exclude *://example.com/logout*"
        )
        assertTrue(s.runs("https://example.com/page#section"))
        assertFalse(s.runs("https://admin.example.com/panel"))
        assertFalse(s.runs("https://example.com/logout#done"))

        val exact = script("// @name Frag\n// @match https://example.com/page")
        assertTrue(exact.runs("https://example.com/page#hash"))

        val off = script("// @name Off\n// @match <all_urls>", on = false)
        assertFalse(off.runs("https://example.com/"))
    }
}
