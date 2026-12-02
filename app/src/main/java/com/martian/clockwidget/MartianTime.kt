package com.martian.clockwidget

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Martian Timekeeping, 225-Sol Leap Chrone Cycle, 24-Month Calendar,
 * and NASA Mars24 (Allison & McEwen 2000) Prime Meridian (Airy-0 / MTC)
 * time & solar-position synchronization.
 *
 * Zero sound effects.
 */
object MartianTime {

    const val CHRONE = 355              // Martian minute (355 SI seconds)
    const val ARCHON = 3550             // Martian hour (10 Chrones)
    const val SOL_BASE = 88750          // Standard Sol (25 Archons * 10 Chrones * 355 s)
    const val REAL_SOL_SECS = 88775.244 // Mean Martian Solar Day in SI seconds
    const val SOLAR_DRIFT_PER_SOL = 25.244

    // TT - UTC = 69.184s (TAI-UTC = 37s + 32.184s, valid since 2017-01-01 per IERS)
    private const val TT_MINUS_UTC_SECS = 69.184

    // Mars24 perturber harmonics (Allison & McEwen 2000, Eq. 18)
    private val PBS_AMP = doubleArrayOf(0.0071, 0.0057, 0.0039, 0.0037, 0.0021, 0.0020, 0.0018)
    private val PBS_TAU = doubleArrayOf(2.2353, 2.7543, 1.1177, 15.7866, 2.1354, 2.4694, 32.8493)
    private val PBS_PHI = doubleArrayOf(49.409, 168.173, 191.837, 21.736, 15.704, 95.528, 49.095)

    private val MONTH_BASE = intArrayOf(
        28, 28, 28, 28, 28, 27,
        28, 28, 28, 28, 28, 27,
        28, 28, 28, 28, 28, 27,
        28, 28, 28, 28, 28, 27
    )

    private val LEAP_MONTH_INDICES = setOf(5, 11, 17) // Fenrir, Lilith, Raavan

    val MONTH_NAMES = arrayOf(
        "Artemis", "Bastet", "Chronus", "Demeter", "Eris", "Fenrir",
        "Gaia", "Hathor", "Iris", "Janus", "Khonshu", "Lilith",
        "Morpheus", "Nekhbet", "Osiris", "Poseidon", "Qarin", "Raavan",
        "Samael", "Thanatos", "Uriel", "Vishnu", "Wadjet", "Zephyrus"
    )

    val WEEKDAYS = arrayOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

    data class ClockParts(
        val archon: Int,
        val chrone: Int,
        val second: Int
    )

    data class SolarState(
        val elevDeg: Double,
        val elevNorm: Double,
        val rimDeg: Double,
        val solarSecs: Double,
        val solarArchons: Double,
        val startDrift: Double
    )

    data class MartianDate(
        val year: Int,
        val monthIndex: Int,
        val monthName: String,
        val solOfMonth: Int,
        val weekday: String,
        val solNumber: Long
    )

    data class MartianState(
        val solNumber: Long,
        val secsInSol: Double,
        val inLeapChrone: Boolean,
        val leapSecs: Double,
        val isChroneSol: Boolean,
        val solLengthSecs: Int,
        val mainWholeSecs: Int,
        val parts: ClockParts,
        val mainProgress: Double,
        val leapProgress: Double,
        val displaySecond: Int,
        val solarState: SolarState,
        val date: MartianDate,
        val gearAngleDeg: Double
    )

    fun isChroneSol(n: Long): Boolean {
        val r = ((n % 225L) + 225L) % 225L
        return (r % 14L == 0L) && (r <= 210L)
    }

    fun solLengthSecs(n: Long): Int = SOL_BASE + if (isChroneSol(n)) CHRONE else 0

    fun leapCount(n: Long): Long {
        if (n <= 0L) return 0L
        val q = n / 225L
        val r = n % 225L
        return 16L * q + min(r, 210L) / 14L
    }

    fun startDriftSecs(solN: Long): Double {
        return (solN - 1L) * SOLAR_DRIFT_PER_SOL - leapCount(solN - 1L) * CHRONE.toDouble()
    }

    fun clockParts(wholeSecs: Int): ClockParts {
        val clamped = max(0, min(SOL_BASE - 1, wholeSecs))
        val a = clamped / ARCHON
        val rem = clamped % ARCHON
        val c = rem / CHRONE
        val s = rem % CHRONE
        return ClockParts(a, c, s)
    }

    fun isLeapYear(year: Int): Boolean = year % 5 == 0

    fun yearLengthSols(year: Int): Int = if (isLeapYear(year)) 671 else 668

    fun dateFromSolNumber(solNumber: Long): MartianDate {
        val n0 = max(0L, solNumber - 1L)
        val weekday = WEEKDAYS[(n0 % 7L).toInt()]

        var rem = n0
        var year = 1
        while (true) {
            val yl = yearLengthSols(year).toLong()
            if (rem < yl) break
            rem -= yl
            year++
        }

        val leapY = isLeapYear(year)
        var monthIdx = 0
        while (monthIdx < 24) {
            val ml = MONTH_BASE[monthIdx] + if (leapY && monthIdx in LEAP_MONTH_INDICES) 1 else 0
            if (rem < ml) break
            rem -= ml
            monthIdx++
        }

        return MartianDate(
            year = year,
            monthIndex = monthIdx,
            monthName = MONTH_NAMES[monthIdx.coerceIn(0, 23)],
            solOfMonth = rem.toInt() + 1,
            weekday = weekday,
            solNumber = solNumber
        )
    }

    /**
     * Computes Mars Sol Date (MSD) and True Solar Time (LTST in [0, 24) hours)
     * at Mars's Prime Meridian (0°W, Airy-0) using NASA Mars24 equations.
     */
    private fun primeMeridianMars24(unixTimeMs: Long): Pair<Double, Double> {
        val jdUt = 2440587.5 + unixTimeMs / 86_400_000.0
        val jdTt = jdUt + TT_MINUS_UTC_SECS / 86_400.0
        val dtJ2000 = jdTt - 2451545.0

        val mDeg = 19.3871 + 0.52402073 * dtJ2000
        val mRad = mDeg * PI / 180.0
        val alphaFmsDeg = 270.3871 + 0.524038496 * dtJ2000

        var pbs = 0.0
        for (i in 0 until 7) {
            val arg = (0.985626 * dtJ2000 / PBS_TAU[i] + PBS_PHI[i]) * PI / 180.0
            pbs += PBS_AMP[i] * cos(arg)
        }

        val eqCenter = (10.691 + 3.0e-7 * dtJ2000) * sin(mRad) +
            0.623 * sin(2.0 * mRad) +
            0.050 * sin(3.0 * mRad) +
            0.005 * sin(4.0 * mRad) +
            0.0005 * sin(5.0 * mRad) + pbs

        val lsRad = (alphaFmsDeg + eqCenter) * PI / 180.0
        val eotDeg = 2.861 * sin(2.0 * lsRad) -
            0.071 * sin(4.0 * lsRad) +
            0.002 * sin(6.0 * lsRad) - eqCenter

        val msd = (jdTt - 2451549.5) / 1.0274912517 + 44796.0 - 0.0009626
        val mstHours = ((24.0 * msd) % 24.0 + 24.0) % 24.0
        val ltstHours = ((mstHours + eotDeg / 15.0) % 24.0 + 24.0) % 24.0

        return Pair(msd, ltstHours)
    }

    fun calcSolarState(elapsed: Double, totalLen: Int = SOL_BASE, solN: Long? = null): SolarState {
        val startDrift = if (solN != null) startDriftSecs(solN) else 0.0
        val cycleLen = if (solN != null) REAL_SOL_SECS else totalLen.toDouble()

        val rRise = (5.73 / 25.0) * cycleLen
        val rZen = (12.50 / 25.0) * cycleLen
        val rSet = (18.75 / 25.0) * cycleLen

        var s = (elapsed - startDrift) % cycleLen
        if (s < 0.0) s += cycleLen

        return solarStateFromSolSeconds(s, cycleLen, rRise, rZen, rSet, startDrift)
    }

    private fun solarStateFromSolSeconds(
        s: Double,
        cycleLen: Double,
        rRise: Double = (5.73 / 25.0) * cycleLen,
        rZen: Double = (12.50 / 25.0) * cycleLen,
        rSet: Double = (18.75 / 25.0) * cycleLen,
        startDrift: Double = 0.0
    ): SolarState {
        val elevDeg: Double
        val rimDegRaw: Double
        when {
            s <= rRise -> {
                val p = s / rRise
                elevDeg = -90.0 + 90.0 * p
                rimDegRaw = 180.0 + 90.0 * p
            }
            s <= rZen -> {
                val p = (s - rRise) / (rZen - rRise)
                elevDeg = 90.0 * p
                rimDegRaw = 270.0 + 90.0 * p
            }
            s <= rSet -> {
                val p = (s - rZen) / (rSet - rZen)
                elevDeg = 90.0 - 90.0 * p
                rimDegRaw = 90.0 * p
            }
            else -> {
                val p = (s - rSet) / max(0.001, cycleLen - rSet)
                elevDeg = -90.0 * p
                rimDegRaw = 90.0 + 90.0 * p
            }
        }

        val rimDeg = ((rimDegRaw % 360.0) + 360.0) % 360.0
        val elevNorm = sin(elevDeg * PI / 180.0)
        val solarArchons = (s / cycleLen) * 25.0

        return SolarState(
            elevDeg = elevDeg,
            elevNorm = elevNorm,
            rimDeg = rimDeg,
            solarSecs = s,
            solarArchons = solarArchons,
            startDrift = startDrift
        )
    }

    /**
     * Returns the live MartianState synchronized to Mars's Prime Meridian (Airy-0 / MTC)
     * and true local solar position (LTST) at 0° longitude.
     */
    fun now(unixTimeMs: Long = System.currentTimeMillis()): MartianState {
        val (msd, ltstHours) = primeMeridianMars24(unixTimeMs)
        val elapsedTotalSecs = max(0.0, msd * REAL_SOL_SECS)
        val cycleSecs = 225L * SOL_BASE + 16L * CHRONE

        val fullCycles = floor(elapsedTotalSecs / cycleSecs).toLong()
        var remSecs = elapsedTotalSecs - fullCycles * cycleSecs
        var solN = fullCycles * 225L + 1L

        while (true) {
            val l = solLengthSecs(solN)
            if (remSecs < l) break
            remSecs -= l
            solN++
        }

        // Sync solar orb directly to Mars Prime Meridian true solar time (LTST)
        val primeMeridianSolarSecs = (ltstHours / 24.0) * REAL_SOL_SECS
        val primeMeridianSolar = solarStateFromSolSeconds(primeMeridianSolarSecs, REAL_SOL_SECS)

        return fromSolAndSeconds(
            solNumber = solN,
            totalSecsInSol = remSecs,
            gearAngleDeg = (elapsedTotalSecs * 12.0) % 360.0,
            overrideSolarState = primeMeridianSolar
        )
    }

    fun fromSolAndSeconds(
        solNumber: Long,
        totalSecsInSol: Double,
        gearAngleDeg: Double = (totalSecsInSol * 12.0) % 360.0,
        overrideSolarState: SolarState? = null
    ): MartianState {
        val isChrone = isChroneSol(solNumber)
        val solLen = solLengthSecs(solNumber)
        val clamped = totalSecsInSol.coerceIn(0.0, solLen - 0.001)
        val inLeap = isChrone && clamped >= SOL_BASE
        val leapSecs = if (inLeap) (clamped - SOL_BASE).coerceIn(0.0, CHRONE.toDouble()) else 0.0
        val mainWhole = if (inLeap) SOL_BASE - 1 else floor(clamped).toInt()
        val parts = clockParts(mainWhole)
        val mainProg = if (inLeap) 1.0 else mainWhole.toDouble() / SOL_BASE.toDouble()
        val leapProg = if (inLeap) (leapSecs / CHRONE.toDouble()).coerceIn(0.0, 1.0) else 0.0
        val displaySec = if (inLeap) min(CHRONE - 1, floor(leapSecs).toInt()) else parts.second

        val sunElapsed = if (inLeap) SOL_BASE + floor(leapSecs) else mainWhole.toDouble()
        val solar = overrideSolarState ?: calcSolarState(sunElapsed, solLen, solNumber)
        val date = dateFromSolNumber(solNumber)

        return MartianState(
            solNumber = solNumber,
            secsInSol = if (inLeap) SOL_BASE.toDouble() else clamped,
            inLeapChrone = inLeap,
            leapSecs = leapSecs,
            isChroneSol = isChrone,
            solLengthSecs = solLen,
            mainWholeSecs = mainWhole,
            parts = parts,
            mainProgress = mainProg,
            leapProgress = leapProg,
            displaySecond = displaySec,
            solarState = solar,
            date = date,
            gearAngleDeg = gearAngleDeg
        )
    }
}
