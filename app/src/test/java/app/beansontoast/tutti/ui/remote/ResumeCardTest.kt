package app.beansontoast.tutti.ui.remote

import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.protocol.resume.ResumePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeCardTest {
    private fun name(point: ResumePoint?) = resumeName(point, TuttiUiState(), "TV channel")

    @Test
    fun `offered only while the TV is off or silent`() {
        assertTrue(cardOffersResume(CardShowing.Standby(barOn = false)))
        assertTrue(cardOffersResume(CardShowing.Offline))
        assertFalse(cardOffersResume(CardShowing.Home))
        assertFalse(cardOffersResume(CardShowing.Reconnecting))
        assertFalse(cardOffersResume(CardShowing.Showing(NowShowing.App("Netflix", "com.netflix.ninja"))))
    }

    @Test
    fun `the button names the app, the input or the channel`() {
        assertEquals("Netflix", name(ResumePoint(packageName = "com.netflix.ninja", seenAt = 0)))
        assertEquals("HDMI 2", name(ResumePoint(source = "extInput:hdmi?port=2", seenAt = 0)))
        assertEquals("TV channel", name(ResumePoint(source = "tv:dvbt?trip=1.2.3", seenAt = 0)))
        assertNull(name(ResumePoint(source = "extInput:unknown", seenAt = 0)))
        assertNull(name(null))
    }
}
