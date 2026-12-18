package com.dronepeak.app

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCatalogTest {
    @Test
    fun `translation preserves the aircraft serial and timestamp`() {
        assertEquals("[14:32:08] Hava aracı seri numarası: 1581FZJD000001 (kaydedildi)",
            TextCatalog.operationMessage("[14:32:08] Aircraft serial: 1581FZJD000001 (cached)", AppLanguage.TR))
    }

    @Test
    fun `English apply result passes through with the upstream wording`() {
        // Upstream v1.6.3 already says "frames sent", never "mode enabled",
        // so the English display is the verbatim core prose, rebranded only.
        assertEquals("Install permission needed — opening Settings. Grant 'Install unknown apps' for DronePeak-FCC, then tap Download again.",
            TextCatalog.operationMessage("Install permission needed — opening Settings. Grant 'Install unknown apps' for FreeFCC, then tap Download again.", AppLanguage.EN))
    }

    @Test
    fun `Turkish apply result keeps the ACK detail`() {
        assertEquals("FCC frameleri gönderildi — tüm frameler yazıldı, 2 hedef tarafından reddedildi",
            TextCatalog.operationMessage("FCC frames sent — all frames written, 2 rejected by the target", AppLanguage.TR))
    }

    @Test
    fun `error localization retains the diagnostic detail`() {
        // The reason after the colon is upstream diagnostic prose and must
        // survive TR localization verbatim.
        assertEquals("LED hatası: timeout waiting for ACK",
            TextCatalog.operationMessage("LED error: timeout waiting for ACK", AppLanguage.TR))
    }

    @Test
    fun `unknown payload is preserved`() {
        assertEquals("55 03 ff 21", TextCatalog.operationMessage("55 03 ff 21", AppLanguage.TR))
    }

    @Test
    fun `diagnostic report header is rebranded`() {
        // The core header names FreeFCC; the DronePeak layer rebrands it at
        // render/copy time only and never edits the core report.
        assertEquals(
            "DronePeak-FCC FCC diagnostic\nApp: v1.6.3-dp.1 | Time: 14:32:08",
            TextCatalog.diagnosticReport("FreeFCC FCC diagnostic\nApp: v1.6.3-dp.1 | Time: 14:32:08"))
    }

    @Test
    fun `diagnostic report body is untouched when no brand appears`() {
        assertEquals(" #  set id  dst  status        ret  bytes",
            TextCatalog.diagnosticReport(" #  set id  dst  status        ret  bytes"))
    }
}
