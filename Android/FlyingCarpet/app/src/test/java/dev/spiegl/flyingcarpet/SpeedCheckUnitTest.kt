package dev.spiegl.flyingcarpet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The speed check's arithmetic (LinkDoctor.kt), against what was measured on 2026-11-21. The
// verdicts are compared as their string resources: the words are translated (strings_pairing.xml).
class SpeedCheckUnitTest {

    private fun within(range: SpeedRange, vararg measured: Double) {
        for (m in measured) {
            assertTrue("$m outside ${range.low}–${range.high}", m >= range.low * 0.95 && m <= range.high * 1.05)
        }
    }

    @Test
    fun theEstimateHoldsTheFourMeasurements() {
        within(linkAllows(1225.0, 172.0)!!, 13.4, 14.4)   // phone → PC on the 20 MHz downlink
        within(linkAllows(1225.0, 576.0)!!, 28.5)          // after the reconnect, weaker moment
        within(linkAllows(1225.0, 865.0)!!, 31.3)          // and a stronger one
        within(linkAllows(1153.0, 1921.0)!!, 46.0, 51.4)  // PC → phone
    }

    @Test
    fun anUnknownHopGivesNoEstimate() {
        assertNull(linkAllows(0.0, 865.0))
    }

    @Test
    fun thatAfternoonReadsAsTheLinkBeingTheBrake() {
        assertEquals(R.string.pair_verdict_brake, speedVerdictRes(13.4, linkAllows(1225.0, 172.0), 31.7))
    }

    @Test
    fun afterTheReconnectItIsAsFastAsEver() {
        assertEquals(R.string.pair_verdict_fastest, speedVerdictRes(31.0, linkAllows(1225.0, 700.0), 31.7))
    }

    @Test
    fun aTransferFarBelowItsLinkPointsElsewhere() {
        assertEquals(R.string.pair_verdict_elsewhere, speedVerdictRes(5.0, linkAllows(1225.0, 865.0), 31.7))
    }

    @Test
    fun aTransferOutrunningItsReadingIsNotJudgedByIt() {
        assertEquals(R.string.pair_verdict_stale, speedVerdictRes(35.0, linkAllows(1225.0, 172.0), 36.0))
    }

    @Test
    fun withNothingToCompareItSaysSo() {
        assertEquals(R.string.pair_verdict_nothing_to_compare, speedVerdictRes(20.0, linkAllows(1225.0, 700.0), null))
    }

    @Test
    fun anIdleLinkIsJudgedAgainstTheBestToo() {
        assertEquals(R.string.pair_verdict_slower, speedVerdictRes(null, linkAllows(1225.0, 172.0), 31.7))
        assertEquals(R.string.pair_verdict_as_good, speedVerdictRes(null, linkAllows(1225.0, 865.0), 31.7))
    }
}
